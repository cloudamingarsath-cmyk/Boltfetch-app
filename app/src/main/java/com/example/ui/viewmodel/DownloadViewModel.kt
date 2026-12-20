package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BoltFetchApplication
import com.example.data.db.DownloadStatus
import com.example.data.db.FileCategory
import com.example.data.model.AppSettings
import com.example.data.model.DownloadTaskUi
import com.example.data.model.ServerProbeResult
import com.example.data.model.TelemetrySnapshot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val label: String) {
    ACTIVE("Active"),
    QUEUE("Queue"),
    HISTORY("History"),
    SETTINGS("Settings")
}

data class AddSheetState(
    val isVisible: Boolean = false,
    val url: String = "",
    val fileName: String = "",
    val requestedConnections: Int = 0, // 0 = Auto
    val expectedSha256: String = "",
    val startImmediately: Boolean = true,
    val isProbing: Boolean = false,
    val probeResult: ServerProbeResult? = null,
    val probeError: String? = null
)

class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as BoltFetchApplication
    private val repository = app.repository
    private val settingsRepo = app.settingsRepository
    private val coordinator = app.coordinator
    private val storage = app.storage

    private val _selectedTab = MutableStateFlow(AppTab.ACTIVE)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _selectedDetailId = MutableStateFlow<String?>(null)
    val selectedDetailId: StateFlow<String?> = _selectedDetailId.asStateFlow()

    private val _historySearch = MutableStateFlow("")
    val historySearch: StateFlow<String> = _historySearch.asStateFlow()

    private val _historyCategory = MutableStateFlow<FileCategory?>(null)
    val historyCategory: StateFlow<FileCategory?> = _historyCategory.asStateFlow()

    private val _addSheetState = MutableStateFlow(AddSheetState())
    val addSheetState: StateFlow<AddSheetState> = _addSheetState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private val _isVerifyingId = MutableStateFlow<String?>(null)
    val isVerifyingId: StateFlow<String?> = _isVerifyingId.asStateFlow()

    val telemetry: StateFlow<TelemetrySnapshot> = coordinator.telemetry

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val allTasks: StateFlow<List<DownloadTaskUi>> = combine(
        repository.allDownloads,
        repository.allSegments,
        coordinator.telemetry
    ) { downloads, segments, snap ->
        val segsByDownload = segments.groupBy { it.downloadId }
        downloads.map { entity ->
            val dlSegs = segsByDownload[entity.id].orEmpty().map { seg ->
                val liveSegSpeed = snap.perSegmentSpeeds[seg.id] ?: seg.speedBytesPerSec
                if (entity.status == DownloadStatus.DOWNLOADING.name) {
                    seg.copy(speedBytesPerSec = liveSegSpeed)
                } else {
                    seg.copy(speedBytesPerSec = 0L)
                }
            }
            DownloadTaskUi(
                entity = entity,
                segments = dlSegs,
                liveSpeedBytesPerSec = snap.perDownloadSpeeds[entity.id] ?: 0L
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTasks: StateFlow<List<DownloadTaskUi>> = allTasks
        .combine(_selectedTab) { list, _ ->
            list.filter {
                it.status in setOf(
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.PROBING,
                    DownloadStatus.VERIFYING,
                    DownloadStatus.PAUSED,
                    DownloadStatus.FAILED
                )
            }.sortedWith(
                compareBy<DownloadTaskUi> {
                    when (it.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.VERIFYING -> 0
                        DownloadStatus.PAUSED -> 1
                        DownloadStatus.FAILED -> 2
                        else -> 3
                    }
                }.thenByDescending { it.entity.updatedAt }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val queueTasks: StateFlow<List<DownloadTaskUi>> = allTasks
        .combine(_selectedTab) { list, _ ->
            list.filter {
                it.status in setOf(
                    DownloadStatus.QUEUED,
                    DownloadStatus.PROBING,
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.PAUSED
                )
            }.sortedBy { it.entity.queueOrder }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val historyTasks: StateFlow<List<DownloadTaskUi>> = combine(
        allTasks,
        _historySearch,
        _historyCategory
    ) { list, query, category ->
        list.filter {
            it.status in setOf(DownloadStatus.COMPLETED, DownloadStatus.CANCELLED)
        }.filter { task ->
            category == null || task.category == category
        }.filter { task ->
            query.isBlank() ||
                task.entity.fileName.contains(query, ignoreCase = true) ||
                task.entity.url.contains(query, ignoreCase = true)
        }.sortedByDescending { it.entity.completedAt ?: it.entity.updatedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedDetailTask: StateFlow<DownloadTaskUi?> = combine(
        allTasks,
        _selectedDetailId
    ) { list, detailId ->
        detailId?.let { id -> list.firstOrNull { it.entity.id == id } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun openDetail(id: String) {
        _selectedDetailId.value = id
    }

    fun closeDetail() {
        _selectedDetailId.value = null
    }

    fun openAddSheet(prefillUrl: String? = null) {
        val current = _addSheetState.value
        _addSheetState.value = if (prefillUrl != null) {
            AddSheetState(isVisible = true, url = prefillUrl)
        } else {
            current.copy(isVisible = true, probeError = null)
        }
    }

    fun closeAddSheet() {
        _addSheetState.value = _addSheetState.value.copy(isVisible = false, isProbing = false)
    }

    fun updateAddUrl(url: String) {
        _addSheetState.value = _addSheetState.value.copy(
            url = url,
            probeResult = null,
            probeError = null
        )
    }

    fun updateAddFileName(name: String) {
        _addSheetState.value = _addSheetState.value.copy(fileName = name)
    }

    fun updateAddConnections(connections: Int) {
        _addSheetState.value = _addSheetState.value.copy(requestedConnections = connections)
    }

    fun updateAddSha256(sha: String) {
        _addSheetState.value = _addSheetState.value.copy(expectedSha256 = sha)
    }

    fun updateAddStartImmediately(startNow: Boolean) {
        _addSheetState.value = _addSheetState.value.copy(startImmediately = startNow)
    }

    fun applySampleFile(url: String) {
        _addSheetState.value = _addSheetState.value.copy(
            url = url,
            fileName = "",
            probeResult = null,
            probeError = null
        )
        probeCurrentUrl()
    }

    fun probeCurrentUrl() {
        val state = _addSheetState.value
        val url = state.url.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            _addSheetState.value = state.copy(probeError = "Enter a valid http:// or https:// URL")
            return
        }
        viewModelScope.launch {
            _addSheetState.value = _addSheetState.value.copy(isProbing = true, probeError = null)
            val result = coordinator.probeUrl(url, state.requestedConnections)
            result.fold(
                onSuccess = { probe ->
                    _addSheetState.value = _addSheetState.value.copy(
                        isProbing = false,
                        probeResult = probe,
                        fileName = _addSheetState.value.fileName.ifBlank { probe.fileName },
                        probeError = null
                    )
                },
                onFailure = { err ->
                    _addSheetState.value = _addSheetState.value.copy(
                        isProbing = false,
                        probeResult = null,
                        probeError = err.message ?: "Unable to reach server"
                    )
                }
            )
        }
    }

    fun submitNewDownload() {
        val state = _addSheetState.value
        val url = state.url.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            _addSheetState.value = state.copy(probeError = "Enter a valid http:// or https:// URL")
            return
        }
        viewModelScope.launch {
            coordinator.enqueueDownload(
                url = url,
                preferredFileName = state.fileName.trim().takeIf { it.isNotBlank() },
                requestedConnections = state.requestedConnections,
                expectedSha256 = state.expectedSha256.trim().takeIf { it.isNotBlank() },
                startImmediately = state.startImmediately,
                preProbed = state.probeResult
            )
            _addSheetState.value = AddSheetState(isVisible = false)
            _selectedTab.value = if (state.startImmediately) AppTab.ACTIVE else AppTab.QUEUE
            _snackbarEvents.tryEmit(
                if (state.startImmediately) "Download started" else "Added to queue"
            )
        }
    }

    fun pauseDownload(id: String) = coordinator.pauseDownload(id)
    fun resumeDownload(id: String) = coordinator.resumeDownload(id)
    fun retryDownload(id: String) = coordinator.retryDownload(id)
    fun cancelDownload(id: String) {
        coordinator.cancelDownload(id)
        _snackbarEvents.tryEmit("Download cancelled")
    }

    fun deleteDownload(id: String) {
        coordinator.deleteDownload(id, deleteFromDisk = true)
        if (_selectedDetailId.value == id) _selectedDetailId.value = null
        _snackbarEvents.tryEmit("Removed download")
    }

    fun pauseAll() {
        coordinator.pauseAll()
        _snackbarEvents.tryEmit("Paused all active downloads")
    }

    fun resumeAll() {
        coordinator.resumeAll()
        _snackbarEvents.tryEmit("Resumed downloads")
    }

    fun moveQueueItem(id: String, moveUp: Boolean) = coordinator.moveQueueItem(id, moveUp)

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearCompleted()
            _snackbarEvents.tryEmit("Cleared download history")
        }
    }

    fun verifyIntegrity(id: String) {
        viewModelScope.launch {
            _isVerifyingId.value = id
            val sha = coordinator.verifyFileIntegrity(id)
            _isVerifyingId.value = null
            _snackbarEvents.tryEmit(
                if (sha != null) "SHA-256 verified" else "File not available for verification"
            )
        }
    }

    fun buildOpenIntent(task: DownloadTaskUi): Intent? =
        storage.buildOpenIntent(task.entity.localPath, task.entity.publicUri, task.entity.mimeType)

    fun buildShareIntent(task: DownloadTaskUi): Intent? =
        storage.buildShareIntent(task.entity.localPath, task.entity.publicUri, task.entity.mimeType, task.entity.fileName)

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun getStorageStats(): Pair<Long, Long> = storage.getStorageStats()

    fun updateHistorySearch(query: String) {
        _historySearch.value = query
    }

    fun selectHistoryCategory(category: FileCategory?) {
        _historyCategory.value = category
    }

    // Settings updates
    fun setMaxConcurrent(value: Int) = viewModelScope.launch { settingsRepo.updateMaxConcurrent(value) }
    fun setDefaultConnections(value: Int) = viewModelScope.launch { settingsRepo.updateDefaultConnections(value) }
    fun setDynamicOptimization(value: Boolean) = viewModelScope.launch { settingsRepo.updateDynamicOptimization(value) }
    fun setAutoResumeOnRestart(value: Boolean) = viewModelScope.launch { settingsRepo.updateAutoResumeOnRestart(value) }
    fun setWifiOnly(value: Boolean) = viewModelScope.launch { settingsRepo.updateWifiOnly(value) }
    fun setVerifySha256(value: Boolean) = viewModelScope.launch { settingsRepo.updateVerifySha256(value) }
    fun setNotifyOnComplete(value: Boolean) = viewModelScope.launch { settingsRepo.updateNotifyOnComplete(value) }
    fun setExportPublic(value: Boolean) = viewModelScope.launch { settingsRepo.updateExportToPublicDownloads(value) }
}
