package com.netpulse.pro.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.dns.SmartDnsStats
import com.netpulse.pro.monitor.AuditRecommendation
import com.netpulse.pro.monitor.AuditSeverity
import com.netpulse.pro.monitor.AuditTargetTab
import com.netpulse.pro.monitor.SmartNetworkAuditor
import com.netpulse.pro.monitor.TrafficRateSnapshot
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.WifiSnapshot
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
fun DashboardScreen(
    cellular: CellularSnapshot,
    wifi: WifiSnapshot,
    traffic: TrafficRateSnapshot,
    dnsStats: SmartDnsStats,
    liveMonitorRunning: Boolean,
    history: List<BenchmarkRecord>,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleSmartDns: (Boolean) -> Unit,
    onToggleLiveMonitor: (Boolean) -> Unit,
    onNavigateAudit: (AuditTargetTab) -> Unit
) {
    val s = LocalAppStrings.current
    val isFa = s.language == AppLanguage.FA

    val activeScore = when {
        wifi.isConnected && cellular.quality.score > 0 -> maxOf(wifi.analysis.score, cellular.quality.score)
        wifi.isConnected -> wifi.analysis.score
        else -> cellular.quality.score
    }
    val bonus = if (dnsStats.isRunning) 8 else 0
    val healthScore = (activeScore + bonus).coerceIn(0, 100)

    val latestBaseline = history.firstOrNull { it.tag == BenchmarkTag.BASELINE }
    val latestAfter = history.firstOrNull { it.tag == BenchmarkTag.AFTER }
    val auditItems = SmartNetworkAuditor.audit(
        cellular = cellular,
        wifi = wifi,
        smartDnsActive = dnsStats.isRunning,
        latestBenchmark = history.firstOrNull(),
        txMbps = traffic.txMbps
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasPermissions) {
            item {
                GlassCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            s.permissionsBannerTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        s.permissionsBannerBody,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text(s.grantPermission)
                    }
                }
            }
        }

        // Hero Health Ring + Live Sparkline
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    RadialScoreGauge(
                        score = healthScore,
                        label = s.healthScoreLabel,
                        valueText = "$healthScore",
                        size = 138.dp
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            s.liveTraffic,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                label = "↓ ${s.download}",
                                value = String.format(Locale.US, "%.1f", traffic.rxMbps) + " M",
                                accent = NetPulseColors.EmeraldGood,
                                modifier = Modifier.weight(1f)
                            )
                            MetricTile(
                                label = "↑ ${s.upload}",
                                value = String.format(Locale.US, "%.1f", traffic.txMbps) + " M",
                                accent = NetPulseColors.CyanPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        SparklineChart(
                            values = traffic.rxHistory,
                            color = NetPulseColors.EmeraldGood,
                            height = 42.dp
                        )
                    }
                }
            }
        }

        // Cellular & Wi-Fi Side-by-Side Summaries
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateAudit(AuditTargetTab.SIGNAL_CELLULAR) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.SignalCellularAlt,
                            null,
                            tint = if (cellular.is3gFallback) NetPulseColors.RoseAlert else NetPulseColors.CyanPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            s.cellularSummary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        "${cellular.networkType} • ${cellular.bandName.substringBefore(' ')}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = buildString {
                            append("RSRP: ${cellular.rsrpDbm?.let { "$it dBm" } ?: "—"}")
                            cellular.sinrDb?.let { append(" • SINR: ${if (it >= 0) "+" else ""}$it") }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(
                        text = cellular.operatorName,
                        color = if (cellular.is3gFallback) NetPulseColors.RoseAlert else NetPulseColors.EmeraldGood
                    )
                }

                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateAudit(AuditTargetTab.SIGNAL_WIFI) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Wifi,
                            null,
                            tint = if (wifi.isConnected) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            s.wifiSummary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        if (wifi.isConnected) wifi.ssid else "—",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = if (wifi.isConnected) {
                            "${wifi.rssiDbm ?: 0} dBm • Ch ${wifi.channel}"
                        } else "Offline",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusBadge(
                        text = if (wifi.isConnected) "${wifi.txLinkSpeedMbps ?: 0} Mbps" else "Off",
                        color = if (wifi.isConnected) NetPulseColors.CyanPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Quick Controls
        item {
            GlassCard {
                Text(s.quickActions, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Dns,
                            null,
                            tint = if (dnsStats.isRunning) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(s.smartDnsToggle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (dnsStats.isRunning) s.smartDnsActiveDesc else s.smartDnsIdleDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = dnsStats.isRunning,
                        onCheckedChange = onToggleSmartDns
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.NotificationsActive,
                            null,
                            tint = if (liveMonitorRunning) NetPulseColors.CyanPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(s.liveNotificationToggle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                s.liveNotificationDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = liveMonitorRunning,
                        onCheckedChange = onToggleLiveMonitor
                    )
                }
            }
        }

        // Before vs After Proof Card
        item {
            GlassCard {
                Text(s.beforeAfterTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (latestBaseline != null && latestAfter != null) {
                    val delta = BenchmarkComparator.compare(latestBaseline, latestAfter)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeltaPill(
                            label = s.download,
                            deltaText = String.format(Locale.US, "%+.1f%%", delta.downloadPct),
                            isPositiveGood = delta.downloadPct >= 0
                        )
                        DeltaPill(
                            label = s.upload,
                            deltaText = String.format(Locale.US, "%+.1f%%", delta.uploadPct),
                            isPositiveGood = delta.uploadPct >= 0
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeltaPill(
                            label = s.ping,
                            deltaText = String.format(Locale.US, "%+.0f ms", delta.pingDiffMs),
                            isPositiveGood = delta.pingDiffMs <= 0
                        )
                        DeltaPill(
                            label = "Loaded",
                            deltaText = String.format(Locale.US, "%+.0f ms", delta.loadedPingDiffMs),
                            isPositiveGood = delta.loadedPingDiffMs <= 0
                        )
                    }
                } else {
                    Text(
                        s.beforeAfterEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Smart Audit Recommendations
        item {
            Text(
                s.smartAuditTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (auditItems.isEmpty()) {
            item {
                GlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = NetPulseColors.EmeraldGood)
                        Text(s.noAuditIssues, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            items(auditItems, key = { it.id }) { rec ->
                AuditCard(rec = rec, isFa = isFa, onClick = { onNavigateAudit(rec.actionTab) })
            }
        }
    }
}

@Composable
private fun AuditCard(
    rec: AuditRecommendation,
    isFa: Boolean,
    onClick: () -> Unit
) {
    val color = when (rec.severity) {
        AuditSeverity.HIGH -> NetPulseColors.RoseAlert
        AuditSeverity.MEDIUM -> NetPulseColors.AmberWarn
        AuditSeverity.INFO -> NetPulseColors.CyanPrimary
    }
    val icon = when (rec.severity) {
        AuditSeverity.HIGH -> Icons.Rounded.WarningAmber
        AuditSeverity.MEDIUM -> Icons.Rounded.WarningAmber
        AuditSeverity.INFO -> Icons.Rounded.Info
    }
    GlassCard(
        modifier = Modifier.clickable(onClick = onClick),
        containerColor = color.copy(alpha = 0.08f)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.padding(top = 2.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (isFa) rec.titleFa else rec.titleEn,
                    style = MaterialTheme.typography.titleMedium,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (isFa) rec.detailFa else rec.detailEn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
