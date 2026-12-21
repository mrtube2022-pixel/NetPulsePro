package com.netpulse.pro.turbolink

import java.util.concurrent.ConcurrentLinkedQueue

data class ByteRangeChunk(
    val index: Int,
    val startInclusive: Long,
    val endInclusive: Long
) {
    val sizeBytes: Long get() = (endInclusive - startInclusive) + 1L
}

/**
 * Pure-Kotlin work-stealing range scheduler that partitions a download across
 * heterogeneous links (Wi-Fi + Cellular) so the faster link naturally pulls
 * more chunks and completes sooner without idle tail latency.
 */
class DualLinkChunkScheduler(
    val totalBytes: Long,
    chunkSizeBytes: Long = DEFAULT_CHUNK_SIZE
) {
    private val queue = ConcurrentLinkedQueue<ByteRangeChunk>()
    val totalChunks: Int

    init {
        require(totalBytes > 0) { "totalBytes must be > 0" }
        val effectiveChunkSize = chooseAdaptiveChunkSize(totalBytes, chunkSizeBytes)
        var offset = 0L
        var idx = 0
        while (offset < totalBytes) {
            val end = minOf(offset + effectiveChunkSize - 1L, totalBytes - 1L)
            queue.add(ByteRangeChunk(index = idx, startInclusive = offset, endInclusive = end))
            offset = end + 1L
            idx++
        }
        totalChunks = idx
    }

    fun nextChunk(): ByteRangeChunk? = queue.poll()

    fun requeue(chunk: ByteRangeChunk) {
        queue.add(chunk)
    }

    fun remainingChunks(): Int = queue.size

    companion object {
        const val DEFAULT_CHUNK_SIZE = 1024L * 1024L // 1 MB

        fun chooseAdaptiveChunkSize(totalBytes: Long, preferred: Long): Long {
            return when {
                totalBytes <= 4L * 1024 * 1024 -> 512L * 1024L
                totalBytes <= 40L * 1024 * 1024 -> preferred.coerceIn(512L * 1024L, 1024L * 1024L)
                else -> 2L * 1024 * 1024L
            }
        }
    }
}
