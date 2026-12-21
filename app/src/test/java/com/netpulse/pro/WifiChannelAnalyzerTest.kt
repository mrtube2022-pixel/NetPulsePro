package com.netpulse.pro

import com.netpulse.pro.signal.ScannedWifiAp
import com.netpulse.pro.signal.WifiBand
import com.netpulse.pro.signal.WifiChannelAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiChannelAnalyzerTest {

    @Test
    fun frequencyToChannelAndBand_mappings() {
        assertEquals(1, WifiChannelAnalyzer.frequencyToChannel(2412))
        assertEquals(6, WifiChannelAnalyzer.frequencyToChannel(2437))
        assertEquals(11, WifiChannelAnalyzer.frequencyToChannel(2462))
        assertEquals(WifiBand.GHZ_2_4, WifiChannelAnalyzer.frequencyToBand(2437))

        assertEquals(36, WifiChannelAnalyzer.frequencyToChannel(5180))
        assertEquals(149, WifiChannelAnalyzer.frequencyToChannel(5745))
        assertEquals(WifiBand.GHZ_5, WifiChannelAnalyzer.frequencyToBand(5180))
    }

    @Test
    fun analyze_recommendsLeastCongested24GhzChannel() {
        val aps = listOf(
            ScannedWifiAp("N1", "01", 2412, 1, WifiBand.GHZ_2_4, -45),
            ScannedWifiAp("N2", "02", 2412, 1, WifiBand.GHZ_2_4, -50),
            ScannedWifiAp("N3", "03", 2437, 6, WifiBand.GHZ_2_4, -52)
        )
        val res = WifiChannelAnalyzer.analyze(
            aps = aps,
            connectedSsid = "Home",
            connectedFreqMhz = 2412,
            connectedRssiDbm = -60
        )
        assertEquals(11, res.best24GhzChannel)
        assertFalse(res.shouldUpgradeTo5Ghz)
    }

    @Test
    fun analyze_detects5GhzUpgradeOpportunity() {
        val aps = listOf(
            ScannedWifiAp("MyHome", "AA", 5180, 36, WifiBand.GHZ_5, -62, isConnected = false)
        )
        val res = WifiChannelAnalyzer.analyze(
            aps = aps,
            connectedSsid = "MyHome",
            connectedFreqMhz = 2437,
            connectedRssiDbm = -58
        )
        assertTrue(res.shouldUpgradeTo5Ghz)
        assertEquals(WifiBand.GHZ_2_4, res.connectedBand)
    }
}
