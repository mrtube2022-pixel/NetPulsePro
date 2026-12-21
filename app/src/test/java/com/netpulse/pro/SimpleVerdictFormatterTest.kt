package com.netpulse.pro

import com.netpulse.pro.data.UserPreferences
import com.netpulse.pro.ui.SimpleVerdictFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimpleVerdictFormatterTest {

    private val forbiddenJargon = listOf(
        "RSRP", "SINR", "RSRQ", "PCI", "eNB", "CQI", "EARFCN", "MTU", "Bufferbloat", "dBm", "DoH"
    )

    private fun assertNoJargon(text: String) {
        for (term in forbiddenJargon) {
            assertFalse("Simple mode leaked jargon '$term' in: $text", text.contains(term, ignoreCase = true))
        }
    }

    @Test
    fun defaultPreferences_startsInSimpleMode() {
        assertFalse(UserPreferences().proMode)
    }

    @Test
    fun signalLabel_coversAllTiersInFaAndEn() {
        assertEquals("عالی", SimpleVerdictFormatter.signalLabel(85, true))
        assertEquals("خوب", SimpleVerdictFormatter.signalLabel(65, true))
        assertEquals("متوسط", SimpleVerdictFormatter.signalLabel(45, true))
        assertEquals("ضعیف", SimpleVerdictFormatter.signalLabel(20, true))
        assertEquals("در حال بررسی", SimpleVerdictFormatter.signalLabel(0, true))

        assertEquals("Excellent", SimpleVerdictFormatter.signalLabel(90, false))
        assertEquals("Good", SimpleVerdictFormatter.signalLabel(60, false))
        assertEquals("Fair", SimpleVerdictFormatter.signalLabel(40, false))
        assertEquals("Weak", SimpleVerdictFormatter.signalLabel(10, false))
        assertEquals("Checking", SimpleVerdictFormatter.signalLabel(0, false))
    }

    @Test
    fun signalCoachingTip_noJargonAcrossCases() {
        val samples = listOf(
            SimpleVerdictFormatter.signalCoachingTip(20, true, false, false, null, true),
            SimpleVerdictFormatter.signalCoachingTip(20, true, false, false, null, false),
            SimpleVerdictFormatter.signalCoachingTip(50, false, true, true, 36, true),
            SimpleVerdictFormatter.signalCoachingTip(50, false, true, true, 36, false),
            SimpleVerdictFormatter.signalCoachingTip(40, false, true, false, 11, true),
            SimpleVerdictFormatter.signalCoachingTip(40, false, true, false, 11, false),
            SimpleVerdictFormatter.signalCoachingTip(90, false, false, false, null, true),
            SimpleVerdictFormatter.signalCoachingTip(90, false, false, false, null, false),
            SimpleVerdictFormatter.signalCoachingTip(25, false, false, false, null, true),
            SimpleVerdictFormatter.signalCoachingTip(0, false, false, false, null, false)
        )
        samples.forEach { text ->
            assertTrue(text.isNotBlank())
            assertNoJargon(text)
        }
    }

    @Test
    fun speedVerdict_noJargonAcrossCases() {
        val fastFa = SimpleVerdictFormatter.speedVerdict(50.0, 35.0, "A", true)
        val lagEn = SimpleVerdictFormatter.speedVerdict(20.0, 40.0, "F", false)
        val slowFa = SimpleVerdictFormatter.speedVerdict(3.0, 110.0, "C", true)
        val idleEn = SimpleVerdictFormatter.speedVerdict(0.0, 0.0, null, false)

        listOf(fastFa, lagEn, slowFa, idleEn).forEach {
            assertTrue(it.isNotBlank())
            assertNoJargon(it)
        }
        assertTrue(lagEn.contains("lag", ignoreCase = true))
    }

    @Test
    fun beforeAfterSentence_positiveNegativeAndNeutral() {
        val better = SimpleVerdictFormatter.formatBeforeAfterSentence(40.0, -18.0, true)
        val worse = SimpleVerdictFormatter.formatBeforeAfterSentence(-20.0, 10.0, false)
        val same = SimpleVerdictFormatter.formatBeforeAfterSentence(0.5, 0.0, true)

        assertTrue(better.contains("40") && better.contains("18"))
        assertTrue(worse.contains("20%") && worse.contains("lower"))
        assertTrue(same.isNotBlank())
        listOf(better, worse, same).forEach { assertNoJargon(it) }
    }
}
