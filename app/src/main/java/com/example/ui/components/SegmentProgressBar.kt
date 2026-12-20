package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.DownloadStatus
import com.example.data.db.SegmentStatus
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.RoseError
import com.example.ui.theme.VividAzure

@Composable
fun SegmentProgressBar(
    segments: List<DownloadSegmentEntity>,
    totalBytes: Long,
    overallProgress: Float,
    downloadStatus: DownloadStatus,
    modifier: Modifier = Modifier,
    barHeight: Dp = 6.dp
) {
    val trackColor = ObsidianBorder.copy(alpha = 0.55f)
    val primaryColor = when (downloadStatus) {
        DownloadStatus.COMPLETED -> EmeraldVerified
        DownloadStatus.PAUSED -> AmberPaused
        DownloadStatus.FAILED, DownloadStatus.CANCELLED -> RoseError
        else -> ElectricCyan
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
    ) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)

        // Track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = radius
        )

        if (segments.isEmpty() || totalBytes <= 0L) {
            val fillWidth = (w * overallProgress.coerceIn(0f, 1f))
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset.Zero,
                    size = Size(fillWidth, h),
                    cornerRadius = radius
                )
            }
            return@Canvas
        }

        val gapPx = if (segments.size > 1) 2.dp.toPx() else 0f

        segments.forEachIndexed { idx, seg ->
            if (seg.endByte < seg.startByte) return@forEachIndexed
            val segStartFrac = (seg.startByte.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            val segEndFrac = ((seg.endByte + 1L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            val xStart = segStartFrac * w + if (idx > 0) gapPx / 2f else 0f
            val xEnd = segEndFrac * w - if (idx < segments.lastIndex) gapPx / 2f else 0f
            val segWidth = (xEnd - xStart).coerceAtLeast(1f)

            val segStatus = runCatching { SegmentStatus.valueOf(seg.status) }.getOrDefault(SegmentStatus.PENDING)
            val segColor = when {
                downloadStatus == DownloadStatus.COMPLETED || segStatus == SegmentStatus.COMPLETED -> EmeraldVerified
                downloadStatus == DownloadStatus.PAUSED || segStatus == SegmentStatus.PAUSED -> AmberPaused
                downloadStatus == DownloadStatus.FAILED || segStatus == SegmentStatus.FAILED -> RoseError
                idx % 2 == 0 -> ElectricCyan
                else -> VividAzure
            }

            // Subtle segment slot backdrop
            drawRoundRect(
                color = trackColor.copy(alpha = 0.85f),
                topLeft = Offset(xStart, 0f),
                size = Size(segWidth, h),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )

            // Filled portion of this exact byte range
            val filledFrac = seg.progressFraction.coerceIn(0f, 1f)
            val fillW = segWidth * filledFrac
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = segColor,
                    topLeft = Offset(xStart, 0f),
                    size = Size(fillW, h),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}
