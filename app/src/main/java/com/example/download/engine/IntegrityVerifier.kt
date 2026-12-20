package com.example.download.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object IntegrityVerifier {

    private const val BUFFER_SIZE = 64 * 1024

    suspend fun computeSha256(file: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun normalizeHash(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase()?.replace(Regex("[^0-9a-f]"), "").orEmpty()
        return cleaned.takeIf { it.length == 64 }
    }

    fun matchesExpected(actual: String, expected: String?): Boolean? {
        val normExpected = normalizeHash(expected) ?: return null
        return actual.equals(normExpected, ignoreCase = true)
    }
}
