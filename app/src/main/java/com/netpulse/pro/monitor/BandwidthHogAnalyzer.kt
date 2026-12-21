package com.netpulse.pro.monitor

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppBandwidthUsage(
    val packageName: String,
    val appLabel: String,
    val totalBytes: Long,
    val rxBytes: Long,
    val txBytes: Long
)

data class BandwidthHogReport(
    val hasUsagePermission: Boolean,
    val apps: List<AppBandwidthUsage>
)

object BandwidthHogAnalyzer {

    @Suppress("DEPRECATION")
    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    @Suppress("DEPRECATION")
    suspend fun loadTopAppsLast24h(context: Context): BandwidthHogReport =
        withContext(Dispatchers.IO) {
            if (!hasUsageStatsPermission(context)) {
                return@withContext BandwidthHogReport(
                    hasUsagePermission = false,
                    apps = emptyList()
                )
            }

            val nsm = runCatching {
                context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
            }.getOrNull()
                ?: return@withContext BandwidthHogReport(hasUsagePermission = true, apps = emptyList())

            val endMs = System.currentTimeMillis()
            val startMs = endMs - 24L * 60L * 60L * 1000L
            val totalsByUid = mutableMapOf<Int, Pair<Long, Long>>() // uid -> (rx, tx)

            listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE).forEach { netType ->
                runCatching {
                    val summary = nsm.querySummary(netType, null, startMs, endMs)
                    val bucket = NetworkStats.Bucket()
                    while (summary.hasNextBucket()) {
                        summary.getNextBucket(bucket)
                        val uid = bucket.uid
                        if (uid < 10000) continue
                        val prev = totalsByUid[uid] ?: (0L to 0L)
                        totalsByUid[uid] = (prev.first + bucket.rxBytes) to (prev.second + bucket.txBytes)
                    }
                    summary.close()
                }
            }

            val pm = context.packageManager
            val apps = totalsByUid.entries.mapNotNull { (uid, rxTx) ->
                val total = rxTx.first + rxTx.second
                if (total <= 1024L) return@mapNotNull null
                val pkgs = pm.getPackagesForUid(uid) ?: return@mapNotNull null
                val pkg = pkgs.firstOrNull() ?: return@mapNotNull null
                val label = runCatching {
                    val ai = pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(pkg)
                AppBandwidthUsage(
                    packageName = pkg,
                    appLabel = label,
                    totalBytes = total,
                    rxBytes = rxTx.first,
                    txBytes = rxTx.second
                )
            }.sortedByDescending { it.totalBytes }.take(8)

            BandwidthHogReport(
                hasUsagePermission = true,
                apps = apps
            )
        }
}
