package com.netpulse.pro

import com.netpulse.pro.dns.DnsPacketCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsPacketCodecTest {

    @Test
    fun buildAndParseIpv4UdpPacket_validChecksums() {
        val src = byteArrayOf(10, 215.toByte(), 173.toByte(), 1)
        val dst = byteArrayOf(10, 215.toByte(), 173.toByte(), 2)
        val query = DnsPacketCodec.buildDnsQuery(0x1234, "example.com", DnsPacketCodec.TYPE_A)

        val pkt = DnsPacketCodec.buildIpv4UdpPacket(src, dst, 54321, 53, query)

        // RFC-791: checksum over valid IPv4 header (including checksum field) equals 0
        assertEquals(0, DnsPacketCodec.computeChecksum(pkt, 0, 20))

        // RFC-768: UDP checksum over pseudo-header + UDP header/payload equals 0xFFFF (inverted 0) or recomputed matches
        val savedUdpCsum = ((pkt[26].toInt() and 0xFF) shl 8) or (pkt[27].toInt() and 0xFF)
        val zeroed = pkt.copyOf()
        zeroed[26] = 0; zeroed[27] = 0
        val recomputed = DnsPacketCodec.computeUdpChecksum(src, dst, zeroed, 20, pkt.size - 20)
        assertEquals(savedUdpCsum, recomputed)
        assertTrue(savedUdpCsum != 0)

        val parsed = DnsPacketCodec.parseIpv4UdpPacket(pkt, pkt.size)
        assertNotNull(parsed)
        assertArrayEquals(src, parsed!!.srcIp)
        assertArrayEquals(dst, parsed.dstIp)
        assertEquals(54321, parsed.srcPort)
        assertEquals(53, parsed.dstPort)
        assertArrayEquals(query, parsed.payload)
    }

    @Test
    fun parseIpv4UdpPacket_rejectsNonUdpAndTruncated() {
        val tooShort = ByteArray(10)
        assertNull(DnsPacketCodec.parseIpv4UdpPacket(tooShort, tooShort.size))

        val tcp = DnsPacketCodec.buildIpv4UdpPacket(
            byteArrayOf(1, 2, 3, 4),
            byteArrayOf(5, 6, 7, 8),
            1234,
            53,
            byteArrayOf(1, 2, 3, 4)
        )
        tcp[9] = 6 // TCP
        assertNull(DnsPacketCodec.parseIpv4UdpPacket(tcp, tcp.size))
    }

    @Test
    fun parseDnsQuestion_andBuildPreferredARecordResponse() {
        val query = DnsPacketCodec.buildDnsQuery(0xABCD, "speed.cloudflare.com", DnsPacketCodec.TYPE_A)
        val q = DnsPacketCodec.parseDnsQuestion(query)
        assertNotNull(q)
        assertEquals(0xABCD, q!!.transactionId)
        assertEquals("speed.cloudflare.com", q.domain)
        assertEquals(DnsPacketCodec.TYPE_A, q.qType)

        val resp = DnsPacketCodec.buildPreferredARecordResponse(query, "1.1.1.1", 120)
        assertNotNull(resp)
        assertTrue(DnsPacketCodec.isValidNoErrorResponse(resp!!))
        val records = DnsPacketCodec.extractARecords(resp)
        assertEquals(1, records.size)
        assertEquals("1.1.1.1", records[0].ip)
        assertEquals(120, records[0].ttlSeconds)
    }

    @Test
    fun buildServFailResponse_preservesTxIdAndSetsRcode2() {
        val query = DnsPacketCodec.buildDnsQuery(0x4321, "google.com", DnsPacketCodec.TYPE_A)
        val sf = DnsPacketCodec.buildServFailResponse(query)
        assertEquals(0x43.toByte(), sf[0])
        assertEquals(0x21.toByte(), sf[1])
        assertEquals(2, sf[3].toInt() and 0x0F) // SERVFAIL
    }

    @Test
    fun rewriteTransactionId_updatesFirstTwoBytes() {
        val query = DnsPacketCodec.buildDnsQuery(0x0011, "github.com")
        val rewritten = DnsPacketCodec.rewriteTransactionId(query, 0xCAFE)
        assertEquals(0xCA.toByte(), rewritten[0])
        assertEquals(0xFE.toByte(), rewritten[1])
    }
}
