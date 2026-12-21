package com.netpulse.pro.diagnostics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

enum class SpeedTestPhase { IDLE, PING, DOWNLOAD, UPLOAD, DONE, ERROR }

data class SpeedTestState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val currentMbps: Double = 0.0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val idlePingMs: Double = 0.0,
    val jitterMs: Double = 0.0,
    val loadedDownPingMs: Double = 0.0,
    val loadedUpPingMs: Double = 0.0,
    val packetLossPercent: Int = 0,
    val bufferbloat: BufferbloatResult? = null,
    val speedCurve: List<Float> = emptyList(),
    val errorMessage: String? = null,
    val lastRecord: BenchmarkRecord? = null
)

class SpeedTestEngine(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    private val _state = MutableStateFlow(SpeedTestState())
    val state: StateFlow<SpeedTestState> = _state.asStateFlow()

    private val downloadEndpoints = listOf(
        "https://speed.cloudflare.com/__down?bytes=25000000",
        "https://proof.ovh.net/files/10Mb.dat"
    )
    private val pingEndpoints = listOf(
        "https://speed.cloudflare.com/__down?bytes=0",
        "https://1.1.1.1/cdn-cgi/trace"
    )
    private val uploadEndpoint = "https://speed.cloudflare.com/__up"

    suspend fun runTest(
        tag: BenchmarkTag,
        networkSummary: String,
        rsrpDbm: Int?,
        sinrDb: Int?,
        smartDnsActive: Boolean
    ): BenchmarkRecord? = withContext(Dispatchers.IO) {
        try {
            _state.value = SpeedTestState(phase = SpeedTestPhase.PING, progress = 0.05f)

            // 1. Warmup + Idle Ping + Jitter + Loss
            val pingEndpoint = pingEndpoints.firstOrNull { probeRttMs(it) != null }
                ?: run {
                    _state.value = SpeedTestState(
                        phase = SpeedTestPhase.ERROR,
                        errorMessage = "No reachable HTTPS test server"
                    )
                    return@withContext null
                }
            // Extra warmup on the same keep-alive connection so TCP/TLS setup doesn't skew idle RTT
            probeRttMs(pingEndpoint)

            val pingSamples = mutableListOf<Double>()
            var failures = 0
            val totalProbes = 8
            for (i in 0 until totalProbes) {
                val rtt = probeRttMs(pingEndpoint)
                if (rtt != null) {
                    pingSamples.add(rtt)
                } else {
                    failures++
                }
                _state.value = _state.value.copy(
                    progress = 0.05f + ((i + 1).toFloat() / totalProbes) * 0.15f,
                    idlePingMs = if (pingSamples.isNotEmpty()) pingSamples.sorted()[pingSamples.size / 2] else 0.0
                )
                delay(80)
            }

            if (pingSamples.isEmpty()) {
                _state.value = SpeedTestState(
                    phase = SpeedTestPhase.ERROR,
                    errorMessage = "All latency probes timed out"
                )
                return@withContext null
            }

            val sortedPings = pingSamples.sorted()
            val idlePing = sortedPings[sortedPings.size / 2]
            val jitter = if (pingSamples.size >= 2) {
                pingSamples.zipWithNext { a, b -> abs(b - a) }.average()
            } else 0.0
            val lossPct = (failures * 100) / totalProbes

            // 2. Multi-stream Download (4 parallel streams, ~7s) + concurrent loaded ping
            _state.value = _state.value.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                idlePingMs = idlePing,
                jitterMs = jitter,
                packetLossPercent = lossPct,
                progress = 0.22f,
                speedCurve = emptyList()
            )
            val activeDlUrl = downloadEndpoints.firstOrNull { testEndpointHead(it) } ?: downloadEndpoints.first()
            val dlResult = measureDownload(activeDlUrl, pingEndpoint, durationMs = 7000L, streamCount = 4)
            val loadedDownPing = dlResult.loadedPingMs.takeIf { it > 0 } ?: idlePing

            // 3. Multi-stream Upload (3 parallel streams, ~6s) + concurrent loaded ping
            _state.value = _state.value.copy(
                phase = SpeedTestPhase.UPLOAD,
                downloadMbps = dlResult.mbps,
                loadedDownPingMs = loadedDownPing,
                currentMbps = 0.0,
                progress = 0.62f,
                speedCurve = emptyList()
            )
            val ulResult = measureUpload(uploadEndpoint, pingEndpoint, durationMs = 6000L, streamCount = 3)
            val loadedUpPing = ulResult.loadedPingMs.takeIf { it > 0 } ?: idlePing

            val bloat = BufferbloatGrader.grade(idlePing, loadedDownPing, loadedUpPing)

            val record = BenchmarkRecord(
                id = UUID.randomUUID().toString(),
                timestampMs = System.currentTimeMillis(),
                tag = tag,
                downloadMbps = dlResult.mbps,
                uploadMbps = ulResult.mbps,
                idlePingMs = idlePing,
                jitterMs = jitter,
                loadedDownPingMs = loadedDownPing,
                loadedUpPingMs = loadedUpPing,
                packetLossPercent = lossPct,
                bufferbloatGrade = bloat.grade,
                networkSummary = networkSummary,
                rsrpDbm = rsrpDbm,
                sinrDb = sinrDb,
                smartDnsActive = smartDnsActive
            )

            _state.value = _state.value.copy(
                phase = SpeedTestPhase.DONE,
                progress = 1f,
                currentMbps = dlResult.mbps,
                downloadMbps = dlResult.mbps,
                uploadMbps = ulResult.mbps,
                loadedDownPingMs = loadedDownPing,
                loadedUpPingMs = loadedUpPing,
                bufferbloat = bloat,
                lastRecord = record
            )
            record
        } catch (ce: CancellationException) {
            _state.value = SpeedTestState(phase = SpeedTestPhase.IDLE)
            throw ce
        } catch (e: Exception) {
            _state.value = SpeedTestState(
                phase = SpeedTestPhase.ERROR,
                errorMessage = e.message ?: "Speedtest failed"
            )
            null
        }
    }

    private data class TransferMeasurement(val mbps: Double, val loadedPingMs: Double)

    private suspend fun measureDownload(
        url: String,
        pingUrl: String,
        durationMs: Long,
        streamCount: Int
    ): TransferMeasurement = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val loadedSamples = mutableListOf<Double>()
        val startMs = System.currentTimeMillis()
        val endMs = startMs + durationMs

        val workers: List<Job> = (0 until streamCount).map {
            launch(Dispatchers.IO) {
                val buf = ByteArray(32 * 1024)
                while (isActive && System.currentTimeMillis() < endMs) {
                    val req = Request.Builder().url(url).build()
                    runCatching {
                        httpClient.newCall(req).execute().use { resp ->
                            val stream = resp.body?.byteStream() ?: return@use
                            while (isActive && System.currentTimeMillis() < endMs) {
                                val read = stream.read(buf)
                                if (read <= 0) break
                                totalBytes.addAndGet(read.toLong())
                            }
                        }
                    }
                }
            }
        }

        val pingJob = launch(Dispatchers.IO) {
            while (isActive && System.currentTimeMillis() < endMs) {
                delay(450)
                val rtt = probeRttMs(pingUrl)
                if (rtt != null) {
                    synchronized(loadedSamples) { loadedSamples.add(rtt) }
                }
            }
        }

        val curve = mutableListOf<Float>()
        while (isActive && System.currentTimeMillis() < endMs) {
            delay(250)
            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
            val mbps = (totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)
            curve.add(mbps.toFloat())
            val frac = ((System.currentTimeMillis() - startMs).toFloat() / durationMs).coerceIn(0f, 1f)
            _state.value = _state.value.copy(
                currentMbps = mbps,
                downloadMbps = mbps,
                progress = 0.22f + frac * 0.38f,
                speedCurve = curve.takeLast(32)
            )
        }

        workers.forEach { it.cancel() }
        pingJob.cancel()

        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
        val finalMbps = (totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)
        val loadedAvg = synchronized(loadedSamples) {
            if (loadedSamples.isNotEmpty()) loadedSamples.average() else 0.0
        }
        TransferMeasurement(finalMbps, loadedAvg)
    }

    private suspend fun measureUpload(
        url: String,
        pingUrl: String,
        durationMs: Long,
        streamCount: Int
    ): TransferMeasurement = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val loadedSamples = mutableListOf<Double>()
        val startMs = System.currentTimeMillis()
        val endMs = startMs + durationMs
        val payloadChunk = ByteArray(16 * 1024) { (it and 0x5A).toByte() }
        val streamSizeBytes = 2L * 1024 * 1024

        val workers: List<Job> = (0 until streamCount).map {
            launch(Dispatchers.IO) {
                while (isActive && System.currentTimeMillis() < endMs) {
                    val body = object : RequestBody() {
                        override fun contentType() = "application/octet-stream".toMediaType()
                        override fun contentLength() = streamSizeBytes
                        override fun writeTo(sink: BufferedSink) {
                            var sent = 0L
                            while (sent < streamSizeBytes && isActive && System.currentTimeMillis() < endMs) {
                                val toSend = minOf(payloadChunk.size.toLong(), streamSizeBytes - sent).toInt()
                                sink.write(payloadChunk, 0, toSend)
                                sent += toSend
                                totalBytes.addAndGet(toSend.toLong())
                            }
                        }
                    }
                    val req = Request.Builder().url(url).post(body).build()
                    runCatching { httpClient.newCall(req).execute().use { /* drain */ } }
                }
            }
        }

        val pingJob = launch(Dispatchers.IO) {
            while (isActive && System.currentTimeMillis() < endMs) {
                delay(450)
                val rtt = probeRttMs(pingUrl)
                if (rtt != null) {
                    synchronized(loadedSamples) { loadedSamples.add(rtt) }
                }
            }
        }

        val curve = mutableListOf<Float>()
        while (isActive && System.currentTimeMillis() < endMs) {
            delay(250)
            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
            val mbps = (totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)
            curve.add(mbps.toFloat())
            val frac = ((System.currentTimeMillis() - startMs).toFloat() / durationMs).coerceIn(0f, 1f)
            _state.value = _state.value.copy(
                currentMbps = mbps,
                uploadMbps = mbps,
                progress = 0.62f + frac * 0.35f,
                speedCurve = curve.takeLast(32)
            )
        }

        workers.forEach { it.cancel() }
        pingJob.cancel()

        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
        val finalMbps = (totalBytes.get() * 8.0) / (elapsedSec * 1_000_000.0)
        val loadedAvg = synchronized(loadedSamples) {
            if (loadedSamples.isNotEmpty()) loadedSamples.average() else 0.0
        }
        TransferMeasurement(finalMbps, loadedAvg)
    }

    private fun probeRttMs(url: String): Double? {
        return runCatching {
            val req = Request.Builder().url(url).get().build()
            val start = System.nanoTime()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.bytes()
            }
            (System.nanoTime() - start) / 1_000_000.0
        }.getOrNull()
    }

    private fun testEndpointHead(url: String): Boolean {
        return runCatching {
            val req = Request.Builder().url(url).head().build()
            httpClient.newCall(req).execute().use { it.isSuccessful || it.code in 200..399 }
        }.getOrDefault(false)
    }
}
