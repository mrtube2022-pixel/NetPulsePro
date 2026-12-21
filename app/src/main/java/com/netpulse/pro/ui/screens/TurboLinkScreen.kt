package com.netpulse.pro.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.pro.turbolink.TurboDownloadState
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale

@Composable
fun TurboLinkScreen(
    wifiConnected: Boolean,
    cellConnected: Boolean,
    turboState: TurboDownloadState,
    onStartProof: () -> Unit,
    onStartFileDownload: (String) -> Unit,
    onStop: () -> Unit
) {
    val s = LocalAppStrings.current
    var urlInput by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header & Link Readiness
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Bolt, null, tint = NetPulseColors.CyanPrimary)
                    Text(s.turboTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(s.turboSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        containerColor = (if (wifiConnected) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.surfaceVariant).copy(alpha = 0.14f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Wifi, null, tint = if (wifiConnected) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(s.turboWifiStatus, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        StatusBadge(
                            if (wifiConnected) s.turboConnected else s.turboDisconnected,
                            if (wifiConnected) NetPulseColors.EmeraldGood else NetPulseColors.AmberWarn
                        )
                    }
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        containerColor = (if (cellConnected) NetPulseColors.CyanPrimary else MaterialTheme.colorScheme.surfaceVariant).copy(alpha = 0.14f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.SignalCellularAlt, null, tint = if (cellConnected) NetPulseColors.CyanPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(s.turboCellularStatus, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        StatusBadge(
                            if (cellConnected) s.turboConnected else s.turboDisconnected,
                            if (cellConnected) NetPulseColors.CyanPrimary else NetPulseColors.AmberWarn
                        )
                    }
                }
            }
        }

        // Built-in 20 MB Dual-Link Proof Test
        item {
            GlassCard {
                Text(s.turboProofTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(s.turboProofDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (turboState.isRunning) {
                    OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text(s.stop) }
                } else {
                    Button(onClick = onStartProof, modifier = Modifier.fillMaxWidth()) { Text(s.turboProofBtn) }
                }
            }
        }

        // Live Dual-Link Progress Breakdown
        if (turboState.isRunning || turboState.completed || turboState.errorMessage != null) {
            item {
                GlassCard {
                    if (turboState.statusText.isNotBlank()) {
                        StatusBadge(turboState.statusText, NetPulseColors.CyanPrimary)
                    }
                    LinearProgressIndicator(
                        progress = { turboState.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "Wi-Fi",
                            value = String.format(Locale.US, "%.1f M", turboState.wifiMbps),
                            accent = NetPulseColors.EmeraldGood,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "4G/5G",
                            value = String.format(Locale.US, "%.1f M", turboState.cellularMbps),
                            accent = NetPulseColors.CyanPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MetricTile(
                            label = "Total",
                            value = String.format(Locale.US, "%.1f M", turboState.totalMbps),
                            accent = NetPulseColors.VioletAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val totalMb = turboState.totalBytes / (1024.0 * 1024.0)
                    val doneMb = turboState.downloadedBytes / (1024.0 * 1024.0)
                    val wifiMb = turboState.wifiBytes / (1024.0 * 1024.0)
                    val cellMb = turboState.cellularBytes / (1024.0 * 1024.0)
                    Text(
                        String.format(Locale.US, "%.2f / %.2f MB (Wi-Fi: %.2f MB • Cell: %.2f MB)", doneMb, totalMb, wifiMb, cellMb),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    turboState.savedFilePath?.let { path ->
                        Text("${s.turboSavedTo} $path", style = MaterialTheme.typography.labelMedium, color = NetPulseColors.EmeraldGood)
                    }
                    turboState.errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodyMedium, color = NetPulseColors.RoseAlert)
                    }
                }
            }
        }

        // Direct HTTPS File Turbo Downloader
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CloudDownload, null, tint = NetPulseColors.EmeraldGood)
                    Text(s.turboFileTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it; urlError = false },
                    placeholder = { Text(s.turboUrlHint) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (urlError) {
                    Text(s.turboHttpsOnlyErr, style = MaterialTheme.typography.bodyMedium, color = NetPulseColors.RoseAlert)
                }
                Button(
                    onClick = {
                        val trimmed = urlInput.trim()
                        if (trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > 10) {
                            urlError = false
                            onStartFileDownload(trimmed)
                        } else {
                            urlError = true
                        }
                    },
                    enabled = !turboState.isRunning,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(s.turboDownloadBtn)
                }
            }
        }
    }
}
