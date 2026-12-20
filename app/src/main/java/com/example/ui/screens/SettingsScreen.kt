package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.data.model.AppSettings
import com.example.data.model.FormatUtils
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.MonoMetricSmall
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: AppSettings,
    getStorageStats: () -> Pair<Long, Long>,
    onMaxConcurrentChange: (Int) -> Unit,
    onDefaultConnectionsChange: (Int) -> Unit,
    onDynamicOptimizationChange: (Boolean) -> Unit,
    onAutoResumeChange: (Boolean) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onVerifySha256Change: (Boolean) -> Unit,
    onNotifyCompleteChange: (Boolean) -> Unit,
    onExportPublicChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val (usedBytes, freeBytes) = remember { getStorageStats() }
    val totalSpace = (usedBytes + freeBytes).coerceAtLeast(1L)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "title") {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
        }

        // Free & Unlocked Banner
        item(key = "free_banner") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = EmeraldContainer,
                border = BorderStroke(1.dp, EmeraldVerified.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AllInclusive,
                        contentDescription = null,
                        tint = EmeraldVerified,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "All Engine Features Unlocked",
                            style = MaterialTheme.typography.titleMedium,
                            color = EmeraldVerified
                        )
                        Text(
                            text = "Zero subscriptions, zero ads, no artificial speed caps, and full multi-connection acceleration included.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }

        // Speed Engine Card
        item(key = "engine_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Text("Download Engine", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }

                    // Max Concurrent Downloads
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Simultaneous Downloads",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Maximum parallel files downloading at once",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (1..6).forEach { value ->
                                val selected = settings.maxConcurrentDownloads == value
                                FilterChip(
                                    selected = selected,
                                    onClick = { onMaxConcurrentChange(value) },
                                    label = { Text("$value", style = MonoMetricSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DeepCyanContainer,
                                        selectedLabelColor = ElectricCyan,
                                        containerColor = ObsidianCardElevated,
                                        labelColor = TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = ObsidianBorder,
                                        selectedBorderColor = ElectricCyan
                                    )
                                )
                            }
                        }
                    }

                    // Default Connection Threads
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Default Connections per File",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Auto picks optimal threads based on file size and HTTP Range support",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0, 1, 2, 4, 8, 12, 16).forEach { value ->
                                val selected = settings.defaultConnections == value
                                FilterChip(
                                    selected = selected,
                                    onClick = { onDefaultConnectionsChange(value) },
                                    label = { Text(if (value == 0) "Auto" else "${value}x", style = MonoMetricSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = DeepCyanContainer,
                                        selectedLabelColor = ElectricCyan,
                                        containerColor = ObsidianCardElevated,
                                        labelColor = TextSecondary
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = ObsidianBorder,
                                        selectedBorderColor = ElectricCyan
                                    )
                                )
                            }
                        }
                    }

                    SettingsToggleRow(
                        title = "Dynamic connection splitting",
                        subtitle = "Splits slow segments in half when a thread finishes early",
                        checked = settings.dynamicOptimization,
                        onCheckedChange = onDynamicOptimizationChange
                    )

                    SettingsToggleRow(
                        title = "Auto-recover after restart",
                        subtitle = "Automatically resume interrupted transfers when app reopens",
                        checked = settings.autoResumeOnRestart,
                        onCheckedChange = onAutoResumeChange
                    )

                    SettingsToggleRow(
                        title = "Wi-Fi only",
                        subtitle = "Hold queued downloads until on an unmetered Wi-Fi network",
                        checked = settings.wifiOnly,
                        onCheckedChange = onWifiOnlyChange
                    )
                }
            }
        }

        // Verification & Storage Card
        item(key = "storage_card") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianCard,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Text("Storage & Integrity", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "BoltFetch: ${FormatUtils.formatBytes(usedBytes)}",
                                style = MonoMetricSmall,
                                color = ElectricCyan
                            )
                            Text(
                                text = "Free: ${FormatUtils.formatBytes(freeBytes)}",
                                style = MonoMetricSmall,
                                color = TextSecondary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (usedBytes.toFloat() / totalSpace.toFloat()).coerceIn(0.02f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = ElectricCyan,
                            trackColor = ObsidianBorder.copy(alpha = 0.5f)
                        )
                    }

                    SettingsToggleRow(
                        title = "Verify SHA-256 on completion",
                        subtitle = "Stream-hash every finished file to confirm byte integrity",
                        checked = settings.verifySha256OnComplete,
                        onCheckedChange = onVerifySha256Change
                    )

                    SettingsToggleRow(
                        title = "Export to Downloads/BoltFetch",
                        subtitle = "Make completed files visible in the system Files app",
                        checked = settings.exportToPublicDownloads,
                        onCheckedChange = onExportPublicChange
                    )

                    SettingsToggleRow(
                        title = "Completion notifications",
                        subtitle = "Notify when downloads finish or require attention",
                        checked = settings.notifyOnComplete,
                        onCheckedChange = onNotifyCompleteChange
                    )
                }
            }
        }

        item(key = "footer") {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "BoltFetch Engine v1.0 · OkHttp + Positional FileChannel I/O + WorkManager Recovery",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = TextOnAccent,
                checkedTrackColor = ElectricCyan,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianCardElevated
            )
        )
    }
}
