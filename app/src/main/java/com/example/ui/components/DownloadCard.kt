package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.DownloadStatus
import com.example.data.db.FileCategory
import com.example.data.db.IntegrityStatus
import com.example.data.model.DownloadTaskUi
import com.example.data.model.FormatUtils
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.IndigoApp
import com.example.ui.theme.MonoMetricSmall
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.PinkMedia
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.TealAudio
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletArchive
import com.example.ui.theme.VividAzure

@Composable
fun categoryStyle(category: FileCategory): Pair<ImageVector, Color> = when (category) {
    FileCategory.ARCHIVE -> Icons.Rounded.FolderZip to VioletArchive
    FileCategory.VIDEO -> Icons.Rounded.Videocam to PinkMedia
    FileCategory.AUDIO -> Icons.Rounded.MusicNote to TealAudio
    FileCategory.DOCUMENT -> Icons.Rounded.Description to VividAzure
    FileCategory.IMAGE -> Icons.Rounded.Image to AmberPaused
    FileCategory.APP -> Icons.Rounded.Android to IndigoApp
    FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile to TextSecondary
}

@Composable
fun CategoryBadge(
    category: FileCategory,
    modifier: Modifier = Modifier
) {
    val (icon, tint) = categoryStyle(category)
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = category.label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
fun StatusPill(
    status: DownloadStatus,
    connections: Int,
    supportsRange: Boolean,
    integrityStatus: IntegrityStatus
) {
    val (label, bg, fg) = when (status) {
        DownloadStatus.DOWNLOADING -> Triple(
            if (supportsRange && connections > 1) "${connections}x FAST" else "STREAM",
            DeepCyanContainer,
            ElectricCyan
        )
        DownloadStatus.PROBING -> Triple("PROBING", DeepCyanContainer, ElectricCyan)
        DownloadStatus.VERIFYING -> Triple("SHA-256", DeepCyanContainer, ElectricCyan)
        DownloadStatus.QUEUED -> Triple("QUEUED", ObsidianBorder.copy(alpha = 0.5f), TextSecondary)
        DownloadStatus.PAUSED -> Triple("PAUSED", AmberContainer, AmberPaused)
        DownloadStatus.FAILED -> Triple("FAILED", RoseContainer, RoseError)
        DownloadStatus.CANCELLED -> Triple("CANCELLED", ObsidianBorder.copy(alpha = 0.45f), TextMuted)
        DownloadStatus.COMPLETED -> when (integrityStatus) {
            IntegrityStatus.VERIFIED -> Triple("VERIFIED", EmeraldContainer, EmeraldVerified)
            IntegrityStatus.MISMATCH -> Triple("MISMATCH", RoseContainer, RoseError)
            else -> Triple("DONE", EmeraldContainer, EmeraldVerified)
        }
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg
        )
    }
}

@Composable
fun DownloadCard(
    task: DownloadTaskUi,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when (task.status) {
        DownloadStatus.DOWNLOADING -> ElectricCyan.copy(alpha = 0.35f)
        DownloadStatus.FAILED -> RoseError.copy(alpha = 0.35f)
        else -> ObsidianBorder
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_card_${task.entity.id}")
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = ObsidianCard,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryBadge(category = task.category)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.entity.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            status = task.status,
                            connections = task.segments.size.coerceAtLeast(task.entity.connectionCount),
                            supportsRange = task.entity.supportsRange,
                            integrityStatus = task.integrityStatus
                        )
                        val host = runCatching { android.net.Uri.parse(task.entity.url).host }.getOrNull()
                        if (!host.isNullOrBlank()) {
                            Text(
                                text = host,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (task.status == DownloadStatus.COMPLETED && task.integrityStatus == IntegrityStatus.VERIFIED) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = "Integrity verified",
                        tint = EmeraldVerified,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (task.status == DownloadStatus.COMPLETED && task.integrityStatus == IntegrityStatus.MISMATCH) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = "Checksum mismatch",
                        tint = RoseError,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (task.status != DownloadStatus.COMPLETED && task.status != DownloadStatus.CANCELLED) {
                Spacer(modifier = Modifier.height(12.dp))
                SegmentProgressBar(
                    segments = task.segments,
                    totalBytes = task.entity.totalBytes,
                    overallProgress = task.progressFraction,
                    downloadStatus = task.status,
                    barHeight = 6.dp
                )
            }

            if (task.status == DownloadStatus.FAILED && !task.entity.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = task.entity.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = RoseError,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    when (task.status) {
                        DownloadStatus.DOWNLOADING -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = FormatUtils.formatSpeedSmart(task.liveSpeedBytesPerSec),
                                    style = MonoMetricSmall,
                                    color = ElectricCyan
                                )
                                Text(
                                    text = "·",
                                    color = TextMuted
                                )
                                Text(
                                    text = if (task.entity.totalBytes > 0L) "${task.progressPercent}%" else "Live",
                                    style = MonoMetricSmall,
                                    color = TextPrimary
                                )
                                task.etaSeconds?.let { eta ->
                                    Text(text = "·", color = TextMuted)
                                    Text(
                                        text = FormatUtils.formatEta(eta),
                                        style = MonoMetricSmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Text(
                                text = "${FormatUtils.formatBytes(task.entity.downloadedBytes)} / ${FormatUtils.formatBytes(task.entity.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                        }

                        DownloadStatus.COMPLETED -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = FormatUtils.formatBytes(task.entity.totalBytes),
                                    style = MonoMetricSmall,
                                    color = TextPrimary
                                )
                                if (task.entity.averageSpeedBytesPerSec > 0L) {
                                    Text(text = "·", color = TextMuted)
                                    Text(
                                        text = "Avg ${FormatUtils.formatSpeedSmart(task.entity.averageSpeedBytesPerSec)}",
                                        style = MonoMetricSmall,
                                        color = EmeraldVerified
                                    )
                                }
                            }
                        }

                        DownloadStatus.PAUSED -> {
                            Text(
                                text = "${task.progressPercent}% · ${FormatUtils.formatBytes(task.entity.downloadedBytes)} / ${FormatUtils.formatBytes(task.entity.totalBytes)}",
                                style = MonoMetricSmall,
                                color = TextSecondary
                            )
                        }

                        DownloadStatus.QUEUED -> {
                            Text(
                                text = "Waiting in queue · ${FormatUtils.formatBytes(task.entity.totalBytes)}",
                                style = MonoMetricSmall,
                                color = TextSecondary
                            )
                        }

                        DownloadStatus.PROBING -> {
                            Text(
                                text = "Detecting HTTP Range & file size…",
                                style = MonoMetricSmall,
                                color = ElectricCyan
                            )
                        }

                        DownloadStatus.VERIFYING -> {
                            Text(
                                text = "Computing SHA-256 checksum…",
                                style = MonoMetricSmall,
                                color = ElectricCyan
                            )
                        }

                        DownloadStatus.FAILED -> {
                            Text(
                                text = "${FormatUtils.formatBytes(task.entity.downloadedBytes)} saved · Tap retry",
                                style = MonoMetricSmall,
                                color = TextSecondary
                            )
                        }

                        DownloadStatus.CANCELLED -> {
                            Text(
                                text = "Cancelled",
                                style = MonoMetricSmall,
                                color = TextMuted
                            )
                        }
                    }
                }

                // Action icon buttons (minimum 48dp touch targets preserved — never override size on IconButton!)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (task.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.PROBING -> {
                            IconButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("pause_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Pause download",
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("cancel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel download",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DownloadStatus.PAUSED, DownloadStatus.QUEUED -> {
                            IconButton(
                                onClick = onResume,
                                modifier = Modifier.testTag("resume_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Resume download",
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("cancel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel download",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DownloadStatus.FAILED -> {
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry download",
                                    tint = AmberPaused,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete download",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DownloadStatus.COMPLETED -> {
                            IconButton(
                                onClick = onOpen,
                                modifier = Modifier.testTag("open_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open file",
                                    tint = EmeraldVerified,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete file",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DownloadStatus.CANCELLED -> {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove entry",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DownloadStatus.VERIFYING -> Unit
                    }
                }
            }
        }
    }
}
