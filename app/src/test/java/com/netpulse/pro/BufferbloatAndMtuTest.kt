package com.netpulse.pro

import com.netpulse.pro.diagnostics.BenchmarkComparator
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.diagnostics.BenchmarkTag
import com.netpulse.pro.diagnostics.BufferbloatGrader
import com.netpulse.pro.diagnostics.PathMtuProber
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferbloatAndMtuTest {

    @Test
    fun bufferbloatGrader_allGradeThresholds() {
        assertEquals("A+", BufferbloatGrader.grade(20.0, 22.0, 24.0).grade)
        assertEquals("A", BufferbloatGrader.grade(20.0, 40.0, 35.0).grade)
        assertEquals("B", BufferbloatGrader.grade(20.0, 65.0, 55.0).grade)
        assertEquals("C", BufferbloatGrader.grade(20.0, 120.0, 80.0).grade)
        assertEquals("D", BufferbloatGrader.grade(20.0, 250.0, 100.0).grade)
        assertEquals("F", BufferbloatGrader.grade(20.0, 500.0, 200.0).grade)
    }

    @Test
    fun pathMtuProber_binarySearchFindsExactMtu() = runTest {
        val maxPassingPayload = 1464 // MTU 1492 (PPPoE)
        val res = PathMtuProber.discover { _, payload -> payload <= maxPassingPayload }
        assertFalse(res.icmpBlocked)
        assertEquals(1492, res.discoveredMtu)
    }

    @Test
    fun pathMtuProber_reportsBlockedHonestly() = runTest {
        val res = PathMtuProber.discover { _, _ -> false }
        assertTrue(res.icmpBlocked)
        assertNull(res.discoveredMtu)
    }

    @Test
    fun benchmarkComparator_calculatesExactDeltas() {
        val base = BenchmarkRecord(
            id = "1", timestampMs = 1L, tag = BenchmarkTag.BASELINE,
            downloadMbps = 20.0, uploadMbps = 5.0, idlePingMs = 60.0, jitterMs = 8.0,
            loadedDownPingMs = 180.0, loadedUpPingMs = 140.0, packetLossPercent = 0,
            bufferbloatGrade = "C", networkSummary = "4G B3", rsrpDbm = -102, sinrDb = 4
        )
        val after = base.copy(
            id = "2", tag = BenchmarkTag.AFTER,
            downloadMbps = 30.0, uploadMbps = 7.5, idlePingMs = 45.0,
            loadedDownPingMs = 90.0, rsrpDbm = -90, sinrDb = 14
        )
        val delta = BenchmarkComparator.compare(base, after)
        assertEquals(50.0, delta.downloadPct, 0.01)
        assertEquals(50.0, delta.uploadPct, 0.01)
        assertEquals(-15.0, delta.pingDiffMs, 0.01)
        assertEquals(-40.0, delta.loadedPingDiffMs, 0.01)
        assertEquals(12, delta.rsrpDiffDb)
        assertEquals(10, delta.sinrDiffDb)
    }
}
