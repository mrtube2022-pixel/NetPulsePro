package com.netpulse.pro.turbolink

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.netpulse.pro.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class TurboDownloadState(
    val isRunning: Boolean = false,
    val isProofMode: Boolean = true,
    val progress: Float = 0f,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val wifiBytes: Long = 0L,
    val cellularBytes: Long = 0L,
    val wifiMbps: Double = 0.0,
    val cellularMbps: Double = 0.0,
    val totalMbps: Double = 0.0,
    val savedFilePath: String? = null,
    val statusText: String = "",
    val errorMessage: String? = null,
    val completed: Boolean = false
)

class DualLinkDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    private lateinit var networkManager: DualLinkNetworkManager

    override fun onCreate() {
        super.onCreate()
        networkManager = DualLinkNetworkManager(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTransfer()
                return START_NOT_STICKY
            }
            ACTION_START_PROOF -> {
                startForegroundSafe("Running 20 MB Dual-Link proof...")
                startTransfer(PROOF_URL, isProofMode = true)
            }
            ACTION_START_FILE -> {
                val url = intent.getStringExtra(EXTRA_URL).orEmpty().trim()
                if (!url.startsWith("https://", ignoreCase = true)) {
                    _state.value = TurboDownloadState(errorMessage = "HTTPS URL required")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundSafe("Turbo downloading file...")
                startTransfer(url, isProofMode = false)
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startTransfer(url: String, isProofMode: Boolean) {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            networkManager.acquireLinks()
            delay(800) // Allow ConnectivityManager callbacks to deliver available interfaces

            val wifiClient = networkManager.buildWifiClient()
            val cellClient = networkManager.buildCellularClient()
            val fallbackClient = networkManager.buildDefaultClient()

            val probeClient = wifiClient ?: cellClient ?: fallbackClient
            val (contentLength, supportsRanges) = probeFileMetadata(probeClient, url)

            val effectiveTotal = when {
                isProofMode -> PROOF_BYTES
                contentLength > 0L -> contentLength
                else -> 0L
            }

            _state.value = TurboDownloadState(
                isRunning = true,
                isProofMode = isProofMode,
                totalBytes = effectiveTotal,
                statusText = buildLinkSummary(wifiClient != null, cellClient != null)
            )

            val destFile = if (!isProofMode) {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
                val rawName = url.substringAfterLast('/').substringBefore('?').ifBlank { "netpulse_file.bin" }
                val safeName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80)
                File(dir, safeName)
            } else null

            val totalBytesDone = AtomicLong(0L)
            val wifiBytes = AtomicLong(0L)
            val cellBytes = AtomicLong(0L)
            val startMs = System.currentTimeMillis()
            val fileMutex = Mutex()
            var raf: RandomAccessFile? = null

            try {
                if (effectiveTotal > 0 && (supportsRanges || isProofMode)) {
                    if (destFile != null) {
                        raf = RandomAccessFile(destFile, "rw")
                        raf.setLength(effectiveTotal)
                    }
                    val scheduler = DualLinkChunkScheduler(effectiveTotal)

                    val ticker = launch {
                        while (isActive) {
                            delay(250)
                            publishProgress(startMs, effectiveTotal, totalBytesDone.get(), wifiBytes.get(), cellBytes.get(), isProofMode)
                        }
                    }

                    coroutineScope {
                        val workerPairs = mutableListOf<Pair<OkHttpClient, Boolean>>() // (client, isWifi)
                        if (wifiClient != null) {
                            workerPairs.add(wifiClient to true)
                            workerPairs.add(wifiClient to true)
                        }
                        if (cellClient != null) {
                            workerPairs.add(cellClient to false)
                            workerPairs.add(cellClient to false)
                        }
                        if (workerPairs.isEmpty()) {
                            repeat(4) { workerPairs.add(fallbackClient to true) }
                        }

                        val failedRetries = AtomicInteger(0)
                        workerPairs.map { (client, isWifi) ->
                            launch(Dispatchers.IO) {
                                val buf = ByteArray(32 * 1024)
                                while (isActive) {
                                    val chunk = scheduler.nextChunk() ?: break
                                    val ok = downloadChunk(client, url, chunk, buf, raf, fileMutex, isProofMode) { n ->
                                        totalBytesDone.addAndGet(n)
                                        if (isWifi) wifiBytes.addAndGet(n) else cellBytes.addAndGet(n)
                                    }
                                    if (!ok && failedRetries.incrementAndGet() <= 8) {
                                        scheduler.requeue(chunk)
                                        delay(200)
                                    }
                                }
                            }
                        }
                    }

                    ticker.cancel()
                } else {
                    // Single-stream fallback if remote server does not advertise Accept-Ranges
                    val singleClient = wifiClient ?: cellClient ?: fallbackClient
                    val isWifi = wifiClient != null
                    val req = Request.Builder().url(url).build()
                    singleClient.newCall(req).execute().use { resp ->
                        val body = resp.body ?: error("Empty response")
                        val stream = body.byteStream()
                        val outStream = destFile?.outputStream()
                        val buf = ByteArray(32 * 1024)
                        try {
                            while (isActive) {
                                val r = stream.read(buf)
                                if (r <= 0) break
                                outStream?.write(buf, 0, r)
                                val done = totalBytesDone.addAndGet(r.toLong())
                                if (isWifi) wifiBytes.addAndGet(r.toLong()) else cellBytes.addAndGet(r.toLong())
                                publishProgress(startMs, effectiveTotal, done, wifiBytes.get(), cellBytes.get(), isProofMode)
                            }
                        } finally {
                            outStream?.close()
                        }
                    }
                }

                publishProgress(
                    startMs,
                    effectiveTotal.coerceAtLeast(totalBytesDone.get()),
                    totalBytesDone.get(),
                    wifiBytes.get(),
                    cellBytes.get(),
                    isProofMode,
                    completed = true,
                    savedPath = destFile?.absolutePath
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    errorMessage = e.message ?: "Download error"
                )
            } finally {
                runCatching { raf?.close() }
                networkManager.releaseLinks()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun downloadChunk(
        client: OkHttpClient,
        url: String,
        chunk: ByteRangeChunk,
        buf: ByteArray,
        raf: RandomAccessFile?,
        fileMutex: Mutex,
        isProofMode: Boolean,
        onBytes: (Long) -> Unit
    ): Boolean {
        return runCatching {
            val req = if (isProofMode) {
                Request.Builder()
                    .url("https://speed.cloudflare.com/__down?bytes=${chunk.sizeBytes}")
                    .build()
            } else {
                Request.Builder()
                    .url(url)
                    .header("Range", "bytes=${chunk.startInclusive}-${chunk.endInclusive}")
                    .build()
            }
            client.newCall(req).execute().use { resp ->
                if (isProofMode && !resp.isSuccessful) return@runCatching false
                if (!isProofMode && resp.code != 206) return@runCatching false
                val stream = resp.body?.byteStream() ?: return@runCatching false
                var cursor = chunk.startInclusive
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    if (raf != null) {
                        val writeAt = cursor
                        fileMutex.withLock {
                            raf.seek(writeAt)
                            raf.write(buf, 0, read)
                        }
                    }
                    cursor += read
                    onBytes(read.toLong())
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun probeFileMetadata(client: OkHttpClient, url: String): Pair<Long, Boolean> {
        return runCatching {
            val req = Request.Builder().url(url).head().build()
            client.newCall(req).execute().use { resp ->
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val ranges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                len to ranges
            }
        }.getOrDefault(-1L to false)
    }

    private fun publishProgress(
        startMs: Long,
        totalBytes: Long,
        doneBytes: Long,
        wifiB: Long,
        cellB: Long,
        isProofMode: Boolean,
        completed: Boolean = false,
        savedPath: String? = null
    ) {
        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
        val wMbps = (wifiB * 8.0) / (elapsedSec * 1_000_000.0)
        val cMbps = (cellB * 8.0) / (elapsedSec * 1_000_000.0)
        val tMbps = (doneBytes * 8.0) / (elapsedSec * 1_000_000.0)
        val progress = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

        _state.value = _state.value.copy(
            isRunning = !completed,
            isProofMode = isProofMode,
            progress = if (completed) 1f else progress,
            totalBytes = totalBytes,
            downloadedBytes = doneBytes,
            wifiBytes = wifiB,
            cellularBytes = cellB,
            wifiMbps = wMbps,
            cellularMbps = cMbps,
            totalMbps = tMbps,
            completed = completed,
            savedFilePath = savedPath
        )
    }

    private fun buildLinkSummary(hasWifi: Boolean, hasCell: Boolean): String = when {
        hasWifi && hasCell -> "Wi-Fi + 4G/5G Dual-Link"
        hasWifi -> "Wi-Fi (4 parallel streams)"
        hasCell -> "4G/5G (4 parallel streams)"
        else -> "Default interface (4 parallel streams)"
    }

    private fun stopTransfer() {
        activeJob?.cancel()
        networkManager.releaseLinks()
        _state.value = _state.value.copy(isRunning = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        activeJob?.cancel()
        networkManager.releaseLinks()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(contentText: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "TurboLink Downloads",
                NotificationManager.IMPORTANCE_LOW
            )
            mgr?.createNotificationChannel(ch)
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, DualLinkDownloadService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("NetPulse TurboLink")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop / توقف", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    companion object {
        const val ACTION_START_PROOF = "com.netpulse.pro.turbolink.START_PROOF"
        const val ACTION_START_FILE = "com.netpulse.pro.turbolink.START_FILE"
        const val ACTION_STOP = "com.netpulse.pro.turbolink.STOP"
        const val EXTRA_URL = "extra_url"
        private const val PROOF_BYTES = 20L * 1024L * 1024L
        private const val PROOF_URL = "https://speed.cloudflare.com/__down?bytes=20971520"
        private const val CHANNEL_ID = "netpulse_turbolink_channel"
        private const val NOTIFICATION_ID = 1003

        private val _state = MutableStateFlow(TurboDownloadState())
        val state: StateFlow<TurboDownloadState> = _state.asStateFlow()

        fun startProof(context: Context) {
            val intent = Intent(context, DualLinkDownloadService::class.java).apply {
                action = ACTION_START_PROOF
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun startFileDownload(context: Context, url: String) {
            val intent = Intent(context, DualLinkDownloadService::class.java).apply {
                action = ACTION_START_FILE
                putExtra(EXTRA_URL, url)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DualLinkDownloadService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
