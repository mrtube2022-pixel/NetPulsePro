package com.netpulse.pro.dns

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Hardened DNS-only VpnService with Domestic Split-Routing & ISP Failover:
 * - ONLY routes packets addressed to 10.215.173.2/32 into the TUN interface (never 0.0.0.0/0).
 * - Watches physical Wi-Fi / Cellular network changes via NetworkCallback so SystemDnsDetector
 *   always feeds live ISP/modem DNS IPs to SmartDnsEngine and resets stale circuit breakers.
 * - Bounds concurrent in-flight DNS queries via Semaphore(64) to prevent burst overload.
 * - Excludes its own package AND calls protect(socket) on UDP sockets for loop-free safety.
 */
class SmartDnsVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private val writeMutex = Mutex()
    private val querySemaphore = Semaphore(permits = 64)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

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

    private fun registerPhysicalNetworkWatcher() {
        unregisterPhysicalNetworkWatcher()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

        // Initial immediate detection before first DNS query
        SmartDnsEngine.shared.updateSystemDns(
            SystemDnsDetector.detectSystemIpv4Dns(this),
            resetCircuitBreakers = true
        )

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                refreshSystemDns(resetBreakers = true)
            }

            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: android.net.LinkProperties
            ) {
                refreshSystemDns(resetBreakers = false)
            }

            override fun onLost(network: Network) {
                refreshSystemDns(resetBreakers = true)
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(request, cb) }
    }

    private fun unregisterPhysicalNetworkWatcher() {
        val cb = networkCallback ?: return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        runCatching { cm?.unregisterNetworkCallback(cb) }
        networkCallback = null
    }

    private fun refreshSystemDns(resetBreakers: Boolean) {
        val ips = SystemDnsDetector.detectSystemIpv4Dns(this)
        SmartDnsEngine.shared.updateSystemDns(ips, resetCircuitBreakers = resetBreakers)
    }

    private fun startVpn() {
        if (vpnInterface != null && packetLoopJob?.isActive == true) return

        registerPhysicalNetworkWatcher()
        SmartDnsEngine.shared.setSocketProtector { sock -> runCatching { protect(sock) } }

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
            unregisterPhysicalNetworkWatcher()
            SmartDnsEngine.shared.setSocketProtector(null)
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
                    if (parsed.dstPort != 53 || parsed.payload.size < 12) continue

                    // Handle each DNS query concurrently with backpressure so bursts never exhaust resources
                    launch {
                        querySemaphore.withPermit {
                            val dnsReply = runCatching {
                                SmartDnsEngine.shared.resolve(parsed.payload)
                            }.getOrElse {
                                DnsPacketCodec.buildServFailResponse(parsed.payload)
                            }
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
                }
            } finally {
                stopVpn()
            }
        }
    }

    private fun stopVpn() {
        unregisterPhysicalNetworkWatcher()
        SmartDnsEngine.shared.setSocketProtector(null)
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
                description = "Local DNS-only acceleration & domestic protection status"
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
            .setContentTitle("NetPulse Active")
            .setContentText("نت داخلی محافظت‌شده • فقط DNS (بدون تونل کامل)")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "توقف / Stop", stopIntent)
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
