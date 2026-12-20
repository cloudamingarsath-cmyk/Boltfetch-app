package com.example.download.engine

import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.SegmentStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-performance multi-connection HTTP download engine using OkHttp and positional FileChannel I/O.
 * Supports true parallel byte-range requests, dynamic work stealing, safe pause/resume with ETag
 * validation, exponential backoff retries, and zero-fake-speed atomic byte tracking.
 */
class SegmentedDownloadEngine(
    private val client: OkHttpClient
) {
    sealed class EngineResult {
        data class Completed(
            val totalBytes: Long,
            val file: File,
            val finalSegments: List<SegmentStateSnapshot>
        ) : EngineResult()

        data class Paused(
            val downloadedBytes: Long,
            val segments: List<SegmentStateSnapshot>
        ) : EngineResult()

        data object Cancelled : EngineResult()

        data class Failed(
            val message: String,
            val downloadedBytes: Long,
            val segments: List<SegmentStateSnapshot>
        ) : EngineResult()
    }

    data class SegmentStateSnapshot(
        val dbId: Long,
        val segmentIndex: Int,
        val startByte: Long,
        val endByte: Long,
        val downloadedBytes: Long,
        val status: SegmentStatus,
        val speedBytesPerSec: Long
    )

    class DownloadHandle {
        val paused = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        private val activeCalls = Collections.synchronizedSet(mutableSetOf<Call>())

        fun registerCall(call: Call) {
            activeCalls.add(call)
            if (paused.get() || cancelled.get()) {
                call.cancel()
            }
        }

        fun unregisterCall(call: Call) {
            activeCalls.remove(call)
        }

        fun requestPause() {
            paused.set(true)
            cancelActiveCalls()
        }

        fun requestCancel() {
            cancelled.set(true)
            cancelActiveCalls()
        }

        private fun cancelActiveCalls() {
            val snapshot = synchronized(activeCalls) { activeCalls.toList() }
            snapshot.forEach { runCatching { it.cancel() } }
        }
    }

    data class RequestSpec(
        val downloadId: String,
        val url: String,
        val partFile: File,
        val finalFile: File,
        val totalBytes: Long,
        val supportsRange: Boolean,
        val targetConnections: Int,
        val dynamicOptimization: Boolean,
        val eTag: String?,
        val lastModified: String?,
        val existingSegments: List<DownloadSegmentEntity>
    )

    interface Listener {
        fun onBytesRead(downloadId: String, segmentDbId: Long, deltaBytes: Long)
        suspend fun onSegmentsInitialized(downloadId: String, segments: List<SegmentStateSnapshot>): List<SegmentStateSnapshot>
        suspend fun onSegmentAdded(downloadId: String, segment: SegmentStateSnapshot): Long
        suspend fun onProgressPersist(downloadId: String, totalDownloaded: Long, segments: List<SegmentStateSnapshot>)
    }

    private class MutableSegment(
        @Volatile var dbId: Long,
        val segmentIndex: Int,
        val startByte: Long,
        @Volatile var endByte: Long,
        val downloaded: AtomicLong,
        @Volatile var status: SegmentStatus,
        val lastSpeedBytesPerSec: AtomicLong = AtomicLong(0L),
        val active: AtomicBoolean = AtomicBoolean(false),
        val windowBytes: AtomicLong = AtomicLong(0L)
    ) {
        fun remainingBytes(): Long {
            if (endByte < startByte) return Long.MAX_VALUE
            return (endByte - (startByte + downloaded.get()) + 1L).coerceAtLeast(0L)
        }

        fun isDone(): Boolean = endByte >= startByte && (startByte + downloaded.get() > endByte)

        fun toSnapshot(): SegmentStateSnapshot = SegmentStateSnapshot(
            dbId = dbId,
            segmentIndex = segmentIndex,
            startByte = startByte,
            endByte = endByte,
            downloadedBytes = downloaded.get(),
            status = status,
            speedBytesPerSec = lastSpeedBytesPerSec.get()
        )
    }

    suspend fun execute(
        spec: RequestSpec,
        handle: DownloadHandle,
        listener: Listener
    ): EngineResult = withContext(Dispatchers.IO) {
        val parentDir = spec.partFile.parentFile
        if (parentDir != null && !parentDir.exists()) parentDir.mkdirs()

        // If resuming a ranged download but the part file vanished, we must reset segments
        val canResumeExisting = spec.existingSegments.isNotEmpty() &&
            spec.partFile.exists() &&
            spec.supportsRange &&
            spec.totalBytes > 0L

        var segments = if (canResumeExisting) {
            spec.existingSegments.map { entity ->
                val segStatus = runCatching { SegmentStatus.valueOf(entity.status) }
                    .getOrDefault(SegmentStatus.PENDING)
                val isComplete = entity.endByte >= entity.startByte &&
                    entity.downloadedBytes >= (entity.endByte - entity.startByte + 1L)
                MutableSegment(
                    dbId = entity.id,
                    segmentIndex = entity.segmentIndex,
                    startByte = entity.startByte,
                    endByte = entity.endByte,
                    downloaded = AtomicLong(entity.downloadedBytes.coerceAtLeast(0L)),
                    status = if (isComplete) SegmentStatus.COMPLETED else if (segStatus == SegmentStatus.ACTIVE) SegmentStatus.PENDING else segStatus
                )
            }.toMutableList()
        } else {
            // Fresh download: clear stale partial file
            if (spec.partFile.exists()) spec.partFile.delete()
            val planned = SegmentPlanner.buildInitialSegments(
                downloadId = spec.downloadId,
                contentLength = spec.totalBytes,
                connectionCount = if (spec.supportsRange) spec.targetConnections else 1
            )
            val snapshots = planned.map {
                SegmentStateSnapshot(
                    dbId = 0L,
                    segmentIndex = it.segmentIndex,
                    startByte = it.startByte,
                    endByte = it.endByte,
                    downloadedBytes = 0L,
                    status = SegmentStatus.PENDING,
                    speedBytesPerSec = 0L
                )
            }
            val persisted = listener.onSegmentsInitialized(spec.downloadId, snapshots)
            persisted.map { s ->
                MutableSegment(
                    dbId = s.dbId,
                    segmentIndex = s.segmentIndex,
                    startByte = s.startByte,
                    endByte = s.endByte,
                    downloaded = AtomicLong(s.downloadedBytes),
                    status = s.status
                )
            }.toMutableList()
        }

        val stateMutex = Mutex()
        val nextSegmentIndex = AtomicInteger((segments.maxOfOrNull { it.segmentIndex } ?: -1) + 1)
        val fallbackToSingleStream = AtomicBoolean(false)
        val fatalError = ConcurrentHashMap<String, String>()
        val validator = spec.eTag?.takeIf { it.isNotBlank() } ?: spec.lastModified?.takeIf { it.isNotBlank() }
        val totalDownloaded = AtomicLong(segments.sumOf { it.downloaded.get() })

        val raf = RandomAccessFile(spec.partFile, "rw")
        val channel = raf.channel

        try {
            // Pre-allocate file size when known and space permits for cleaner contiguous layout
            if (spec.totalBytes > 0L && raf.length() < spec.totalBytes) {
                try {
                    if (parentDir == null || parentDir.usableSpace > spec.totalBytes + 4L * 1024L * 1024L) {
                        raf.setLength(spec.totalBytes)
                    }
                } catch (_: IOException) {
                    // Proceed without pre-allocation; FileChannel positional write will extend file
                }
            }

            // Periodic persistence + speed snapshot loop
            val progressJob: Job = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                var lastTickNanos = System.nanoTime()
                while (!handle.paused.get() && !handle.cancelled.get()) {
                    delay(PERSIST_INTERVAL_MS)
                    val now = System.nanoTime()
                    val elapsedSec = ((now - lastTickNanos) / 1_000_000_000.0).coerceAtLeast(0.05)
                    lastTickNanos = now

                    val snaps = stateMutex.withLock {
                        segments.map { seg ->
                            val delta = seg.windowBytes.getAndSet(0L)
                            val speed = (delta / elapsedSec).toLong()
                            seg.lastSpeedBytesPerSec.set(speed)
                            seg.toSnapshot()
                        }
                    }
                    listener.onProgressPersist(spec.downloadId, totalDownloaded.get(), snaps)
                }
            }

            try {
                runWorkerPool(
                    spec = spec,
                    handle = handle,
                    listener = listener,
                    channel = channel,
                    segments = segments,
                    stateMutex = stateMutex,
                    nextSegmentIndex = nextSegmentIndex,
                    totalDownloaded = totalDownloaded,
                    validator = validator,
                    fallbackToSingleStream = fallbackToSingleStream,
                    fatalError = fatalError
                )

                // If server rejected Range with 200 OK mid-flight, transparently restart single-stream
                if (fallbackToSingleStream.get() && !handle.paused.get() && !handle.cancelled.get()) {
                    fatalError.clear()
                    totalDownloaded.set(0L)
                    runCatching { channel.truncate(0L) }
                    val singleSnap = SegmentStateSnapshot(
                        dbId = 0L,
                        segmentIndex = 0,
                        startByte = 0L,
                        endByte = if (spec.totalBytes > 0L) spec.totalBytes - 1L else -1L,
                        downloadedBytes = 0L,
                        status = SegmentStatus.PENDING,
                        speedBytesPerSec = 0L
                    )
                    val persisted = listener.onSegmentsInitialized(spec.downloadId, listOf(singleSnap))
                    val singleSeg = MutableSegment(
                        dbId = persisted.firstOrNull()?.dbId ?: 0L,
                        segmentIndex = 0,
                        startByte = 0L,
                        endByte = singleSnap.endByte,
                        downloaded = AtomicLong(0L),
                        status = SegmentStatus.PENDING
                    )
                    stateMutex.withLock {
                        segments.clear()
                        segments.add(singleSeg)
                    }
                    runSingleStream(
                        spec = spec,
                        segment = singleSeg,
                        handle = handle,
                        listener = listener,
                        channel = channel,
                        totalDownloaded = totalDownloaded,
                        fatalError = fatalError
                    )
                }
            } finally {
                progressJob.cancelAndJoin()
                runCatching { channel.force(true) }
            }
        } finally {
            runCatching { channel.close() }
            runCatching { raf.close() }
        }

        val finalSnapshots = stateMutex.withLock {
            segments.sortedBy { it.segmentIndex }.map { it.toSnapshot() }
        }

        if (handle.cancelled.get()) {
            runCatching { spec.partFile.delete() }
            return@withContext EngineResult.Cancelled
        }

        if (handle.paused.get()) {
            val pausedSnaps = finalSnapshots.map {
                if (it.status == SegmentStatus.ACTIVE) it.copy(status = SegmentStatus.PAUSED, speedBytesPerSec = 0L)
                else it.copy(speedBytesPerSec = 0L)
            }
            listener.onProgressPersist(spec.downloadId, totalDownloaded.get(), pausedSnaps)
            return@withContext EngineResult.Paused(totalDownloaded.get(), pausedSnaps)
        }

        val firstError = fatalError.values.firstOrNull()
        if (firstError != null) {
            return@withContext EngineResult.Failed(firstError, totalDownloaded.get(), finalSnapshots)
        }

        // Verify byte length matches Content-Length when known
        val actualLength = totalDownloaded.get()
        if (spec.totalBytes > 0L && actualLength != spec.totalBytes) {
            return@withContext EngineResult.Failed(
                message = "Incomplete transfer: received $actualLength of ${spec.totalBytes} bytes",
                downloadedBytes = actualLength,
                segments = finalSnapshots
            )
        }

        // Trim extra pre-allocated tail if unknown length or shrink check
        if (spec.totalBytes > 0L && spec.partFile.length() > spec.totalBytes) {
            RandomAccessFile(spec.partFile, "rw").use { it.setLength(spec.totalBytes) }
        }

        // Atomic move to final destination
        if (spec.finalFile.exists()) spec.finalFile.delete()
        val moved = spec.partFile.renameTo(spec.finalFile)
        if (!moved) {
            spec.partFile.copyTo(spec.finalFile, overwrite = true)
            spec.partFile.delete()
        }

        val doneSnaps = finalSnapshots.map { it.copy(status = SegmentStatus.COMPLETED, speedBytesPerSec = 0L) }
        listener.onProgressPersist(spec.downloadId, actualLength, doneSnaps)

        EngineResult.Completed(
            totalBytes = actualLength,
            file = spec.finalFile,
            finalSegments = doneSnaps
        )
    }

    private suspend fun runWorkerPool(
        spec: RequestSpec,
        handle: DownloadHandle,
        listener: Listener,
        channel: FileChannel,
        segments: MutableList<MutableSegment>,
        stateMutex: Mutex,
        nextSegmentIndex: AtomicInteger,
        totalDownloaded: AtomicLong,
        validator: String?,
        fallbackToSingleStream: AtomicBoolean,
        fatalError: ConcurrentHashMap<String, String>
    ) = coroutineScope {
        val workerCount = if (spec.supportsRange && spec.totalBytes > 0L) {
            spec.targetConnections.coerceIn(1, SegmentPlanner.MAX_MANUAL_CONNECTIONS)
        } else {
            1
        }

        val jobs = (0 until workerCount).map {
            launch(Dispatchers.IO) {
                while (!handle.paused.get() && !handle.cancelled.get() &&
                    !fallbackToSingleStream.get() && fatalError.isEmpty()
                ) {
                    val claimed = claimOrStealSegment(
                        spec = spec,
                        segments = segments,
                        stateMutex = stateMutex,
                        nextSegmentIndex = nextSegmentIndex,
                        listener = listener
                    ) ?: break

                    downloadSegmentWithRetry(
                        spec = spec,
                        segment = claimed,
                        handle = handle,
                        listener = listener,
                        channel = channel,
                        totalDownloaded = totalDownloaded,
                        validator = validator,
                        fallbackToSingleStream = fallbackToSingleStream,
                        fatalError = fatalError
                    )
                }
            }
        }
        jobs.forEach { it.join() }
    }

    private suspend fun claimOrStealSegment(
        spec: RequestSpec,
        segments: MutableList<MutableSegment>,
        stateMutex: Mutex,
        nextSegmentIndex: AtomicInteger,
        listener: Listener
    ): MutableSegment? {
        // First look for pending/failed/paused segment under lock
        stateMutex.withLock {
            val pending = segments.firstOrNull {
                !it.active.get() && !it.isDone() &&
                    (it.status == SegmentStatus.PENDING || it.status == SegmentStatus.PAUSED || it.status == SegmentStatus.FAILED)
            }
            if (pending != null) {
                pending.active.set(true)
                pending.status = SegmentStatus.ACTIVE
                return pending
            }
        }

        // Dynamic Connection Optimization: steal half of the slowest segment with enough remaining bytes
        if (!spec.dynamicOptimization || !spec.supportsRange || spec.totalBytes <= 0L) {
            return null
        }

        val splitResult = stateMutex.withLock {
            val candidate = segments
                .filter { it.active.get() && it.endByte >= it.startByte }
                .maxByOrNull { it.remainingBytes() }
                ?: return null

            val plan = SegmentPlanner.planSplit(
                startByte = candidate.startByte,
                endByte = candidate.endByte,
                downloadedBytes = candidate.downloaded.get()
            ) ?: return null

            candidate.endByte = plan.updatedParentEndByte
            val newSeg = MutableSegment(
                dbId = 0L,
                segmentIndex = nextSegmentIndex.getAndIncrement(),
                startByte = plan.newStartByte,
                endByte = plan.newEndByte,
                downloaded = AtomicLong(0L),
                status = SegmentStatus.ACTIVE,
                active = AtomicBoolean(true)
            )
            segments.add(newSeg)
            candidate.toSnapshot() to newSeg
        }

        val (_, newSeg) = splitResult
        val newDbId = listener.onSegmentAdded(spec.downloadId, newSeg.toSnapshot())
        newSeg.dbId = newDbId
        return newSeg
    }

    private suspend fun downloadSegmentWithRetry(
        spec: RequestSpec,
        segment: MutableSegment,
        handle: DownloadHandle,
        listener: Listener,
        channel: FileChannel,
        totalDownloaded: AtomicLong,
        validator: String?,
        fallbackToSingleStream: AtomicBoolean,
        fatalError: ConcurrentHashMap<String, String>
    ) {
        var attempt = 0
        try {
            while (attempt <= MAX_RETRIES && !handle.paused.get() && !handle.cancelled.get() &&
                !fallbackToSingleStream.get() && fatalError.isEmpty()
            ) {
                try {
                    val startOffset = segment.startByte + segment.downloaded.get()
                    val endByte = segment.endByte
                    if (endByte >= segment.startByte && startOffset > endByte) {
                        segment.status = SegmentStatus.COMPLETED
                        return
                    }

                    val reqBuilder = Request.Builder()
                        .url(spec.url)
                        .get()
                        .header("User-Agent", ServerCapabilityProber.USER_AGENT)
                        .header("Accept-Encoding", "identity")

                    if (spec.supportsRange && endByte >= segment.startByte) {
                        reqBuilder.header("Range", "bytes=$startOffset-$endByte")
                        if (!validator.isNullOrBlank() && startOffset > 0L) {
                            reqBuilder.header("If-Range", validator)
                        }
                    }

                    val call = client.newCall(reqBuilder.build())
                    handle.registerCall(call)
                    try {
                        call.execute().use { response ->
                            if (handle.paused.get() || handle.cancelled.get()) return

                            if (spec.supportsRange && endByte >= segment.startByte) {
                                if (response.code == 200) {
                                    // Server ignored Range or validator changed (resource updated on server)
                                    fallbackToSingleStream.set(true)
                                    return
                                }
                                if (response.code == 416) {
                                    if (segment.isDone()) {
                                        segment.status = SegmentStatus.COMPLETED
                                        return
                                    }
                                    throw IOException("Range not satisfiable (HTTP 416)")
                                }
                                if (response.code != 206) {
                                    throw IOException("Unexpected HTTP ${response.code} ${response.message}")
                                }
                            } else if (!response.isSuccessful) {
                                throw IOException("HTTP ${response.code} ${response.message}")
                            }

                            val body = response.body ?: throw IOException("Empty response body")
                            body.byteStream().use { input ->
                                val buffer = ByteArray(IO_BUFFER_SIZE)
                                var position = segment.startByte + segment.downloaded.get()

                                while (!handle.paused.get() && !handle.cancelled.get() && !fallbackToSingleStream.get()) {
                                    // Re-read dynamic endByte in case another worker stole our tail
                                    val dynamicEnd = segment.endByte
                                    val maxToRead = if (dynamicEnd >= segment.startByte) {
                                        val remaining = dynamicEnd - position + 1L
                                        if (remaining <= 0L) break
                                        minOf(buffer.size.toLong(), remaining).toInt()
                                    } else {
                                        buffer.size
                                    }

                                    val read = input.read(buffer, 0, maxToRead)
                                    if (read <= 0) break

                                    // Write strictly up to current dynamic endByte
                                    val allowedWrite = if (segment.endByte >= segment.startByte) {
                                        val rem = segment.endByte - position + 1L
                                        if (rem <= 0L) break
                                        minOf(read.toLong(), rem).toInt()
                                    } else {
                                        read
                                    }

                                    val byteBuf = ByteBuffer.wrap(buffer, 0, allowedWrite)
                                    var written = 0
                                    while (byteBuf.hasRemaining()) {
                                        written += channel.write(byteBuf, position + written)
                                    }

                                    position += allowedWrite
                                    segment.downloaded.addAndGet(allowedWrite.toLong())
                                    segment.windowBytes.addAndGet(allowedWrite.toLong())
                                    totalDownloaded.addAndGet(allowedWrite.toLong())
                                    listener.onBytesRead(spec.downloadId, segment.dbId, allowedWrite.toLong())
                                }
                            }
                        }
                    } finally {
                        handle.unregisterCall(call)
                    }

                    if (handle.paused.get() || handle.cancelled.get() || fallbackToSingleStream.get()) {
                        return
                    }

                    // Check completion
                    if (segment.endByte < segment.startByte || segment.isDone()) {
                        segment.status = SegmentStatus.COMPLETED
                        segment.lastSpeedBytesPerSec.set(0L)
                        return
                    } else {
                        throw IOException("Connection closed prematurely at offset ${segment.startByte + segment.downloaded.get()}")
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: IOException) {
                    if (handle.paused.get() || handle.cancelled.get() || fallbackToSingleStream.get()) return
                    attempt++
                    if (attempt > MAX_RETRIES) {
                        segment.status = SegmentStatus.FAILED
                        segment.lastSpeedBytesPerSec.set(0L)
                        fatalError["seg_${segment.segmentIndex}"] = e.message ?: "Network error"
                        return
                    }
                    delay((1L shl attempt) * 400L) // Exponential backoff: 800ms, 1.6s, 3.2s
                }
            }
        } finally {
            segment.active.set(false)
        }
    }

    private suspend fun runSingleStream(
        spec: RequestSpec,
        segment: MutableSegment,
        handle: DownloadHandle,
        listener: Listener,
        channel: FileChannel,
        totalDownloaded: AtomicLong,
        fatalError: ConcurrentHashMap<String, String>
    ) {
        val req = Request.Builder()
            .url(spec.url)
            .get()
            .header("User-Agent", ServerCapabilityProber.USER_AGENT)
            .header("Accept-Encoding", "identity")
            .build()
        val call = client.newCall(req)
        handle.registerCall(call)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    fatalError["single"] = "HTTP ${response.code} ${response.message}"
                    segment.status = SegmentStatus.FAILED
                    return
                }
                val body = response.body ?: run {
                    fatalError["single"] = "Empty response body"
                    segment.status = SegmentStatus.FAILED
                    return
                }
                body.byteStream().use { input ->
                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    var position = 0L
                    while (!handle.paused.get() && !handle.cancelled.get()) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        val byteBuf = ByteBuffer.wrap(buffer, 0, read)
                        var written = 0
                        while (byteBuf.hasRemaining()) {
                            written += channel.write(byteBuf, position + written)
                        }
                        position += read
                        segment.downloaded.addAndGet(read.toLong())
                        segment.windowBytes.addAndGet(read.toLong())
                        totalDownloaded.addAndGet(read.toLong())
                        listener.onBytesRead(spec.downloadId, segment.dbId, read.toLong())
                    }
                }
                if (!handle.paused.get() && !handle.cancelled.get()) {
                    segment.status = SegmentStatus.COMPLETED
                }
            }
        } catch (e: IOException) {
            if (!handle.paused.get() && !handle.cancelled.get()) {
                segment.status = SegmentStatus.FAILED
                fatalError["single"] = e.message ?: "Network error"
            }
        } finally {
            handle.unregisterCall(call)
            segment.active.set(false)
        }
    }

    companion object {
        private const val IO_BUFFER_SIZE = 32 * 1024 // 32 KB tuned for mobile throughput & low GC churn
        private const val PERSIST_INTERVAL_MS = 450L
        private const val MAX_RETRIES = 3
    }
}
