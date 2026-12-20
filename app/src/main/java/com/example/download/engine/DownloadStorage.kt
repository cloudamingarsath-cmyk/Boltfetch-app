package com.example.download.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

class DownloadStorage(private val context: Context) {

    fun getDownloadsDir(): File {
        val external = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val dir = external ?: File(context.filesDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun allocateTargetFile(preferredFileName: String): File {
        val dir = getDownloadsDir()
        val sanitized = FormatUtils.sanitizeFileName(preferredFileName)
        val dotIndex = sanitized.lastIndexOf('.')
        val base = if (dotIndex > 0) sanitized.substring(0, dotIndex) else sanitized
        val ext = if (dotIndex > 0) sanitized.substring(dotIndex) else ""

        var candidate = File(dir, sanitized)
        var counter = 1
        while (candidate.exists() || File(dir, "${candidate.name}.boltfetch.part").exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    fun partFileFor(finalFile: File): File = File(finalFile.parentFile, "${finalFile.name}.boltfetch.part")

    /**
     * Copies a completed file to the shared Downloads/BoltFetch folder using zero-permission
     * MediaStore API on Android 10+ (API 29+). Returns the content URI string if exported.
     */
    suspend fun exportToPublicDownloads(
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): String? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
        if (!sourceFile.exists() || !sourceFile.isFile) return@withContext null

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BoltFetch")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        var insertedUri: Uri? = null
        try {
            insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
            resolver.openOutputStream(insertedUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            } ?: throw IllegalStateException("Unable to open MediaStore output stream")

            val publishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(insertedUri, publishValues, null, null)
            insertedUri.toString()
        } catch (_: Exception) {
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        }
    }

    fun getFileUri(localPath: String, publicUri: String?): Uri? {
        val file = File(localPath)
        if (file.exists() && file.isFile) {
            return runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
        }
        return publicUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    fun buildOpenIntent(localPath: String, publicUri: String?, mimeType: String): Intent? {
        val uri = getFileUri(localPath, publicUri) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildShareIntent(localPath: String, publicUri: String?, mimeType: String, fileName: String): Intent? {
        val uri = getFileUri(localPath, publicUri) ?: return null
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun getStorageStats(): Pair<Long, Long> {
        val dir = getDownloadsDir()
        val usable = dir.usableSpace
        val totalUsed = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return totalUsed to usable
    }
}
