package com.netpulse.pro.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.netpulse.pro.data.PreferencesStore
import com.netpulse.pro.data.UserPreferences
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.diagnostics.PathMtuProber
import com.netpulse.pro.diagnostics.PathMtuResult
import com.netpulse.pro.diagnostics.SpeedTestEngine
import com.netpulse.pro.diagnostics.SpeedTestState
import com.netpulse.pro.dns.DnsBenchmarker
import com.netpulse.pro.dns.DnsBenchmarkResult
import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.SmartDnsEngine
import com.netpulse.pro.dns.SmartDnsStats
import com.netpulse.pro.monitor.BandwidthHogAnalyzer
import com.netpulse.pro.monitor.BandwidthHogReport
import com.netpulse.pro.monitor.LiveMonitorService
import com.netpulse.pro.monitor.TrafficRateMonitor
import com.netpulse.pro.monitor.TrafficRateSnapshot
import com.netpulse.pro.signal.AudioSonarEngine
import com.netpulse.pro.signal.CellularMonitor
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.SignalSpot
import com.netpulse.pro.signal.WifiMonitor
import com.netpulse.pro.signal.WifiSnapshot
import com.netpulse.pro.turbolink.DualLinkDownloadService
import com.netpulse.pro.turbolink.TurboDownloadState
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class NetPulseViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context = app.applicationContext
    private val prefsStore = PreferencesStore(ctx)
    val cellularMonitor = CellularMonitor(ctx)
    val wifiMonitor = WifiMonitor(ctx)
    private val trafficMonitor = TrafficRateMonitor()
    private val audioSonar = AudioSonarEngine()
    private val dnsBenchmarker = DnsBenchmarker()
    private val speedTestEngine = SpeedTestEngine()

    val preferences: StateFlow<UserPreferences> = prefsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val cellular: StateFlow<CellularSnapshot> = cellularMonitor.snapshot
    val wifi: StateFlow<WifiSnapshot> = wifiMonitor.snapshot
    val traffic: StateFlow<TrafficRateSnapshot> = trafficMonitor.snapshot
    val smartDnsStats: StateFlow<SmartDnsStats> = SmartDnsEngine.shared.stats
    val liveMonitorRunning: StateFlow<Boolean> = LiveMonitorService.isRunning
    val speedTest: StateFlow<SpeedTestState> = speedTestEngine.state
    val turboState: StateFlow<TurboDownloadState> = DualLinkDownloadService.state

    private val _sonarEnabled = MutableStateFlow(false)
    val sonarEnabled: StateFlow<Boolean> = _sonarEnabled.asStateFlow()

    private val _sonarTargetWifi = MutableStateFlow(false)
    val sonarTargetWifi: StateFlow<Boolean> = _sonarTargetWifi.asStateFlow()

    private val _benchmarkResults = MutableStateFlow<Map<String, DnsBenchmarkResult>>(emptyMap())
    val benchmarkResults: StateFlow<Map<String, DnsBenchmarkResult>> = _benchmarkResults.asStateFlow()

    private val _dnsBenchmarking = MutableStateFlow(false)
    val dnsBenchmarking: StateFlow<Boolean> = _dnsBenchmarking.asStateFlow()

    private val _pathMtu = MutableStateFlow<PathMtuResult?>(null)
    val pathMtu: StateFlow<PathMtuResult?> = _pathMtu.asStateFlow()

    private val _mtuProbing = MutableStateFlow(false)
    val mtuProbing: StateFlow<Boolean> = _mtuProbing.asStateFlow()

    private val _hogReport = MutableStateFlow(BandwidthHogReport(false, emptyList()))
    val hogReport: StateFlow<BandwidthHogReport> = _hogReport.asStateFlow()

    private val _wifiConnected = MutableStateFlow(false)
    val wifiConnected: StateFlow<Boolean> = _wifiConnected.asStateFlow()

    private val _cellConnected = MutableStateFlow(false)
    val cellConnected: StateFlow<Boolean> = _cellConnected.asStateFlow()

    private val _quickOptimizing = MutableStateFlow(false)
    val quickOptimizing: StateFlow<Boolean> = _quickOptimizing.asStateFlow()

    private var pollingJob: Job? = null
    private var speedTestJob: Job? = null

    init {
        viewModelScope.launch {
            preferences.collectLatest { p ->
                val visible = DnsCatalog.visibleCatalog(p.customResolvers, p.showRegionalPresets)
                val active = visible.filter { it.id in p.activeResolverIds }
                    .ifEmpty { DnsCatalog.builtInResolvers.filter { it.enabledByDefault } }
                SmartDnsEngine.shared.configure(active, p.fastestIpProbingEnabled, p.domesticSafeMode)
            }
        }
        startMonitoring()
        refreshBandwidthHogs()
    }

    fun startMonitoring() {
        cellularMonitor.start()
        if (pollingJob?.isActive == true) return
        pollingJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                trafficMonitor.sample()
                if (tick % 2 == 0) {
                    cellularMonitor.refresh()
                    wifiMonitor.refresh()
                    updateConnectivityBadges()
                }
                if (tick % 6 == 0) {
                    val sysDns = com.netpulse.pro.dns.SystemDnsDetector.detectSystemIpv4Dns(ctx)
                    if (sysDns.isNotEmpty()) {
                        SmartDnsEngine.shared.updateSystemDns(sysDns, resetCircuitBreakers = false)
                    }
                }
                if (_sonarEnabled.value) {
                    val targetScore = if (_sonarTargetWifi.value) {
                        wifi.value.analysis.score
                    } else {
                        cellular.value.quality.score
                    }
                    audioSonar.updateScore(targetScore)
                }
                tick++
                delay(1000)
            }
        }
    }

    fun onPermissionsChanged() {
        cellularMonitor.start()
        cellularMonitor.refresh()
        wifiMonitor.triggerActiveScan()
        refreshBandwidthHogs()
    }

    private fun updateConnectivityBadges() {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val allNets = @Suppress("DEPRECATION") cm.allNetworks
        var hasWifi = false
        var hasCell = false
        for (net in allNets) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) hasWifi = true
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) hasCell = true
        }
        _wifiConnected.value = hasWifi || wifi.value.isConnected
        _cellConnected.value = hasCell
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsStore.setLanguage(language) }
    }

    fun setProMode(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setProMode(enabled) }
    }

    fun setDomesticSafeMode(enabled: Boolean) {
        SmartDnsEngine.shared.domesticSafeMode = enabled
        viewModelScope.launch { prefsStore.setDomesticSafeMode(enabled) }
    }

    /**
     * Quick 1-tap optimization for Simple Mode: refreshes cellular & Wi-Fi readings
     * and benchmarks global encrypted resolvers to automatically select the top 3 fastest.
     */
    fun runQuickAutoOptimize() {
        if (_quickOptimizing.value) return
        _quickOptimizing.value = true
        cellularMonitor.refresh()
        wifiMonitor.triggerActiveScan()
        viewModelScope.launch {
            try {
                val safeGlobals = com.netpulse.pro.dns.DnsCatalog.builtInResolvers.filter {
                    it.category == com.netpulse.pro.dns.DnsCategory.GLOBAL_ENCRYPTED
                }
                val collected = mutableListOf<DnsBenchmarkResult>()
                dnsBenchmarker.benchmarkAll(safeGlobals).collect { res ->
                    collected.add(res)
                    _benchmarkResults.value = _benchmarkResults.value + (res.resolverId to res)
                }
                val top3 = collected
                    .filter { !it.failed }
                    .sortedBy { it.avgLatencyMs }
                    .take(3)
                    .map { it.resolverId }
                    .toSet()
                if (top3.isNotEmpty()) {
                    prefsStore.setActiveResolvers(top3)
                }
            } finally {
                _quickOptimizing.value = false
            }
        }
    }

    fun cycleTheme() {
        viewModelScope.launch {
            val next = when (preferences.value.themeMode) {
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.DARK
                ThemeMode.SYSTEM -> ThemeMode.LIGHT
            }
            prefsStore.setThemeMode(next)
        }
    }

    fun toggleSonar(enabled: Boolean, targetWifi: Boolean) {
        _sonarTargetWifi.value = targetWifi
        _sonarEnabled.value = enabled
        if (enabled) {
            val score = if (targetWifi) wifi.value.analysis.score else cellular.value.quality.score
            audioSonar.updateScore(score)
            audioSonar.start(viewModelScope)
        } else {
            audioSonar.stop()
        }
    }

    fun stopSonarIfLeaving() {
        if (_sonarEnabled.value) {
            _sonarEnabled.value = false
            audioSonar.stop()
        }
    }

    fun refreshWifiScan() {
        wifiMonitor.triggerActiveScan()
    }

    fun logCurrentSpot(
        label: String,
        isWifi: Boolean,
        mapX: Float? = null,
        mapY: Float? = null
    ) {
        val clean = label.trim().ifBlank { if (isWifi) "Wi-Fi Spot" else "Room Spot" }
        val safeX = mapX?.takeIf { it.isFinite() }?.coerceIn(0.08f, 0.92f)
        val safeY = mapY?.takeIf { it.isFinite() }?.coerceIn(0.10f, 0.90f)
        val spot = if (isWifi) {
            val w = wifi.value
            SignalSpot(
                id = UUID.randomUUID().toString(),
                label = clean,
                timestampMs = System.currentTimeMillis(),
                type = "WIFI",
                primaryDbm = w.rssiDbm ?: -100,
                secondaryMetric = w.txLinkSpeedMbps,
                bandOrChannel = if (w.channel > 0) "Ch ${w.channel}" else "—",
                score = w.analysis.score,
                mapX = safeX,
                mapY = safeY
            )
        } else {
            val c = cellular.value
            SignalSpot(
                id = UUID.randomUUID().toString(),
                label = clean,
                timestampMs = System.currentTimeMillis(),
                type = "CELLULAR",
                primaryDbm = c.rsrpDbm ?: -120,
                secondaryMetric = c.sinrDb,
                bandOrChannel = "${c.networkType} ${c.bandName.substringBefore(' ')}",
                score = c.quality.score,
                mapX = safeX,
                mapY = safeY
            )
        }
        viewModelScope.launch { prefsStore.addSignalSpot(spot) }
    }

    fun deleteSpot(id: String) {
        viewModelScope.launch { prefsStore.deleteSignalSpot(id) }
    }

    fun clearSpots(isWifi: Boolean) {
        val type = if (isWifi) "WIFI" else "CELLULAR"
        viewModelScope.launch { prefsStore.clearSignalSpots(type) }
    }

    fun toggleResolverSelection(id: String) {
        viewModelScope.launch {
            val current = preferences.value.activeResolverIds
            val updated = if (id in current) {
                (current - id).ifEmpty { current }
            } else {
                (current + id).take(3).toSet().let {
                    if (current.size >= 3) (current.drop(1) + id).toSet() else current + id
                }
            }
            prefsStore.setActiveResolvers(updated)
        }
    }

    fun setShowRegionalPresets(show: Boolean) {
        viewModelScope.launch { prefsStore.setShowRegionalPresets(show) }
    }

    fun setFastestIpProbing(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setFastestIpProbing(enabled) }
    }

    fun addCustomDns(name: String, ipv4: String, dohUrl: String): Boolean {
        val profile = DnsCatalog.buildCustomResolver(name, ipv4, dohUrl) ?: return false
        viewModelScope.launch { prefsStore.addCustomResolver(profile) }
        return true
    }

    fun removeCustomDns(id: String) {
        viewModelScope.launch { prefsStore.removeCustomResolver(id) }
    }

    fun runDnsBenchmark() {
        if (_dnsBenchmarking.value) return
        val p = preferences.value
        val list = DnsCatalog.visibleCatalog(p.customResolvers, p.showRegionalPresets)
        _dnsBenchmarking.value = true
        _benchmarkResults.value = emptyMap()
        viewModelScope.launch {
            try {
                dnsBenchmarker.benchmarkAll(list).collect { res ->
                    _benchmarkResults.value = _benchmarkResults.value + (res.resolverId to res)
                }
            } finally {
                _dnsBenchmarking.value = false
            }
        }
    }

    fun toggleLiveNotification(enable: Boolean) {
        if (enable) LiveMonitorService.start(ctx) else LiveMonitorService.stop(ctx)
    }

    fun runSpeedTest(tag: BenchmarkTag) {
        speedTestJob?.cancel()
        speedTestJob = viewModelScope.launch {
            val netSummary = if (wifi.value.isConnected) {
                "Wi-Fi ${wifi.value.frequencyMhz ?: 0}MHz"
            } else {
                "${cellular.value.networkType} ${cellular.value.bandName.substringBefore(' ')}"
            }
            val record = speedTestEngine.runTest(
                tag = tag,
                networkSummary = netSummary,
                rsrpDbm = cellular.value.rsrpDbm,
                sinrDb = cellular.value.sinrDb,
                smartDnsActive = smartDnsStats.value.isRunning
            )
            if (record != null) {
                prefsStore.addBenchmarkRecord(record)
            }
        }
    }

    fun cancelSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
    }

    fun clearBenchmarkHistory() {
        viewModelScope.launch { prefsStore.clearBenchmarkHistory() }
    }

    fun runPathMtuProbe() {
        if (_mtuProbing.value) return
        _mtuProbing.value = true
        viewModelScope.launch {
            try {
                _pathMtu.value = PathMtuProber.discover()
            } finally {
                _mtuProbing.value = false
            }
        }
    }

    fun refreshBandwidthHogs() {
        viewModelScope.launch {
            _hogReport.value = BandwidthHogAnalyzer.loadTopAppsLast24h(ctx)
        }
    }

    fun startTurboProof() {
        DualLinkDownloadService.startProof(ctx)
    }

    fun startTurboFileDownload(url: String) {
        DualLinkDownloadService.startFileDownload(ctx, url)
    }

    fun stopTurboDownload() {
        DualLinkDownloadService.stop(ctx)
    }

    fun sendSmartDnsStopIntent() {
        ctx.startService(
            Intent(ctx, com.netpulse.pro.dns.SmartDnsVpnService::class.java).apply {
                action = com.netpulse.pro.dns.SmartDnsVpnService.ACTION_STOP
            }
        )
    }

    override fun onCleared() {
        pollingJob?.cancel()
        speedTestJob?.cancel()
        audioSonar.stop()
        cellularMonitor.stop()
        super.onCleared()
    }
}
