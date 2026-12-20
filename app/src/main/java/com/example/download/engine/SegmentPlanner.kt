package com.example.download.engine

import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.SegmentStatus

/**
 * Computes optimal parallel HTTP connection counts and byte-range partitions.
 * Supports dynamic work-stealing by splitting remaining ranges of slow segments.
 */
object SegmentPlanner {

    const val MIN_SEGMENT_BYTES: Long = 256L * 1024L // 256 KB minimum chunk for multi-connection
    const val MIN_SPLIT_REMAINING_BYTES: Long = 512L * 1024L // 512 KB min remaining to split dynamically
    const val MAX_AUTO_CONNECTIONS: Int = 12
    const val MAX_MANUAL_CONNECTIONS: Int = 16

    fun calculateOptimalConnections(
        contentLength: Long,
        supportsRange: Boolean,
        requestedConnections: Int = 0
    ): Int {
        if (!supportsRange || contentLength <= 0L) return 1
        if (contentLength < MIN_SEGMENT_BYTES) return 1

        val maxBySize = (contentLength / MIN_SEGMENT_BYTES).toInt().coerceAtLeast(1)

        if (requestedConnections > 0) {
            return requestedConnections.coerceIn(1, MAX_MANUAL_CONNECTIONS).coerceAtMost(maxBySize)
        }

        val autoTarget = when {
            contentLength < 2L * 1024L * 1024L -> 2
            contentLength < 10L * 1024L * 1024L -> 4
            contentLength < 50L * 1024L * 1024L -> 8
            else -> MAX_AUTO_CONNECTIONS
        }
        return autoTarget.coerceAtMost(maxBySize)
    }

    fun buildInitialSegments(
        downloadId: String,
        contentLength: Long,
        connectionCount: Int
    ): List<DownloadSegmentEntity> {
        if (contentLength <= 0L || connectionCount <= 1) {
            val endByte = if (contentLength > 0L) contentLength - 1L else -1L
            return listOf(
                DownloadSegmentEntity(
                    downloadId = downloadId,
                    segmentIndex = 0,
                    startByte = 0L,
                    endByte = endByte,
                    downloadedBytes = 0L,
                    status = SegmentStatus.PENDING.name
                )
            )
        }

        val count = connectionCount.coerceIn(1, MAX_MANUAL_CONNECTIONS)
        val chunkSize = contentLength / count
        val remainder = contentLength % count
        val result = ArrayList<DownloadSegmentEntity>(count)

        var cursor = 0L
        for (i in 0 until count) {
            val extra = if (i < remainder) 1L else 0L
            val length = chunkSize + extra
            if (length <= 0L) continue
            val end = cursor + length - 1L
            result.add(
                DownloadSegmentEntity(
                    downloadId = downloadId,
                    segmentIndex = i,
                    startByte = cursor,
                    endByte = end,
                    downloadedBytes = 0L,
                    status = SegmentStatus.PENDING.name
                )
            )
            cursor = end + 1L
        }
        return result
    }

    data class SplitPlan(
        val updatedParentEndByte: Long,
        val newStartByte: Long,
        val newEndByte: Long
    )

    /**
     * Proposes splitting the un-downloaded tail of a slow segment in half.
     * Returns null if the remaining bytes are below [minRemainingBytes].
     */
    fun planSplit(
        startByte: Long,
        endByte: Long,
        downloadedBytes: Long,
        minRemainingBytes: Long = MIN_SPLIT_REMAINING_BYTES
    ): SplitPlan? {
        if (endByte <= startByte) return null
        val currentOffset = startByte + downloadedBytes
        if (currentOffset > endByte) return null
        val remaining = endByte - currentOffset + 1L
        if (remaining < minRemainingBytes) return null

        val firstHalf = remaining / 2L
        val updatedEnd = currentOffset + firstHalf - 1L
        val newStart = updatedEnd + 1L
        if (newStart > endByte) return null

        return SplitPlan(
            updatedParentEndByte = updatedEnd,
            newStartByte = newStart,
            newEndByte = endByte
        )
    }
}
