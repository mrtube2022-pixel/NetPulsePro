package com.netpulse.pro.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.unit.dp
import com.netpulse.pro.data.UserPreferences
import com.netpulse.pro.dns.DnsBenchmarkResult
import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.DnsCategory
import com.netpulse.pro.dns.DnsResolverProfile
import com.netpulse.pro.dns.SmartDnsStats
import com.netpulse.pro.signal.RadioModeHelper
import com.netpulse.pro.ui.components.GlassCard
import com.netpulse.pro.ui.components.MetricTile
import com.netpulse.pro.ui.components.StatusBadge
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.theme.NetPulseColors
import java.util.Locale

@Composable
fun SmartDnsScreen(
    prefs: UserPreferences,
    stats: SmartDnsStats,
    benchmarkResults: Map<String, DnsBenchmarkResult>,
    isBenchmarking: Boolean,
    onToggleSmartDns: (Boolean) -> Unit,
    onToggleFastestIp: (Boolean) -> Unit,
    onToggleResolver: (String) -> Unit,
    onToggleRegional: (Boolean) -> Unit,
    onRunBenchmark: () -> Unit,
    onAddCustomDns: (String, String, String) -> Boolean,
    onDeleteCustomDns: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val ctx = LocalContext.current
    val isFa = s.language == AppLanguage.FA

    var showAddDialog by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customIp by remember { mutableStateOf("") }
    var customDoh by remember { mutableStateOf("") }
    var customErr by remember { mutableStateOf(false) }

    val catalog = remember(prefs.customResolvers, prefs.showRegionalPresets) {
        DnsCatalog.visibleCatalog(prefs.customResolvers, prefs.showRegionalPresets)
    }
    val maxLatency = remember(benchmarkResults) {
        benchmarkResults.values.filter { !it.failed }.maxOfOrNull { it.avgLatencyMs }?.coerceAtLeast(10.0) ?: 100.0
    }
    val bestDotHost = remember(catalog, benchmarkResults) {
        val best = benchmarkResults.values.filter { !it.failed }.minByOrNull { it.avgLatencyMs }
        val profile = catalog.firstOrNull { it.id == best?.resolverId && !it.dotHostname.isNullOrBlank() }
        profile?.dotHostname ?: "1dot1dot1dot1.cloudflare-dns.com"
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(s.dnsAddCustom, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it; customErr = false },
                        label = { Text(s.dnsCustomNameHint) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customIp,
                        onValueChange = { customIp = it; customErr = false },
                        label = { Text(s.dnsCustomIpHint) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = customDoh,
                        onValueChange = { customDoh = it; customErr = false },
                        label = { Text(s.dnsCustomDohHint) },
                        singleLine = true
                    )
                    if (customErr) {
                        Text(s.dnsCustomInvalid, color = NetPulseColors.RoseAlert, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val ok = onAddCustomDns(customName, customIp, customDoh)
                    if (ok) {
                        customName = ""
                        customIp = ""
                        customDoh = ""
                        customErr = false
                        showAddDialog = false
                    } else {
                        customErr = true
                    }
                }) { Text(s.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(s.cancel) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // SmartDNS Master Card
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.dnsHeroTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        StatusBadge(s.dnsHeroBadge, NetPulseColors.EmeraldGood)
                    }
                    Switch(checked = stats.isRunning, onCheckedChange = onToggleSmartDns)
                }
                Text(s.dnsHeroDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(s.dnsQueriesLabel, "${stats.totalQueries}", NetPulseColors.CyanPrimary, Modifier.weight(1f))
                    MetricTile(s.dnsCacheHitsLabel, "${stats.cacheHitPercent}%", NetPulseColors.EmeraldGood, Modifier.weight(1f))
                    MetricTile(s.dnsAvgMsLabel, String.format(Locale.US, "%.0f ms", stats.avgResolutionMs), NetPulseColors.VioletAccent, Modifier.weight(1f))
                }

                if (stats.isRunning) {
                    Text(
                        "Domestic direct: ${stats.domesticQueries} • Failover saves: ${stats.failoverSaves} • Last: ${stats.lastDomain} → ${stats.lastResolvedIp}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.dnsFastestIpProbe, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(s.dnsFastestIpProbeDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.fastestIpProbingEnabled, onCheckedChange = onToggleFastestIp)
                }
            }
        }

        // Native Private DNS (Zero-VPN mode)
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Lock, null, tint = NetPulseColors.EmeraldGood)
                    Text(s.privateDnsTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(s.privateDnsDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(bestDotHost, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("Private DNS", bestDotHost))
                        Toast.makeText(ctx, s.copied, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = s.copy)
                    }
                }
                OutlinedButton(
                    onClick = { RadioModeHelper.openPrivateDnsSettings(ctx) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(s.privateDnsOpenBtn)
                }
            }
        }

        // Benchmarker Header
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, null, tint = NetPulseColors.CyanPrimary)
                        Text(s.dnsBenchmarkTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = s.dnsAddCustom)
                    }
                }
                Button(
                    onClick = onRunBenchmark,
                    enabled = !isBenchmarking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isBenchmarking) s.dnsBenchmarkRunning else s.dnsBenchmarkRun)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(s.dnsShowRegionalToggle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(s.dnsShowRegionalDesc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = prefs.showRegionalPresets, onCheckedChange = onToggleRegional)
                }
            }
        }

        // Resolver Rows
        items(catalog, key = { it.id }) { profile ->
            ResolverCard(
                profile = profile,
                selected = profile.id in prefs.activeResolverIds,
                result = benchmarkResults[profile.id],
                maxLatency = maxLatency,
                isFa = isFa,
                onToggle = { onToggleResolver(profile.id) },
                onDelete = if (profile.category == DnsCategory.CUSTOM) {
                    { onDeleteCustomDns(profile.id) }
                } else null
            )
        }
    }
}

@Composable
private fun ResolverCard(
    profile: DnsResolverProfile,
    selected: Boolean,
    result: DnsBenchmarkResult?,
    maxLatency: Double,
    isFa: Boolean,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val s = LocalAppStrings.current
    val badgeColor = when {
        profile.category == DnsCategory.CUSTOM -> NetPulseColors.VioletAccent
        profile.isEncrypted -> NetPulseColors.EmeraldGood
        else -> NetPulseColors.AmberWarn
    }
    val badgeText = when {
        profile.category == DnsCategory.CUSTOM -> s.dnsCustomBadge
        profile.isEncrypted -> s.dnsEncryptedBadge
        else -> s.dnsRegionalBadge
    }

    GlassCard(modifier = Modifier.clickable(onClick = onToggle)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() })
                Spacer(Modifier.width(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Public, null, tint = badgeColor, modifier = Modifier.height(16.dp))
                        Text(profile.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        StatusBadge(badgeText, badgeColor)
                    }
                    Text(profile.ipv4, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        if (isFa) profile.descriptionFa else profile.descriptionEn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = s.delete)
                }
            }
        }
        if (result != null) {
            if (result.failed) {
                Text("Timeout / Failed", style = MaterialTheme.typography.labelMedium, color = NetPulseColors.RoseAlert)
            } else {
                val frac = (result.avgLatencyMs / maxLatency).toFloat().coerceIn(0.06f, 1f)
                val barColor = when {
                    result.avgLatencyMs < 45 -> NetPulseColors.EmeraldGood
                    result.avgLatencyMs < 110 -> NetPulseColors.CyanPrimary
                    else -> NetPulseColors.AmberWarn
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .background(barColor.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac)
                                .height(8.dp)
                                .background(barColor, RoundedCornerShape(4.dp))
                        )
                    }
                    Text(
                        String.format(Locale.US, "%.0f ms", result.avgLatencyMs),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = barColor
                    )
                }
            }
        }
    }
}
