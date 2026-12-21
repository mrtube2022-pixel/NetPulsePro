package com.netpulse.pro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.signal.SignalSpot
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.ui.SimpleVerdictFormatter
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.RadialScoreGauge
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.components.scoreColor
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors

@Composable
fun SimpleSignalFinderScreen(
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

    val activeScore = if (showWifi) wifi.analysis.score else cellular.quality.score
    val labelWord = SimpleVerdictFormatter.signalLabel(activeScore, isFa)
    val bestChannel = if (wifi.frequencyMhz != null && wifi.frequencyMhz >= 5000) {
        wifi.analysis.best5GhzChannel ?: wifi.analysis.best24GhzChannel
    } else {
        wifi.analysis.best24GhzChannel
    }
    val coaching = SimpleVerdictFormatter.signalCoachingTip(
        score = activeScore,
        is3gFallback = cellular.is3gFallback,
        isWifi = showWifi,
        shouldUpgrade5g = wifi.analysis.shouldUpgradeTo5Ghz,
        bestWifiChannel = bestChannel,
        isFa = isFa
    )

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
        // Simple 2-Pill Switcher
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

        // Big Friendly Percentage Ring
        item {
            GlassCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        if (showWifi && wifi.isConnected) wifi.ssid else if (!showWifi) cellular.operatorName else s.simpleWifiSignal,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    RadialScoreGauge(
                        score = activeScore,
                        label = labelWord,
                        valueText = "$activeScore%",
                        size = 186.dp
                    )
                    Text(
                        coaching,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Audio Guide Toggle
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
                            Text(s.simpleAudioGuideTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(s.simpleAudioGuideDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = sonarEnabled, onCheckedChange = { onToggleSonar(it, showWifi) })
                }
            }
        }

        // Tab-Specific Simple Action
        if (!showWifi) {
            item {
                GlassCard {
                    Button(onClick = { showLockWarning = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(s.simpleLock4gBtn)
                    }
                }
            }
        } else {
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
                            Icon(Icons.Rounded.Router, null, tint = NetPulseColors.CyanPrimary)
                            Column {
                                Text(s.simpleWifiChannelCard, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    if (isFa) "کانال $bestChannel کم‌ترین شلوغی را دارد." else "Channel $bestChannel has the least crowding.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onRefreshWifi) {
                            Icon(Icons.Rounded.Refresh, contentDescription = s.wifiRefreshScan)
                        }
                    }
                    if (wifi.analysis.shouldUpgradeTo5Ghz) {
                        StatusBadge(
                            if (isFa) "پیشنهاد: به شبکه 5G وصل شوید" else "Tip: Connect to 5 GHz Wi-Fi",
                            NetPulseColors.EmeraldGood
                        )
                    }
                }
            }
        }

        // Friendly Room Spots Comparison (NO dBm!)
        item {
            val filteredType = if (showWifi) "WIFI" else "CELLULAR"
            val typedSpots = spots.filter { it.type == filteredType }
            val bestSpotId = typedSpots.maxByOrNull { it.score }?.id

            GlassCard {
                Text(s.simpleRoomSpotsTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                    }) { Text(s.save) }
                }

                if (typedSpots.isEmpty()) {
                    Text(s.noSpotsSaved, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    typedSpots.forEach { spot ->
                        val isBest = spot.id == bestSpotId
                        val spotRating = SimpleVerdictFormatter.signalLabel(spot.score, isFa)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isBest) NetPulseColors.EmeraldGood.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isBest) {
                                        Icon(Icons.Rounded.EmojiEvents, null, tint = NetPulseColors.EmeraldGood, modifier = Modifier.size(18.dp))
                                    }
                                    Text(spot.label, fontWeight = FontWeight.Bold)
                                    if (isBest) StatusBadge(s.bestSpotBadge, NetPulseColors.EmeraldGood)
                                }
                                Text(
                                    "${spot.score}% • $spotRating",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scoreColor(spot.score)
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
