package com.netpulse.pro

import com.netpulse.pro.signal.RfLookupTables
import com.netpulse.pro.signal.SignalRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RfLookupTablesTest {

    @Test
    fun lteEarfcnToBand_knownBands() {
        val b3 = RfLookupTables.lteEarfcnToBand(1300)
        assertNotNull(b3)
        assertEquals("B3", b3!!.bandName)
        assertEquals(1815.0, b3.frequencyMhz, 0.01)

        val b7 = RfLookupTables.lteEarfcnToBand(3000)
        assertNotNull(b7)
        assertEquals("B7", b7!!.bandName)

        val b40 = RfLookupTables.lteEarfcnToBand(38950)
        assertNotNull(b40)
        assertEquals("B40", b40!!.bandName)
        assertEquals("TDD", b40.duplexMode)

        assertNull(RfLookupTables.lteEarfcnToBand(-1))
    }

    @Test
    fun nrArfcnToBand_n78AndFrequency() {
        val n78 = RfLookupTables.nrArfcnToBand(632628)
        assertNotNull(n78)
        assertEquals("n78", n78!!.bandName)
        assertTrue(n78.frequencyMhz in 3400.0..3600.0)
    }

    @Test
    fun timingAdvanceToMeters_validAndInvalid() {
        assertEquals(0, RfLookupTables.timingAdvanceToMeters(0))
        assertEquals(780, RfLookupTables.timingAdvanceToMeters(10))
        assertNull(RfLookupTables.timingAdvanceToMeters(-1))
        assertNull(RfLookupTables.timingAdvanceToMeters(2000))
    }

    @Test
    fun computeCellularScore_excellentAndInterferenceCases() {
        val great = RfLookupTables.computeCellularScore(rsrp = -75, sinr = 22, rsrq = -6)
        assertEquals(SignalRating.EXCELLENT, great.rating)
        assertEquals("256-QAM", great.estimatedModulation)
        assertTrue(great.score >= 80)

        val interference = RfLookupTables.computeCellularScore(rsrp = -82, sinr = 1, rsrq = -12)
        assertTrue(interference.adviceEn.contains("interference", ignoreCase = true))
        assertEquals("QPSK", interference.estimatedModulation)
    }
}
