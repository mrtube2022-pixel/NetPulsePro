package com.netpulse.pro.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.netpulse.pro.MainActivity
import com.netpulse.pro.signal.CellularMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Optional persistent live status-bar notification showing RX/TX speed & RF signal
 * without requiring any SYSTEM_ALERT_WINDOW overlay permission.
 */
class LiveMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private lateinit var trafficMonitor: TrafficRateMonitor
    private lateinit var cellularMonitor: CellularMonitor

    override fun onCreate() {
        super.onCreate()
        trafficMonitor = TrafficRateMonitor()
        cellularMonitor = CellularMonitor(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitor()
            return START_NOT_STICKY
        }
        createChannel()
        val initial = buildNotification("Monitoring live speed & signal...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, initial)
        }
        startLoop()
        return START_STICKY
    }

    private fun startLoop() {
        if (loopJob?.isActive == true) return
        _isRunning.value = true
        cellularMonitor.start()
        loopJob = scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            var tick = 0
            while (isActive) {
                trafficMonitor.sample()
                if (tick % 3 == 0) cellularMonitor.refresh()
                val tr = trafficMonitor.snapshot.value
                val cell = cellularMonitor.snapshot.value
                val rfPart = if (cell.rsrpDbm != null) {
                    val sinrText = cell.sinrDb?.let { ", SINR ${if (it >= 0) "+" else ""}$it dB" }.orEmpty()
                    "${cell.networkType} ${cell.bandName.substringBefore(' ')} (${cell.rsrpDbm} dBm$sinrText)"
                } else {
                    cell.operatorName
                }
                val text = String.format(
                    Locale.US,
                    "↓ %.1f Mbps | ↑ %.1f Mbps • %s",
                    tr.rxMbps,
                    tr.txMbps,
                    rfPart
                )
                nm?.notify(NOTIFICATION_ID, buildNotification(text))
                tick++
                delay(1500)
            }
        }
    }

    private fun stopMonitor() {
        loopJob?.cancel()
        loopJob = null
        cellularMonitor.stop()
        _isRunning.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopMonitor()
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Live Speed & Signal",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, LiveMonitorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("NetPulse Pro Live")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop / توقف", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.netpulse.pro.monitor.START"
        const val ACTION_STOP = "com.netpulse.pro.monitor.STOP"
        private const val CHANNEL_ID = "netpulse_live_monitor_channel"
        private const val NOTIFICATION_ID = 1002

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, LiveMonitorService::class.java).apply { action = ACTION_START }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LiveMonitorService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
