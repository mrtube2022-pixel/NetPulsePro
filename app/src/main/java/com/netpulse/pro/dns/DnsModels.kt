package com.netpulse.pro.dns

import kotlinx.serialization.Serializable

@Serializable
enum class DnsCategory {
    GLOBAL_ENCRYPTED,
    REGIONAL_GAMING,
    CUSTOM
}

@Serializable
data class DnsResolverProfile(
    val id: String,
    val name: String,
    val ipv4: String,
    val secondaryIpv4: String? = null,
    val dohUrl: String? = null,
    val dotHostname: String? = null,
    val category: DnsCategory,
    val isEncrypted: Boolean,
    val enabledByDefault: Boolean,
    val descriptionFa: String,
    val descriptionEn: String
)

data class DnsBenchmarkResult(
    val resolverId: String,
    val avgLatencyMs: Double,
    val jitterMs: Double,
    val successRatePercent: Int,
    val failed: Boolean = false
)

enum class DnsRouteType {
    CACHE,
    DOMESTIC,
    GLOBAL,
    FAILOVER,
    STALE_CACHE
}

enum class SmartDnsModeStatus {
    IDLE,
    OPTIMAL_GLOBAL,
    DOMESTIC_PROTECTED,
    FAILOVER_ISP
}

/**
 * Volatile in-memory live activity event so the user can genuinely see
 * what NetPulse is doing in real time (never written to disk or sent anywhere).
 */
data class DnsLiveEvent(
    val id: Long,
    val domain: String,
    val routeType: DnsRouteType,
    val resolverName: String,
    val latencyMs: Long,
    val resolvedIp: String,
    val timestampMs: Long
)

data class SmartDnsStats(
    val isRunning: Boolean = false,
    val modeStatus: SmartDnsModeStatus = SmartDnsModeStatus.IDLE,
    val totalQueries: Long = 0L,
    val cacheHits: Long = 0L,
    val domesticQueries: Long = 0L,
    val failoverSaves: Long = 0L,
    val avgResolutionMs: Double = 0.0,
    val activeUpstreamNames: List<String> = emptyList(),
    val systemDnsIps: List<String> = emptyList(),
    val fastestUpstreamName: String = "—",
    val fastestUpstreamMs: Long = 0L,
    val lastDomain: String = "—",
    val lastResolvedIp: String = "—",
    val lastError: String? = null,
    val recentEvents: List<DnsLiveEvent> = emptyList()
) {
    val cacheHitPercent: Int
        get() = if (totalQueries == 0L) 0 else ((cacheHits * 100L) / totalQueries).toInt()
}
