package com.example.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.DownloadStatus
import com.example.data.model.DownloadTaskUi
import com.example.ui.components.DownloadCard
import com.example.ui.components.EmptyStateView
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MonoMetricSmall
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun QueueScreen(
    tasks: List<DownloadTaskUi>,
    maxConcurrent: Int,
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
    onMoveItem: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val runningCount = tasks.count {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROBING
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "queue_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.nav_queue),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = DeepCyanContainer,
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "$runningCount / $maxConcurrent slots active",
                            style = MonoMetricSmall,
                            color = ElectricCyan,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (tasks.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onResumeAll,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("queue_resume_all_button")
                        ) {
                            Icon(
                                Icons.Rounded.PlayCircleOutline,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_resume_all), color = ElectricCyan)
                        }
                        OutlinedButton(
                            onClick = onPauseAll,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("queue_pause_all_button")
                        ) {
                            Icon(
                                Icons.Rounded.PauseCircleOutline,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_pause_all), color = TextSecondary)
                        }
                    }
                }
            }
        }

        if (tasks.isEmpty()) {
            item(key = "empty_queue") {
                EmptyStateView(
                    icon = Icons.Rounded.Queue,
                    title = stringResource(R.string.no_queue_title),
                    description = stringResource(R.string.no_queue_desc),
                    actionLabel = stringResource(R.string.action_new_download),
                    onAction = onAddDownload
                )
            }
        } else {
            itemsIndexed(tasks, key = { _, task -> task.entity.id }) { index, task ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    if (task.status == DownloadStatus.QUEUED) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianCard.copy(alpha = 0.7f),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Queue priority #${index + 1}",
                                    style = MonoMetricSmall,
                                    color = TextMuted
                                )
                                Row {
                                    IconButton(
                                        onClick = { onMoveItem(task.entity.id, true) },
                                        enabled = index > 0
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowUpward,
                                            contentDescription = "Move up in queue",
                                            tint = if (index > 0) ElectricCyan else TextMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveItem(task.entity.id, false) },
                                        enabled = index < tasks.lastIndex
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDownward,
                                            contentDescription = "Move down in queue",
                                            tint = if (index < tasks.lastIndex) ElectricCyan else TextMuted.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}
