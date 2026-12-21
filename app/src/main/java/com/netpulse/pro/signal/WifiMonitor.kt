package com.netpulse.pro.signal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WifiSnapshot(
    val isConnected: Boolean = false,
    val hasScanPermission: Boolean = false,
    val ssid: String = "—",
    val bssid: String = "",
    val rssiDbm: Int? = null,
    val frequencyMhz: Int? = null,
    val channel: Int = 0,
    val txLinkSpeedMbps: Int? = null,
    val rxLinkSpeedMbps: Int? = null,
    val wifiStandardLabel: String = "—",
    val scannedAps: List<ScannedWifiAp> = emptyList(),
    val analysis: WifiAnalysisResult = WifiChannelAnalyzer.analyze(emptyList(), null, null, null),
    val rssiHistory: List<Int> = emptyList(),
    val lastUpdatedMs: Long = 0L
)

class WifiMonitor(private val context: Context) {

    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _snapshot = MutableStateFlow(WifiSnapshot())
    val snapshot: StateFlow<WifiSnapshot> = _snapshot.asStateFlow()

    fun hasScanPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    fun triggerActiveScan() {
        if (!hasScanPermission()) return
        runCatching { wifiManager.startScan() }
        refresh()
    }

    @Suppress("DEPRECATION")
    fun refresh() {
        val caps = connectivityManager.activeNetwork?.let {
            connectivityManager.getNetworkCapabilities(it)
        }
        val wifiActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            (wifiManager.connectionInfo?.networkId ?: -1) != -1

        val info = runCatching { wifiManager.connectionInfo }.getOrNull()
        val hasPerm = hasScanPermission()

        val connectedSsid = info?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: "—"
        val connectedBssid = info?.bssid.orEmpty()
        val rssi = info?.rssi?.takeIf { wifiActive && it in -126..-1 }
        val freq = info?.frequency?.takeIf { wifiActive && it > 2000 }
        val channel = freq?.let { WifiChannelAnalyzer.frequencyToChannel(it) } ?: 0

        val txSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info?.txLinkSpeedMbps?.takeIf { wifiActive && it > 0 }
        } else {
            info?.linkSpeed?.takeIf { wifiActive && it > 0 }
        }
        val rxSpeed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info?.rxLinkSpeedMbps?.takeIf { wifiActive && it > 0 }
        } else {
            info?.linkSpeed?.takeIf { wifiActive && it > 0 }
        }

        val standardLabel = resolveWifiStandard(info)

        val scanned = if (hasPerm) {
            try {
                wifiManager.scanResults.orEmpty().mapNotNull { sr ->
                    mapScanResult(sr, connectedBssid)
                }.sortedByDescending { it.rssiDbm }
            } catch (_: SecurityException) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val analysis = WifiChannelAnalyzer.analyze(
            aps = scanned,
            connectedSsid = connectedSsid.takeIf { it != "—" },
            connectedFreqMhz = freq,
            connectedRssiDbm = rssi
        )

        val prev = _snapshot.value
        val newHistory = if (rssi != null) (prev.rssiHistory + rssi).takeLast(60) else prev.rssiHistory

        _snapshot.value = WifiSnapshot(
            isConnected = wifiActive && rssi != null,
            hasScanPermission = hasPerm,
            ssid = connectedSsid,
            bssid = connectedBssid,
            rssiDbm = rssi,
            frequencyMhz = freq,
            channel = channel,
            txLinkSpeedMbps = txSpeed,
            rxLinkSpeedMbps = rxSpeed,
            wifiStandardLabel = standardLabel,
            scannedAps = scanned,
            analysis = analysis,
            rssiHistory = newHistory,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun mapScanResult(sr: ScanResult, connectedBssid: String): ScannedWifiAp? {
        val freq = sr.frequency
        val band = WifiChannelAnalyzer.frequencyToBand(freq)
        if (band == WifiBand.UNKNOWN) return null
        val widthMhz = when (sr.channelWidth) {
            ScanResult.CHANNEL_WIDTH_40MHZ -> 40
            ScanResult.CHANNEL_WIDTH_80MHZ -> 80
            ScanResult.CHANNEL_WIDTH_160MHZ,
            ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
            else -> 20
        }
        val rawSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sr.wifiSsid?.toString()?.trim('"').orEmpty()
        } else {
            @Suppress("DEPRECATION")
            sr.SSID.orEmpty()
        }
        val ssid = rawSsid.ifBlank { "Hidden" }
        val bssid = sr.BSSID.orEmpty()
        return ScannedWifiAp(
            ssid = ssid,
            bssid = bssid,
            frequencyMhz = freq,
            channel = WifiChannelAnalyzer.frequencyToChannel(freq),
            band = band,
            rssiDbm = sr.level,
            widthMhz = widthMhz,
            isConnected = connectedBssid.isNotBlank() && bssid.equals(connectedBssid, ignoreCase = true)
        )
    }

    private fun resolveWifiStandard(info: android.net.wifi.WifiInfo?): String {
        if (info == null) return "—"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val std = info.wifiStandard
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && std == ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7"
                std == ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6/6E"
                std == ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5"
                std == ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4"
                else -> "Wi-Fi"
            }
        } else {
            "Wi-Fi"
        }
    }
}
