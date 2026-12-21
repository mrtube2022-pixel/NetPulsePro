package com.netpulse.pro.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Room
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.HomeSignalMapAnalyzer
import com.netpulse.pro.signal.SignalSpot
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.ui.SimpleVerdictFormatter
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.components.scoreColor
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeSignalMapScreen(
    cellular: CellularSnapshot,
    wifi: WifiSnapshot,
    spots: List<SignalSpot>,
    sonarEnabled: Boolean,
    showWifiInitially: Boolean,
    onToggleSonar: (Boolean, Boolean) -> Unit,
    onRefreshWifi: () -> Unit,
    onSaveSpot: (label: String, isWifi: Boolean, mapX: Float, mapY: Float) -> Unit,
    onDeleteSpot: (String) -> Unit,
    onClearSpots: (Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    val isFa = s.language == AppLanguage.FA

    var showWifi by remember(showWifiInitially) { mutableStateOf(showWifiInitially) }
    var selectedX by remember { mutableFloatStateOf(0.50f) }
    var selectedY by remember { mutableFloatStateOf(0.42f) }
    var labelInput by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }

    val activeScore = if (showWifi) wifi.analysis.score else cellular.quality.score
    val activeWord = SimpleVerdictFormatter.signalLabel(activeScore, isFa)
    val insight = remember(spots, showWifi) { HomeSignalMapAnalyzer.analyze(spots, showWifi) }
    val presets = HomeSignalMapAnalyzer.roomPresets

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(s.homeMapClearAll, fontWeight = FontWeight.Bold) },
            text = { Text(s.homeMapClearConfirm) },
            confirmButton = {
                Button(onClick = {
                    showClearDialog = false
                    onClearSpots(showWifi)
                }) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(s.cancel) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_signal_map_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + SIM / Wi-Fi Switcher
        item {
            GlassCard {
                Text(s.homeMapTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    s.homeMapSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                        label = { Text(s.simpleSimSignal) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = showWifi,
                        onClick = {
                            showWifi = true
                            onRefreshWifi()
                            if (sonarEnabled) onToggleSonar(true, true)
                        },
                        label = { Text(s.simpleWifiSignal) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Live Signal Strip + Audio Guide Switch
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
                        Surface(
                            color = scoreColor(activeScore).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "$activeScore%",
                                color = scoreColor(activeScore),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Column {
                            Text(s.homeMapCurrentReading, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(activeWord, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scoreColor(activeScore))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            null,
                            tint = if (sonarEnabled) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Switch(
                            checked = sonarEnabled,
                            onCheckedChange = { onToggleSonar(it, showWifi) }
                        )
                    }
                }
            }
        }

        // Best-Spot Verdict Banner (shown whenever >= 1 spot is mapped)
        if (insight.bestSpot != null) {
            item {
                val best = insight.bestSpot
                GlassCard(containerColor = NetPulseColors.EmeraldGood.copy(alpha = 0.12f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.EmojiEvents, null, tint = NetPulseColors.EmeraldGood)
                        Text(
                            "${s.bestSpotBadge}: ${best.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = NetPulseColors.EmeraldGood
                        )
                    }
                    Text(
                        if (isFa) insight.verdictFa else insight.verdictEn,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = s.bestSpotBadge,
                            value = "${best.score}%",
                            accent = NetPulseColors.EmeraldGood,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = s.homeMapAverage,
                            value = "${insight.averageScore}%",
                            accent = NetPulseColors.CyanPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Interactive 2D Home Signal Heatmap Canvas
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        s.homeMapTapHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (showWifi) {
                        IconButton(onClick = onRefreshWifi) {
                            Icon(Icons.Rounded.Refresh, contentDescription = s.wifiRefreshScan)
                        }
                    }
                    if (insight.sortedSpots.isNotEmpty()) {
                        IconButton(onClick = { showClearDialog = true }) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = s.homeMapClearAll)
                        }
                    }
                }

                // Legend row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    LegendDot(if (isFa) "عالی" else "Great", NetPulseColors.EmeraldGood)
                    LegendDot(if (isFa) "خوب" else "Good", NetPulseColors.CyanPrimary)
                    LegendDot(if (isFa) "متوسط" else "Fair", NetPulseColors.AmberWarn)
                    LegendDot(if (isFa) "ضعیف" else "Weak", NetPulseColors.RoseAlert)
                }

                HomeFloorHeatmapCanvas(
                    spots = insight.sortedSpots,
                    bestSpotId = insight.bestSpot?.id,
                    selectedX = selectedX,
                    selectedY = selectedY,
                    onTapMap = { x, y ->
                        selectedX = x
                        selectedY = y
                    }
                )

                if (insight.sortedSpots.isEmpty()) {
                    Text(
                        s.homeMapStepGuide,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Quick Room Preset Chips (1-tap selection!)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        val roomName = if (isFa) preset.labelFa else preset.labelEn
                        val isSelected = labelInput == roomName
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                labelInput = roomName
                                selectedX = preset.defaultX
                                selectedY = preset.defaultY
                            },
                            label = { Text(roomName, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                // Custom Label + Save Button
                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it },
                    placeholder = { Text(s.spotLabelHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val fallbackLabel = if (isFa) "نقطه ${insight.sortedSpots.size + 1}" else "Spot ${insight.sortedSpots.size + 1}"
                        onSaveSpot(labelInput.ifBlank { fallbackLabel }, showWifi, selectedX, selectedY)
                        labelInput = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AddLocationAlt, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("${s.homeMapSaveHere} ($activeScore%)")
                }
            }
        }

        // Ranked Room Comparison List
        if (insight.sortedSpots.isNotEmpty()) {
            item {
                Text(
                    s.homeMapRankedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(insight.sortedSpots.size, key = { insight.sortedSpots[it].id }) { idx ->
                val spot = insight.sortedSpots[idx]
                val isBest = spot.id == insight.bestSpot?.id
                val color = scoreColor(spot.score)
                val word = SimpleVerdictFormatter.signalLabel(spot.score, isFa)

                GlassCard(
                    containerColor = if (isBest) NetPulseColors.EmeraldGood.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "#${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = color
                                )
                                Text(spot.label, fontWeight = FontWeight.Bold)
                                if (isBest) {
                                    StatusBadge(s.bestSpotBadge, NetPulseColors.EmeraldGood)
                                }
                            }
                            LinearProgressIndicator(
                                progress = { (spot.score / 100f).coerceIn(0f, 1f) },
                                color = color,
                                trackColor = color.copy(alpha = 0.15f),
                                modifier = Modifier.fillMaxWidth().height(7.dp)
                            )
                            Text(
                                "${spot.score}% • $word",
                                style = MaterialTheme.typography.labelMedium,
                                color = color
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

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HomeFloorHeatmapCanvas(
    spots: List<SignalSpot>,
    bestSpotId: String?,
    selectedX: Float,
    selectedY: Float,
    onTapMap: (Float, Float) -> Unit
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val nx = (offset.x / size.width.toFloat()).coerceIn(0.08f, 0.92f)
                    val ny = (offset.y / size.height.toFloat()).coerceIn(0.10f, 0.90f)
                    onTapMap(nx, ny)
                }
            }
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        // Heatmap radial gradients & architectural room grid
        Canvas(modifier = Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            // Subtle floor-plan grid lines (3x3 rooms feel)
            listOf(0.33f, 0.66f).forEach { frac ->
                drawLine(
                    color = gridColor,
                    start = Offset(size.width * frac, 0f),
                    end = Offset(size.width * frac, size.height),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
                drawLine(
                    color = gridColor,
                    start = Offset(0f, size.height * frac),
                    end = Offset(size.width, size.height * frac),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
            }

            // Soft glowing heatmap halos around each saved spot
            spots.forEachIndexed { idx, spot ->
                val (nx, ny) = HomeSignalMapAnalyzer.effectivePosition(spot, idx)
                val center = Offset(nx * size.width, ny * size.height)
                val radius = (size.minDimension * (0.28f + (spot.score / 100f) * 0.14f))
                val c = scoreColor(spot.score)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c.copy(alpha = 0.52f), c.copy(alpha = 0.16f), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }

            // Selected target crosshair ring
            val selCenter = Offset(selectedX * size.width, selectedY * size.height)
            drawCircle(
                color = NetPulseColors.CyanPrimary.copy(alpha = 0.22f),
                radius = 22.dp.toPx(),
                center = selCenter
            )
            drawCircle(
                color = NetPulseColors.CyanPrimary,
                radius = 7.dp.toPx(),
                center = selCenter
            )
        }

        // Crisp Compose pill overlays (proper RTL Persian shaping!)
        spots.forEachIndexed { idx, spot ->
            val (nx, ny) = HomeSignalMapAnalyzer.effectivePosition(spot, idx)
            val isBest = spot.id == bestSpotId
            val c = scoreColor(spot.score)
            val offsetX = (nx * widthPx).roundToInt() - 46
            val offsetY = (ny * heightPx).roundToInt() - 18

            Surface(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = offsetX.coerceIn(6, (widthPx.roundToInt() - 110).coerceAtLeast(6)),
                            y = offsetY.coerceIn(6, (heightPx.roundToInt() - 44).coerceAtLeast(6))
                        )
                    }
                    .clickable {
                        onTapMap(nx, ny)
                    },
                color = if (isBest) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shape = RoundedCornerShape(10.dp),
                shadowElevation = if (isBest) 5.dp else 2.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (isBest) {
                        Icon(
                            Icons.Rounded.EmojiEvents,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    } else {
                        Box(Modifier.size(7.dp).background(c, CircleShape))
                    }
                    Text(
                        text = "${spot.label} ${spot.score}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isBest) Color.White else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Target pin badge hint
        val selPxX = (selectedX * widthPx).roundToInt() - 12
        val selPxY = (selectedY * heightPx).roundToInt() - 34
        Icon(
            imageVector = Icons.Rounded.Room,
            contentDescription = null,
            tint = NetPulseColors.CyanBright,
            modifier = Modifier
                .size(26.dp)
                .offset {
                    IntOffset(
                        x = selPxX.coerceIn(0, (widthPx.roundToInt() - 28).coerceAtLeast(0)),
                        y = selPxY.coerceIn(0, (heightPx.roundToInt() - 28).coerceAtLeast(0))
                    )
                }
        )
    }
}
