package com.example.data.model

import com.example.data.db.DownloadEntity
import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.DownloadStatus
import com.example.data.db.FileCategory
import com.example.data.db.IntegrityStatus
import java.util.Locale

data class ServerProbeResult(
    val originalUrl: String,
    val resolvedUrl: String,
    val fileName: String,
    val contentLength: Long,
    val mimeType: String,
    val category: FileCategory,
    val supportsRange: Boolean,
    val eTag: String? = null,
    val lastModified: String? = null,
    val serverName: String? = null,
    val httpCode: Int = 200,
    val recommendedConnections: Int = 1,
    val errorMessage: String? = null
)

data class SpeedSample(
    val timestampMs: Long,
    val bytesPerSec: Long
)

data class TelemetrySnapshot(
    val totalSpeedBytesPerSec: Long = 0L,
    val peakSpeedBytesPerSec: Long = 0L,
    val sessionDownloadedBytes: Long = 0L,
    val activeStreamCount: Int = 0,
    val activeDownloadCount: Int = 0,
    val speedHistory: List<SpeedSample> = emptyList(),
    val perDownloadSpeeds: Map<String, Long> = emptyMap(),
    val perSegmentSpeeds: Map<Long, Long> = emptyMap()
)

data class DownloadTaskUi(
    val entity: DownloadEntity,
    val segments: List<DownloadSegmentEntity>,
    val liveSpeedBytesPerSec: Long = 0L
) {
    val status: DownloadStatus
        get() = runCatching { DownloadStatus.valueOf(entity.status) }.getOrDefault(DownloadStatus.QUEUED)

    val category: FileCategory
        get() = runCatching { FileCategory.valueOf(entity.category) }.getOrDefault(FileCategory.OTHER)

    val integrityStatus: IntegrityStatus
        get() = runCatching { IntegrityStatus.valueOf(entity.integrityStatus) }.getOrDefault(IntegrityStatus.PENDING)

    val progressFraction: Float
        get() = if (entity.totalBytes > 0L) {
            (entity.downloadedBytes.toFloat() / entity.totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)

    val etaSeconds: Long?
        get() {
            if (status != DownloadStatus.DOWNLOADING || liveSpeedBytesPerSec <= 0L || entity.totalBytes <= 0L) {
                return null
            }
            val remaining = (entity.totalBytes - entity.downloadedBytes).coerceAtLeast(0L)
            return if (remaining == 0L) 0L else remaining / liveSpeedBytesPerSec
        }
}

data class AppSettings(
    val maxConcurrentDownloads: Int = 3,
    val defaultConnections: Int = 0, // 0 = Auto optimal
    val dynamicOptimization: Boolean = true,
    val autoResumeOnRestart: Boolean = true,
    val wifiOnly: Boolean = false,
    val verifySha256OnComplete: Boolean = true,
    val notifyOnComplete: Boolean = true,
    val exportToPublicDownloads: Boolean = true
)

data class SampleTestFile(
    val title: String,
    val subtitle: String,
    val url: String,
    val category: FileCategory,
    val approxSizeLabel: String
)

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "Unknown"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeedMb(bytesPerSec: Long): String {
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.2f", mbPerSec)
    }

    fun formatSpeedSmart(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0.00 MB/s"
        val kb = bytesPerSec / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB/s", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB/s", mb)
    }

    fun formatEta(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return "--"
        if (seconds == 0L) return "Done"
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return when {
            h > 0L -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0L -> String.format(Locale.US, "%dm %02ds", m, s)
            else -> "${s}s"
        }
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .substringBefore('?')
            .substringBefore('#')
            .replace(Regex("[\\x00-\\x1F:*?\"<>|]"), "_")
            .trim()
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            "download_${System.currentTimeMillis()}"
        } else {
            cleaned.take(180)
        }
    }

    fun inferCategory(fileName: String, mimeType: String?): FileCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType?.lowercase(Locale.US).orEmpty()
        return when {
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso") ||
                mime.contains("zip") || mime.contains("rar") || mime.contains("archive") -> FileCategory.ARCHIVE
            ext in setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "m4v") ||
                mime.startsWith("video/") -> FileCategory.VIDEO
            ext in setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus") ||
                mime.startsWith("audio/") -> FileCategory.AUDIO
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "md") ||
                mime.contains("pdf") || mime.startsWith("text/") || mime.contains("document") -> FileCategory.DOCUMENT
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic") ||
                mime.startsWith("image/") -> FileCategory.IMAGE
            ext in setOf("apk", "apks", "xapk", "aab", "exe", "dmg", "deb", "rpm") ||
                mime.contains("android.package-archive") -> FileCategory.APP
            else -> FileCategory.OTHER
        }
    }

    fun inferMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "txt", "log", "md" -> "text/plain"
            "json" -> "application/json"
            "csv" -> "text/csv"
            else -> "application/octet-stream"
        }
    }
}

object PublicTestCatalog {
    val files = listOf(
        SampleTestFile(
            title = "10 MB Speed Test Bin",
            subtitle = "Range-enabled binary archive",
            url = "https://proof.ovh.net/files/10Mb.dat",
            category = FileCategory.OTHER,
            approxSizeLabel = "10 MB"
        ),
        SampleTestFile(
            title = "100 MB Throughput File",
            subtitle = "Stress-test multi-connection engine",
            url = "https://proof.ovh.net/files/100Mb.dat",
            category = FileCategory.ARCHIVE,
            approxSizeLabel = "100 MB"
        ),
        SampleTestFile(
            title = "Sample PDF Specification",
            subtitle = "Portable document format test",
            url = "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf",
            category = FileCategory.DOCUMENT,
            approxSizeLabel = "13 KB"
        )
    )
}
