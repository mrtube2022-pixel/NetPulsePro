package com.netpulse.pro.dns

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Upstream transport abstraction so unit tests can verify caching, racing,
 * and fastest-IP probing deterministically without real network sockets.
 */
interface DnsUpstreamTransport {
    suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray?
}

interface EdgeRttProber {
    suspend fun probeTcpRttMs(ip: String, port: Int = 443, timeoutMs: Int = 500): Long?
}

class DefaultDnsUpstreamTransport(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2000, TimeUnit.MILLISECONDS)
        .readTimeout(2000, TimeUnit.MILLISECONDS)
        .callTimeout(2500, TimeUnit.MILLISECONDS)
        .build()
) : DnsUpstreamTransport {

    private val dohMediaType = "application/dns-message".toMediaType()

    override suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray? =
        withContext(Dispatchers.IO) {
            if (resolver.dohUrl != null) {
                runCatching {
                    val req = Request.Builder()
                        .url(resolver.dohUrl)
                        .header("Accept", "application/dns-message")
                        .post(queryPayload.toRequestBody(dohMediaType))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching null
                        resp.body?.bytes()
                    }
                }.getOrNull()
            } else {
                runCatching {
                    DatagramSocket().use { socket ->
                        socket.soTimeout = 1800
                        val addr = InetAddress.getByName(resolver.ipv4)
                        socket.send(DatagramPacket(queryPayload, queryPayload.size, addr, 53))
                        val buf = ByteArray(1500)
                        val recv = DatagramPacket(buf, buf.size)
                        socket.receive(recv)
                        buf.copyOf(recv.length)
                    }
                }.getOrNull()
            }
        }
}

class DefaultEdgeRttProber : EdgeRttProber {
    override suspend fun probeTcpRttMs(ip: String, port: Int, timeoutMs: Int): Long? =
        withContext(Dispatchers.IO) {
            runCatching {
                val startNs = System.nanoTime()
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(ip, port), timeoutMs)
                }
                (System.nanoTime() - startNs) / 1_000_000L
            }.getOrNull()
        }
}

/**
 * Local SmartDNS Engine inspired by pymumu/smartdns:
 * - TTL-aware bounded cache (max 1000 entries, TTL clamped to 30s..3600s)
 * - Parallel upstream racing across selected resolvers (first valid NOERROR wins)
 * - Background TCP/443 RTT probing across multi-A CDN responses to prefer fastest edge IP
 */
class SmartDnsEngine(
    private val transport: DnsUpstreamTransport = DefaultDnsUpstreamTransport(),
    private val edgeProber: EdgeRttProber = DefaultEdgeRttProber(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxCacheEntries: Int = 1000,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class CacheEntry(
        val responseBytes: ByteArray,
        val expiresAtMs: Long,
        val preferredIp: String? = null
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val preferredEdgeIps = ConcurrentHashMap<String, Pair<String, Long>>()

    @Volatile
    private var activeResolvers: List<DnsResolverProfile> =
        DnsCatalog.builtInResolvers.filter { it.enabledByDefault }

    @Volatile
    var fastestIpProbingEnabled: Boolean = true

    private val totalQueries = AtomicLong(0L)
    private val cacheHits = AtomicLong(0L)
    private val totalLatencyMsSum = AtomicLong(0L)

    private val _stats = MutableStateFlow(SmartDnsStats())
    val stats: StateFlow<SmartDnsStats> = _stats.asStateFlow()

    fun configure(resolvers: List<DnsResolverProfile>, fastestIpProbing: Boolean) {
        if (resolvers.isNotEmpty()) {
            activeResolvers = resolvers
        }
        fastestIpProbingEnabled = fastestIpProbing
        _stats.value = _stats.value.copy(
            activeUpstreamNames = activeResolvers.map { it.name }
        )
    }

    fun setRunning(running: Boolean, error: String? = null) {
        _stats.value = _stats.value.copy(
            isRunning = running,
            activeUpstreamNames = activeResolvers.map { it.name },
            lastError = error
        )
    }

    fun clearCache() {
        cache.clear()
        preferredEdgeIps.clear()
    }

    suspend fun resolve(queryPayload: ByteArray): ByteArray {
        val startNs = System.nanoTime()
        val q = DnsPacketCodec.parseDnsQuestion(queryPayload)
            ?: return DnsPacketCodec.buildServFailResponse(queryPayload)

        val key = "${q.domain}|${q.qType}|${q.qClass}"
        val total = totalQueries.incrementAndGet()
        val currentMs = nowMs()

        // 1. Check TTL cache
        val cached = cache[key]
        if (cached != null && currentMs < cached.expiresAtMs) {
            val hits = cacheHits.incrementAndGet()
            val responseBytes = if (q.qType == DnsPacketCodec.TYPE_A && cached.preferredIp != null) {
                DnsPacketCodec.buildPreferredARecordResponse(queryPayload, cached.preferredIp, 60)
                    ?: DnsPacketCodec.rewriteTransactionId(cached.responseBytes, q.transactionId)
            } else {
                DnsPacketCodec.rewriteTransactionId(cached.responseBytes, q.transactionId)
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0)
            val sumMs = totalLatencyMsSum.addAndGet(elapsedMs.toLong().coerceAtLeast(0L))
            val firstIp = cached.preferredIp ?: DnsPacketCodec.extractARecords(responseBytes).firstOrNull()?.ip ?: "—"
            _stats.value = _stats.value.copy(
                totalQueries = total,
                cacheHits = hits,
                avgResolutionMs = sumMs.toDouble() / total,
                lastDomain = q.domain,
                lastResolvedIp = firstIp
            )
            return responseBytes
        } else if (cached != null) {
            cache.remove(key)
        }

        // 2. Parallel race across configured upstreams (first valid NOERROR wins)
        val resolvers = activeResolvers.take(3).ifEmpty {
            DnsCatalog.builtInResolvers.filter { it.enabledByDefault }
        }
        val winner = raceUpstreams(resolvers, queryPayload)
            ?: return DnsPacketCodec.buildServFailResponse(queryPayload)

        val ttlSec = DnsPacketCodec.minimumTtlSeconds(winner)
        val aRecords = if (q.qType == DnsPacketCodec.TYPE_A) DnsPacketCodec.extractARecords(winner) else emptyList()

        // 3. Apply already-known fastest edge IP immediately if valid
        val knownEdge = preferredEdgeIps[q.domain]?.takeIf { currentMs < it.second }?.first
        val finalResponse = if (q.qType == DnsPacketCodec.TYPE_A && knownEdge != null && aRecords.any { it.ip == knownEdge }) {
            DnsPacketCodec.buildPreferredARecordResponse(queryPayload, knownEdge, ttlSec)
                ?: DnsPacketCodec.rewriteTransactionId(winner, q.transactionId)
        } else {
            DnsPacketCodec.rewriteTransactionId(winner, q.transactionId)
        }

        // 4. Evict if needed and store in bounded cache
        if (cache.size >= maxCacheEntries) {
            evictExpiredOrOldest(currentMs)
        }
        cache[key] = CacheEntry(
            responseBytes = winner.copyOf(),
            expiresAtMs = currentMs + ttlSec * 1000L,
            preferredIp = knownEdge
        )

        // 5. Kick off background fastest-IP RTT probing when multiple A records exist
        if (fastestIpProbingEnabled && aRecords.size > 1) {
            val candidateIps = aRecords.map { it.ip }.distinct().take(4)
            scope.launch {
                val results = candidateIps.map { ip ->
                    async {
                        val rtt = edgeProber.probeTcpRttMs(ip, 443, 500)
                        if (rtt != null) ip to rtt else null
                    }
                }.mapNotNull { it.await() }
                val fastest = results.minByOrNull { it.second }?.first
                if (fastest != null) {
                    val expiry = nowMs() + 5 * 60_000L // keep edge winner for 5 min
                    preferredEdgeIps[q.domain] = fastest to expiry
                    val existing = cache[key]
                    if (existing != null) {
                        cache[key] = existing.copy(preferredIp = fastest)
                    }
                }
            }
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0)
        val sumMs = totalLatencyMsSum.addAndGet(elapsedMs.toLong().coerceAtLeast(1L))
        val displayIp = knownEdge ?: aRecords.firstOrNull()?.ip ?: "—"
        _stats.value = _stats.value.copy(
            totalQueries = total,
            cacheHits = cacheHits.get(),
            avgResolutionMs = sumMs.toDouble() / total,
            lastDomain = q.domain,
            lastResolvedIp = displayIp,
            lastError = null
        )
        return finalResponse
    }

    private suspend fun raceUpstreams(
        resolvers: List<DnsResolverProfile>,
        queryPayload: ByteArray
    ): ByteArray? = withContext(ioDispatcher) {
        val pending = mutableListOf<Deferred<ByteArray?>>()
        for (resolver in resolvers) {
            pending.add(
                async {
                    val resp = transport.query(resolver, queryPayload)
                    if (resp != null && DnsPacketCodec.isValidNoErrorResponse(resp)) resp else null
                }
            )
        }
        while (pending.isNotEmpty()) {
            val (completedDeferred, result) = select {
                for (d in pending) {
                    d.onAwait { res -> d to res }
                }
            }
            pending.remove(completedDeferred)
            if (result != null) {
                pending.forEach { it.cancel() }
                return@withContext result
            }
        }
        null
    }

    private fun evictExpiredOrOldest(currentMs: Long) {
        val iterator = cache.entries.iterator()
        var removed = 0
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (currentMs >= entry.value.expiresAtMs) {
                iterator.remove()
                removed++
            }
        }
        if (removed == 0 && cache.isNotEmpty()) {
            val oldestKey = cache.entries.minByOrNull { it.value.expiresAtMs }?.key
            if (oldestKey != null) cache.remove(oldestKey)
        }
    }

    companion object {
        val shared: SmartDnsEngine by lazy { SmartDnsEngine() }
    }
}
