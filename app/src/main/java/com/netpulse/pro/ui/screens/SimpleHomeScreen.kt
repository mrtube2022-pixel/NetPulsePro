package com.netpulse.pro.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.dns.DnsLiveEvent
import com.netpulse.pro.dns.DnsRouteType
import com.netpulse.pro.dns.SmartDnsModeStatus
import com.netpulse.pro.dns.SmartDnsStats
import com.netpulse.pro.monitor.TrafficRateSnapshot
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.ui.SimpleVerdictFormatter
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.components.scoreColor
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale

@Composable
fun SimpleHomeScreen(
    cellular: CellularSnapshot,
    wifi: WifiSnapshot,
    traffic: TrafficRateSnapshot,
    dnsStats: SmartDnsStats,
    domesticSafeMode: Boolean,
    liveMonitorRunning: Boolean,
    quickOptimizing: Boolean,
    history: List<BenchmarkRecord>,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onQuickOptimize: () -> Unit,
    onToggleWebBoost: (Boolean) -> Unit,
    onToggleDomesticSafe: (Boolean) -> Unit,
    onToggleLiveMonitor: (Boolean) -> Unit,
    onOpenHomeMap: (openWifi: Boolean) -> Unit,
    onOpenSignalFinder: (openWifi: Boolean) -> Unit,
    onOpenSpeedTab: () -> Unit
) {
    val s = LocalAppStrings.current
    val ctx = LocalContext.current
    val isFa = s.language == AppLanguage.FA
    var showLockWarning by remember { mutableStateOf(false) }

    val primaryScore = when {
        wifi.isConnected && cellular.quality.score > 0 -> maxOf(wifi.analysis.score, cellular.quality.score)
        wifi.isConnected -> wifi.analysis.score
        else -> cellular.quality.score
    }
    val signalWord = SimpleVerdictFormatter.signalLabel(primaryScore, isFa)

    val statusColor = when (dnsStats.modeStatus) {
        SmartDnsModeStatus.FAILOVER_ISP -> NetPulseColors.AmberWarn
        SmartDnsModeStatus.DOMESTIC_PROTECTED, SmartDnsModeStatus.OPTIMAL_GLOBAL -> NetPulseColors.EmeraldGood
        SmartDnsModeStatus.IDLE -> NetPulseColors.CyanPrimary
    }
    val statusBadgeText = when (dnsStats.modeStatus) {
        SmartDnsModeStatus.FAILOVER_ISP -> s.liveStatusFailoverBadge
        SmartDnsModeStatus.DOMESTIC_PROTECTED -> s.liveStatusProtectedBadge
        SmartDnsModeStatus.OPTIMAL_GLOBAL -> s.liveStatusGlobalBadge
        SmartDnsModeStatus.IDLE -> s.simpleBoostIdleLabel
    }

    val latestBaseline = history.firstOrNull { it.tag == BenchmarkTag.BASELINE }
    val latestAfter = history.firstOrNull { it.tag == BenchmarkTag.AFTER }

    if (showLockWarning) {
        AlertDialog(
            onDismissRequest = { showLockWarning = false },
            icon = { Icon(Icons.Rounded.WarningAmber, null, tint = NetPulseColors.AmberWarn) },
            title = { Text(s.safeLockWarningTitle, fontWeight = FontWeight.Bold) },
            text = { Text(s.safeLockWarningBody) },
            confirmButton = {
                Button(onClick = {
                    showLockWarning = false
                    RadioModeHelper.openOfficialRadioMenu(ctx)
                }) { Text(s.safeLockOpenMenu) }
            },
            dismissButton = {
                TextButton(onClick = { showLockWarning = false }) { Text(s.cancel) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("simple_home_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasPermissions) {
            item {
                GlassCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                    Text(s.permissionsBannerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(s.simplePermissionsBody, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                        Text(s.grantPermission)
                    }
                }
            }
        }

        // 1. Clean 1-Tap Power & Optimization Center
        item {
            GlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HeroPowerButton(
                        isActive = dnsStats.isRunning,
                        isOptimizing = quickOptimizing,
                        accent = if (dnsStats.isRunning) statusColor else NetPulseColors.CyanPrimary,
                        label = when {
                            quickOptimizing -> s.simpleBoostBtnRunning
                            dnsStats.isRunning -> if (isFa) "روشن • لمس برای توقف" else "ON • Tap to Stop"
                            else -> if (isFa) "شروع و بهینه‌سازی" else "Start & Optimize"
                        },
                        onClick = {
                            if (dnsStats.isRunning) {
                                onToggleWebBoost(false)
                            } else {
                                onQuickOptimize()
                                onToggleWebBoost(true)
                            }
                        }
                    )

                    StatusBadge(
                        text = statusBadgeText,
                        color = if (dnsStats.isRunning) statusColor else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (dnsStats.isRunning && !quickOptimizing) {
                        TextButton(onClick = onQuickOptimize) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(s.recheckFastestBtn, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenSignalFinder(wifi.isConnected) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(s.simpleSignalTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (primaryScore > 0) "$signalWord ($primaryScore%)" else signalWord,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = scoreColor(primaryScore)
                            )
                            LinearProgressIndicator(
                                progress = { (primaryScore / 100f).coerceIn(0f, 1f) },
                                color = scoreColor(primaryScore),
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenSpeedTab() },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(s.simpleSpeedTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                String.format(Locale.US, "↓ %.1f  ↑ %.1f", traffic.rxMbps, traffic.txMbps),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.CyanPrimary
                            )
                            Text(
                                if (wifi.isConnected) "${s.simpleWifiSignal} • Mbps" else "${s.simpleSimSignal} • Mbps",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Quick CTA to Dedicated Home Signal Map ("کجای خانه آنتن بهتر است؟")
        item {
            GlassCard(
                modifier = Modifier.clickable { onOpenHomeMap(wifi.isConnected) },
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = NetPulseColors.CyanPrimary.copy(alpha = 0.18f),
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Home, null, tint = NetPulseColors.CyanPrimary)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(s.homeMapBestPlaceCta, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(s.homeMapBestPlaceDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // 2. Real-Time Transparency Card ("What Is Happening Right Now?")
        item {
            GlassCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Visibility, null, tint = statusColor)
                    Text(s.liveStatusTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                if (!dnsStats.isRunning) {
                    Text(
                        s.liveStatusOffMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = s.liveMetricFastestServer,
                            value = if (dnsStats.fastestUpstreamMs > 0) "${dnsStats.fastestUpstreamName} (${dnsStats.fastestUpstreamMs}ms)" else dnsStats.activeUpstreamNames.firstOrNull() ?: "—",
                            accent = NetPulseColors.CyanPrimary,
                            modifier = Modifier.weight(1.3f)
                        )
                        MetricTile(
                            label = s.liveMetricCacheCount,
                            value = "${dnsStats.cacheHits}",
                            accent = NetPulseColors.EmeraldGood,
                            modifier = Modifier.weight(0.7f)
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = s.liveMetricDomesticCount,
                            value = "${dnsStats.domesticQueries}",
                            accent = NetPulseColors.EmeraldGood,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = s.liveMetricFailoverCount,
                            value = "${dnsStats.failoverSaves}",
                            accent = if (dnsStats.failoverSaves > 0) NetPulseColors.AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (dnsStats.systemDnsIps.isNotEmpty() && domesticSafeMode) {
                        Text(
                            if (isFa) "مسیر امن داخلی (DNS شبکه شما): ${dnsStats.systemDnsIps.joinToString(" ، ")}"
                            else "Domestic ISP route: ${dnsStats.systemDnsIps.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (dnsStats.recentEvents.isEmpty()) {
                        Text(
                            s.liveStatusWaitingEvents,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            dnsStats.recentEvents.take(4).forEach { ev ->
                                LiveEventRow(ev = ev)
                            }
                        }
                    }
                }
            }
        }

        // 3. Only 2 Essential Toggles (Clean & Safe)
        item {
            GlassCard {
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
                            Icons.Rounded.Shield,
                            null,
                            tint = if (domesticSafeMode) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(s.domesticSafeTitle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(s.domesticSafeDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = domesticSafeMode, onCheckedChange = onToggleDomesticSafe)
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
                            Text(s.simpleLiveNotifTitle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(s.simpleLiveNotifDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = liveMonitorRunning, onCheckedChange = onToggleLiveMonitor)
                }
            }
        }

        // Friendly Before / After Proof Sentence (only when both tests exist)
        if (latestBaseline != null && latestAfter != null) {
            item {
                val delta = BenchmarkComparator.compare(latestBaseline, latestAfter)
                val sentence = SimpleVerdictFormatter.formatBeforeAfterSentence(delta.downloadPct, delta.pingDiffMs, isFa)
                GlassCard(containerColor = NetPulseColors.EmeraldGood.copy(alpha = 0.12f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = NetPulseColors.EmeraldGood)
                        Text(s.beforeAfterTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(sentence, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        // 4. Smart Warnings ONLY When Action Is Actually Needed
        if (cellular.is3gFallback) {
            item {
                GlassCard(
                    modifier = Modifier.clickable { showLockWarning = true },
                    containerColor = NetPulseColors.RoseAlert.copy(alpha = 0.12f)
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.SignalCellularAlt, null, tint = NetPulseColors.RoseAlert)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (isFa) "گوشی روی 3G قدیمی افتاده است" else "Phone dropped to older 3G",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.RoseAlert
                            )
                            Text(
                                if (isFa) "لمس کنید تا منوی امن قفل 4G/5G باز شود." else "Tap to open the safe 4G/5G mode menu.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
        if (wifi.isConnected && wifi.analysis.shouldUpgradeTo5Ghz) {
            item {
                GlassCard(
                    modifier = Modifier.clickable { onOpenSignalFinder(true) },
                    containerColor = NetPulseColors.AmberWarn.copy(alpha = 0.12f)
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Wifi, null, tint = NetPulseColors.AmberWarn)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (isFa) "وای‌فای ۵ گیگاهرتز سریع‌تر در دسترس است" else "Faster 5 GHz Wi-Fi available",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.AmberWarn
                            )
                            Text(
                                if (isFa) "به نام 5G وای‌فای وصل شوید تا سرعت بهتر شود." else "Switch to the 5 GHz name for cleaner speed.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
        if (primaryScore in 1..50) {
            item {
                GlassCard(
                    modifier = Modifier.clickable { onOpenSignalFinder(wifi.isConnected) },
                    containerColor = NetPulseColors.AmberWarn.copy(alpha = 0.10f)
                ) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Bolt, null, tint = NetPulseColors.AmberWarn)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (isFa) "آنتن این نقطه ضعیف است" else "Reception here is weak",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.AmberWarn
                            )
                            Text(
                                if (isFa) "وارد آنتن‌یاب شوید و با بوق راهنما جای قوی‌تری پیدا کنید." else "Open Signal Finder to locate a stronger spot.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveEventRow(ev: DnsLiveEvent) {
    val s = LocalAppStrings.current
    val (badgeText, badgeColor) = when (ev.routeType) {
        DnsRouteType.CACHE -> s.routeBadgeCache to NetPulseColors.EmeraldGood
        DnsRouteType.DOMESTIC -> s.routeBadgeDomestic to NetPulseColors.CyanPrimary
        DnsRouteType.GLOBAL -> s.routeBadgeGlobal to NetPulseColors.VioletAccent
        DnsRouteType.FAILOVER, DnsRouteType.STALE_CACHE -> s.routeBadgeFailover to NetPulseColors.AmberWarn
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = ev.domain,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StatusBadge(badgeText, badgeColor)
            Text(
                text = "${ev.latencyMs}ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HeroPowerButton(
    isActive: Boolean,
    isOptimizing: Boolean,
    accent: Color,
    label: String,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "hero_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isOptimizing) 650 else 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_radius"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(168.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = size.minDimension / 2f
            drawCircle(
                color = accent.copy(alpha = if (isActive || isOptimizing) 0.18f else 0.10f),
                radius = maxR * pulse
            )
            drawCircle(
                color = accent.copy(alpha = if (isActive || isOptimizing) 0.28f else 0.16f),
                radius = maxR * 0.80f
            )
        }
        Surface(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .clickable(enabled = !isOptimizing, onClick = onClick),
            shape = CircleShape,
            color = accent,
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}
