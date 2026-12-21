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

data class SmartDnsStats(
    val isRunning: Boolean = false,
    val totalQueries: Long = 0L,
    val cacheHits: Long = 0L,
    val avgResolutionMs: Double = 0.0,
    val activeUpstreamNames: List<String> = emptyList(),
    val lastDomain: String = "—",
    val lastResolvedIp: String = "—",
    val lastError: String? = null
) {
    val cacheHitPercent: Int
        get() = if (totalQueries == 0L) 0 else ((cacheHits * 100L) / totalQueries).toInt()
}
