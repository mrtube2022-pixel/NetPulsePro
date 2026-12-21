package com.netpulse.pro.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SignalCellularAlt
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.dns.SmartDnsStats
import com.netpulse.pro.monitor.TrafficRateSnapshot
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.ui.SimpleVerdictFormatter
import com.netpulse.pro.ui.components.GlassCard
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
    liveMonitorRunning: Boolean,
    quickOptimizing: Boolean,
    history: List<BenchmarkRecord>,
    hasPermissions: Boolean,
    onRequestPermissions: () -> Unit,
    onQuickOptimize: () -> Unit,
    onToggleWebBoost: (Boolean) -> Unit,
    onToggleLiveMonitor: (Boolean) -> Unit,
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
    val accent = if (dnsStats.isRunning) NetPulseColors.EmeraldGood else scoreColor(primaryScore)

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
        modifier = Modifier.fillMaxSize(),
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

        // Hero Pulse Boost Center
        item {
            GlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HeroBoostButton(
                        isActive = dnsStats.isRunning,
                        isOptimizing = quickOptimizing,
                        accent = accent,
                        label = when {
                            quickOptimizing -> s.simpleBoostBtnRunning
                            dnsStats.isRunning -> s.simpleBoostActiveLabel
                            else -> s.simpleBoostBtnIdle
                        },
                        onClick = {
                            onQuickOptimize()
                            if (!dnsStats.isRunning) {
                                onToggleWebBoost(true)
                            }
                        }
                    )

                    StatusBadge(
                        text = if (dnsStats.isRunning) s.simpleBoostActiveLabel else s.simpleBoostIdleLabel,
                        color = if (dnsStats.isRunning) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(s.simpleSignalTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                signalWord,
                                style = MaterialTheme.typography.titleLarge,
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
                            modifier = Modifier.weight(1f).clickable { onOpenSpeedTab() },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(s.simpleSpeedTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                String.format(Locale.US, "%.1f Mbps", traffic.rxMbps),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = NetPulseColors.CyanPrimary
                            )
                            Text(
                                if (wifi.isConnected) s.simpleWifiSignal else s.simpleSimSignal,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Friendly Toggles Card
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
                            Icons.Rounded.Public,
                            null,
                            tint = if (dnsStats.isRunning) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(s.simpleWebBoostTitle, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(s.simpleWebBoostDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = dnsStats.isRunning, onCheckedChange = onToggleWebBoost)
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

        // Friendly Before / After Proof Sentence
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

        // Plain-Language Action Cards (max 3 clear actionable items)
        val actions = buildList<Triple<String, String, () -> Unit>> {
            if (cellular.is3gFallback) {
                add(
                    Triple(
                        if (isFa) "گوشی روی 3G قدیمی افتاده است" else "Phone dropped to older 3G",
                        if (isFa) "برای سرعت و پایداری بیشتر، دکمه قفل 4G/5G را باز کنید." else "Open the safe 4G/5G lock option for steadier speed.",
                        { showLockWarning = true }
                    )
                )
            }
            if (wifi.isConnected && wifi.analysis.shouldUpgradeTo5Ghz) {
                add(
                    Triple(
                        if (isFa) "وای‌فای ۵ گیگاهرتز سریع‌تر در دسترس است" else "Faster 5 GHz Wi-Fi available",
                        if (isFa) "به نام 5G وای‌فای خود وصل شوید تا تداخل کمتر و سرعت بالاتر بگیرید." else "Connect to your router's 5 GHz name for less crowding.",
                        { onOpenSignalFinder(true) }
                    )
                )
            }
            if (primaryScore in 1..54) {
                add(
                    Triple(
                        if (isFa) "آنتن این نقطه ضعیف است" else "Reception here is weak",
                        if (isFa) "وارد آنتن‌یاب شوید و با بوق راهنما جای قوی‌تری در خانه پیدا کنید." else "Open Signal Finder and use the audio guide to find a stronger spot.",
                        { onOpenSignalFinder(wifi.isConnected) }
                    )
                )
            }
        }.take(3)

        item {
            Text(s.simpleRecommendedTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }

        if (actions.isEmpty()) {
            item {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.Bolt, null, tint = NetPulseColors.EmeraldGood)
                        Text(
                            if (isFa) "همه‌چیز در وضعیت خوبی است! برای سنجش دقیق‌تر می‌توانید وارد تب سرعت شوید." else "Everything looks good! Tap Speed to run a real check.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        } else {
            actions.forEach { (title, body, onClick) ->
                item {
                    GlassCard(
                        modifier = Modifier.clickable(onClick = onClick),
                        containerColor = NetPulseColors.AmberWarn.copy(alpha = 0.10f)
                    ) {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                if (title.contains("5")) Icons.Rounded.Wifi else Icons.Rounded.SignalCellularAlt,
                                null,
                                tint = NetPulseColors.AmberWarn
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = NetPulseColors.AmberWarn)
                                Text(body, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBoostButton(
    isActive: Boolean,
    isOptimizing: Boolean,
    accent: Color,
    label: String,
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "hero_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isOptimizing) 700 else 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_radius"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(180.dp)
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
                .size(126.dp)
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
                    imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.RocketLaunch,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}
