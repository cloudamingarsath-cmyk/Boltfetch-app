package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.DownloadStatus
import com.example.data.model.DownloadTaskUi
import com.example.data.model.FormatUtils
import com.example.data.model.TelemetrySnapshot
import com.example.ui.components.DownloadCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SpeedGraph
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.MonoMetricLarge
import com.example.ui.theme.MonoMetricMedium
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ActiveScreen(
    telemetry: TelemetrySnapshot,
    tasks: List<DownloadTaskUi>,
    showNotificationBanner: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onAddDownload: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onOpenFile: (DownloadTaskUi) -> Unit,
    onDelete: (String) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCount = tasks.count {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.PROBING ||
            it.status == DownloadStatus.VERIFYING
    }
    val pausedOrFailed = tasks.count {
        it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Brand Header Row
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(DeepCyanContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }
                if (activeCount > 0) {
                    TextButton(
                        onClick = onPauseAll,
                        modifier = Modifier.testTag("pause_all_button")
                    ) {
                        Icon(
                            Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_pause_all), color = ElectricCyan)
                    }
                } else if (pausedOrFailed > 0) {
                    TextButton(
                        onClick = onResumeAll,
                        modifier = Modifier.testTag("resume_all_button")
                    ) {
                        Icon(
                            Icons.Rounded.PlayCircleOutline,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_resume_all), color = ElectricCyan)
                    }
                }
            }
        }

        // Notification permission banner (Android 13+)
        item(key = "notif_banner") {
            AnimatedVisibility(visible = showNotificationBanner, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = DeepCyanContainer.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.notif_permission_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.notif_permission_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                        Button(
                            onClick = onRequestNotificationPermission,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = TextOnAccent
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(stringResource(R.string.notif_permission_action))
                        }
                    }
                }
            }
        }

        // Live Speed Telemetry Hero Panel
        item(key = "telemetry_hero") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = ObsidianCard,
                border = BorderStroke(
                    1.dp,
                    if (telemetry.activeDownloadCount > 0) ElectricCyan.copy(alpha = 0.35f) else ObsidianBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("speed_telemetry_card")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    DeepCyanContainer.copy(alpha = if (telemetry.activeDownloadCount > 0) 0.48f else 0.2f),
                                    ObsidianCard
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (telemetry.activeDownloadCount > 0) ElectricCyan else TextMuted
                                        )
                                )
                                Text(
                                    text = stringResource(R.string.live_speed_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (telemetry.activeDownloadCount > 0) ElectricCyan else TextSecondary
                                )
                            }
                            Text(
                                text = if (telemetry.activeDownloadCount > 0) {
                                    "${telemetry.activeDownloadCount} active"
                                } else {
                                    "Idle"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (telemetry.activeDownloadCount > 0) EmeraldVerified else TextMuted
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = FormatUtils.formatSpeedMb(telemetry.totalSpeedBytesPerSec),
                                style = MonoMetricLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "MB/s",
                                style = MaterialTheme.typography.titleMedium,
                                color = ElectricCyan,
                                modifier = Modifier.padding(bottom = 7.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Real-time Speed Graph
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(108.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianBg.copy(alpha = 0.5f))
                        ) {
                            SpeedGraph(
                                samples = telemetry.speedHistory,
                                isActive = telemetry.activeDownloadCount > 0
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 3 Telemetry Mini Tiles
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryMiniStat(
                                label = stringResource(R.string.peak_speed_label),
                                value = FormatUtils.formatSpeedSmart(telemetry.peakSpeedBytesPerSec),
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMiniStat(
                                label = stringResource(R.string.active_streams_label),
                                value = "${telemetry.activeStreamCount}",
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMiniStat(
                                label = stringResource(R.string.downloaded_today_label),
                                value = FormatUtils.formatBytes(telemetry.sessionDownloadedBytes),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "empty") {
                EmptyStateView(
                    icon = Icons.Rounded.Speed,
                    title = stringResource(R.string.no_active_downloads_title),
                    description = stringResource(R.string.no_active_downloads_desc),
                    actionLabel = stringResource(R.string.action_new_download),
                    onAction = onAddDownload
                )
            }
        } else {
            item(key = "section_header") {
                Text(
                    text = if (activeCount > 0) {
                        stringResource(R.string.active_downloads_header)
                    } else {
                        stringResource(R.string.paused_downloads_header)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }
            items(tasks, key = { it.entity.id }) { task ->
                DownloadCard(
                    task = task,
                    onClick = { onOpenDetail(task.entity.id) },
                    onPause = { onPause(task.entity.id) },
                    onResume = { onResume(task.entity.id) },
                    onRetry = { onRetry(task.entity.id) },
                    onCancel = { onCancel(task.entity.id) },
                    onOpen = { onOpenFile(task) },
                    onDelete = { onDelete(task.entity.id) }
                )
            }
        }
    }
}

@Composable
private fun TelemetryMiniStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianCardElevated.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MonoMetricMedium,
                color = TextPrimary,
                maxLines = 1
            )
        }
    }
}
