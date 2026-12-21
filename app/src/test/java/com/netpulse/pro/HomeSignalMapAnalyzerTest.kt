package com.netpulse.pro

import com.netpulse.pro.signal.HomeSignalMapAnalyzer
import com.netpulse.pro.signal.SignalSpot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSignalMapAnalyzerTest {

    private fun spot(
        id: String,
        label: String,
        type: String,
        score: Int,
        mapX: Float? = null,
        mapY: Float? = null
    ) = SignalSpot(
        id = id,
        label = label,
        timestampMs = 1_700_000_000_000L,
        type = type,
        primaryDbm = if (type == "WIFI") -60 else -92,
        secondaryMetric = if (type == "WIFI") 433 else 12,
        bandOrChannel = if (type == "WIFI") "5 GHz" else "4G LTE",
        score = score,
        mapX = mapX,
        mapY = mapY
    )

    @Test
    fun analyze_emptyList_returnsNullBestAndFriendlyVerdicts() {
        val insight = HomeSignalMapAnalyzer.analyze(emptyList(), isWifi = false)
        assertTrue(insight.sortedSpots.isEmpty())
        assertNull(insight.bestSpot)
        assertNull(insight.worstSpot)
        assertEquals(0, insight.spreadPercent)
        assertEquals(0, insight.averageScore)
        assertTrue(insight.verdictFa.isNotBlank())
        assertTrue(insight.verdictEn.isNotBlank())
    }

    @Test
    fun analyze_singleSpot_promptsForMoreSpots() {
        val insight = HomeSignalMapAnalyzer.analyze(
            listOf(spot("1", "پذیرایی", "CELLULAR", 72, 0.5f, 0.4f)),
            isWifi = false
        )
        assertEquals(1, insight.sortedSpots.size)
        assertEquals("پذیرایی", insight.bestSpot?.label)
        assertEquals("پذیرایی", insight.worstSpot?.label)
        assertEquals(0, insight.spreadPercent)
        assertEquals(72, insight.averageScore)
        assertTrue(insight.verdictFa.contains("پذیرایی"))
        assertTrue(insight.verdictEn.contains("72%"))
    }

    @Test
    fun analyze_multipleSpots_ranksDescendingAndIsolatesWifiVsCellular() {
        val spots = listOf(
            spot("c1", "اتاق خواب", "CELLULAR", 38, 0.2f, 0.3f),
            spot("c2", "کنار پنجره", "CELLULAR", 86, 0.8f, 0.2f),
            spot("c3", "پذیرایی", "CELLULAR", 62, 0.5f, 0.4f),
            spot("w1", "مودم هال", "WIFI", 95, 0.5f, 0.4f)
        )

        val cellInsight = HomeSignalMapAnalyzer.analyze(spots, isWifi = false)
        assertEquals(3, cellInsight.sortedSpots.size)
        assertEquals("کنار پنجره", cellInsight.bestSpot?.label)
        assertEquals("اتاق خواب", cellInsight.worstSpot?.label)
        assertEquals(48, cellInsight.spreadPercent)
        assertEquals(62, cellInsight.averageScore)
        assertTrue(cellInsight.verdictFa.contains("کنار پنجره"))
        assertTrue(cellInsight.verdictFa.contains("48%"))

        val wifiInsight = HomeSignalMapAnalyzer.analyze(spots, isWifi = true)
        assertEquals(1, wifiInsight.sortedSpots.size)
        assertEquals("مودم هال", wifiInsight.bestSpot?.label)
        assertNotNull(wifiInsight.bestSpot)
    }

    @Test
    fun effectivePosition_clampsOutOfBoundsAndUsesFallbackForNullOrNaN() {
        val clamped = HomeSignalMapAnalyzer.effectivePosition(
            spot("1", "Edge", "WIFI", 50, mapX = -0.5f, mapY = 1.9f),
            index = 0
        )
        assertEquals(0.10f, clamped.first, 0.0001f)
        assertEquals(0.88f, clamped.second, 0.0001f)

        val nanPos = HomeSignalMapAnalyzer.effectivePosition(
            spot("2", "NaN", "WIFI", 50, mapX = Float.NaN, mapY = 0.5f),
            index = 1
        )
        assertTrue(nanPos.first in 0.10f..0.90f)
        assertTrue(nanPos.second in 0.12f..0.88f)

        val legacy0 = HomeSignalMapAnalyzer.effectivePosition(
            spot("3", "Legacy0", "CELLULAR", 50, mapX = null, mapY = null),
            index = 0
        )
        val legacy1 = HomeSignalMapAnalyzer.effectivePosition(
            spot("4", "Legacy1", "CELLULAR", 50, mapX = null, mapY = null),
            index = 1
        )
        assertTrue(legacy0 != legacy1)
    }

    @Test
    fun verdicts_containZeroTechnicalJargon() {
        val forbidden = listOf("RSRP", "SINR", "RSRQ", "PCI", "dBm", "MTU", "Bufferbloat", "DoH")
        val scenarios = listOf(
            HomeSignalMapAnalyzer.analyze(emptyList(), isWifi = false),
            HomeSignalMapAnalyzer.analyze(emptyList(), isWifi = true),
            HomeSignalMapAnalyzer.analyze(listOf(spot("1", "بالکن", "CELLULAR", 80)), isWifi = false),
            HomeSignalMapAnalyzer.analyze(
                listOf(
                    spot("1", "بالکن", "CELLULAR", 90),
                    spot("2", "راهرو", "CELLULAR", 40)
                ),
                isWifi = false
            ),
            HomeSignalMapAnalyzer.analyze(
                listOf(
                    spot("1", "پذیرایی", "WIFI", 82),
                    spot("2", "اتاق", "WIFI", 76)
                ),
                isWifi = true
            ),
            HomeSignalMapAnalyzer.analyze(
                listOf(
                    spot("1", "پذیرایی", "CELLULAR", 52),
                    spot("2", "اتاق", "CELLULAR", 48)
                ),
                isWifi = false
            )
        )

        scenarios.forEach { insight ->
            val combined = "${insight.verdictFa} ${insight.verdictEn}"
            forbidden.forEach { term ->
                assertFalse("Found jargon '$term' in: $combined", combined.contains(term, ignoreCase = true))
            }
        }
    }
}
