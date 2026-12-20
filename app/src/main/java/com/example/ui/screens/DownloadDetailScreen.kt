package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.DownloadStatus
import com.example.data.db.IntegrityStatus
import com.example.data.db.SegmentStatus
import com.example.data.model.DownloadTaskUi
import com.example.data.model.FormatUtils
import com.example.ui.components.CategoryBadge
import com.example.ui.components.SegmentProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.MonoMetricMedium
import com.example.ui.theme.MonoMetricSmall
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DownloadDetailScreen(
    task: DownloadTaskUi,
    isVerifying: Boolean,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpenFile: () -> Unit,
    onShareFile: () -> Unit,
    onDelete: () -> Unit,
    onVerifySha256: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Bar
        item(key = "topbar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = TextPrimary
                        )
                    }
                    Text(
                        text = "Download Details",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("detail_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = RoseError
                    )
                }
            }
        }

        // Hero File Summary
        item(key = "hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(category = task.category)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = task.entity.fileName,
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            StatusPill(
                                status = task.status,
                                connections = task.segments.size.coerceAtLeast(task.entity.connectionCount),
                                supportsRange = task.entity.supportsRange,
                                integrityStatus = task.integrityStatus
                            )
                        }
                    }

                    SegmentProgressBar(
                        segments = task.segments,
                        totalBytes = task.entity.totalBytes,
                        overallProgress = task.progressFraction,
                        downloadStatus = task.status,
                        barHeight = 10.dp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("PROGRESS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                text = if (task.entity.totalBytes > 0L) "${task.progressPercent}%" else "Live",
                                style = MonoMetricMedium,
                                color = ElectricCyan
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("SPEED", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                text = if (task.status == DownloadStatus.DOWNLOADING) {
                                    FormatUtils.formatSpeedSmart(task.liveSpeedBytesPerSec)
                                } else {
                                    FormatUtils.formatSpeedSmart(task.entity.averageSpeedBytesPerSec)
                                },
                                style = MonoMetricMedium,
                                color = TextPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("ETA", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(
                                text = FormatUtils.formatEta(task.etaSeconds),
                                style = MonoMetricMedium,
                                color = TextSecondary
                            )
                        }
                    }

                    // Primary Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (task.status) {
                            DownloadStatus.DOWNLOADING, DownloadStatus.PROBING -> {
                                Button(
                                    onClick = onPause,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = TextOnAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_pause))
                                }
                            }

                            DownloadStatus.PAUSED, DownloadStatus.QUEUED -> {
                                Button(
                                    onClick = onResume,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = TextOnAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_resume))
                                }
                            }

                            DownloadStatus.FAILED -> {
                                Button(
                                    onClick = onRetry,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AmberPaused,
                                        contentColor = TextOnAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_retry))
                                }
                            }

                            DownloadStatus.COMPLETED -> {
                                Button(
                                    onClick = onOpenFile,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldVerified,
                                        contentColor = TextOnAccent
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_open))
                                }
                                OutlinedButton(
                                    onClick = onShareFile,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_share), color = TextPrimary)
                                }
                            }

                            else -> Unit
                        }
                    }
                }
            }
        }

        // Integrity Check Card
        item(key = "integrity") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = when (task.integrityStatus) {
                                    IntegrityStatus.VERIFIED -> EmeraldVerified
                                    IntegrityStatus.MISMATCH, IntegrityStatus.FAILED -> RoseError
                                    else -> ElectricCyan
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Integrity (SHA-256)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                        if (task.status == DownloadStatus.COMPLETED) {
                            OutlinedButton(
                                onClick = onVerifySha256,
                                enabled = !isVerifying,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f))
                            ) {
                                if (isVerifying) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = ElectricCyan,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text(stringResource(R.string.action_verify_hash), color = ElectricCyan)
                                }
                            }
                        }
                    }

                    val hash = task.entity.actualSha256
                    if (!hash.isNullOrBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = hash,
                                style = MonoMetricSmall,
                                color = if (task.integrityStatus == IntegrityStatus.MISMATCH) RoseError else TextSecondary,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(hash))
                                    onMessage("SHA-256 hash copied")
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy_hash),
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Checksum will be computed automatically when transfer completes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    }
                }
            }
        }

        // Metadata Card
        item(key = "metadata") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Transfer Info", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    DetailMetaRow("Downloaded", "${FormatUtils.formatBytes(task.entity.downloadedBytes)} / ${FormatUtils.formatBytes(task.entity.totalBytes)}")
                    DetailMetaRow("MIME Type", task.entity.mimeType)
                    DetailMetaRow("Range Support", if (task.entity.supportsRange) "Yes (HTTP 206)" else "No (Single stream)")
                    DetailMetaRow("Connections", "${task.segments.size.coerceAtLeast(task.entity.connectionCount)} threads")
                    task.entity.serverName?.let { DetailMetaRow("Server", it) }
                    task.entity.eTag?.let { DetailMetaRow("ETag", it) }
                    DetailMetaRow("Source URL", task.entity.url)
                    DetailMetaRow(
                        "Saved To",
                        if (!task.entity.publicUri.isNullOrBlank()) "Downloads/BoltFetch/${task.entity.fileName}"
                        else task.entity.localPath
                    )
                }
            }
        }

        // Per-segment breakdown
        if (task.segments.isNotEmpty()) {
            item(key = "segments_header") {
                Text(
                    text = "Parallel Segments (${task.segments.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            items(task.segments, key = { "${it.id}_${it.segmentIndex}" }) { seg ->
                val segStatus = runCatching { SegmentStatus.valueOf(seg.status) }.getOrDefault(SegmentStatus.PENDING)
                val segColor = when (segStatus) {
                    SegmentStatus.COMPLETED -> EmeraldVerified
                    SegmentStatus.PAUSED -> AmberPaused
                    SegmentStatus.FAILED -> RoseError
                    else -> ElectricCyan
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianCard,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Thread #${seg.segmentIndex + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = if (segStatus == SegmentStatus.ACTIVE && seg.speedBytesPerSec > 0L) {
                                    FormatUtils.formatSpeedSmart(seg.speedBytesPerSec)
                                } else {
                                    segStatus.name
                                },
                                style = MonoMetricSmall,
                                color = segColor
                            )
                        }
                        LinearProgressIndicator(
                            progress = { seg.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = segColor,
                            trackColor = ObsidianBorder.copy(alpha = 0.5f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${FormatUtils.formatBytes(seg.startByte)} – ${if (seg.endByte >= 0L) FormatUtils.formatBytes(seg.endByte) else "EOF"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Text(
                                text = "${(seg.progressFraction * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.width(104.dp)
        )
        Text(
            text = value,
            style = MonoMetricSmall,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
