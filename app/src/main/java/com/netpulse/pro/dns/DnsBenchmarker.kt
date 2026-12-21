package com.netpulse.pro.dns

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.random.Random

class DnsBenchmarker(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3000, TimeUnit.MILLISECONDS)
        .build()
) {
    private val dohMediaType = "application/dns-message".toMediaType()
    private val testDomains = listOf("cloudflare.com", "google.com", "github.com")

    fun benchmarkAll(resolvers: List<DnsResolverProfile>): Flow<DnsBenchmarkResult> = flow {
        for (resolver in resolvers) {
            emit(probeSingleResolver(resolver))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun probeSingleResolver(resolver: DnsResolverProfile): DnsBenchmarkResult =
        withContext(Dispatchers.IO) {
            val samples = mutableListOf<Double>()
            for (domain in testDomains) {
                val query = DnsPacketCodec.buildDnsQuery(
                    txId = Random.nextInt(1, 65535),
                    domain = domain,
                    qType = DnsPacketCodec.TYPE_A
                )
                val rttMs = if (resolver.dohUrl != null) {
                    probeDoh(resolver.dohUrl, query)
                } else {
                    probeUdp(resolver.ipv4, query)
                }
                if (rttMs != null) samples.add(rttMs)
            }

            if (samples.isEmpty()) {
                return@withContext DnsBenchmarkResult(
                    resolverId = resolver.id,
                    avgLatencyMs = 0.0,
                    jitterMs = 0.0,
                    successRatePercent = 0,
                    failed = true
                )
            }

            val avg = samples.average()
            val jitter = if (samples.size >= 2) {
                samples.zipWithNext { a, b -> abs(b - a) }.average()
            } else {
                0.0
            }
            DnsBenchmarkResult(
                resolverId = resolver.id,
                avgLatencyMs = avg,
                jitterMs = jitter,
                successRatePercent = (samples.size * 100) / testDomains.size,
                failed = false
            )
        }

    private fun probeDoh(dohUrl: String, query: ByteArray): Double? {
        return runCatching {
            val request = Request.Builder()
                .url(dohUrl)
                .header("Accept", "application/dns-message")
                .post(query.toRequestBody(dohMediaType))
                .build()
            val startNs = System.nanoTime()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.bytes() ?: return null
                if (!DnsPacketCodec.isValidNoErrorResponse(body)) return null
                (System.nanoTime() - startNs) / 1_000_000.0
            }
        }.getOrNull()
    }

    private fun probeUdp(serverIp: String, query: ByteArray): Double? {
        return runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 1800
                val addr = InetAddress.getByName(serverIp)
                val sendPkt = DatagramPacket(query, query.size, addr, 53)
                val recvBuf = ByteArray(1500)
                val recvPkt = DatagramPacket(recvBuf, recvBuf.size)
                val startNs = System.nanoTime()
                socket.send(sendPkt)
                socket.receive(recvPkt)
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                val reply = recvBuf.copyOf(recvPkt.length)
                if (DnsPacketCodec.isValidNoErrorResponse(reply)) elapsedMs else null
            }
        }.getOrNull()
    }
}
