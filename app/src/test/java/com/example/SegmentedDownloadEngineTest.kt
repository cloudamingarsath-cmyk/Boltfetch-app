package com.example

import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.SegmentStatus
import com.example.download.engine.IntegrityVerifier
import com.example.download.engine.SegmentedDownloadEngine
import com.example.download.engine.ServerCapabilityProber
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

class SegmentedDownloadEngineTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private lateinit var engine: SegmentedDownloadEngine
    private lateinit var prober: ServerCapabilityProber
    private lateinit var tempDir: File

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        engine = SegmentedDownloadEngine(client)
        prober = ServerCapabilityProber(client)
        tempDir = kotlin.io.path.createTempDirectory("boltfetch_engine_test_").toFile()
    }

    @After
    fun teardown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    private fun attachRangeDispatcher(payload: ByteArray, allowRange: Boolean = true, throttleBytesPerSec: Long? = null, rangeHits: AtomicInteger = AtomicInteger(0)) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Length", payload.size.toString())
                        .addHeader("Content-Type", "application/octet-stream")
                        .addHeader("ETag", "\"etag-test-1\"")
                        .apply { if (allowRange) addHeader("Accept-Ranges", "bytes") }
                }

                val rangeHeader = request.getHeader("Range")
                if (allowRange && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                    rangeHits.incrementAndGet()
                    val bounds = rangeHeader.removePrefix("bytes=").split("-")
                    val start = bounds[0].toInt()
                    val end = if (bounds.size > 1 && bounds[1].isNotBlank()) {
                        bounds[1].toInt().coerceAtMost(payload.lastIndex)
                    } else {
                        payload.lastIndex
                    }
                    val slice = payload.copyOfRange(start, end + 1)
                    val buffer = Buffer().write(slice)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/${payload.size}")
                        .addHeader("Content-Length", slice.size.toString())
                        .addHeader("ETag", "\"etag-test-1\"")
                        .setBody(buffer)
                        .apply {
                            if (throttleBytesPerSec != null) {
                                throttleBody(throttleBytesPerSec, 20, TimeUnit.MILLISECONDS)
                            }
                        }
                }

                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Length", payload.size.toString())
                    .setBody(Buffer().write(payload))
            }
        }
    }

    private class FakeListener : SegmentedDownloadEngine.Listener {
        val idCounter = AtomicLong(1L)
        val savedSegments = ConcurrentHashMap<Long, SegmentedDownloadEngine.SegmentStateSnapshot>()
        val bytesObserved = AtomicLong(0L)

        override fun onBytesRead(downloadId: String, segmentDbId: Long, deltaBytes: Long) {
            bytesObserved.addAndGet(deltaBytes)
        }

        override suspend fun onSegmentsInitialized(
            downloadId: String,
            segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
        ): List<SegmentedDownloadEngine.SegmentStateSnapshot> {
            savedSegments.clear()
            return segments.map { snap ->
                val id = idCounter.getAndIncrement()
                val withId = snap.copy(dbId = id)
                savedSegments[id] = withId
                withId
            }
        }

        override suspend fun onSegmentAdded(
            downloadId: String,
            segment: SegmentedDownloadEngine.SegmentStateSnapshot
        ): Long {
            val id = idCounter.getAndIncrement()
            savedSegments[id] = segment.copy(dbId = id)
            return id
        }

        override suspend fun onProgressPersist(
            downloadId: String,
            totalDownloaded: Long,
            segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
        ) {
            segments.forEach { if (it.dbId > 0L) savedSegments[it.dbId] = it }
        }
    }

    @Test
    fun `prober detects HTTP range support and content length via HEAD`() = runTest {
        val payload = ByteArray(2 * 1024 * 1024) { (it % 251).toByte() }
        attachRangeDispatcher(payload, allowRange = true)

        val result = prober.probe(server.url("/big_archive.zip").toString()).getOrThrow()
        assertTrue(result.supportsRange)
        assertEquals(payload.size.toLong(), result.contentLength)
        assertEquals("big_archive.zip", result.fileName)
        assertEquals("\"etag-test-1\"", result.eTag)
        assertTrue(result.recommendedConnections >= 2)
    }

    @Test
    fun `multi-connection segmented download produces byte-identical large file`() = runTest {
        // 4 MB deterministic random payload
        val payload = Random(42).nextBytes(4 * 1024 * 1024)
        val rangeHits = AtomicInteger(0)
        attachRangeDispatcher(payload, allowRange = true, rangeHits = rangeHits)

        val finalFile = File(tempDir, "large_4mb.bin")
        val partFile = File(tempDir, "large_4mb.bin.boltfetch.part")
        val listener = FakeListener()

        val result = engine.execute(
            spec = SegmentedDownloadEngine.RequestSpec(
                downloadId = "dl-large",
                url = server.url("/large_4mb.bin").toString(),
                partFile = partFile,
                finalFile = finalFile,
                totalBytes = payload.size.toLong(),
                supportsRange = true,
                targetConnections = 4,
                dynamicOptimization = true,
                eTag = "\"etag-test-1\"",
                lastModified = null,
                existingSegments = emptyList()
            ),
            handle = SegmentedDownloadEngine.DownloadHandle(),
            listener = listener
        )

        assertTrue("Expected Completed, got $result", result is SegmentedDownloadEngine.EngineResult.Completed)
        assertTrue("Expected parallel range requests >= 4, got ${rangeHits.get()}", rangeHits.get() >= 4)
        assertEquals(payload.size.toLong(), finalFile.length())
        assertArrayEquals(payload, finalFile.readBytes())

        // Verify SHA-256 matches
        val expectedFile = File(tempDir, "expected.bin").apply { writeBytes(payload) }
        assertEquals(IntegrityVerifier.computeSha256(expectedFile), IntegrityVerifier.computeSha256(finalFile))
    }

    @Test
    fun `pause and resume recovers exact bytes without corruption`() = runTest {
        val payload = Random(99).nextBytes(3 * 1024 * 1024)
        val pausedOnce = AtomicBoolean(false)
        attachRangeDispatcher(payload, allowRange = true, throttleBytesPerSec = 64L * 1024L)

        val finalFile = File(tempDir, "resumable.bin")
        val partFile = File(tempDir, "resumable.bin.boltfetch.part")
        val handle = SegmentedDownloadEngine.DownloadHandle()
        val listener = object : SegmentedDownloadEngine.Listener {
            val delegate = FakeListener()
            override fun onBytesRead(downloadId: String, segmentDbId: Long, deltaBytes: Long) {
                delegate.onBytesRead(downloadId, segmentDbId, deltaBytes)
                if (delegate.bytesObserved.get() > 512L * 1024L && pausedOnce.compareAndSet(false, true)) {
                    handle.requestPause()
                }
            }

            override suspend fun onSegmentsInitialized(
                downloadId: String,
                segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
            ) = delegate.onSegmentsInitialized(downloadId, segments)

            override suspend fun onSegmentAdded(
                downloadId: String,
                segment: SegmentedDownloadEngine.SegmentStateSnapshot
            ) = delegate.onSegmentAdded(downloadId, segment)

            override suspend fun onProgressPersist(
                downloadId: String,
                totalDownloaded: Long,
                segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
            ) = delegate.onProgressPersist(downloadId, totalDownloaded, segments)
        }

        // Phase 1: Start & pause mid-transfer
        val pauseResult = engine.execute(
            spec = SegmentedDownloadEngine.RequestSpec(
                downloadId = "dl-resume",
                url = server.url("/resumable.bin").toString(),
                partFile = partFile,
                finalFile = finalFile,
                totalBytes = payload.size.toLong(),
                supportsRange = true,
                targetConnections = 4,
                dynamicOptimization = false,
                eTag = "\"etag-test-1\"",
                lastModified = null,
                existingSegments = emptyList()
            ),
            handle = handle,
            listener = listener
        )

        assertTrue("Expected Paused, got $pauseResult", pauseResult is SegmentedDownloadEngine.EngineResult.Paused)
        val paused = pauseResult as SegmentedDownloadEngine.EngineResult.Paused
        assertTrue("Should have saved partial bytes", paused.downloadedBytes > 0L)
        assertTrue("Should be incomplete when paused", paused.downloadedBytes < payload.size.toLong())

        // Phase 2: Resume from persisted segments at full speed
        attachRangeDispatcher(payload, allowRange = true, throttleBytesPerSec = null)
        val savedEntities = paused.segments.map {
            DownloadSegmentEntity(
                id = it.dbId,
                downloadId = "dl-resume",
                segmentIndex = it.segmentIndex,
                startByte = it.startByte,
                endByte = it.endByte,
                downloadedBytes = it.downloadedBytes,
                status = SegmentStatus.PAUSED.name
            )
        }

        val resumeResult = engine.execute(
            spec = SegmentedDownloadEngine.RequestSpec(
                downloadId = "dl-resume",
                url = server.url("/resumable.bin").toString(),
                partFile = partFile,
                finalFile = finalFile,
                totalBytes = payload.size.toLong(),
                supportsRange = true,
                targetConnections = 4,
                dynamicOptimization = false,
                eTag = "\"etag-test-1\"",
                lastModified = null,
                existingSegments = savedEntities
            ),
            handle = SegmentedDownloadEngine.DownloadHandle(),
            listener = FakeListener()
        )

        assertTrue("Expected Completed after resume, got $resumeResult", resumeResult is SegmentedDownloadEngine.EngineResult.Completed)
        assertArrayEquals(payload, finalFile.readBytes())
    }

    @Test
    fun `server without range support falls back cleanly to single stream`() = runTest {
        val payload = Random(7).nextBytes(1024 * 1024)
        attachRangeDispatcher(payload, allowRange = false)

        val finalFile = File(tempDir, "single_stream.bin")
        val partFile = File(tempDir, "single_stream.bin.boltfetch.part")
        val result = engine.execute(
            spec = SegmentedDownloadEngine.RequestSpec(
                downloadId = "dl-single",
                url = server.url("/single_stream.bin").toString(),
                partFile = partFile,
                finalFile = finalFile,
                totalBytes = payload.size.toLong(),
                supportsRange = true, // intentionally true to prove graceful 200 OK fallback!
                targetConnections = 4,
                dynamicOptimization = true,
                eTag = null,
                lastModified = null,
                existingSegments = emptyList()
            ),
            handle = SegmentedDownloadEngine.DownloadHandle(),
            listener = FakeListener()
        )

        assertTrue("Expected Completed via single-stream fallback, got $result", result is SegmentedDownloadEngine.EngineResult.Completed)
        assertArrayEquals(payload, finalFile.readBytes())
    }

    @Test
    fun `multiple simultaneous parallel downloads complete intact`() = runTest {
        val payload = Random(123).nextBytes(2 * 1024 * 1024)
        attachRangeDispatcher(payload, allowRange = true)

        coroutineScope {
            val d1 = async {
                val f = File(tempDir, "parallel_1.bin")
                engine.execute(
                    spec = SegmentedDownloadEngine.RequestSpec(
                        downloadId = "p1",
                        url = server.url("/parallel_1.bin").toString(),
                        partFile = File(tempDir, "parallel_1.bin.part"),
                        finalFile = f,
                        totalBytes = payload.size.toLong(),
                        supportsRange = true,
                        targetConnections = 4,
                        dynamicOptimization = true,
                        eTag = "\"etag-test-1\"",
                        lastModified = null,
                        existingSegments = emptyList()
                    ),
                    handle = SegmentedDownloadEngine.DownloadHandle(),
                    listener = FakeListener()
                ) to f
            }
            val d2 = async {
                val f = File(tempDir, "parallel_2.bin")
                engine.execute(
                    spec = SegmentedDownloadEngine.RequestSpec(
                        downloadId = "p2",
                        url = server.url("/parallel_2.bin").toString(),
                        partFile = File(tempDir, "parallel_2.bin.part"),
                        finalFile = f,
                        totalBytes = payload.size.toLong(),
                        supportsRange = true,
                        targetConnections = 4,
                        dynamicOptimization = true,
                        eTag = "\"etag-test-1\"",
                        lastModified = null,
                        existingSegments = emptyList()
                    ),
                    handle = SegmentedDownloadEngine.DownloadHandle(),
                    listener = FakeListener()
                ) to f
            }

            val (r1, f1) = d1.await()
            val (r2, f2) = d2.await()
            assertTrue(r1 is SegmentedDownloadEngine.EngineResult.Completed)
            assertTrue(r2 is SegmentedDownloadEngine.EngineResult.Completed)
            assertArrayEquals(payload, f1.readBytes())
            assertArrayEquals(payload, f2.readBytes())
        }
    }
}
