package com.netpulse.pro.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.ChannelCongestion
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.signal.ScannedWifiAp
import com.netpulse.pro.signal.SignalSpot
import com.netpulse.pro.signal.WifiBand
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.SparklineChart
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.components.scoreColor
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun SignalRadarScreen(
    cellular: CellularSnapshot,
    wifi: WifiSnapshot,
    spots: List<SignalSpot>,
    sonarEnabled: Boolean,
    showWifiTabInitially: Boolean,
    onToggleSonar: (Boolean, Boolean) -> Unit,
    onRefreshWifi: () -> Unit,
    onLogSpot: (String, Boolean) -> Unit,
    onDeleteSpot: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val ctx = LocalContext.current
    val isFa = s.language == AppLanguage.FA

    var showWifi by remember(showWifiTabInitially) { mutableStateOf(showWifiTabInitially) }
    var showLockWarning by remember { mutableStateOf(false) }
    var spotLabel by remember { mutableStateOf("") }
    val brandGuide = remember { RadioModeHelper.detectBrandGuide() }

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
                }) {
                    Text(s.safeLockOpenMenu)
                }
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
        // Mode switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = !showWifi,
                    onClick = {
                        showWifi = false
                        if (sonarEnabled) onToggleSonar(true, false)
                    },
                    label = { Text(s.signalCellularTab) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = showWifi,
                    onClick = {
                        showWifi = true
                        onRefreshWifi()
                        if (sonarEnabled) onToggleSonar(true, true)
                    },
                    label = { Text(s.signalWifiTab) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Audio Sonar Toggle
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
                            Icons.Rounded.GraphicEq,
                            null,
                            tint = if (sonarEnabled) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column {
                            Text(s.audioSonar, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(s.audioSonarDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(
                        checked = sonarEnabled,
                        onCheckedChange = { onToggleSonar(it, showWifi) }
                    )
                }
            }
        }

        if (!showWifi) {
            if (cellular.is3gFallback) {
                item {
                    GlassCard(containerColor = NetPulseColors.RoseAlert.copy(alpha = 0.14f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = NetPulseColors.RoseAlert)
                            Text(s.fallback3gWarningTitle, style = MaterialTheme.typography.titleMedium, color = NetPulseColors.RoseAlert, fontWeight = FontWeight.Bold)
                        }
                        Text(s.fallback3gWarningBody, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Live Cellular Radar Canvas
            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("${cellular.networkType} • ${cellular.operatorName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                cellular.bandName + (cellular.frequencyMhz?.let { String.format(Locale.US, " • %.1f MHz", it) } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        StatusBadge(
                            text = "${cellular.quality.score}/100",
                            color = scoreColor(cellular.quality.score)
                        )
                    }

                    SignalRadarCanvas(
                        score = cellular.quality.score,
                        neighborsCount = cellular.neighbors.size
                    )

                    Text(
                        if (isFa) cellular.quality.adviceFa else cellular.quality.adviceEn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Full RF Telemetry Grid
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("RSRP", cellular.rsrpDbm?.let { "$it dBm" } ?: "—", scoreColor(cellular.quality.score), Modifier.weight(1f))
                        MetricTile("SINR", cellular.sinrDb?.let { "${if (it >= 0) "+" else ""}$it dB" } ?: "—", NetPulseColors.CyanPrimary, Modifier.weight(1f))
                        MetricTile("RSRQ", cellular.rsrqDb?.let { "$it dB" } ?: "—", NetPulseColors.VioletAccent, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(s.modulationEst, cellular.quality.estimatedModulation, NetPulseColors.EmeraldGood, Modifier.weight(1f))
                        MetricTile("PCI / eNB", "${cellular.pci ?: "—"} / ${cellular.enbId ?: "—"}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        MetricTile("CQI / BW", "${cellular.cqi ?: "—"} / ${cellular.bandwidthMhz?.let { "${it.toInt()}M" } ?: "—"}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    }
                    cellular.timingAdvanceMeters?.let { dist ->
                        Text("${s.qualityDistance}: ~$dist m", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (cellular.rsrpHistory.size >= 2) {
                        SparklineChart(
                            values = cellular.rsrpHistory.map { it.toFloat() },
                            color = NetPulseColors.CyanPrimary,
                            fixedMin = -125f,
                            fixedMax = -65f,
                            height = 54.dp
                        )
                    }
                }
            }

            // Safe Official 4G/5G Lock Card
            item {
                GlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, null, tint = NetPulseColors.CyanPrimary)
                        Text(s.safeLockTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(s.safeLockSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatusBadge(text = "${s.brandDetected} ${brandGuide.brandLabel}", color = NetPulseColors.VioletAccent)
                    Text(if (isFa) brandGuide.tipFa else brandGuide.tipEn, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { showLockWarning = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(s.safeLockButton)
                    }
                    OutlinedButton(
                        onClick = { RadioModeHelper.openTestingDialerCode(ctx) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Dialpad, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(s.safeLockDialHelper)
                    }
                    Text(s.safeLockRestoreTip, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Neighbor Cells
            item {
                GlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CellTower, null, tint = NetPulseColors.CyanPrimary)
                        Text(s.neighborCells, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (cellular.neighbors.isEmpty()) {
                        Text(s.noNeighborCells, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        cellular.neighbors.forEach { n ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${n.tech} ${n.band} • PCI ${n.pci ?: "—"}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("RSRP ${n.rsrpDbm ?: "—"} dBm", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        } else {
            // Wi-Fi Analyzer View
            if (wifi.analysis.shouldUpgradeTo5Ghz) {
                item {
                    GlassCard(containerColor = NetPulseColors.EmeraldGood.copy(alpha = 0.14f)) {
                        Text(s.wifiUpgrade5gTitle, style = MaterialTheme.typography.titleMedium, color = NetPulseColors.EmeraldGood, fontWeight = FontWeight.Bold)
                        Text(s.wifiUpgrade5gBody, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wifi.ssid, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${wifi.wifiStandardLabel} • Ch ${wifi.channel} (${wifi.frequencyMhz ?: 0} MHz)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onRefreshWifi) {
                            Icon(Icons.Rounded.Refresh, contentDescription = s.wifiRefreshScan)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("RSSI", wifi.rssiDbm?.let { "$it dBm" } ?: "—", scoreColor(wifi.analysis.score), Modifier.weight(1f))
                        MetricTile("TX", wifi.txLinkSpeedMbps?.let { "$it M" } ?: "—", NetPulseColors.CyanPrimary, Modifier.weight(1f))
                        MetricTile("RX", wifi.rxLinkSpeedMbps?.let { "$it M" } ?: "—", NetPulseColors.EmeraldGood, Modifier.weight(1f))
                    }
                }
            }

            // Best Channel Recommendations
            item {
                GlassCard {
                    Text(s.wifiBestChannelTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricTile(
                            label = "2.4 GHz",
                            value = "Ch ${wifi.analysis.best24GhzChannel}",
                            accent = NetPulseColors.EmeraldGood,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "5 GHz",
                            value = wifi.analysis.best5GhzChannel?.let { "Ch $it" } ?: "—",
                            accent = NetPulseColors.CyanPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 2.4 GHz Spectrum Graph
            item {
                GlassCard {
                    Text("${s.wifiSpectrumTitle} (2.4 GHz)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (wifi.scannedAps.isEmpty()) {
                        Text(s.wifiNoScanData, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        WifiSpectrumCanvas(
                            aps = wifi.scannedAps.filter { it.band == WifiBand.GHZ_2_4 }
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(s.wifiChannelCongestion, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ChannelCongestionBars(congestion = wifi.analysis.congestion24Ghz)
                    }
                }
            }
        }

        // Room Spot Logger (shared across Cellular & Wi-Fi)
        item {
            val filteredType = if (showWifi) "WIFI" else "CELLULAR"
            val typedSpots = spots.filter { it.type == filteredType }
            val bestSpotId = typedSpots.maxByOrNull { it.score }?.id

            GlassCard {
                Text(s.spotLoggerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = spotLabel,
                        onValueChange = { spotLabel = it },
                        placeholder = { Text(s.spotLabelHint) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        onLogSpot(spotLabel, showWifi)
                        spotLabel = ""
                    }) {
                        Text(s.save)
                    }
                }

                if (typedSpots.isEmpty()) {
                    Text(s.noSpotsSaved, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    typedSpots.forEach { spot ->
                        val isBest = spot.id == bestSpotId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isBest) NetPulseColors.EmeraldGood.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(spot.label, fontWeight = FontWeight.Bold)
                                    if (isBest) StatusBadge(s.bestSpotBadge, NetPulseColors.EmeraldGood)
                                }
                                Text(
                                    "${spot.bandOrChannel} • ${spot.primaryDbm} dBm • Score ${spot.score}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteSpot(spot.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = s.delete, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalRadarCanvas(
    score: Int,
    neighborsCount: Int
) {
    val transition = rememberInfiniteTransition(label = "radar")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val accent = scoreColor(score)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(170.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(164.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f - 4.dp.toPx()

            listOf(0.33f, 0.66f, 1f).forEach { frac ->
                drawCircle(
                    color = accent.copy(alpha = 0.22f),
                    radius = maxR * frac,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
            val rad = Math.toRadians(sweep.toDouble())
            val sweepEnd = Offset(
                center.x + (cos(rad) * maxR).toFloat(),
                center.y + (sin(rad) * maxR).toFloat()
            )
            drawLine(color = accent.copy(alpha = 0.85f), start = center, end = sweepEnd, strokeWidth = 2.5.dp.toPx())

            // Plot deterministic neighbor dots around perimeter
            val dots = neighborsCount.coerceAtMost(8)
            for (i in 0 until dots) {
                val angle = Math.toRadians((i * (360.0 / dots.coerceAtLeast(1))) + 25.0)
                val dist = maxR * (0.48f + (i % 3) * 0.16f)
                drawCircle(
                    color = NetPulseColors.CyanBright,
                    radius = 4.dp.toPx(),
                    center = Offset(
                        center.x + (cos(angle) * dist).toFloat(),
                        center.y + (sin(angle) * dist).toFloat()
                    )
                )
            }
            // Center serving node
            drawCircle(color = accent, radius = 8.dp.toPx(), center = center)
        }
    }
}

@Composable
private fun WifiSpectrumCanvas(aps: List<ScannedWifiAp>) {
    val palette = listOf(
        NetPulseColors.CyanPrimary,
        NetPulseColors.EmeraldGood,
        NetPulseColors.AmberWarn,
        NetPulseColors.VioletAccent,
        NetPulseColors.RoseAlert
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
    ) {
        val w = size.width
        val h = size.height
        val minCh = -1f
        val maxCh = 15f
        val chRange = maxCh - minCh

        aps.take(10).forEachIndexed { idx, ap ->
            val color = if (ap.isConnected) NetPulseColors.EmeraldGood else palette[idx % palette.size]
            val normHeight = ((ap.rssiDbm + 100).coerceIn(5, 65) / 65f)
            val peakY = h - (normHeight * (h - 14.dp.toPx()))
            val centerX = ((ap.channel - minCh) / chRange) * w
            val halfWidth = (2.1f / chRange) * w
            val path = Path().apply {
                moveTo(centerX - halfWidth, h)
                quadraticTo(centerX, peakY - (peakY - h) * -0.05f, centerX + halfWidth, h)
            }
            drawPath(path = path, color = color.copy(alpha = 0.2f))
            drawPath(path = path, color = color, style = Stroke(width = if (ap.isConnected) 3.dp.toPx() else 1.8.dp.toPx()))
        }
    }
}

@Composable
private fun ChannelCongestionBars(congestion: List<ChannelCongestion>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        congestion.forEach { ch ->
            val barColor = when {
                ch.congestionScore >= 65 -> NetPulseColors.RoseAlert
                ch.congestionScore >= 35 -> NetPulseColors.AmberWarn
                else -> NetPulseColors.EmeraldGood
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                val frac = (ch.congestionScore / 100f).coerceIn(0.08f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((34f * frac).dp)
                        .background(barColor, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                )
                Text("${ch.channel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
