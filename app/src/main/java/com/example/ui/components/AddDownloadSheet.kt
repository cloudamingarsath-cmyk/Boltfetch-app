package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FormatUtils
import com.example.data.model.PublicTestCatalog
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPaused
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.MonoMetricSmall
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.RoseContainer
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.AddSheetState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDownloadSheet(
    state: AddSheetState,
    onDismiss: () -> Unit,
    onUrlChange: (String) -> Unit,
    onFileNameChange: (String) -> Unit,
    onConnectionsChange: (Int) -> Unit,
    onSha256Change: (String) -> Unit,
    onStartImmediatelyChange: (Boolean) -> Unit,
    onProbeClick: () -> Unit,
    onSampleSelected: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = ElectricCyan,
        unfocusedBorderColor = ObsidianBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = ElectricCyan,
        focusedLabelColor = ElectricCyan,
        unfocusedLabelColor = TextSecondary,
        focusedContainerColor = ObsidianCard,
        unfocusedContainerColor = ObsidianCard
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.add_download_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }

            OutlinedTextField(
                value = state.url,
                onValueChange = onUrlChange,
                label = { Text(stringResource(R.string.url_label)) },
                placeholder = { Text(stringResource(R.string.url_placeholder), color = TextMuted) },
                leadingIcon = {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = TextSecondary)
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            clipboard.getText()?.text?.trim()?.let { pasted ->
                                onUrlChange(pasted)
                            }
                        },
                        modifier = Modifier.testTag("paste_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.action_paste),
                            tint = ElectricCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download_url_input")
            )

            // Inspect Server Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onProbeClick,
                    enabled = state.url.isNotBlank() && !state.isProbing,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("probe_server_button")
                ) {
                    if (state.isProbing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = ElectricCyan,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.probing_server), color = ElectricCyan)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.action_probe_server), color = ElectricCyan)
                    }
                }
            }

            // Probe Result Card
            state.probeResult?.let { probe ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (probe.supportsRange) EmeraldContainer else AmberContainer,
                    border = BorderStroke(
                        1.dp,
                        if (probe.supportsRange) EmeraldVerified.copy(alpha = 0.4f) else AmberPaused.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (probe.supportsRange) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = if (probe.supportsRange) EmeraldVerified else AmberPaused,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (probe.supportsRange) {
                                    "Range supported · ${probe.recommendedConnections}x auto connections"
                                } else {
                                    "Single-stream server (no HTTP Range)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (probe.supportsRange) EmeraldVerified else AmberPaused
                            )
                            Text(
                                text = "${FormatUtils.formatBytes(probe.contentLength)} · ${probe.mimeType}",
                                style = MonoMetricSmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            state.probeError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RoseContainer,
                    border = BorderStroke(1.dp, RoseError.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = RoseError,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Custom Filename
            OutlinedTextField(
                value = state.fileName,
                onValueChange = onFileNameChange,
                label = { Text(stringResource(R.string.filename_label)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("download_filename_input")
            )

            // Connection Thread Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.connections_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val options = listOf(0, 1, 2, 4, 8, 12, 16)
                    options.forEach { count ->
                        val label = if (count == 0) stringResource(R.string.connections_auto) else "${count}x"
                        val selected = state.requestedConnections == count
                        FilterChip(
                            selected = selected,
                            onClick = { onConnectionsChange(count) },
                            label = { Text(label, style = MonoMetricSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = DeepCyanContainer,
                                selectedLabelColor = ElectricCyan,
                                containerColor = ObsidianCard,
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

            // Optional SHA-256 checksum
            OutlinedTextField(
                value = state.expectedSha256,
                onValueChange = onSha256Change,
                label = { Text(stringResource(R.string.expected_sha256_label)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            // Start immediately toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.start_immediately_label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                Switch(
                    checked = state.startImmediately,
                    onCheckedChange = onStartImmediatelyChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TextOnAccent,
                        checkedTrackColor = ElectricCyan,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = ObsidianCardElevated
                    )
                )
            }

            // Primary Submit CTA
            Button(
                onClick = onSubmit,
                enabled = state.url.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = TextOnAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("start_download_button")
            ) {
                Text(
                    text = if (state.startImmediately) {
                        stringResource(R.string.action_start_download)
                    } else {
                        stringResource(R.string.action_add_to_queue)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // Quick Public Test URLs
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.quick_test_files),
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary
            )
            Text(
                text = stringResource(R.string.quick_test_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PublicTestCatalog.files.forEach { sample ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSampleSelected(sample.url) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sample.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = sample.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = sample.approxSizeLabel,
                                style = MonoMetricSmall,
                                color = ElectricCyan
                            )
                        }
                    }
                }
            }
        }
    }
}
