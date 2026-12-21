package com.netpulse.pro.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.diagnostics.SpeedTestPhase
import com.netpulse.pro.diagnostics.SpeedTestState
import com.netpulse.pro.turbolink.TurboDownloadState
import com.netpulse.pro.ui.SimpleVerdictFormatter
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.RadialScoreGauge
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale

@Composable
fun SimpleSpeedScreen(
    speedState: SpeedTestState,
    history: List<BenchmarkRecord>,
    wifiConnected: Boolean,
    cellConnected: Boolean,
    turboState: TurboDownloadState,
    onRunSpeedTest: (BenchmarkTag) -> Unit,
    onCancelSpeedTest: () -> Unit,
    onStartTurboProof: () -> Unit,
    onStartTurboFileDownload: (String) -> Unit,
    onStopTurbo: () -> Unit
) {
    val s = LocalAppStrings.current
    val isFa = s.language == AppLanguage.FA
    val isRunning = speedState.phase in listOf(SpeedTestPhase.PING, SpeedTestPhase.DOWNLOAD, SpeedTestPhase.UPLOAD)

    var showLinkBox by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf(false) }

    val gaugeValue = String.format(Locale.US, "%.1f", speedState.currentMbps)
    val gaugeScore = ((speedState.currentMbps / 80.0) * 100.0).toInt().coerceIn(0, 100)
    val verdict = SimpleVerdictFormatter.speedVerdict(
        downloadMbps = speedState.downloadMbps,
        idlePingMs = speedState.idlePingMs,
        bufferbloatGrade = speedState.bufferbloat?.grade,
        isFa = isFa
    )

    val latestBaseline = history.firstOrNull { it.tag == BenchmarkTag.BASELINE }
    val latestAfter = history.firstOrNull { it.tag == BenchmarkTag.AFTER }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("simple_speed_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Simple Speedometer Card (ONLY Download, Upload, Ping)
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, null, tint = NetPulseColors.CyanPrimary)
                    Text(s.simpleSpeedTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadialScoreGauge(
                        score = if (isRunning || speedState.phase == SpeedTestPhase.DONE) gaugeScore else 0,
                        label = "Mbps",
                        valueText = gaugeValue,
                        size = 176.dp,
                        accentColor = if (speedState.phase == SpeedTestPhase.UPLOAD) NetPulseColors.VioletAccent else NetPulseColors.CyanPrimary
                    )
                    if (isRunning) {
                        LinearProgressIndicator(progress = { speedState.progress }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        when {
                            speedState.phase == SpeedTestPhase.ERROR -> s.speedPhaseError
                            speedState.phase == SpeedTestPhase.PING -> if (isFa) "در حال سنجش سرعت پاسخ..." else "Checking response time..."
                            speedState.phase == SpeedTestPhase.DOWNLOAD -> if (isFa) "در حال سنجش سرعت دانلود..." else "Measuring download speed..."
                            speedState.phase == SpeedTestPhase.UPLOAD -> if (isFa) "در حال سنجش سرعت آپلود..." else "Measuring upload speed..."
                            else -> verdict
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = if (speedState.phase == SpeedTestPhase.ERROR) NetPulseColors.RoseAlert else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(s.download, String.format(Locale.US, "%.1f M", speedState.downloadMbps), NetPulseColors.EmeraldGood, Modifier.weight(1f))
                    MetricTile(s.upload, String.format(Locale.US, "%.1f M", speedState.uploadMbps), NetPulseColors.VioletAccent, Modifier.weight(1f))
                    MetricTile(s.ping, String.format(Locale.US, "%.0f ms", speedState.idlePingMs), NetPulseColors.CyanPrimary, Modifier.weight(1f))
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
                        ) { Text(s.baselineTag) }
                        Button(
                            onClick = { onRunSpeedTest(BenchmarkTag.AFTER) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.afterTag) }
                    }
                }
            }
        }

        // Plain Before vs After Sentence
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

        // Simple Combined Wi-Fi + SIM Turbo Card
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Bolt, null, tint = NetPulseColors.EmeraldGood)
                    Text(s.simpleTurboCardTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(s.simpleTurboCardDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.Wifi, null, tint = if (wifiConnected) NetPulseColors.EmeraldGood else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (wifiConnected) s.turboConnected else s.turboDisconnected, style = MaterialTheme.typography.labelMedium)
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.SignalCellularAlt, null, tint = if (cellConnected) NetPulseColors.CyanPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (cellConnected) s.turboConnected else s.turboDisconnected, style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (turboState.isRunning) {
                    OutlinedButton(onClick = onStopTurbo, modifier = Modifier.fillMaxWidth()) { Text(s.stop) }
                } else {
                    Button(onClick = onStartTurboProof, modifier = Modifier.fillMaxWidth()) { Text(s.simpleTurboProofBtn) }
                }

                if (turboState.isRunning || turboState.completed || turboState.errorMessage != null) {
                    LinearProgressIndicator(progress = { turboState.progress }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(if (isFa) "وای‌فای" else "Wi-Fi", String.format(Locale.US, "%.1f M", turboState.wifiMbps), NetPulseColors.EmeraldGood, Modifier.weight(1f))
                        MetricTile(if (isFa) "سیم‌کارت" else "SIM", String.format(Locale.US, "%.1f M", turboState.cellularMbps), NetPulseColors.CyanPrimary, Modifier.weight(1f))
                        MetricTile(if (isFa) "مجموع" else "Total", String.format(Locale.US, "%.1f M", turboState.totalMbps), NetPulseColors.VioletAccent, Modifier.weight(1f))
                    }
                    turboState.savedFilePath?.let { path ->
                        StatusBadge("${s.turboSavedTo} $path", NetPulseColors.EmeraldGood)
                    }
                    turboState.errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodyMedium, color = NetPulseColors.RoseAlert)
                    }
                }

                TextButton(onClick = { showLinkBox = !showLinkBox }) {
                    Icon(if (showLinkBox) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    Text(s.simpleTurboFileToggle)
                }

                AnimatedVisibility(visible = showLinkBox) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                    onStartTurboFileDownload(trimmed)
                                } else {
                                    urlError = true
                                }
                            },
                            enabled = !turboState.isRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(s.turboDownloadBtn) }
                    }
                }
            }
        }
    }
}
