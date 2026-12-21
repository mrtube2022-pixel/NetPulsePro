package com.netpulse.pro

import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.DnsPacketCodec
import com.netpulse.pro.dns.DnsResolverProfile
import com.netpulse.pro.dns.DnsUpstreamTransport
import com.netpulse.pro.dns.EdgeRttProber
import com.netpulse.pro.dns.SmartDnsEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger

class SmartDnsEngineTest {

    private fun buildMultiAResponse(query: ByteArray, ips: List<String>, ttl: Int): ByteArray {
        val q = DnsPacketCodec.parseDnsQuestion(query)!!
        val out = ByteArrayOutputStream()
        out.write(query, 0, q.questionEndOffset)
        val header = out.toByteArray()
        header[2] = 0x81.toByte()
        header[3] = 0x80.toByte()
        header[6] = 0x00
        header[7] = ips.size.toByte()

        val resp = ByteArrayOutputStream()
        resp.write(header)
        for (ip in ips) {
            resp.write(0xC0); resp.write(0x0C)
            resp.write(0x00); resp.write(0x01)
            resp.write(0x00); resp.write(0x01)
            resp.write((ttl ushr 24) and 0xFF)
            resp.write((ttl ushr 16) and 0xFF)
            resp.write((ttl ushr 8) and 0xFF)
            resp.write(ttl and 0xFF)
            resp.write(0x00); resp.write(0x04)
            ip.split('.').forEach { resp.write(it.toInt()) }
        }
        return resp.toByteArray()
    }

    @Test
    fun cacheHitAndTtlExpiry() = runTest {
        var fakeTime = 1_000_000L
        val upstreamCalls = AtomicInteger(0)

        val transport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray {
                upstreamCalls.incrementAndGet()
                return DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "93.184.216.34", 60)!!
            }
        }
        val engine = SmartDnsEngine(
            transport = transport,
            edgeProber = object : EdgeRttProber {
                override suspend fun probeTcpRttMs(ip: String, port: Int, timeoutMs: Int): Long? = 15L
            },
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { fakeTime }
        )
        engine.configure(listOf(DnsCatalog.builtInResolvers.first()), false)

        val q1 = DnsPacketCodec.buildDnsQuery(0x1111, "example.com")
        val r1 = engine.resolve(q1)
        assertTrue(DnsPacketCodec.isValidNoErrorResponse(r1))
        assertEquals(1, upstreamCalls.get())

        // Within TTL -> cache hit, txId rewritten
        fakeTime += 30_000L
        val q2 = DnsPacketCodec.buildDnsQuery(0x2222, "example.com")
        val r2 = engine.resolve(q2)
        assertEquals(1, upstreamCalls.get())
        assertEquals(0x22.toByte(), r2[0])
        assertEquals(0x22.toByte(), r2[1])
        assertEquals(1L, engine.stats.value.cacheHits)

        // After TTL expires -> re-queries upstream
        fakeTime += 40_000L
        engine.resolve(DnsPacketCodec.buildDnsQuery(0x3333, "example.com"))
        assertEquals(2, upstreamCalls.get())
    }

    @Test
    fun parallelRace_picksFastestUpstream() = runTest {
        val fastTransport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray {
                return if (resolver.id == "google") {
                    delay(10)
                    DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "8.8.4.4", 60)!!
                } else {
                    delay(500)
                    DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "1.1.1.1", 60)!!
                }
            }
        }
        val engine = SmartDnsEngine(
            transport = fastTransport,
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        val cf = DnsCatalog.builtInResolvers.first { it.id == "cloudflare" }
        val gg = DnsCatalog.builtInResolvers.first { it.id == "google" }
        engine.configure(listOf(cf, gg), false)

        val resp = engine.resolve(DnsPacketCodec.buildDnsQuery(0x5555, "race.test"))
        val recs = DnsPacketCodec.extractARecords(resp)
        assertEquals("8.8.4.4", recs.first().ip)
    }

    @Test
    fun fastestIpProbing_updatesCachedResponseWithLowestRttEdgeIp() = runTest {
        val probeCalls = AtomicInteger(0)
        val transport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray {
                return buildMultiAResponse(queryPayload, listOf("10.0.0.1", "10.0.0.2"), 120)
            }
        }
        val prober = object : EdgeRttProber {
            override suspend fun probeTcpRttMs(ip: String, port: Int, timeoutMs: Int): Long? {
                probeCalls.incrementAndGet()
                return if (ip == "10.0.0.2") 12L else 180L
            }
        }
        val engine = SmartDnsEngine(
            transport = transport,
            edgeProber = prober,
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        engine.configure(listOf(DnsCatalog.builtInResolvers.first()), true)

        val q = DnsPacketCodec.buildDnsQuery(0x1001, "cdn.example.com")
        val r1 = engine.resolve(q)
        assertEquals("Initial response should have 2 A records", 2, DnsPacketCodec.extractARecords(r1).size)
        testScheduler.advanceUntilIdle()
        assertEquals("Prober should have been called for both candidate IPs", 2, probeCalls.get())

        val q2 = DnsPacketCodec.buildDnsQuery(0x1002, "cdn.example.com")
        val r2 = engine.resolve(q2)
        assertEquals("10.0.0.2", DnsPacketCodec.extractARecords(r2).first().ip)
    }
}
