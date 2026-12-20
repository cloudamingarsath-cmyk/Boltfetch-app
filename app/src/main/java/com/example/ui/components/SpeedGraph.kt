package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.data.model.SpeedSample
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.VividAzure

@Composable
fun SpeedGraph(
    samples: List<SpeedSample>,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    lineColor: Color = ElectricCyan,
    secondaryColor: Color = VividAzure,
    gridColor: Color = ObsidianBorder.copy(alpha = 0.65f)
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        if (width <= 0f || height <= 0f) return@Canvas

        val verticalPadding = 8.dp.toPx()
        val chartHeight = (height - verticalPadding * 2f).coerceAtLeast(1f)

        // Subtle dashed horizontal grid lines (25%, 50%, 75%)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
        for (i in 1..3) {
            val y = verticalPadding + chartHeight * (i / 4f)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(width, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect
            )
        }

        // Baseline
        drawLine(
            color = gridColor.copy(alpha = 0.9f),
            start = Offset(0f, height - verticalPadding),
            end = Offset(width, height - verticalPadding),
            strokeWidth = 1.dp.toPx()
        )

        if (samples.size < 2) return@Canvas

        val maxRaw = samples.maxOfOrNull { it.bytesPerSec } ?: 0L
        val scaleMax = maxOf(maxRaw.toFloat() * 1.18f, 1024f * 256f) // min 256 KB/s ceiling for clean flat baseline

        val stepX = width / (samples.size - 1).coerceAtLeast(1)
        val points = samples.mapIndexed { index, sample ->
            val x = index * stepX
            val normalized = (sample.bytesPerSec.toFloat() / scaleMax).coerceIn(0f, 1f)
            val y = verticalPadding + chartHeight * (1f - normalized)
            Offset(x, y)
        }

        val linePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                val prev = points[i - 1]
                val curr = points[i]
                val controlX = (prev.x + curr.x) / 2f
                cubicTo(controlX, prev.y, controlX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(points.last().x, height - verticalPadding)
            lineTo(points.first().x, height - verticalPadding)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = if (isActive) 0.32f else 0.12f),
                    secondaryColor.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                startY = verticalPadding,
                endY = height - verticalPadding
            )
        )

        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(
                colors = listOf(secondaryColor.copy(alpha = 0.65f), lineColor)
            ),
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Live endpoint dot
        val lastPt = points.last()
        if (isActive && samples.last().bytesPerSec > 0L) {
            drawCircle(
                color = lineColor.copy(alpha = 0.28f),
                radius = 9.dp.toPx(),
                center = lastPt
            )
            drawCircle(
                color = lineColor,
                radius = 3.8.dp.toPx(),
                center = lastPt
            )
        }
    }
}
