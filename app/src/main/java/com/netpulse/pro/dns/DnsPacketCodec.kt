package com.netpulse.pro.dns

import java.io.ByteArrayOutputStream

data class ParsedUdpPacket(
    val srcIp: ByteArray,
    val dstIp: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedUdpPacket) return false
        return srcIp.contentEquals(other.srcIp) &&
            dstIp.contentEquals(other.dstIp) &&
            srcPort == other.srcPort &&
            dstPort == other.dstPort &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = srcIp.contentHashCode()
        result = 31 * result + dstIp.contentHashCode()
        result = 31 * result + srcPort
        result = 31 * result + dstPort
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

data class DnsQuestion(
    val transactionId: Int,
    val domain: String,
    val qType: Int,
    val qClass: Int,
    val questionEndOffset: Int
)

data class DnsARecord(
    val ip: String,
    val ipBytes: ByteArray,
    val ttlSeconds: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DnsARecord) return false
        return ip == other.ip && ttlSeconds == other.ttlSeconds
    }

    override fun hashCode(): Int = 31 * ip.hashCode() + ttlSeconds
}

/**
 * Pure-Kotlin IPv4 + UDP + RFC-1035 DNS packet codec.
 * Computes exact RFC-791 IPv4 header checksum and RFC-768 UDP checksum (with IPv4 pseudo-header)
 * so Android's kernel TUN interface never silently drops constructed response packets.
 */
object DnsPacketCodec {

    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    const val CLASS_IN = 1
    private const val PROTO_UDP = 17

    fun parseIpv4UdpPacket(buffer: ByteArray, length: Int = buffer.size): ParsedUdpPacket? {
        if (length < 28) return null
        val version = (buffer[0].toInt() and 0xF0) ushr 4
        if (version != 4) return null
        val ihl = (buffer[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null

        val totalLen = ((buffer[2].toInt() and 0xFF) shl 8) or (buffer[3].toInt() and 0xFF)
        if (totalLen < ihl + 8 || totalLen > length) return null

        val proto = buffer[9].toInt() and 0xFF
        if (proto != PROTO_UDP) return null

        val srcIp = buffer.copyOfRange(12, 16)
        val dstIp = buffer.copyOfRange(16, 20)

        val srcPort = ((buffer[ihl].toInt() and 0xFF) shl 8) or (buffer[ihl + 1].toInt() and 0xFF)
        val dstPort = ((buffer[ihl + 2].toInt() and 0xFF) shl 8) or (buffer[ihl + 3].toInt() and 0xFF)
        val udpLen = ((buffer[ihl + 4].toInt() and 0xFF) shl 8) or (buffer[ihl + 5].toInt() and 0xFF)
        if (udpLen < 8 || ihl + udpLen > totalLen) return null

        val payload = buffer.copyOfRange(ihl + 8, ihl + udpLen)
        return ParsedUdpPacket(srcIp, dstIp, srcPort, dstPort, payload)
    }

    fun buildIpv4UdpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        require(srcIp.size == 4 && dstIp.size == 4) { "IPv4 addresses must be 4 bytes" }
        val ipHeaderLen = 20
        val udpLen = 8 + payload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        // IPv4 header
        packet[0] = 0x45.toByte() // Version 4, IHL 5 (20 bytes)
        packet[1] = 0x00 // DSCP/ECN
        packet[2] = (totalLen ushr 8).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[4] = 0x00 // Identification
        packet[5] = 0x00
        packet[6] = 0x40.toByte() // Don't Fragment
        packet[7] = 0x00
        packet[8] = 64.toByte() // TTL
        packet[9] = PROTO_UDP.toByte()
        packet[10] = 0x00 // Checksum placeholder
        packet[11] = 0x00
        System.arraycopy(srcIp, 0, packet, 12, 4)
        System.arraycopy(dstIp, 0, packet, 16, 4)

        val ipChecksum = computeChecksum(packet, 0, ipHeaderLen)
        packet[10] = (ipChecksum ushr 8).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        // UDP header
        packet[20] = (srcPort ushr 8).toByte()
        packet[21] = (srcPort and 0xFF).toByte()
        packet[22] = (dstPort ushr 8).toByte()
        packet[23] = (dstPort and 0xFF).toByte()
        packet[24] = (udpLen ushr 8).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        packet[26] = 0x00 // UDP checksum placeholder
        packet[27] = 0x00
        System.arraycopy(payload, 0, packet, 28, payload.size)

        val udpChecksum = computeUdpChecksum(srcIp, dstIp, packet, ipHeaderLen, udpLen)
        packet[26] = (udpChecksum ushr 8).toByte()
        packet[27] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word.toLong()
            i += 2
        }
        if (i < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8).toLong()
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return sum.inv().toInt() and 0xFFFF
    }

    fun computeUdpChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        packet: ByteArray,
        udpOffset: Int,
        udpLen: Int
    ): Int {
        var sum = 0L
        // IPv4 pseudo-header
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += PROTO_UDP.toLong()
        sum += udpLen.toLong()

        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word.toLong()
            i += 2
        }
        if (i < end) {
            sum += ((packet[i].toInt() and 0xFF) shl 8).toLong()
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        val result = sum.inv().toInt() and 0xFFFF
        // In UDP, computed checksum of 0x0000 is transmitted as 0xFFFF
        return if (result == 0) 0xFFFF else result
    }

    fun parseDnsQuestion(dnsPayload: ByteArray): DnsQuestion? {
        if (dnsPayload.size < 17) return null
        val txId = ((dnsPayload[0].toInt() and 0xFF) shl 8) or (dnsPayload[1].toInt() and 0xFF)
        val qdCount = ((dnsPayload[4].toInt() and 0xFF) shl 8) or (dnsPayload[5].toInt() and 0xFF)
        if (qdCount < 1) return null

        val nameRes = readDnsName(dnsPayload, 12) ?: return null
        val afterName = nameRes.second
        if (afterName + 4 > dnsPayload.size) return null

        val qType = ((dnsPayload[afterName].toInt() and 0xFF) shl 8) or (dnsPayload[afterName + 1].toInt() and 0xFF)
        val qClass = ((dnsPayload[afterName + 2].toInt() and 0xFF) shl 8) or (dnsPayload[afterName + 3].toInt() and 0xFF)

        return DnsQuestion(
            transactionId = txId,
            domain = nameRes.first.lowercase(),
            qType = qType,
            qClass = qClass,
            questionEndOffset = afterName + 4
        )
    }

    fun isValidNoErrorResponse(dnsPayload: ByteArray): Boolean {
        if (dnsPayload.size < 12) return false
        val flags = ((dnsPayload[2].toInt() and 0xFF) shl 8) or (dnsPayload[3].toInt() and 0xFF)
        val isResponse = (flags and 0x8000) != 0
        val rcode = flags and 0x000F
        return isResponse && rcode == 0
    }

    fun extractARecords(dnsPayload: ByteArray): List<DnsARecord> {
        if (dnsPayload.size < 12) return emptyList()
        val qdCount = ((dnsPayload[4].toInt() and 0xFF) shl 8) or (dnsPayload[5].toInt() and 0xFF)
        val anCount = ((dnsPayload[6].toInt() and 0xFF) shl 8) or (dnsPayload[7].toInt() and 0xFF)
        if (anCount == 0) return emptyList()

        var offset = 12
        repeat(qdCount) {
            val nameRes = readDnsName(dnsPayload, offset) ?: return emptyList()
            offset = nameRes.second + 4
            if (offset > dnsPayload.size) return emptyList()
        }

        val records = mutableListOf<DnsARecord>()
        repeat(anCount) {
            val nameRes = readDnsName(dnsPayload, offset) ?: return records
            offset = nameRes.second
            if (offset + 10 > dnsPayload.size) return records

            val type = ((dnsPayload[offset].toInt() and 0xFF) shl 8) or (dnsPayload[offset + 1].toInt() and 0xFF)
            val rdLen = ((dnsPayload[offset + 8].toInt() and 0xFF) shl 8) or (dnsPayload[offset + 9].toInt() and 0xFF)
            val ttl = ((dnsPayload[offset + 4].toInt() and 0xFF) shl 24) or
                ((dnsPayload[offset + 5].toInt() and 0xFF) shl 16) or
                ((dnsPayload[offset + 6].toInt() and 0xFF) shl 8) or
                (dnsPayload[offset + 7].toInt() and 0xFF)

            val rdataStart = offset + 10
            if (rdataStart + rdLen > dnsPayload.size) return records
            if (type == TYPE_A && rdLen == 4) {
                val b = dnsPayload.copyOfRange(rdataStart, rdataStart + 4)
                val ip = "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}.${b[3].toInt() and 0xFF}"
                records.add(DnsARecord(ip = ip, ipBytes = b, ttlSeconds = ttl.coerceAtLeast(0)))
            }
            offset = rdataStart + rdLen
        }
        return records
    }

    fun minimumTtlSeconds(dnsPayload: ByteArray): Int {
        val records = extractARecords(dnsPayload)
        if (records.isEmpty()) return 60
        return records.minOf { it.ttlSeconds }.coerceIn(30, 3600)
    }

    fun rewriteTransactionId(dnsPayload: ByteArray, txId: Int): ByteArray {
        if (dnsPayload.size < 2) return dnsPayload
        val copy = dnsPayload.copyOf()
        copy[0] = (txId ushr 8).toByte()
        copy[1] = (txId and 0xFF).toByte()
        return copy
    }

    fun buildDnsQuery(txId: Int, domain: String, qType: Int = TYPE_A): ByteArray {
        val out = ByteArrayOutputStream(64)
        out.write((txId ushr 8) and 0xFF)
        out.write(txId and 0xFF)
        // Flags: RD (recursion desired) = 1
        out.write(0x01)
        out.write(0x00)
        // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        out.write(0x00); out.write(0x01)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)
        out.write(0x00); out.write(0x00)

        for (label in domain.trim('.').split('.')) {
            if (label.isEmpty()) continue
            val bytes = label.toByteArray(Charsets.US_ASCII)
            out.write(bytes.size and 0x3F)
            out.write(bytes)
        }
        out.write(0x00) // root terminator
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        out.write(0x00)
        out.write(CLASS_IN)
        return out.toByteArray()
    }

    fun buildServFailResponse(queryPayload: ByteArray): ByteArray {
        val q = parseDnsQuestion(queryPayload) ?: return queryPayload.copyOf()
        val copy = queryPayload.copyOfRange(0, q.questionEndOffset)
        // QR = 1, RD = 1, RA = 1, RCODE = 2 (SERVFAIL)
        copy[2] = 0x81.toByte()
        copy[3] = 0x82.toByte()
        // ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
        for (i in 6 until 12) copy[i] = 0x00
        return copy
    }

    /**
     * Constructs a clean minimal RFC-1035 A-record response promoting the winning fastest IP
     * with the caller's original transaction ID and question section.
     */
    fun buildPreferredARecordResponse(
        queryPayload: ByteArray,
        preferredIpv4: String,
        ttlSeconds: Int = 120
    ): ByteArray? {
        val q = parseDnsQuestion(queryPayload) ?: return null
        if (q.qType != TYPE_A) return null
        val octets = preferredIpv4.split('.')
        if (octets.size != 4) return null
        val ipBytes = ByteArray(4) { idx ->
            val v = octets[idx].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            v.toByte()
        }

        val out = ByteArrayOutputStream(q.questionEndOffset + 16)
        out.write(queryPayload, 0, q.questionEndOffset)
        val result = out.toByteArray()
        // Header flags: QR=1, RD=1, RA=1, RCODE=0
        result[2] = 0x81.toByte()
        result[3] = 0x80.toByte()
        result[4] = 0x00; result[5] = 0x01 // QDCOUNT = 1
        result[6] = 0x00; result[7] = 0x01 // ANCOUNT = 1
        result[8] = 0x00; result[9] = 0x00 // NSCOUNT = 0
        result[10] = 0x00; result[11] = 0x00 // ARCOUNT = 0

        val answerOut = ByteArrayOutputStream(result.size + 16)
        answerOut.write(result)
        // Compression pointer to question domain name at offset 12 (0xC00C)
        answerOut.write(0xC0)
        answerOut.write(0x0C)
        // TYPE A (1), CLASS IN (1)
        answerOut.write(0x00); answerOut.write(TYPE_A)
        answerOut.write(0x00); answerOut.write(CLASS_IN)
        // TTL (4 bytes)
        val clampedTtl = ttlSeconds.coerceIn(30, 3600)
        answerOut.write((clampedTtl ushr 24) and 0xFF)
        answerOut.write((clampedTtl ushr 16) and 0xFF)
        answerOut.write((clampedTtl ushr 8) and 0xFF)
        answerOut.write(clampedTtl and 0xFF)
        // RDLENGTH = 4
        answerOut.write(0x00); answerOut.write(0x04)
        answerOut.write(ipBytes)
        return answerOut.toByteArray()
    }

    /**
     * Reads a DNS domain name supporting RFC-1035 compression pointers with cycle guard.
     * Returns (domainName, offsetAfterOriginalName).
     */
    private fun readDnsName(data: ByteArray, startOffset: Int): Pair<String, Int>? {
        val labels = mutableListOf<String>()
        var offset = startOffset
        var endOffset = -1
        var jumped = false
        var jumps = 0

        while (offset < data.size && jumps < 16) {
            val len = data[offset].toInt() and 0xFF
            if (len == 0) {
                if (!jumped) endOffset = offset + 1
                break
            }
            if ((len and 0xC0) == 0xC0) {
                if (offset + 1 >= data.size) return null
                val ptr = ((len and 0x3F) shl 8) or (data[offset + 1].toInt() and 0xFF)
                if (!jumped) {
                    endOffset = offset + 2
                    jumped = true
                }
                offset = ptr
                jumps++
            } else if ((len and 0xC0) == 0) {
                if (offset + 1 + len > data.size) return null
                labels.add(String(data, offset + 1, len, Charsets.US_ASCII))
                offset += 1 + len
            } else {
                return null
            }
        }
        if (jumps >= 16 || endOffset == -1) return null
        return labels.joinToString(".") to endOffset
    }
}
