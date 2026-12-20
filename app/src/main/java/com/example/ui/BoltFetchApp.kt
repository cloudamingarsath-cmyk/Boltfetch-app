package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Queue
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.db.DownloadStatus
import com.example.data.model.DownloadTaskUi
import com.example.ui.components.AddDownloadSheet
import com.example.ui.screens.ActiveScreen
import com.example.ui.screens.DownloadDetailScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianCardElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextOnAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.DownloadViewModel

private data class NavItem(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavItem(AppTab.ACTIVE, Icons.Rounded.Speed, Icons.Outlined.Speed, "nav_active"),
    NavItem(AppTab.QUEUE, Icons.Rounded.Queue, Icons.Outlined.Queue, "nav_queue"),
    NavItem(AppTab.HISTORY, Icons.Rounded.History, Icons.Outlined.History, "nav_history"),
    NavItem(AppTab.SETTINGS, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun BoltFetchApp(
    viewModel: DownloadViewModel,
    incomingSharedUrl: String?,
    onSharedUrlConsumed: () -> Unit
) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val detailTask by viewModel.selectedDetailTask.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val activeTasks by viewModel.activeTasks.collectAsStateWithLifecycle()
    val queueTasks by viewModel.queueTasks.collectAsStateWithLifecycle()
    val historyTasks by viewModel.historyTasks.collectAsStateWithLifecycle()
    val searchQuery by viewModel.historySearch.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.historyCategory.collectAsStateWithLifecycle()
    val addSheetState by viewModel.addSheetState.collectAsStateWithLifecycle()
    val isVerifyingId by viewModel.isVerifyingId.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    // Runtime notification permission state (Android 13+)
    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
    }

    LaunchedEffect(incomingSharedUrl) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            viewModel.openAddSheet(incomingSharedUrl)
            onSharedUrlConsumed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val openDownloadedFile: (DownloadTaskUi) -> Unit = { task ->
        val intent = viewModel.buildOpenIntent(task)
        if (intent == null) {
            viewModel.emitMessage(context.getString(R.string.error_file_missing))
        } else {
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                viewModel.emitMessage(context.getString(R.string.error_no_app_to_open))
            }
        }
    }

    val shareDownloadedFile: (DownloadTaskUi) -> Unit = { task ->
        val intent = viewModel.buildShareIntent(task)
        if (intent == null) {
            viewModel.emitMessage(context.getString(R.string.error_file_missing))
        } else {
            runCatching { context.startActivity(intent) }
                .onFailure { viewModel.emitMessage(context.getString(R.string.error_no_app_to_open)) }
        }
    }

    val activeRunningBadge = activeTasks.count {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PROBING
    }
    val queuedCountBadge = queueTasks.count { it.status == DownloadStatus.QUEUED }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = ObsidianCardElevated,
                        contentColor = TextPrimary,
                        actionColor = ElectricCyan,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            floatingActionButton = {
                if (detailTask == null && selectedTab != AppTab.SETTINGS) {
                    FloatingActionButton(
                        onClick = { viewModel.openAddSheet() },
                        containerColor = ElectricCyan,
                        contentColor = TextOnAccent,
                        shape = RoundedCornerShape(16.dp),
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                        modifier = Modifier.testTag("add_download_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.action_new_download)
                        )
                    }
                }
            },
            bottomBar = {
                if (!useRail && detailTask == null) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { item ->
                            val selected = selectedTab == item.tab
                            val badgeCount = when (item.tab) {
                                AppTab.ACTIVE -> activeRunningBadge
                                AppTab.QUEUE -> queuedCountBadge
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (badgeCount > 0) {
                                                Badge(
                                                    containerColor = ElectricCyan,
                                                    contentColor = TextOnAccent
                                                ) {
                                                    Text("$badgeCount")
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = item.tab.label
                                        )
                                    }
                                },
                                label = { Text(item.tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = DeepCyanContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && detailTask == null) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets(0, 0, 0, 0))
                    ) {
                        navItems.forEach { item ->
                            val selected = selectedTab == item.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.tab) },
                                modifier = Modifier.testTag(item.testTag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.tab.label
                                    )
                                },
                                label = { Text(item.tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = DeepCyanContainer,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()

                    val currentDetail = detailTask
                    if (currentDetail != null) {
                        DownloadDetailScreen(
                            task = currentDetail,
                            isVerifying = isVerifyingId == currentDetail.entity.id,
                            onBack = viewModel::closeDetail,
                            onPause = { viewModel.pauseDownload(currentDetail.entity.id) },
                            onResume = { viewModel.resumeDownload(currentDetail.entity.id) },
                            onRetry = { viewModel.retryDownload(currentDetail.entity.id) },
                            onOpenFile = { openDownloadedFile(currentDetail) },
                            onShareFile = { shareDownloadedFile(currentDetail) },
                            onDelete = { viewModel.deleteDownload(currentDetail.entity.id) },
                            onVerifySha256 = { viewModel.verifyIntegrity(currentDetail.entity.id) },
                            onMessage = viewModel::emitMessage,
                            modifier = contentModifier
                        )
                    } else {
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                            label = "tab_content"
                        ) { tab ->
                            when (tab) {
                                AppTab.ACTIVE -> ActiveScreen(
                                    telemetry = telemetry,
                                    tasks = activeTasks,
                                    showNotificationBanner = !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onAddDownload = { viewModel.openAddSheet() },
                                    onOpenDetail = viewModel::openDetail,
                                    onPause = viewModel::pauseDownload,
                                    onResume = viewModel::resumeDownload,
                                    onRetry = viewModel::retryDownload,
                                    onCancel = viewModel::cancelDownload,
                                    onOpenFile = openDownloadedFile,
                                    onDelete = viewModel::deleteDownload,
                                    onPauseAll = viewModel::pauseAll,
                                    onResumeAll = viewModel::resumeAll,
                                    modifier = contentModifier
                                )

                                AppTab.QUEUE -> QueueScreen(
                                    tasks = queueTasks,
                                    maxConcurrent = settings.maxConcurrentDownloads,
                                    onAddDownload = { viewModel.openAddSheet() },
                                    onOpenDetail = viewModel::openDetail,
                                    onPause = viewModel::pauseDownload,
                                    onResume = viewModel::resumeDownload,
                                    onRetry = viewModel::retryDownload,
                                    onCancel = viewModel::cancelDownload,
                                    onOpenFile = openDownloadedFile,
                                    onDelete = viewModel::deleteDownload,
                                    onPauseAll = viewModel::pauseAll,
                                    onResumeAll = viewModel::resumeAll,
                                    onMoveItem = viewModel::moveQueueItem,
                                    modifier = contentModifier
                                )

                                AppTab.HISTORY -> HistoryScreen(
                                    tasks = historyTasks,
                                    searchQuery = searchQuery,
                                    selectedCategory = selectedCategory,
                                    onSearchChange = viewModel::updateHistorySearch,
                                    onCategorySelect = viewModel::selectHistoryCategory,
                                    onOpenDetail = viewModel::openDetail,
                                    onOpenFile = openDownloadedFile,
                                    onDelete = viewModel::deleteDownload,
                                    onClearHistory = viewModel::clearHistory,
                                    modifier = contentModifier
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    getStorageStats = viewModel::getStorageStats,
                                    onMaxConcurrentChange = viewModel::setMaxConcurrent,
                                    onDefaultConnectionsChange = viewModel::setDefaultConnections,
                                    onDynamicOptimizationChange = viewModel::setDynamicOptimization,
                                    onAutoResumeChange = viewModel::setAutoResumeOnRestart,
                                    onWifiOnlyChange = viewModel::setWifiOnly,
                                    onVerifySha256Change = viewModel::setVerifySha256,
                                    onNotifyCompleteChange = viewModel::setNotifyOnComplete,
                                    onExportPublicChange = viewModel::setExportPublic,
                                    modifier = contentModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (addSheetState.isVisible) {
        AddDownloadSheet(
            state = addSheetState,
            onDismiss = viewModel::closeAddSheet,
            onUrlChange = viewModel::updateAddUrl,
            onFileNameChange = viewModel::updateAddFileName,
            onConnectionsChange = viewModel::updateAddConnections,
            onSha256Change = viewModel::updateAddSha256,
            onStartImmediatelyChange = viewModel::updateAddStartImmediately,
            onProbeClick = viewModel::probeCurrentUrl,
            onSampleSelected = viewModel::applySampleFile,
            onSubmit = viewModel::submitNewDownload
        )
    }
}
