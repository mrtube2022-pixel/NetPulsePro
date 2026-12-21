package com.netpulse.pro

import com.netpulse.pro.turbolink.DualLinkChunkScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DualLinkChunkSchedulerTest {

    @Test
    fun scheduler_coversExactByteRangeWithoutGapsOrOverlaps() {
        val total = 10L * 1024 * 1024 + 12345L
        val scheduler = DualLinkChunkScheduler(total)
        val chunks = mutableListOf<com.netpulse.pro.turbolink.ByteRangeChunk>()
        while (true) {
            val c = scheduler.nextChunk() ?: break
            chunks.add(c)
        }
        assertEquals(scheduler.totalChunks, chunks.size)
        assertEquals(0L, chunks.first().startInclusive)
        assertEquals(total - 1L, chunks.last().endInclusive)

        var expectedStart = 0L
        var sumBytes = 0L
        for (c in chunks) {
            assertEquals(expectedStart, c.startInclusive)
            expectedStart = c.endInclusive + 1L
            sumBytes += c.sizeBytes
        }
        assertEquals(total, sumBytes)
        assertNull(scheduler.nextChunk())
    }

    @Test
    fun scheduler_requeueRestoresChunkForRetry() {
        val scheduler = DualLinkChunkScheduler(512L * 1024L)
        val chunk = scheduler.nextChunk()
        assertNotNull(chunk)
        assertEquals(0, scheduler.remainingChunks())
        scheduler.requeue(chunk!!)
        assertEquals(1, scheduler.remainingChunks())
        val retried = scheduler.nextChunk()
        assertEquals(chunk, retried)
    }
}
