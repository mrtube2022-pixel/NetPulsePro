package com.netpulse.pro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netpulse.pro.dns.SmartDnsVpnService
import com.netpulse.pro.monitor.AuditTargetTab
import com.netpulse.pro.ui.NetPulseViewModel
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.i18n.LocalAppStrings
import com.netpulse.pro.ui.i18n.stringsFor
import com.netpulse.pro.ui.screens.DashboardScreen
import com.netpulse.pro.ui.screens.DiagnosticsScreen
import com.netpulse.pro.ui.screens.HomeSignalMapScreen
import com.netpulse.pro.ui.screens.SignalRadarScreen
import com.netpulse.pro.ui.screens.SimpleHomeScreen
import com.netpulse.pro.ui.screens.SimpleSignalFinderScreen
import com.netpulse.pro.ui.screens.SimpleSpeedScreen
import com.netpulse.pro.ui.screens.SmartDnsScreen
import com.netpulse.pro.ui.screens.TurboLinkScreen
import com.netpulse.pro.ui.theme.NetPulseColors
import com.netpulse.pro.ui.theme.NetPulseTheme
import com.netpulse.pro.ui.theme.ThemeMode

class MainActivity : ComponentActivity() {

    private val viewModel: NetPulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NetPulseApp(viewModel = viewModel)
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.stopSonarIfLeaving()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetPulseApp(viewModel: NetPulseViewModel) {
    val ctx = LocalContext.current
    val prefs by viewModel.preferences.collectAsState()
    val cellular by viewModel.cellular.collectAsState()
    val wifi by viewModel.wifi.collectAsState()
    val traffic by viewModel.traffic.collectAsState()
    val dnsStats by viewModel.smartDnsStats.collectAsState()
    val liveRunning by viewModel.liveMonitorRunning.collectAsState()
    val speedState by viewModel.speedTest.collectAsState()
    val turboState by viewModel.turboState.collectAsState()
    val sonarEnabled by viewModel.sonarEnabled.collectAsState()
    val benchResults by viewModel.benchmarkResults.collectAsState()
    val dnsBenchmarking by viewModel.dnsBenchmarking.collectAsState()
    val pathMtu by viewModel.pathMtu.collectAsState()
    val mtuProbing by viewModel.mtuProbing.collectAsState()
    val hogReport by viewModel.hogReport.collectAsState()
    val wifiConnected by viewModel.wifiConnected.collectAsState()
    val cellConnected by viewModel.cellConnected.collectAsState()
    val quickOptimizing by viewModel.quickOptimizing.collectAsState()

    val appStrings = remember(prefs.language) { stringsFor(prefs.language) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var openWifiSubTab by remember { mutableStateOf(false) }
    var showSecurityModal by remember { mutableStateOf(false) }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsChanged()
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val intent = Intent(ctx, SmartDnsVpnService::class.java).apply {
                action = SmartDnsVpnService.ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    val toggleSmartDns: (Boolean) -> Unit = { enable ->
        if (enable) {
            val prep = VpnService.prepare(ctx)
            if (prep != null) {
                vpnLauncher.launch(prep)
            } else {
                val intent = Intent(ctx, SmartDnsVpnService::class.java).apply {
                    action = SmartDnsVpnService.ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }
        } else {
            viewModel.sendSmartDnsStopIntent()
        }
    }

    NetPulseTheme(themeMode = prefs.themeMode) {
        CompositionLocalProvider(
            LocalAppStrings provides appStrings,
            LocalLayoutDirection provides prefs.language.layoutDirection
        ) {
            if (showSecurityModal) {
                AlertDialog(
                    onDismissRequest = { showSecurityModal = false },
                    icon = { Icon(Icons.Rounded.Security, null, tint = NetPulseColors.EmeraldGood) },
                    title = { Text(appStrings.securityTitle, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(appStrings.securitySubtitle, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                            appStrings.securityBullets.forEach { (head, body) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("• $head", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = { showSecurityModal = false }) { Text(appStrings.close) }
                    }
                )
            }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                appStrings.appTitle,
                                fontWeight = FontWeight.ExtraBold
                            )
                        },
                        actions = {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.stopSonarIfLeaving()
                                    selectedTab = 0
                                    viewModel.setProMode(!prefs.proMode)
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(
                                    text = if (prefs.proMode) appStrings.modeSimple else appStrings.modePro,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(
                                onClick = {
                                    val next = if (prefs.language == AppLanguage.FA) AppLanguage.EN else AppLanguage.FA
                                    viewModel.setLanguage(next)
                                }
                            ) {
                                Text(if (prefs.language == AppLanguage.FA) "EN" else "فا", fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { viewModel.cycleTheme() }) {
                                Icon(
                                    imageVector = if (prefs.themeMode == ThemeMode.DARK) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Theme"
                                )
                            }
                            IconButton(onClick = { showSecurityModal = true }) {
                                Icon(Icons.Rounded.Security, contentDescription = appStrings.securityTitle, tint = NetPulseColors.EmeraldGood)
                            }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar {
                        val tabs = if (!prefs.proMode) {
                            listOf(
                                Triple(0, appStrings.simpleTabBoost, Icons.Rounded.RocketLaunch),
                                Triple(1, appStrings.simpleTabHomeMap, Icons.Rounded.Home),
                                Triple(2, appStrings.simpleTabSignal, Icons.Rounded.Radar),
                                Triple(3, appStrings.simpleTabSpeed, Icons.Rounded.Speed)
                            )
                        } else {
                            listOf(
                                Triple(0, appStrings.tabDashboard, Icons.Rounded.Dashboard),
                                Triple(1, appStrings.tabSignal, Icons.Rounded.Radar),
                                Triple(2, appStrings.tabDns, Icons.Rounded.Dns),
                                Triple(3, appStrings.tabSpeed, Icons.Rounded.Speed),
                                Triple(4, appStrings.tabTurbo, Icons.Rounded.Bolt)
                            )
                        }
                        val safeSelected = if (!prefs.proMode && selectedTab > 3) 0 else selectedTab
                        tabs.forEach { (idx, label, icon) ->
                            NavigationBarItem(
                                selected = safeSelected == idx,
                                onClick = {
                                    val oldUsesSonar = if (!prefs.proMode) safeSelected in listOf(1, 2) else safeSelected == 1
                                    val newUsesSonar = if (!prefs.proMode) idx in listOf(1, 2) else idx == 1
                                    if (oldUsesSonar && !newUsesSonar) viewModel.stopSonarIfLeaving()
                                    selectedTab = idx
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (!prefs.proMode) {
                        when (selectedTab) {
                            1 -> HomeSignalMapScreen(
                                cellular = cellular,
                                wifi = wifi,
                                spots = prefs.signalSpots,
                                sonarEnabled = sonarEnabled,
                                showWifiInitially = openWifiSubTab,
                                onToggleSonar = { en, isWifi -> viewModel.toggleSonar(en, isWifi) },
                                onRefreshWifi = { viewModel.refreshWifiScan() },
                                onSaveSpot = { label, isWifi, mapX, mapY ->
                                    viewModel.logCurrentSpot(label, isWifi, mapX, mapY)
                                },
                                onDeleteSpot = { viewModel.deleteSpot(it) },
                                onClearSpots = { viewModel.clearSpots(it) }
                            )
                            2 -> SimpleSignalFinderScreen(
                                cellular = cellular,
                                wifi = wifi,
                                spots = prefs.signalSpots,
                                sonarEnabled = sonarEnabled,
                                showWifiTabInitially = openWifiSubTab,
                                onToggleSonar = { en, isWifi -> viewModel.toggleSonar(en, isWifi) },
                                onRefreshWifi = { viewModel.refreshWifiScan() },
                                onLogSpot = { label, isWifi -> viewModel.logCurrentSpot(label, isWifi) },
                                onDeleteSpot = { viewModel.deleteSpot(it) }
                            )
                            3 -> SimpleSpeedScreen(
                                speedState = speedState,
                                history = prefs.benchmarkHistory,
                                wifiConnected = wifiConnected,
                                cellConnected = cellConnected,
                                turboState = turboState,
                                onRunSpeedTest = { viewModel.runSpeedTest(it) },
                                onCancelSpeedTest = { viewModel.cancelSpeedTest() },
                                onStartTurboProof = { viewModel.startTurboProof() },
                                onStartTurboFileDownload = { viewModel.startTurboFileDownload(it) },
                                onStopTurbo = { viewModel.stopTurboDownload() }
                            )
                            else -> SimpleHomeScreen(
                                cellular = cellular,
                                wifi = wifi,
                                traffic = traffic,
                                dnsStats = dnsStats,
                                domesticSafeMode = prefs.domesticSafeMode,
                                liveMonitorRunning = liveRunning,
                                quickOptimizing = quickOptimizing,
                                history = prefs.benchmarkHistory,
                                hasPermissions = cellular.hasPermission && wifi.hasScanPermission,
                                onRequestPermissions = { permLauncher.launch(requiredPermissions) },
                                onQuickOptimize = { viewModel.runQuickAutoOptimize() },
                                onToggleWebBoost = toggleSmartDns,
                                onToggleDomesticSafe = { viewModel.setDomesticSafeMode(it) },
                                onToggleLiveMonitor = { viewModel.toggleLiveNotification(it) },
                                onOpenHomeMap = { openWifi ->
                                    openWifiSubTab = openWifi
                                    selectedTab = 1
                                },
                                onOpenSignalFinder = { openWifi ->
                                    openWifiSubTab = openWifi
                                    selectedTab = 2
                                },
                                onOpenSpeedTab = { selectedTab = 3 }
                            )
                        }
                    } else {
                        when (selectedTab) {
                            0 -> DashboardScreen(
                                cellular = cellular,
                                wifi = wifi,
                                traffic = traffic,
                                dnsStats = dnsStats,
                                liveMonitorRunning = liveRunning,
                                history = prefs.benchmarkHistory,
                                hasPermissions = cellular.hasPermission && wifi.hasScanPermission,
                                onRequestPermissions = { permLauncher.launch(requiredPermissions) },
                                onToggleSmartDns = toggleSmartDns,
                                onToggleLiveMonitor = { viewModel.toggleLiveNotification(it) },
                                onNavigateAudit = { target ->
                                    when (target) {
                                        AuditTargetTab.SIGNAL_CELLULAR -> {
                                            openWifiSubTab = false; selectedTab = 1
                                        }
                                        AuditTargetTab.SIGNAL_WIFI -> {
                                            openWifiSubTab = true; selectedTab = 1
                                        }
                                        AuditTargetTab.SMART_DNS -> selectedTab = 2
                                        AuditTargetTab.SPEED_TEST -> selectedTab = 3
                                        AuditTargetTab.TURBO_LINK -> selectedTab = 4
                                    }
                                }
                            )
                            1 -> SignalRadarScreen(
                                cellular = cellular,
                                wifi = wifi,
                                spots = prefs.signalSpots,
                                sonarEnabled = sonarEnabled,
                                showWifiTabInitially = openWifiSubTab,
                                onToggleSonar = { en, isWifi -> viewModel.toggleSonar(en, isWifi) },
                                onRefreshWifi = { viewModel.refreshWifiScan() },
                                onLogSpot = { label, isWifi -> viewModel.logCurrentSpot(label, isWifi) },
                                onDeleteSpot = { viewModel.deleteSpot(it) }
                            )
                            2 -> SmartDnsScreen(
                                prefs = prefs,
                                stats = dnsStats,
                                benchmarkResults = benchResults,
                                isBenchmarking = dnsBenchmarking,
                                onToggleSmartDns = toggleSmartDns,
                                onToggleFastestIp = { viewModel.setFastestIpProbing(it) },
                                onToggleResolver = { viewModel.toggleResolverSelection(it) },
                                onToggleRegional = { viewModel.setShowRegionalPresets(it) },
                                onRunBenchmark = { viewModel.runDnsBenchmark() },
                                onAddCustomDns = { n, ip, doh -> viewModel.addCustomDns(n, ip, doh) },
                                onDeleteCustomDns = { viewModel.removeCustomDns(it) }
                            )
                            3 -> DiagnosticsScreen(
                                speedState = speedState,
                                history = prefs.benchmarkHistory,
                                pathMtu = pathMtu,
                                mtuProbing = mtuProbing,
                                hogReport = hogReport,
                                onRunSpeedTest = { viewModel.runSpeedTest(it) },
                                onCancelSpeedTest = { viewModel.cancelSpeedTest() },
                                onClearHistory = { viewModel.clearBenchmarkHistory() },
                                onProbeMtu = { viewModel.runPathMtuProbe() },
                                onRefreshHogs = { viewModel.refreshBandwidthHogs() }
                            )
                            4 -> TurboLinkScreen(
                                wifiConnected = wifiConnected,
                                cellConnected = cellConnected,
                                turboState = turboState,
                                onStartProof = { viewModel.startTurboProof() },
                                onStartFileDownload = { viewModel.startTurboFileDownload(it) },
                                onStop = { viewModel.stopTurboDownload() }
                            )
                        }
                    }
                }
            }
        }
    }
}
