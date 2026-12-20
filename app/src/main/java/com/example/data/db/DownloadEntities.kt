package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class DownloadStatus {
    QUEUED,
    PROBING,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class FileCategory(val label: String) {
    ARCHIVE("Archives"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCUMENT("Docs"),
    IMAGE("Images"),
    APP("Apps"),
    OTHER("Other")
}

enum class IntegrityStatus {
    PENDING,
    COMPUTED,
    VERIFIED,
    MISMATCH,
    FAILED
}

enum class SegmentStatus {
    PENDING,
    ACTIVE,
    PAUSED,
    COMPLETED,
    FAILED
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val url: String,
    val resolvedUrl: String = url,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val category: String = FileCategory.OTHER.name,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = DownloadStatus.QUEUED.name,
    val supportsRange: Boolean = false,
    val connectionCount: Int = 1,
    val requestedConnections: Int = 0, // 0 = Auto
    val eTag: String? = null,
    val lastModified: String? = null,
    val serverName: String? = null,
    val localPath: String = "",
    val publicUri: String? = null,
    val partPath: String = "",
    val expectedSha256: String? = null,
    val actualSha256: String? = null,
    val integrityStatus: String = IntegrityStatus.PENDING.name,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val queueOrder: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val averageSpeedBytesPerSec: Long = 0L,
    val peakSpeedBytesPerSec: Long = 0L,
    val startImmediately: Boolean = true
)

@Entity(
    tableName = "download_segments",
    foreignKeys = [
        ForeignKey(
            entity = DownloadEntity::class,
            parentColumns = ["id"],
            childColumns = ["downloadId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["downloadId"])]
)
data class DownloadSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val downloadId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long, // -1L means unknown length (single-stream until EOF)
    val downloadedBytes: Long = 0L,
    val status: String = SegmentStatus.PENDING.name,
    val speedBytesPerSec: Long = 0L
) {
    val totalBytes: Long
        get() = if (endByte >= startByte) (endByte - startByte + 1L) else -1L

    val progressFraction: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isComplete: Boolean
        get() = totalBytes > 0L && downloadedBytes >= totalBytes
}
