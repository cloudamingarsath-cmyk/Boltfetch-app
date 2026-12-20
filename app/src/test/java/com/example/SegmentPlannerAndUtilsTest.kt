package com.example

import com.example.download.engine.IntegrityVerifier
import com.example.download.engine.SegmentPlanner
import com.example.download.engine.ServerCapabilityProber
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SegmentPlannerAndUtilsTest {

    @Test
    fun `optimal connections scales with file size and range support`() {
        assertEquals(1, SegmentPlanner.calculateOptimalConnections(100L * 1024L * 1024L, supportsRange = false))
        assertEquals(1, SegmentPlanner.calculateOptimalConnections(-1L, supportsRange = true))
        assertEquals(1, SegmentPlanner.calculateOptimalConnections(128L * 1024L, supportsRange = true))
        assertEquals(2, SegmentPlanner.calculateOptimalConnections(1L * 1024L * 1024L, supportsRange = true))
        assertEquals(4, SegmentPlanner.calculateOptimalConnections(5L * 1024L * 1024L, supportsRange = true))
        assertEquals(8, SegmentPlanner.calculateOptimalConnections(25L * 1024L * 1024L, supportsRange = true))
        assertEquals(12, SegmentPlanner.calculateOptimalConnections(100L * 1024L * 1024L, supportsRange = true))
    }

    @Test
    fun `initial segments partition exact contiguous byte ranges with zero overlap`() {
        val total = 10_000_003L
        val segments = SegmentPlanner.buildInitialSegments("id-1", total, connectionCount = 4)
        assertEquals(4, segments.size)

        var expectedStart = 0L
        var covered = 0L
        segments.forEach { seg ->
            assertEquals(expectedStart, seg.startByte)
            assertTrue(seg.endByte >= seg.startByte)
            covered += (seg.endByte - seg.startByte + 1L)
            expectedStart = seg.endByte + 1L
        }
        assertEquals(total, covered)
        assertEquals(total - 1L, segments.last().endByte)
    }

    @Test
    fun `dynamic split divides remaining tail cleanly`() {
        val plan = SegmentPlanner.planSplit(
            startByte = 0L,
            endByte = 2L * 1024L * 1024L - 1L,
            downloadedBytes = 256L * 1024L
        )
        assertNotNull(plan)
        val p = plan!!
        assertEquals(p.updatedParentEndByte + 1L, p.newStartByte)
        assertEquals(2L * 1024L * 1024L - 1L, p.newEndByte)

        val tooSmall = SegmentPlanner.planSplit(
            startByte = 0L,
            endByte = 400L * 1024L,
            downloadedBytes = 200L * 1024L
        )
        assertNull(tooSmall)
    }

    @Test
    fun `filename parser supports RFC 5987 and standard content disposition`() {
        assertEquals(
            "report final.pdf",
            ServerCapabilityProber.extractFileName(
                "attachment; filename*=UTF-8''report%20final.pdf",
                "https://example.com/dl?id=12"
            )
        )
        assertEquals(
            "archive.zip",
            ServerCapabilityProber.extractFileName(
                "attachment; filename=\"archive.zip\"",
                "https://example.com/file"
            )
        )
        assertEquals(
            "video.mp4",
            ServerCapabilityProber.extractFileName(null, "https://cdn.example.com/path/video.mp4?token=abc")
        )
    }

    @Test
    fun `sha256 verifier computes accurate digest`() = runTest {
        val tmp = File.createTempFile("boltfetch_hash_", ".bin")
        try {
            tmp.writeText("BoltFetch")
            val sha = IntegrityVerifier.computeSha256(tmp)
            assertEquals(64, sha.length)
            assertTrue(IntegrityVerifier.matchesExpected(sha, sha.uppercase()) == true)
            assertTrue(IntegrityVerifier.matchesExpected(sha, "0".repeat(64)) == false)
        } finally {
            tmp.delete()
        }
    }
}
