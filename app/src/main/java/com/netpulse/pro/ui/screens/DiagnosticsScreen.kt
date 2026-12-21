package com.netpulse.pro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NetworkPing
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.diagnostics.PathMtuResult
import com.netpulse.pro.diagnostics.SpeedTestPhase
import com.netpulse.pro.diagnostics.SpeedTestState
import com.netpulse.pro.monitor.BandwidthHogReport
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.ui.components.DeltaPill
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.RadialScoreGauge
import com.netpulse.pro.ui.components.SparklineChart
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    speedState: SpeedTestState,
    history: List<BenchmarkRecord>,
    pathMtu: PathMtuResult?,
    mtuProbing: Boolean,
    hogReport: BandwidthHogReport,
    onRunSpeedTest: (BenchmarkTag) -> Unit,
    onCancelSpeedTest: () -> Unit,
    onClearHistory: () -> Unit,
    onProbeMtu: () -> Unit,
    onRefreshHogs: () -> Unit
) {
    val s = LocalAppStrings.current
    val ctx = LocalContext.current
    val isFa = s.language == AppLanguage.FA
    val isRunning = speedState.phase in listOf(SpeedTestPhase.PING, SpeedTestPhase.DOWNLOAD, SpeedTestPhase.UPLOAD)

    val phaseText = when (speedState.phase) {
        SpeedTestPhase.IDLE -> s.speedPhaseIdle
        SpeedTestPhase.PING -> s.speedPhasePing
        SpeedTestPhase.DOWNLOAD -> s.speedPhaseDownload
        SpeedTestPhase.UPLOAD -> s.speedPhaseUpload
        SpeedTestPhase.DONE -> s.speedPhaseDone
        SpeedTestPhase.ERROR -> "${s.speedPhaseError}: ${speedState.errorMessage.orEmpty()}"
    }

    val gaugeValue = String.format(Locale.US, "%.1f", speedState.currentMbps)
    val gaugeScore = ((speedState.currentMbps / 100.0) * 100.0).toInt().coerceIn(0, 100)
    val latestBaseline = history.firstOrNull { it.tag == BenchmarkTag.BASELINE }
    val latestAfter = history.firstOrNull { it.tag == BenchmarkTag.AFTER }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Speedometer Card
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, null, tint = NetPulseColors.CyanPrimary)
                    Text(s.speedTestTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RadialScoreGauge(
                        score = if (isRunning || speedState.phase == SpeedTestPhase.DONE) gaugeScore else 0,
                        label = "Mbps",
                        valueText = gaugeValue,
                        size = 164.dp,
                        accentColor = if (speedState.phase == SpeedTestPhase.UPLOAD) NetPulseColors.VioletAccent else NetPulseColors.CyanPrimary
                    )
                    Text(
                        phaseText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (speedState.phase == SpeedTestPhase.ERROR) NetPulseColors.RoseAlert else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isRunning) {
                    LinearProgressIndicator(
                        progress = { speedState.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (speedState.speedCurve.size >= 2) {
                    SparklineChart(
                        values = speedState.speedCurve,
                        color = if (speedState.phase == SpeedTestPhase.UPLOAD) NetPulseColors.VioletAccent else NetPulseColors.EmeraldGood,
                        height = 54.dp
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(s.download, String.format(Locale.US, "%.1f M", speedState.downloadMbps), NetPulseColors.EmeraldGood, Modifier.weight(1f))
                    MetricTile(s.upload, String.format(Locale.US, "%.1f M", speedState.uploadMbps), NetPulseColors.VioletAccent, Modifier.weight(1f))
                    MetricTile(s.ping, String.format(Locale.US, "%.0f ms", speedState.idlePingMs), NetPulseColors.CyanPrimary, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(s.loadedPingDown, String.format(Locale.US, "%.0f ms", speedState.loadedDownPingMs), NetPulseColors.AmberWarn, Modifier.weight(1f))
                    MetricTile(s.loadedPingUp, String.format(Locale.US, "%.0f ms", speedState.loadedUpPingMs), NetPulseColors.AmberWarn, Modifier.weight(1f))
                    MetricTile(s.jitter, String.format(Locale.US, "%.1f ms", speedState.jitterMs), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }

                speedState.bufferbloat?.let { bloat ->
                    val bColor = when (bloat.grade) {
                        "A+", "A" -> NetPulseColors.EmeraldGood
                        "B", "C" -> NetPulseColors.AmberWarn
                        else -> NetPulseColors.RoseAlert
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bColor.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(s.bufferbloatTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(if (isFa) bloat.adviceFa else bloat.adviceEn, style = MaterialTheme.typography.bodyMedium)
                        }
                        StatusBadge("${bloat.grade} (+${bloat.addedLatencyMs.toInt()}ms)", bColor)
                    }
                }

                if (isRunning) {
                    OutlinedButton(onClick = onCancelSpeedTest, modifier = Modifier.fillMaxWidth()) {
                        Text(s.stop)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onRunSpeedTest(BenchmarkTag.BASELINE) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.speedRunBaseline) }
                        Button(
                            onClick = { onRunSpeedTest(BenchmarkTag.AFTER) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.speedRunAfter) }
                    }
                }
            }
        }

        // Before vs After Comparison
        if (latestBaseline != null && latestAfter != null) {
            item {
                val delta = BenchmarkComparator.compare(latestBaseline, latestAfter)
                GlassCard {
                    Text(s.beforeAfterTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeltaPill(s.download, String.format(Locale.US, "%+.1f%%", delta.downloadPct), delta.downloadPct >= 0)
                        DeltaPill(s.upload, String.format(Locale.US, "%+.1f%%", delta.uploadPct), delta.uploadPct >= 0)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeltaPill(s.ping, String.format(Locale.US, "%+.0f ms", delta.pingDiffMs), delta.pingDiffMs <= 0)
                        DeltaPill("Loaded", String.format(Locale.US, "%+.0f ms", delta.loadedPingDiffMs), delta.loadedPingDiffMs <= 0)
                    }
                }
            }
        }

        // Path MTU Discovery
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.NetworkPing, null, tint = NetPulseColors.CyanPrimary)
                    Text(s.pathMtuTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(s.pathMtuHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                pathMtu?.let { res ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(s.interfaceMtu, res.interfaceMtu?.toString() ?: "—", NetPulseColors.CyanPrimary, Modifier.weight(1f))
                        MetricTile(
                            s.discoveredMtu,
                            when {
                                res.icmpBlocked -> "Blocked"
                                res.discoveredMtu != null -> res.discoveredMtu.toString()
                                else -> "—"
                            },
                            if (res.icmpBlocked) NetPulseColors.AmberWarn else NetPulseColors.EmeraldGood,
                            Modifier.weight(1f)
                        )
                    }
                    Text(if (isFa) res.noteFa else res.noteEn, style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = onProbeMtu, enabled = !mtuProbing, modifier = Modifier.fillMaxWidth()) {
                    Text(if (mtuProbing) s.pathMtuProbing else s.pathMtuProbe)
                }
            }
        }

        // Background Bandwidth Hogs
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Apps, null, tint = NetPulseColors.AmberWarn)
                        Text(s.bandwidthHogsTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onRefreshHogs) { Text(s.wifiRefreshScan) }
                }
                if (!hogReport.hasUsagePermission) {
                    Text(s.bandwidthHogsNeedPerm, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = { RadioModeHelper.openUsageAccessSettings(ctx) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(s.openSettings) }
                } else if (hogReport.apps.isEmpty()) {
                    Text(s.bandwidthHogsEmpty, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    hogReport.apps.forEach { app ->
                        val mb = app.totalBytes / (1024.0 * 1024.0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                .clickable { RadioModeHelper.openAppDetailsSettings(ctx, app.packageName) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(app.appLabel, fontWeight = FontWeight.SemiBold)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusBadge(String.format(Locale.US, "%.1f MB", mb), NetPulseColors.AmberWarn)
                        }
                    }
                }
            }
        }

        // Benchmark History
        if (history.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.speedHistoryTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = s.clearHistory)
                    }
                }
            }
            items(history.take(10), key = { it.id }) { rec ->
                GlassCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(
                            if (rec.tag == BenchmarkTag.BASELINE) s.baselineTag else s.afterTag,
                            if (rec.tag == BenchmarkTag.BASELINE) NetPulseColors.AmberWarn else NetPulseColors.EmeraldGood
                        )
                        Text(rec.networkSummary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        StatusBadge("Bloat ${rec.bufferbloatGrade}", NetPulseColors.CyanPrimary)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(s.download, String.format(Locale.US, "%.1f M", rec.downloadMbps), NetPulseColors.EmeraldGood, Modifier.weight(1f))
                        MetricTile(s.upload, String.format(Locale.US, "%.1f M", rec.uploadMbps), NetPulseColors.VioletAccent, Modifier.weight(1f))
                        MetricTile(s.ping, String.format(Locale.US, "%.0f ms", rec.idlePingMs), NetPulseColors.CyanPrimary, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
