package com.netpulse.pro.dns

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.netpulse.pro.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Hardened DNS-only VpnService.
 * ONLY routes packets addressed to 10.215.173.2/32 into the TUN interface.
 * Never installs a 0.0.0.0/0 default route, so web/gaming/video/speedtest traffic
 * stays completely native at full carrier/Wi-Fi speed.
 */
class SmartDnsVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private val writeMutex = Mutex()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForegroundWithNotification()
        startVpn()
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startVpn() {
        if (vpnInterface != null && packetLoopJob?.isActive == true) return

        val builder = Builder()
            .setSession("NetPulse SmartDNS")
            .setMtu(1500)
            .addAddress(TUN_CLIENT_IP, 30)
            .addDnsServer(TUN_DNS_IP)
            // STRICT DNS-ONLY ROUTE: Only DNS packets to 10.215.173.2 enter the TUN.
            .addRoute(TUN_DNS_IP, 32)
            .setBlocking(true)

        // Prevent routing loops for NetPulse Pro's own DoH/UDP upstream queries
        runCatching { builder.addDisallowedApplication(packageName) }

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            SmartDnsEngine.shared.setRunning(false, "Failed to establish DNS-only TUN interface")
            stopSelf()
            return
        }

        vpnInterface = pfd
        SmartDnsEngine.shared.setRunning(true)

        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)

        packetLoopJob = serviceScope.launch {
            val readBuffer = ByteArray(2048)
            try {
                while (isActive) {
                    val length = runCatching { input.read(readBuffer) }.getOrDefault(-1)
                    if (length <= 0) break
                    val parsed = DnsPacketCodec.parseIpv4UdpPacket(readBuffer, length) ?: continue
                    if (parsed.dstPort != 53) continue

                    // Handle each DNS query concurrently so slow upstreams never block cache hits
                    launch {
                        val dnsReply = SmartDnsEngine.shared.resolve(parsed.payload)
                        val ipUdpReply = DnsPacketCodec.buildIpv4UdpPacket(
                            srcIp = parsed.dstIp,
                            dstIp = parsed.srcIp,
                            srcPort = parsed.dstPort,
                            dstPort = parsed.srcPort,
                            payload = dnsReply
                        )
                        writeMutex.withLock {
                            runCatching {
                                output.write(ipUdpReply)
                                output.flush()
                            }
                        }
                    }
                }
            } finally {
                stopVpn()
            }
        }
    }

    private fun stopVpn() {
        packetLoopJob?.cancel()
        packetLoopJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        SmartDnsEngine.shared.setRunning(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SmartDNS (DNS-Only)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Local DNS-only acceleration status"
                setShowBadge(false)
            }
            mgr?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, SmartDnsVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("NetPulse SmartDNS")
            .setContentText("DNS-only active • 10.215.173.2 (No full tunnel)")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop / توقف", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.netpulse.pro.action.START_SMARTDNS"
        const val ACTION_STOP = "com.netpulse.pro.action.STOP_SMARTDNS"
        const val TUN_CLIENT_IP = "10.215.173.1"
        const val TUN_DNS_IP = "10.215.173.2"
        private const val CHANNEL_ID = "netpulse_smartdns_channel"
        private const val NOTIFICATION_ID = 1001

        fun stop(context: Context) {
            val intent = Intent(context, SmartDnsVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
