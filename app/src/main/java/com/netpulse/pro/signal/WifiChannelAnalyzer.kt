package com.netpulse.pro.signal

import kotlin.math.abs
import kotlin.math.max

enum class WifiBand { GHZ_2_4, GHZ_5, GHZ_6, UNKNOWN }

data class ScannedWifiAp(
    val ssid: String,
    val bssid: String,
    val frequencyMhz: Int,
    val channel: Int,
    val band: WifiBand,
    val rssiDbm: Int,
    val widthMhz: Int = 20,
    val isConnected: Boolean = false
)

data class ChannelCongestion(
    val channel: Int,
    val band: WifiBand,
    val congestionScore: Int, // 0 = empty, 100 = saturated
    val apCount: Int
)

data class WifiAnalysisResult(
    val best24GhzChannel: Int,
    val best5GhzChannel: Int?,
    val congestion24Ghz: List<ChannelCongestion>,
    val congestion5Ghz: List<ChannelCongestion>,
    val shouldUpgradeTo5Ghz: Boolean,
    val connectedBand: WifiBand,
    val score: Int
)

object WifiChannelAnalyzer {

    private val nonOverlapping24 = listOf(1, 6, 11)
    private val common5GhzChannels = listOf(36, 40, 44, 48, 149, 153, 157, 161)

    fun frequencyToChannel(freqMhz: Int): Int {
        return when {
            freqMhz == 2484 -> 14
            freqMhz in 2412..2472 -> ((freqMhz - 2412) / 5) + 1
            freqMhz in 5170..5825 -> (freqMhz - 5000) / 5
            freqMhz in 5955..7115 -> ((freqMhz - 5955) / 5) + 1
            else -> 0
        }
    }

    fun frequencyToBand(freqMhz: Int): WifiBand {
        return when {
            freqMhz in 2400..2500 -> WifiBand.GHZ_2_4
            freqMhz in 5000..5900 -> WifiBand.GHZ_5
            freqMhz in 5925..7125 -> WifiBand.GHZ_6
            else -> WifiBand.UNKNOWN
        }
    }

    fun rssiToScore(rssiDbm: Int?): Int {
        if (rssiDbm == null || rssiDbm < -115) return 0
        // -90 dBm -> 0, -45 dBm -> 100
        return (((rssiDbm + 90).toFloat() / 45f) * 100f).toInt().coerceIn(0, 100)
    }

    fun analyze(
        aps: List<ScannedWifiAp>,
        connectedSsid: String?,
        connectedFreqMhz: Int?,
        connectedRssiDbm: Int?
    ): WifiAnalysisResult {
        val aps24 = aps.filter { it.band == WifiBand.GHZ_2_4 && !it.isConnected }
        val aps5 = aps.filter { it.band == WifiBand.GHZ_5 && !it.isConnected }

        val cong24 = (1..13).map { ch ->
            var load = 0.0
            var count = 0
            for (ap in aps24) {
                val dist = abs(ap.channel - ch)
                if (dist <= 4) {
                    val overlapWeight = 1.0 - (dist * 0.22)
                    val strengthFactor = ((ap.rssiDbm + 100).coerceIn(5, 70)) / 50.0
                    load += overlapWeight * strengthFactor * 26.0
                    if (dist <= 2) count++
                }
            }
            ChannelCongestion(
                channel = ch,
                band = WifiBand.GHZ_2_4,
                congestionScore = load.toInt().coerceIn(0, 100),
                apCount = count
            )
        }

        val best24 = nonOverlapping24.minByOrNull { ch ->
            cong24.firstOrNull { it.channel == ch }?.congestionScore ?: 0
        } ?: 1

        val cong5 = common5GhzChannels.map { ch ->
            var load = 0.0
            var count = 0
            for (ap in aps5) {
                val dist = abs(ap.channel - ch)
                val sameOrWideOverlap = dist == 0 || (ap.widthMhz >= 40 && dist <= 4) || (ap.widthMhz >= 80 && dist <= 12)
                if (sameOrWideOverlap) {
                    val weight = if (dist == 0) 1.0 else 0.5
                    val strengthFactor = ((ap.rssiDbm + 100).coerceIn(5, 70)) / 50.0
                    load += weight * strengthFactor * 24.0
                    if (dist == 0) count++
                }
            }
            ChannelCongestion(
                channel = ch,
                band = WifiBand.GHZ_5,
                congestionScore = load.toInt().coerceIn(0, 100),
                apCount = count
            )
        }

        val best5 = cong5.minByOrNull { it.congestionScore }?.channel

        val connectedBand = connectedFreqMhz?.let { frequencyToBand(it) } ?: WifiBand.UNKNOWN
        val normalizedSsid = connectedSsid?.trim('"')?.lowercase().orEmpty()
        val hasMatching5Ghz = normalizedSsid.isNotBlank() && aps5.any {
            it.ssid.trim('"').lowercase() == normalizedSsid && it.rssiDbm >= -80
        }
        val shouldUpgrade = connectedBand == WifiBand.GHZ_2_4 && hasMatching5Ghz

        val rawRssiScore = rssiToScore(connectedRssiDbm)
        val connectedCh = connectedFreqMhz?.let { frequencyToChannel(it) } ?: 0
        val currentCongestion = when (connectedBand) {
            WifiBand.GHZ_2_4 -> cong24.firstOrNull { it.channel == connectedCh }?.congestionScore ?: 0
            WifiBand.GHZ_5 -> cong5.firstOrNull { it.channel == connectedCh }?.congestionScore ?: 0
            else -> 0
        }
        val penalty = (currentCongestion * 0.25f).toInt()
        val finalScore = if (connectedRssiDbm == null) 0 else max(0, rawRssiScore - penalty)

        return WifiAnalysisResult(
            best24GhzChannel = best24,
            best5GhzChannel = best5,
            congestion24Ghz = cong24,
            congestion5Ghz = cong5,
            shouldUpgradeTo5Ghz = shouldUpgrade,
            connectedBand = connectedBand,
            score = finalScore
        )
    }
}
