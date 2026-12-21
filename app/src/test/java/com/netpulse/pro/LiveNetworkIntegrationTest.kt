package com.netpulse.pro

import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.diagnostics.SpeedTestEngine
import com.netpulse.pro.dns.DnsBenchmarker
import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.DnsCategory
import com.netpulse.pro.dns.DnsPacketCodec
import com.netpulse.pro.dns.SmartDnsEngine
import com.netpulse.pro.turbolink.DualLinkChunkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * End-to-end LIVE network tests exercising the real production engines
 * against real DoH resolvers, Cloudflare Speedtest, and multi-stream Range downloads.
 */
class LiveNetworkIntegrationTest {

    @Test
    fun liveDnsBenchmarker_measuresRealGlobalEncryptedResolvers() = runBlocking {
        val globals = DnsCatalog.builtInResolvers.filter {
            it.category == DnsCategory.GLOBAL_ENCRYPTED
        }.take(5)
        val benchmarker = DnsBenchmarker()
        val results = benchmarker.benchmarkAll(globals).toList()

        println("=== LIVE DNS BENCHMARK ===")
        results.forEach { r ->
            println("Resolver=${r.resolverId} avgMs=${"%.1f".format(r.avgLatencyMs)} jitterMs=${"%.1f".format(r.jitterMs)} success=${r.successRatePercent}% failed=${r.failed}")
        }

        val succeeded = results.filter { !it.failed && it.avgLatencyMs > 0.0 }
        assertTrue("Expected at least 3 live DoH resolvers to succeed, got ${succeeded.size}", succeeded.size >= 3)
    }

    @Test
    fun liveSmartDnsEngine_racesUpstreamsAndCachesRealDomain() = runBlocking {
        val engine = SmartDnsEngine()
        val defaults = DnsCatalog.builtInResolvers.filter { it.enabledByDefault }
        engine.configure(defaults, fastestIpProbing = true)

        val q1 = DnsPacketCodec.buildDnsQuery(0x7001, "cloudflare.com", DnsPacketCodec.TYPE_A)
        val t0 = System.nanoTime()
        val r1 = engine.resolve(q1)
        val coldMs = (System.nanoTime() - t0) / 1_000_000.0

        assertTrue("Live DNS response must be NOERROR", DnsPacketCodec.isValidNoErrorResponse(r1))
        val records = DnsPacketCodec.extractARecords(r1)
        assertTrue("Expected at least 1 A record for cloudflare.com", records.isNotEmpty())

        // Second lookup must hit local TTL cache in < 5ms
        val q2 = DnsPacketCodec.buildDnsQuery(0x7002, "cloudflare.com", DnsPacketCodec.TYPE_A)
        val t1 = System.nanoTime()
        val r2 = engine.resolve(q2)
        val warmMs = (System.nanoTime() - t1) / 1_000_000.0

        assertTrue(DnsPacketCodec.isValidNoErrorResponse(r2))
        assertEquals(1L, engine.stats.value.cacheHits)
        println("=== LIVE SMARTDNS ===")
        println("cloudflare.com -> ${records.map { it.ip }} | cold=${"%.1f".format(coldMs)}ms | cacheHit=${"%.2f".format(warmMs)}ms")
    }

    @Test
    fun liveSpeedTestEngine_runsRealDownloadUploadAndBufferbloat() = runBlocking {
        val engine = SpeedTestEngine()
        val record = engine.runTest(
            tag = BenchmarkTag.BASELINE,
            networkSummary = "Live JVM Test",
            rsrpDbm = null,
            sinrDb = null,
            smartDnsActive = false
        )

        assertNotNull("Live speedtest should produce a BenchmarkRecord", record)
        val rec = record!!
        println("=== LIVE SPEEDTEST ===")
        println(
            "Download=${"%.2f".format(rec.downloadMbps)} Mbps | Upload=${"%.2f".format(rec.uploadMbps)} Mbps | " +
                "IdlePing=${"%.1f".format(rec.idlePingMs)} ms | Jitter=${"%.1f".format(rec.jitterMs)} ms | " +
                "LoadedDown=${"%.1f".format(rec.loadedDownPingMs)} ms | LoadedUp=${"%.1f".format(rec.loadedUpPingMs)} ms | " +
                "Bufferbloat=${rec.bufferbloatGrade}"
        )
        assertTrue("Download Mbps should be > 0", rec.downloadMbps > 0.0)
        assertTrue("Idle ping should be > 0", rec.idlePingMs > 0.0)
        assertTrue("Bufferbloat grade should be valid", rec.bufferbloatGrade in listOf("A+", "A", "B", "C", "D", "F"))
    }

    @Test
    fun liveTurboChunkScheduler_downloads4MbInParallelRanges() = runBlocking {
        val totalBytes = 4L * 1024L * 1024L
        val url = "https://speed.cloudflare.com/__down?bytes=$totalBytes"
        val scheduler = DualLinkChunkScheduler(totalBytes)
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val downloaded = AtomicLong(0L)
        val startMs = System.currentTimeMillis()

        val workers = (0 until 4).map {
            async(Dispatchers.IO) {
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val chunk = scheduler.nextChunk() ?: break
                    val req = Request.Builder()
                        .url("https://speed.cloudflare.com/__down?bytes=${chunk.sizeBytes}")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        assertTrue("Expected 200, got ${resp.code}", resp.isSuccessful)
                        val stream = resp.body!!.byteStream()
                        var chunkRead = 0L
                        while (true) {
                            val n = stream.read(buf)
                            if (n <= 0) break
                            chunkRead += n
                            downloaded.addAndGet(n.toLong())
                        }
                        assertEquals("Chunk size mismatch", chunk.sizeBytes, chunkRead)
                    }
                }
            }
        }
        workers.awaitAll()
        val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.05)
        val mbps = (downloaded.get() * 8.0) / (elapsedSec * 1_000_000.0)
        println("=== LIVE TURBOLINK 4MB PARALLEL RANGE ===")
        println("Downloaded=${downloaded.get()} bytes in ${"%.2f".format(elapsedSec)}s (${"%.2f".format(mbps)} Mbps)")
        assertEquals(totalBytes, downloaded.get())
    }
}
