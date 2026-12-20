package com.example.download.engine

import com.example.data.model.FormatUtils
import com.example.data.model.ServerProbeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

class ServerCapabilityProber(
    private val client: OkHttpClient
) {
    suspend fun probe(rawUrl: String, userRequestedConnections: Int = 0): Result<ServerProbeResult> =
        withContext(Dispatchers.IO) {
            val trimmed = rawUrl.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return@withContext Result.failure(IllegalArgumentException("URL must start with http:// or https://"))
            }

            try {
                // Attempt 1: Lightweight HEAD request
                val headReq = Request.Builder()
                    .url(trimmed)
                    .head()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Encoding", "identity")
                    .build()

                var headResult: ServerProbeResult? = null
                try {
                    client.newCall(headReq).execute().use { resp ->
                        if (resp.isSuccessful) {
                            headResult = parseProbeFromResponse(trimmed, resp, fromRangeProbe = false)
                        } else if (resp.code == 404 || resp.code == 410) {
                            return@withContext Result.failure(
                                IllegalStateException("File not found (HTTP ${resp.code})")
                            )
                        }
                    }
                } catch (_: Exception) {
                    // Fall through to GET Range 0-0 probe
                }

                // If HEAD succeeded AND clearly supports ranges AND has valid content length, done!
                if (headResult != null && headResult!!.supportsRange && headResult!!.contentLength > 0L) {
                    val finalRec = SegmentPlanner.calculateOptimalConnections(
                        contentLength = headResult!!.contentLength,
                        supportsRange = true,
                        requestedConnections = userRequestedConnections
                    )
                    return@withContext Result.success(headResult!!.copy(recommendedConnections = finalRec))
                }

                // Attempt 2: GET Range: bytes=0-0 probe (confirms true range support even if HEAD omits Accept-Ranges)
                val probeUrl = headResult?.resolvedUrl ?: trimmed
                val rangeReq = Request.Builder()
                    .url(probeUrl)
                    .get()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=0-0")
                    .build()

                client.newCall(rangeReq).execute().use { resp ->
                    if (resp.code == 206 || resp.isSuccessful) {
                        val parsed = parseProbeFromResponse(trimmed, resp, fromRangeProbe = true)
                        val rec = SegmentPlanner.calculateOptimalConnections(
                            contentLength = parsed.contentLength,
                            supportsRange = parsed.supportsRange,
                            requestedConnections = userRequestedConnections
                        )
                        return@withContext Result.success(parsed.copy(recommendedConnections = rec))
                    } else if (headResult != null) {
                        // Server rejected Range GET (e.g., 416 on 0-byte file or 501), fall back to HEAD result
                        return@withContext Result.success(headResult!!)
                    } else {
                        return@withContext Result.failure(
                            IllegalStateException("Server returned HTTP ${resp.code} ${resp.message}")
                        )
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun parseProbeFromResponse(
        originalUrl: String,
        response: Response,
        fromRangeProbe: Boolean
    ): ServerProbeResult {
        val resolvedUrl = response.request.url.toString()
        val contentRange = response.header("Content-Range")
        val contentLengthHeader = response.header("Content-Length")?.toLongOrNull() ?: -1L
        val totalFromRange = parseTotalFromContentRange(contentRange)

        val acceptRanges = response.header("Accept-Ranges")?.lowercase().orEmpty()
        val supportsRange = response.code == 206 || acceptRanges.contains("bytes")

        val contentLength = when {
            totalFromRange > 0L -> totalFromRange
            fromRangeProbe && response.code == 206 -> -1L
            contentLengthHeader >= 0L -> contentLengthHeader
            else -> -1L
        }

        val contentDisposition = response.header("Content-Disposition")
        val rawFileName = extractFileName(contentDisposition, resolvedUrl)
        val fileName = FormatUtils.sanitizeFileName(rawFileName)

        val headerMime = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
        val mimeType = if (!headerMime.isNullOrBlank() && headerMime != "application/octet-stream") {
            headerMime
        } else {
            FormatUtils.inferMimeType(fileName)
        }

        val category = FormatUtils.inferCategory(fileName, mimeType)

        return ServerProbeResult(
            originalUrl = originalUrl,
            resolvedUrl = resolvedUrl,
            fileName = fileName,
            contentLength = contentLength,
            mimeType = mimeType,
            category = category,
            supportsRange = supportsRange,
            eTag = response.header("ETag"),
            lastModified = response.header("Last-Modified"),
            serverName = response.header("Server"),
            httpCode = response.code,
            recommendedConnections = SegmentPlanner.calculateOptimalConnections(
                contentLength = contentLength,
                supportsRange = supportsRange,
                requestedConnections = 0
            )
        )
    }

    companion object {
        const val USER_AGENT = "BoltFetch/1.0 (Android; Multi-Connection Download Engine)"

        fun parseTotalFromContentRange(header: String?): Long {
            if (header.isNullOrBlank()) return -1L
            val slashIdx = header.lastIndexOf('/')
            if (slashIdx == -1 || slashIdx >= header.lastIndex) return -1L
            val totalPart = header.substring(slashIdx + 1).trim()
            return if (totalPart == "*") -1L else totalPart.toLongOrNull() ?: -1L
        }

        fun extractFileName(contentDisposition: String?, resolvedUrl: String): String {
            if (!contentDisposition.isNullOrBlank()) {
                // RFC 5987 filename*=UTF-8''...
                val starRegex = Regex("""filename\*\s*=\s*(?:UTF-8|utf-8)?''([^;]+)""")
                starRegex.find(contentDisposition)?.groupValues?.getOrNull(1)?.let { encoded ->
                    val decoded = runCatching {
                        URLDecoder.decode(encoded.trim().trim('"'), StandardCharsets.UTF_8.name())
                    }.getOrDefault(encoded.trim().trim('"'))
                    if (decoded.isNotBlank()) return decoded
                }
                // Standard filename="..."
                val plainRegex = Regex("""filename\s*=\s*"?([^";]+)"?""", RegexOption.IGNORE_CASE)
                plainRegex.find(contentDisposition)?.groupValues?.getOrNull(1)?.let { candidate ->
                    if (candidate.isNotBlank()) return candidate.trim()
                }
            }
            val urlPath = resolvedUrl.substringBefore('?').substringBefore('#')
            val lastSeg = urlPath.substringAfterLast('/')
            val decoded = runCatching {
                URLDecoder.decode(lastSeg, StandardCharsets.UTF_8.name())
            }.getOrDefault(lastSeg)
            return if (decoded.isNotBlank()) decoded else "download_${System.currentTimeMillis()}"
        }
    }
}
