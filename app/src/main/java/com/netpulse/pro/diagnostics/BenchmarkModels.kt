package com.netpulse.pro.diagnostics

import kotlinx.serialization.Serializable

@Serializable
enum class BenchmarkTag { BASELINE, AFTER }

@Serializable
data class BenchmarkRecord(
    val id: String,
    val timestampMs: Long,
    val tag: BenchmarkTag,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val idlePingMs: Double,
    val jitterMs: Double,
    val loadedDownPingMs: Double,
    val loadedUpPingMs: Double,
    val packetLossPercent: Int,
    val bufferbloatGrade: String,
    val networkSummary: String,
    val rsrpDbm: Int? = null,
    val sinrDb: Int? = null,
    val smartDnsActive: Boolean = false
)

data class BenchmarkDelta(
    val downloadPct: Double,
    val uploadPct: Double,
    val pingDiffMs: Double,
    val loadedPingDiffMs: Double,
    val rsrpDiffDb: Int?,
    val sinrDiffDb: Int?
)

object BenchmarkComparator {
    fun compare(baseline: BenchmarkRecord, after: BenchmarkRecord): BenchmarkDelta {
        val dlPct = if (baseline.downloadMbps > 0.01) {
            ((after.downloadMbps - baseline.downloadMbps) / baseline.downloadMbps) * 100.0
        } else 0.0
        val ulPct = if (baseline.uploadMbps > 0.01) {
            ((after.uploadMbps - baseline.uploadMbps) / baseline.uploadMbps) * 100.0
        } else 0.0
        val pingDiff = after.idlePingMs - baseline.idlePingMs
        val baseLoaded = maxOf(baseline.loadedDownPingMs, baseline.loadedUpPingMs)
        val afterLoaded = maxOf(after.loadedDownPingMs, after.loadedUpPingMs)
        val loadedDiff = afterLoaded - baseLoaded
        val rsrpDiff = if (baseline.rsrpDbm != null && after.rsrpDbm != null) {
            after.rsrpDbm - baseline.rsrpDbm
        } else null
        val sinrDiff = if (baseline.sinrDb != null && after.sinrDb != null) {
            after.sinrDb - baseline.sinrDb
        } else null
        return BenchmarkDelta(
            downloadPct = dlPct,
            uploadPct = ulPct,
            pingDiffMs = pingDiff,
            loadedPingDiffMs = loadedDiff,
            rsrpDiffDb = rsrpDiff,
            sinrDiffDb = sinrDiff
        )
    }
}
