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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Upstream transport abstraction so unit tests can verify caching, racing,
 * domestic split-routing, failover, and fastest-IP probing deterministically.
 */
interface DnsUpstreamTransport {
    suspend fun query(resolver: DnsResolverProfile, queryPayload: ByteArray): ByteArray?

    suspend fun queryRawUdp(serverIp: String, queryPayload: ByteArray, timeoutMs: Int = 1200): ByteArray? {
        return query(
            DnsResolverProfile(
                id = "isp_$serverIp",
                name = "ISP ($serverIp)",
                ipv4 = serverIp,
                category = DnsCategory.CUSTOM,
                isEncrypted = false,
                enabledByDefault = false,
                descriptionFa = "",
                descriptionEn = ""
            ),
            queryPayload
        )
    }
}

interface EdgeRttProber {
    suspend fun probeTcpRttMs(ip: String, port: Int = 443, timeoutMs: Int = 500): Long?
}

class DefaultDnsUpstreamTransport(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(1800, TimeUnit.MILLISECONDS)
        .callTimeout(2000, TimeUnit.MILLISECONDS)
        .build()
) : DnsUpstreamTransport {

    private val dohMediaType = "application/dns-message".toMediaType()

    @Volatile
    var socketProtector: ((DatagramSocket) -> Unit)? = null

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
                queryRawUdp(resolver.ipv4, queryPayload, timeoutMs = 1200)
            }
        }

    override suspend fun queryRawUdp(
        serverIp: String,
        queryPayload: ByteArray,
        timeoutMs: Int
    ): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            DatagramSocket().use { socket ->
                runCatching { socketProtector?.invoke(socket) }
                socket.soTimeout = timeoutMs
                val addr = InetAddress.getByName(serverIp)
                socket.send(DatagramPacket(queryPayload, queryPayload.size, addr, 53))
                val buf = ByteArray(1500)
                val recv = DatagramPacket(buf, buf.size)
                socket.receive(recv)
                buf.copyOf(recv.length)
            }
        }.getOrNull()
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
 * Hardened Local SmartDNS Engine:
 * - Domestic/Local Split-Routing: keeps .ir, Iranian banks, Snapp, Digikala, LAN & captive-portal
 *   domains on the ISP/system DNS so domestic internet never breaks or routes inefficiently.
 * - Automatic Failover & Circuit Breaker: if global DoH upstreams degrade or international
 *   internet drops, transparently fails over to ISP/system DNS without cutting connectivity.
 * - Stale-While-Revalidate emergency rescue cache: serves last valid IP during transient drops.
 * - Parallel upstream racing + TTL cache + background fastest-IP RTT probing.
 * - Real-time volatile event feed (last 6 events, RAM-only) so the user sees what actually happens.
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
        val preferredIp: String? = null,
        val routeType: DnsRouteType = DnsRouteType.GLOBAL
    )

    private data class ResolverHealth(
        val failures: AtomicInteger = AtomicInteger(0),
        @Volatile var degradedUntilMs: Long = 0L,
        @Volatile var lastRttMs: Long = 0L
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val preferredEdgeIps = ConcurrentHashMap<String, Pair<String, Long>>()
    private val healthMap = ConcurrentHashMap<String, ResolverHealth>()
    private val recentEventsBuffer = CopyOnWriteArrayList<DnsLiveEvent>()

    @Volatile
    private var activeResolvers: List<DnsResolverProfile> =
        DnsCatalog.builtInResolvers.filter { it.enabledByDefault }

    @Volatile
    private var systemDnsIps: List<String> = emptyList()

    @Volatile
    var fastestIpProbingEnabled: Boolean = true

    @Volatile
    var domesticSafeMode: Boolean = true

    private val totalQueries = AtomicLong(0L)
    private val cacheHits = AtomicLong(0L)
    private val domesticQueries = AtomicLong(0L)
    private val failoverSaves = AtomicLong(0L)
    private val totalLatencyMsSum = AtomicLong(0L)
    private val eventIdSeq = AtomicLong(0L)

    @Volatile
    private var lastWinningName: String = "—"

    @Volatile
    private var lastWinningMs: Long = 0L

    @Volatile
    private var inFailoverMode: Boolean = false

    private val _stats = MutableStateFlow(SmartDnsStats())
    val stats: StateFlow<SmartDnsStats> = _stats.asStateFlow()

    fun setSocketProtector(protector: ((DatagramSocket) -> Unit)?) {
        (transport as? DefaultDnsUpstreamTransport)?.socketProtector = protector
    }

    fun configure(
        resolvers: List<DnsResolverProfile>,
        fastestIpProbing: Boolean,
        domesticSafe: Boolean = domesticSafeMode
    ) {
        if (resolvers.isNotEmpty()) {
            activeResolvers = resolvers
        }
        fastestIpProbingEnabled = fastestIpProbing
        domesticSafeMode = domesticSafe
        publishStats(lastDomain = _stats.value.lastDomain, lastIp = _stats.value.lastResolvedIp)
    }

    fun updateSystemDns(ips: List<String>, resetCircuitBreakers: Boolean = false) {
        systemDnsIps = ips.distinct().take(4)
        if (resetCircuitBreakers) {
            healthMap.clear()
            inFailoverMode = false
        }
        publishStats(lastDomain = _stats.value.lastDomain, lastIp = _stats.value.lastResolvedIp)
    }

    fun setRunning(running: Boolean, error: String? = null) {
        if (!running) {
            inFailoverMode = false
        }
        _stats.value = _stats.value.copy(
            isRunning = running,
            modeStatus = computeModeStatus(running),
            activeUpstreamNames = activeResolvers.map { it.name },
            systemDnsIps = systemDnsIps,
            lastError = error
        )
    }

    fun clearCache() {
        cache.clear()
        preferredEdgeIps.clear()
        healthMap.clear()
        recentEventsBuffer.clear()
        inFailoverMode = false
    }

    suspend fun resolve(queryPayload: ByteArray): ByteArray {
        val startNs = System.nanoTime()
        val q = DnsPacketCodec.parseDnsQuestion(queryPayload)
            ?: return DnsPacketCodec.buildServFailResponse(queryPayload)

        val key = "${q.domain}|${q.qType}|${q.qClass}"
        val total = totalQueries.incrementAndGet()
        val currentMs = nowMs()
        val isDomestic = domesticSafeMode && DomesticDomainClassifier.isDomesticOrLocal(q.domain)

        // 1. Check fresh TTL cache
        val cached = cache[key]
        if (cached != null && currentMs < cached.expiresAtMs) {
            val hits = cacheHits.incrementAndGet()
            if (isDomestic) domesticQueries.incrementAndGet()
            val responseBytes = if (q.qType == DnsPacketCodec.TYPE_A && cached.preferredIp != null) {
                DnsPacketCodec.buildPreferredARecordResponse(queryPayload, cached.preferredIp, 60)
                    ?: DnsPacketCodec.rewriteTransactionId(cached.responseBytes, q.transactionId)
            } else {
                DnsPacketCodec.rewriteTransactionId(cached.responseBytes, q.transactionId)
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            totalLatencyMsSum.addAndGet(elapsedMs)
            val firstIp = cached.preferredIp ?: DnsPacketCodec.extractARecords(responseBytes).firstOrNull()?.ip ?: "—"
            recordEvent(
                domain = q.domain,
                routeType = DnsRouteType.CACHE,
                resolverName = if (cached.routeType == DnsRouteType.DOMESTIC) "حافظه داخلی" else "حافظه فوری",
                latencyMs = elapsedMs,
                resolvedIp = firstIp,
                tsMs = currentMs
            )
            publishStats(lastDomain = q.domain, lastIp = firstIp, total = total, hits = hits)
            return responseBytes
        }

        // 2. Domestic / Local Split-Routing: use ISP/System DNS FIRST so domestic net never breaks
        var winnerBytes: ByteArray? = null
        var winnerName = ""
        var routeType = DnsRouteType.GLOBAL

        if (isDomestic && systemDnsIps.isNotEmpty()) {
            val domWinner = querySystemDnsWithFallback(queryPayload)
            if (domWinner != null) {
                winnerBytes = domWinner.first
                winnerName = domWinner.second
                routeType = DnsRouteType.DOMESTIC
                domesticQueries.incrementAndGet()
            }
        }

        // 3. Global upstream parallel race (skip degraded resolvers if healthy ones exist)
        if (winnerBytes == null) {
            val configured = activeResolvers.take(3).ifEmpty {
                DnsCatalog.builtInResolvers.filter { it.enabledByDefault }
            }
            val healthy = configured.filter { r ->
                val h = healthMap[r.id]
                h == null || currentMs >= h.degradedUntilMs
            }
            val racePool = healthy.ifEmpty { configured }
            val raceResult = raceUpstreams(racePool, queryPayload, currentMs)
            if (raceResult != null) {
                winnerBytes = raceResult.first
                winnerName = raceResult.second
                routeType = if (isDomestic) DnsRouteType.DOMESTIC else DnsRouteType.GLOBAL
                inFailoverMode = false
                if (isDomestic) domesticQueries.incrementAndGet()
            }
        }

        // 4. Automatic Failover to ISP/System DNS if ALL global upstreams failed (e.g., intl outage)
        if (winnerBytes == null && systemDnsIps.isNotEmpty() && !isDomestic) {
            val fallback = querySystemDnsWithFallback(queryPayload)
            if (fallback != null) {
                winnerBytes = fallback.first
                winnerName = fallback.second
                routeType = DnsRouteType.FAILOVER
                inFailoverMode = true
                failoverSaves.incrementAndGet()
            }
        }

        // 5. Stale-While-Revalidate emergency rescue cache if both global & ISP DNS dropped briefly
        if (winnerBytes == null && cached != null) {
            val rescued = DnsPacketCodec.rewriteTransactionId(cached.responseBytes, q.transactionId)
            val ip = cached.preferredIp ?: DnsPacketCodec.extractARecords(rescued).firstOrNull()?.ip ?: "—"
            failoverSaves.incrementAndGet()
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            totalLatencyMsSum.addAndGet(elapsedMs)
            recordEvent(q.domain, DnsRouteType.STALE_CACHE, "کش اضطراری", elapsedMs, ip, currentMs)
            publishStats(lastDomain = q.domain, lastIp = ip, total = total, hits = cacheHits.get())
            return rescued
        }

        val finalWinner = winnerBytes ?: run {
            publishStats(
                lastDomain = q.domain,
                lastIp = "—",
                total = total,
                hits = cacheHits.get(),
                lastError = "No reachable DNS server for ${q.domain}"
            )
            return DnsPacketCodec.buildServFailResponse(queryPayload)
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        if (routeType == DnsRouteType.GLOBAL) {
            lastWinningName = winnerName
            lastWinningMs = elapsedMs
        }

        val ttlSec = DnsPacketCodec.minimumTtlSeconds(finalWinner)
        val aRecords = if (q.qType == DnsPacketCodec.TYPE_A) DnsPacketCodec.extractARecords(finalWinner) else emptyList()

        // Apply already-known fastest edge IP immediately for global domains (keep domestic ISP IPs untouched)
        val knownEdge = if (!isDomestic) {
            preferredEdgeIps[q.domain]?.takeIf { currentMs < it.second }?.first
        } else null

        val finalResponse = if (q.qType == DnsPacketCodec.TYPE_A && knownEdge != null && aRecords.any { it.ip == knownEdge }) {
            DnsPacketCodec.buildPreferredARecordResponse(queryPayload, knownEdge, ttlSec)
                ?: DnsPacketCodec.rewriteTransactionId(finalWinner, q.transactionId)
        } else {
            DnsPacketCodec.rewriteTransactionId(finalWinner, q.transactionId)
        }

        if (cache.size >= maxCacheEntries) {
            evictExpiredOrOldest(currentMs)
        }
        cache[key] = CacheEntry(
            responseBytes = finalWinner.copyOf(),
            expiresAtMs = currentMs + ttlSec * 1000L,
            preferredIp = knownEdge,
            routeType = routeType
        )

        // Kick off background fastest-IP RTT probing for multi-A global CDNs only
        if (fastestIpProbingEnabled && !isDomestic && routeType == DnsRouteType.GLOBAL && aRecords.size > 1) {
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
                    val expiry = nowMs() + 5 * 60_000L
                    preferredEdgeIps[q.domain] = fastest to expiry
                    val existing = cache[key]
                    if (existing != null) {
                        cache[key] = existing.copy(preferredIp = fastest)
                    }
                }
            }
        }

        totalLatencyMsSum.addAndGet(elapsedMs)
        val displayIp = knownEdge ?: aRecords.firstOrNull()?.ip ?: "—"
        recordEvent(q.domain, routeType, winnerName, elapsedMs, displayIp, currentMs)
        publishStats(lastDomain = q.domain, lastIp = displayIp, total = total, hits = cacheHits.get(), lastError = null)
        return finalResponse
    }

    private suspend fun querySystemDnsWithFallback(queryPayload: ByteArray): Pair<ByteArray, String>? =
        withContext(ioDispatcher) {
            for (ip in systemDnsIps) {
                val resp = transport.queryRawUdp(ip, queryPayload, timeoutMs = 1100)
                if (resp != null && DnsPacketCodec.isValidNoErrorResponse(resp)) {
                    return@withContext resp to "ISP ($ip)"
                }
            }
            null
        }

    private suspend fun raceUpstreams(
        resolvers: List<DnsResolverProfile>,
        queryPayload: ByteArray,
        currentMs: Long
    ): Pair<ByteArray, String>? = withContext(ioDispatcher) {
        val pending = mutableListOf<Pair<DnsResolverProfile, Deferred<Pair<ByteArray, Long>?>>>()
        for (resolver in resolvers) {
            val d = async {
                val t0 = System.nanoTime()
                val resp = transport.query(resolver, queryPayload)
                val rtt = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                if (resp != null && DnsPacketCodec.isValidNoErrorResponse(resp)) {
                    resp to rtt
                } else {
                    markFailure(resolver.id, currentMs)
                    null
                }
            }
            pending.add(resolver to d)
        }

        while (pending.isNotEmpty()) {
            val (completedPair, result) = select {
                for (pair in pending) {
                    pair.second.onAwait { res -> pair to res }
                }
            }
            pending.remove(completedPair)
            if (result != null) {
                markSuccess(completedPair.first.id, result.second)
                pending.forEach { it.second.cancel() }
                return@withContext result.first to completedPair.first.name
            }
        }
        null
    }

    private fun markSuccess(resolverId: String, rttMs: Long) {
        val h = healthMap.getOrPut(resolverId) { ResolverHealth() }
        h.failures.set(0)
        h.degradedUntilMs = 0L
        h.lastRttMs = rttMs
    }

    private fun markFailure(resolverId: String, currentMs: Long) {
        val h = healthMap.getOrPut(resolverId) { ResolverHealth() }
        if (h.failures.incrementAndGet() >= 3) {
            h.degradedUntilMs = currentMs + 30_000L
        }
    }

    private fun recordEvent(
        domain: String,
        routeType: DnsRouteType,
        resolverName: String,
        latencyMs: Long,
        resolvedIp: String,
        tsMs: Long
    ) {
        val event = DnsLiveEvent(
            id = eventIdSeq.incrementAndGet(),
            domain = domain,
            routeType = routeType,
            resolverName = resolverName,
            latencyMs = latencyMs,
            resolvedIp = resolvedIp,
            timestampMs = tsMs
        )
        recentEventsBuffer.add(0, event)
        while (recentEventsBuffer.size > 6) {
            recentEventsBuffer.removeAt(recentEventsBuffer.size - 1)
        }
    }

    private fun computeModeStatus(isRunning: Boolean): SmartDnsModeStatus = when {
        !isRunning -> SmartDnsModeStatus.IDLE
        inFailoverMode -> SmartDnsModeStatus.FAILOVER_ISP
        domesticSafeMode && systemDnsIps.isNotEmpty() -> SmartDnsModeStatus.DOMESTIC_PROTECTED
        else -> SmartDnsModeStatus.OPTIMAL_GLOBAL
    }

    private fun publishStats(
        lastDomain: String,
        lastIp: String,
        total: Long = totalQueries.get(),
        hits: Long = cacheHits.get(),
        lastError: String? = _stats.value.lastError
    ) {
        val avg = if (total == 0L) 0.0 else totalLatencyMsSum.get().toDouble() / total
        _stats.value = _stats.value.copy(
            modeStatus = computeModeStatus(_stats.value.isRunning),
            totalQueries = total,
            cacheHits = hits,
            domesticQueries = domesticQueries.get(),
            failoverSaves = failoverSaves.get(),
            avgResolutionMs = avg,
            activeUpstreamNames = activeResolvers.map { it.name },
            systemDnsIps = systemDnsIps,
            fastestUpstreamName = lastWinningName,
            fastestUpstreamMs = lastWinningMs,
            lastDomain = lastDomain,
            lastResolvedIp = lastIp,
            lastError = lastError,
            recentEvents = recentEventsBuffer.toList()
        )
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
