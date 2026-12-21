package com.netpulse.pro

import com.netpulse.pro.data.UserPreferences
import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.DnsPacketCodec
import com.netpulse.pro.dns.DnsResolverProfile
import com.netpulse.pro.dns.DnsRouteType
import com.netpulse.pro.dns.DnsUpstreamTransport
import com.netpulse.pro.dns.DomesticDomainClassifier
import com.netpulse.pro.dns.SmartDnsEngine
import com.netpulse.pro.dns.SmartDnsModeStatus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class DomesticSplitAndFailoverTest {

    @Test
    fun domesticSafeMode_enabledByDefault() {
        assertTrue(UserPreferences().domesticSafeMode)
        assertFalse(UserPreferences().proMode)
    }

    @Test
    fun domesticClassifier_matchesDomesticAndLocalWithoutFalsePositives() {
        // Must classify as domestic / local
        listOf(
            "shaparak.ir",
            "bmi.ir",
            "api.snapp.ir",
            "digikala.com",
            "www.digikala.com",
            "aparat.com",
            "mellatbank.com",
            "captive.apple.com",
            "connectivitycheck.gstatic.com",
            "router.local",
            "printer.lan",
            "xn--mgba3a4f16a"
        ).forEach { domain ->
            assertTrue("Expected domestic/local for $domain", DomesticDomainClassifier.isDomesticOrLocal(domain))
        }

        // Must NOT misclassify as domestic (including tricky "ir" prefixes!)
        listOf(
            "google.com",
            "youtube.com",
            "github.com",
            "instagram.com",
            "iranguardians.com",
            "cloudflare.com",
            "iran.org"
        ).forEach { domain ->
            assertFalse("Must NOT classify $domain as domestic", DomesticDomainClassifier.isDomesticOrLocal(domain))
        }
    }

    @Test
    fun splitRouting_routesDomesticToIspAndGlobalToDoH() = runTest {
        val ispCalls = AtomicInteger(0)
        val globalCalls = AtomicInteger(0)

        val transport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray {
                globalCalls.incrementAndGet()
                return DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "142.250.1.1", 120)!!
            }

            override suspend fun queryRawUdp(serverIp: String, queryPayload: ByteArray, timeoutMs: Int): ByteArray {
                ispCalls.incrementAndGet()
                return DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "185.10.10.10", 120)!!
            }
        }

        val engine = SmartDnsEngine(
            transport = transport,
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        engine.configure(listOf(DnsCatalog.builtInResolvers.first()), fastestIpProbing = false, domesticSafe = true)
        engine.updateSystemDns(listOf("192.168.1.1"))
        engine.setRunning(true)

        val domResp = engine.resolve(DnsPacketCodec.buildDnsQuery(0x101, "shaparak.ir"))
        assertEquals("185.10.10.10", DnsPacketCodec.extractARecords(domResp).first().ip)
        assertEquals(1, ispCalls.get())
        assertEquals(0, globalCalls.get())
        assertEquals(1L, engine.stats.value.domesticQueries)
        assertEquals(DnsRouteType.DOMESTIC, engine.stats.value.recentEvents.first().routeType)
        assertEquals(SmartDnsModeStatus.DOMESTIC_PROTECTED, engine.stats.value.modeStatus)

        val globalResp = engine.resolve(DnsPacketCodec.buildDnsQuery(0x102, "google.com"))
        assertEquals("142.250.1.1", DnsPacketCodec.extractARecords(globalResp).first().ip)
        assertEquals(1, globalCalls.get())
        assertEquals(DnsRouteType.GLOBAL, engine.stats.value.recentEvents.first().routeType)
    }

    @Test
    fun automaticFailover_rescuesQueryViaIspWhenGlobalOutageOccurs() = runTest {
        val transport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray? {
                return null // simulate total international DoH outage
            }

            override suspend fun queryRawUdp(serverIp: String, queryPayload: ByteArray, timeoutMs: Int): ByteArray {
                return DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "10.10.20.30", 60)!!
            }
        }

        val engine = SmartDnsEngine(
            transport = transport,
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        engine.configure(DnsCatalog.builtInResolvers.filter { it.enabledByDefault }, fastestIpProbing = false, domesticSafe = true)
        engine.updateSystemDns(listOf("192.168.1.1"))
        engine.setRunning(true)

        val resp = engine.resolve(DnsPacketCodec.buildDnsQuery(0x201, "example.com"))
        assertTrue(DnsPacketCodec.isValidNoErrorResponse(resp))
        assertEquals("10.10.20.30", DnsPacketCodec.extractARecords(resp).first().ip)
        assertEquals(1L, engine.stats.value.failoverSaves)
        assertEquals(SmartDnsModeStatus.FAILOVER_ISP, engine.stats.value.modeStatus)
        assertEquals(DnsRouteType.FAILOVER, engine.stats.value.recentEvents.first().routeType)
    }

    @Test
    fun staleWhileRevalidate_rescuesPreviouslyCachedDomainWhenAllServersFail() = runTest {
        var fakeTime = 1_000_000L
        var online = true

        val transport = object : DnsUpstreamTransport {
            override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray? {
                return if (online) {
                    DnsPacketCodec.buildPreferredARecordResponse(queryPayload, "93.184.216.34", 60)
                } else null
            }

            override suspend fun queryRawUdp(serverIp: String, queryPayload: ByteArray, timeoutMs: Int): ByteArray? = null
        }

        val engine = SmartDnsEngine(
            transport = transport,
            scope = this,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            nowMs = { fakeTime }
        )
        engine.configure(listOf(DnsCatalog.builtInResolvers.first()), fastestIpProbing = false, domesticSafe = true)
        engine.updateSystemDns(listOf("192.168.1.1"))
        engine.setRunning(true)

        // First query populates cache
        val r1 = engine.resolve(DnsPacketCodec.buildDnsQuery(0x301, "news.example.com"))
        assertEquals("93.184.216.34", DnsPacketCodec.extractARecords(r1).first().ip)

        // Expire TTL and simulate complete network outage
        fakeTime += 120_000L
        online = false

        val r2 = engine.resolve(DnsPacketCodec.buildDnsQuery(0x302, "news.example.com"))
        assertTrue(DnsPacketCodec.isValidNoErrorResponse(r2))
        assertEquals("93.184.216.34", DnsPacketCodec.extractARecords(r2).first().ip)
        assertEquals(DnsRouteType.STALE_CACHE, engine.stats.value.recentEvents.first().routeType)
        assertEquals(1L, engine.stats.value.failoverSaves)
    }
}
