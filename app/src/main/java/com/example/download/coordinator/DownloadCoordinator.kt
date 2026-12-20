package com.example.download.coordinator

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.db.DownloadEntity
import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.DownloadStatus
import com.example.data.db.IntegrityStatus
import com.example.data.db.SegmentStatus
import com.example.data.model.AppSettings
import com.example.data.model.FormatUtils
import com.example.data.model.ServerProbeResult
import com.example.data.model.SpeedSample
import com.example.data.model.TelemetrySnapshot
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.DownloadRepository
import com.example.download.engine.DownloadStorage
import com.example.download.engine.IntegrityVerifier
import com.example.download.engine.SegmentPlanner
import com.example.download.engine.SegmentedDownloadEngine
import com.example.download.engine.ServerCapabilityProber
import com.example.download.service.DownloadForegroundService
import com.example.download.service.DownloadNotifications
import com.example.download.work.DownloadRecoveryWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class DownloadCoordinator(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    val storage: DownloadStorage
) {
    data class ForegroundSummary(
        val activeCount: Int,
        val primaryTitle: String?,
        val totalSpeedBytesPerSec: Long,
        val overallProgressPercent: Int,
        val etaSeconds: Long?,
        val indeterminate: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Shared high-throughput OkHttpClient tuned for multi-connection downloads
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val prober = ServerCapabilityProber(okHttpClient)
    private val engine = SegmentedDownloadEngine(okHttpClient)

    private val activeHandles = ConcurrentHashMap<String, SegmentedDownloadEngine.DownloadHandle>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeTitles = ConcurrentHashMap<String, String>()
    private val activeTotalBytes = ConcurrentHashMap<String, Long>()
    private val activeDownloadedBytes = ConcurrentHashMap<String, AtomicLong>()

    // Real-time atomic byte counters (strictly real network bytes!)
    private val totalWindowBytes = AtomicLong(0L)
    private val perDownloadWindowBytes = ConcurrentHashMap<String, AtomicLong>()
    private val perSegmentWindowBytes = ConcurrentHashMap<Long, AtomicLong>()
    private val sessionDownloadedBytes = AtomicLong(0L)
    private val peakSpeedBytesPerSec = AtomicLong(0L)
    private val speedRing = ArrayDeque<SpeedSample>(MAX_GRAPH_SAMPLES)

    private val _telemetry = MutableStateFlow(TelemetrySnapshot())
    val telemetry: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

    @Volatile
    private var currentSettings: AppSettings = AppSettings()

    init {
        scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                currentSettings = settings
                pumpQueue()
            }
        }
        startTelemetrySampler()
    }

    private fun startTelemetrySampler() {
        scope.launch {
            // Seed empty baseline samples so graph renders smoothly from frame 0
            val now = System.currentTimeMillis()
            synchronized(speedRing) {
                if (speedRing.isEmpty()) {
                    for (i in (MAX_GRAPH_SAMPLES - 1) downTo 0) {
                        speedRing.addLast(SpeedSample(now - i * SAMPLE_INTERVAL_MS, 0L))
                    }
                }
            }

            var lastNanos = System.nanoTime()
            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)
                val currentNanos = System.nanoTime()
                val elapsedSec = ((currentNanos - lastNanos) / 1_000_000_000.0).coerceAtLeast(0.1)
                lastNanos = currentNanos

                val totalDelta = totalWindowBytes.getAndSet(0L)
                val totalSpeed = (totalDelta / elapsedSec).toLong()
                if (totalSpeed > peakSpeedBytesPerSec.get()) {
                    peakSpeedBytesPerSec.set(totalSpeed)
                }

                val dlSpeeds = HashMap<String, Long>()
                perDownloadWindowBytes.forEach { (id, counter) ->
                    val d = counter.getAndSet(0L)
                    if (activeJobs.containsKey(id)) {
                        dlSpeeds[id] = (d / elapsedSec).toLong()
                    } else if (d == 0L) {
                        perDownloadWindowBytes.remove(id)
                    }
                }

                val segSpeeds = HashMap<Long, Long>()
                perSegmentWindowBytes.forEach { (segId, counter) ->
                    val d = counter.getAndSet(0L)
                    if (d > 0L) {
                        segSpeeds[segId] = (d / elapsedSec).toLong()
                    }
                }

                val sample = SpeedSample(System.currentTimeMillis(), totalSpeed)
                val historyCopy = synchronized(speedRing) {
                    if (speedRing.size >= MAX_GRAPH_SAMPLES) speedRing.removeFirst()
                    speedRing.addLast(sample)
                    speedRing.toList()
                }

                val activeStreams = activeJobs.size.coerceAtLeast(0)
                val streamCount = if (activeStreams == 0) 0 else segSpeeds.size.coerceAtLeast(activeStreams)

                _telemetry.value = TelemetrySnapshot(
                    totalSpeedBytesPerSec = totalSpeed,
                    peakSpeedBytesPerSec = peakSpeedBytesPerSec.get(),
                    sessionDownloadedBytes = sessionDownloadedBytes.get(),
                    activeStreamCount = streamCount,
                    activeDownloadCount = activeJobs.size,
                    speedHistory = historyCopy,
                    perDownloadSpeeds = dlSpeeds,
                    perSegmentSpeeds = segSpeeds
                )
            }
        }
    }

    suspend fun probeUrl(url: String, requestedConnections: Int): Result<ServerProbeResult> {
        val targetReq = if (requestedConnections > 0) requestedConnections else currentSettings.defaultConnections
        return prober.probe(url, targetReq)
    }

    suspend fun enqueueDownload(
        url: String,
        preferredFileName: String? = null,
        requestedConnections: Int = 0, // 0 = Auto
        expectedSha256: String? = null,
        startImmediately: Boolean = true,
        preProbed: ServerProbeResult? = null
    ): String {
        val id = UUID.randomUUID().toString()
        val settings = settingsRepository.settingsFlow.first()
        val effectiveConnReq = if (requestedConnections > 0) requestedConnections else settings.defaultConnections

        val fallbackName = FormatUtils.sanitizeFileName(
            preferredFileName?.takeIf { it.isNotBlank() }
                ?: preProbed?.fileName
                ?: ServerCapabilityProber.extractFileName(null, url)
        )
        val mime = preProbed?.mimeType ?: FormatUtils.inferMimeType(fallbackName)
        val category = FormatUtils.inferCategory(fallbackName, mime)
        val targetFile = storage.allocateTargetFile(fallbackName)
        val partFile = storage.partFileFor(targetFile)

        val entity = DownloadEntity(
            id = id,
            url = url.trim(),
            resolvedUrl = preProbed?.resolvedUrl ?: url.trim(),
            fileName = targetFile.name,
            mimeType = mime,
            category = category.name,
            totalBytes = preProbed?.contentLength ?: -1L,
            downloadedBytes = 0L,
            status = DownloadStatus.QUEUED.name,
            supportsRange = preProbed?.supportsRange ?: false,
            connectionCount = preProbed?.recommendedConnections ?: 1,
            requestedConnections = effectiveConnReq,
            eTag = preProbed?.eTag,
            lastModified = preProbed?.lastModified,
            serverName = preProbed?.serverName,
            localPath = targetFile.absolutePath,
            partPath = partFile.absolutePath,
            expectedSha256 = IntegrityVerifier.normalizeHash(expectedSha256),
            integrityStatus = IntegrityStatus.PENDING.name,
            startImmediately = startImmediately
        )

        repository.insertDownload(entity)

        if (startImmediately) {
            pumpQueue()
        }
        return id
    }

    fun recoverInterruptedDownloads(forceQueuePump: Boolean = false) {
        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val interrupted = repository.getByStatuses(
                DownloadStatus.DOWNLOADING,
                DownloadStatus.PROBING,
                DownloadStatus.VERIFYING
            )
            interrupted.forEach { dl ->
                if (!activeJobs.containsKey(dl.id)) {
                    val newStatus = if (settings.autoResumeOnRestart) {
                        DownloadStatus.QUEUED
                    } else {
                        DownloadStatus.PAUSED
                    }
                    repository.updateStatus(dl.id, newStatus)
                }
            }
            if (settings.autoResumeOnRestart || forceQueuePump) {
                pumpQueue()
            }
        }
    }

    fun pumpQueue() {
        scope.launch {
            val settings = currentSettings
            val maxSlots = settings.maxConcurrentDownloads.coerceIn(1, 6)
            val availableSlots = maxSlots - activeJobs.size
            if (availableSlots <= 0) return@launch

            if (settings.wifiOnly && !isOnUnmeteredWifi()) {
                val queued = repository.getByStatuses(DownloadStatus.QUEUED)
                if (queued.isNotEmpty()) {
                    DownloadRecoveryWorker.schedule(context, wifiOnly = true)
                }
                return@launch
            }

            val queued = repository.getByStatuses(DownloadStatus.QUEUED)
                .filter { it.startImmediately && !activeJobs.containsKey(it.id) }
                .take(availableSlots)

            queued.forEach { entity ->
                launchDownloadJob(entity, settings)
            }
        }
    }

    fun pauseDownload(id: String) {
        activeHandles[id]?.requestPause()
        scope.launch {
            val entity = repository.getDownload(id) ?: return@launch
            if (!activeJobs.containsKey(id) &&
                entity.status in setOf(
                    DownloadStatus.QUEUED.name,
                    DownloadStatus.PROBING.name,
                    DownloadStatus.DOWNLOADING.name
                )
            ) {
                repository.updateStatus(id, DownloadStatus.PAUSED)
            }
        }
    }

    fun resumeDownload(id: String) {
        scope.launch {
            val entity = repository.getDownload(id) ?: return@launch
            repository.updateDownload(
                entity.copy(
                    status = DownloadStatus.QUEUED.name,
                    startImmediately = true,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            pumpQueue()
        }
    }

    fun retryDownload(id: String) {
        scope.launch {
            val entity = repository.getDownload(id) ?: return@launch
            repository.updateDownload(
                entity.copy(
                    status = DownloadStatus.QUEUED.name,
                    startImmediately = true,
                    errorMessage = null,
                    retryCount = entity.retryCount + 1,
                    updatedAt = System.currentTimeMillis()
                )
            )
            pumpQueue()
        }
    }

    fun cancelDownload(id: String, deleteFile: Boolean = true) {
        activeHandles[id]?.requestCancel()
        scope.launch {
            val entity = repository.getDownload(id) ?: return@launch
            if (!activeJobs.containsKey(id)) {
                if (deleteFile) {
                    runCatching { File(entity.partPath).delete() }
                    runCatching { File(entity.localPath).delete() }
                }
                repository.updateStatus(id, DownloadStatus.CANCELLED)
            }
        }
    }

    fun deleteDownload(id: String, deleteFromDisk: Boolean = true) {
        activeHandles[id]?.requestCancel()
        scope.launch {
            val entity = repository.getDownload(id) ?: return@launch
            if (deleteFromDisk) {
                runCatching { File(entity.partPath).delete() }
                runCatching { File(entity.localPath).delete() }
            }
            repository.deleteDownload(id)
        }
    }

    fun pauseAll() {
        activeHandles.values.forEach { it.requestPause() }
        scope.launch {
            val targets = repository.getByStatuses(
                DownloadStatus.QUEUED,
                DownloadStatus.PROBING,
                DownloadStatus.DOWNLOADING
            )
            targets.forEach { repository.updateStatus(it.id, DownloadStatus.PAUSED) }
        }
    }

    fun resumeAll() {
        scope.launch {
            val paused = repository.getByStatuses(DownloadStatus.PAUSED, DownloadStatus.FAILED)
            paused.forEach {
                repository.updateDownload(
                    it.copy(
                        status = DownloadStatus.QUEUED.name,
                        startImmediately = true,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            pumpQueue()
        }
    }

    fun moveQueueItem(id: String, moveUp: Boolean) {
        scope.launch {
            val queued = repository.getByStatuses(DownloadStatus.QUEUED).sortedBy { it.queueOrder }
            val index = queued.indexOfFirst { it.id == id }
            if (index == -1) return@launch
            val swapIndex = if (moveUp) index - 1 else index + 1
            if (swapIndex !in queued.indices) return@launch

            val a = queued[index]
            val b = queued[swapIndex]
            val orderA = a.queueOrder
            val orderB = if (b.queueOrder == orderA) {
                if (moveUp) orderA - 1L else orderA + 1L
            } else {
                b.queueOrder
            }
            repository.updateQueueOrder(a.id, orderB)
            repository.updateQueueOrder(b.id, orderA)
        }
    }

    suspend fun verifyFileIntegrity(id: String): String? {
        val entity = repository.getDownload(id) ?: return null
        val file = File(entity.localPath)
        if (!file.exists()) {
            repository.updateDownload(
                entity.copy(integrityStatus = IntegrityStatus.FAILED.name, updatedAt = System.currentTimeMillis())
            )
            return null
        }
        val sha = runCatching { IntegrityVerifier.computeSha256(file) }.getOrNull() ?: return null
        val matches = IntegrityVerifier.matchesExpected(sha, entity.expectedSha256)
        val status = when (matches) {
            true -> IntegrityStatus.VERIFIED
            false -> IntegrityStatus.MISMATCH
            null -> IntegrityStatus.COMPUTED
        }
        repository.updateDownload(
            entity.copy(
                actualSha256 = sha,
                integrityStatus = status.name,
                updatedAt = System.currentTimeMillis()
            )
        )
        return sha
    }

    fun getForegroundSummary(): ForegroundSummary {
        val count = activeJobs.size
        if (count == 0) {
            return ForegroundSummary(0, null, 0L, 0, null, true)
        }
        val primaryId = activeJobs.keys.firstOrNull()
        val primaryTitle = primaryId?.let { activeTitles[it] }
        val totalSpeed = _telemetry.value.totalSpeedBytesPerSec

        var totalTarget = 0L
        var totalDone = 0L
        var hasUnknown = false
        activeJobs.keys.forEach { id ->
            val target = activeTotalBytes[id] ?: -1L
            val done = activeDownloadedBytes[id]?.get() ?: 0L
            if (target > 0L) {
                totalTarget += target
                totalDone += done
            } else {
                hasUnknown = true
            }
        }

        val percent = if (!hasUnknown && totalTarget > 0L) {
            ((totalDone.toDouble() / totalTarget.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0

        val eta = if (!hasUnknown && totalTarget > 0L && totalSpeed > 0L) {
            ((totalTarget - totalDone).coerceAtLeast(0L) / totalSpeed)
        } else null

        return ForegroundSummary(
            activeCount = count,
            primaryTitle = primaryTitle,
            totalSpeedBytesPerSec = totalSpeed,
            overallProgressPercent = percent,
            etaSeconds = eta,
            indeterminate = hasUnknown || totalTarget <= 0L
        )
    }

    private fun launchDownloadJob(initialEntity: DownloadEntity, settings: AppSettings) {
        val id = initialEntity.id
        if (activeJobs.containsKey(id)) return

        val handle = SegmentedDownloadEngine.DownloadHandle()
        activeHandles[id] = handle
        activeTitles[id] = initialEntity.fileName
        activeTotalBytes[id] = initialEntity.totalBytes
        activeDownloadedBytes[id] = AtomicLong(initialEntity.downloadedBytes)

        DownloadForegroundService.ensureStarted(context)

        val job = scope.launch {
            val startedAtMs = System.currentTimeMillis()
            try {
                // Probe capabilities if unknown or fresh start
                var entity = initialEntity
                val existingSegments = repository.getSegments(id)
                val needsProbe = existingSegments.isEmpty() || entity.totalBytes <= 0L

                if (needsProbe) {
                    repository.updateStatus(id, DownloadStatus.PROBING)
                    val probeResult = prober.probe(entity.url, entity.requestedConnections)
                    if (handle.paused.get()) {
                        repository.updateStatus(id, DownloadStatus.PAUSED)
                        return@launch
                    }
                    if (handle.cancelled.get()) {
                        repository.updateStatus(id, DownloadStatus.CANCELLED)
                        return@launch
                    }
                    val probe = probeResult.getOrElse { err ->
                        val msg = err.message ?: "Failed to inspect server"
                        repository.updateStatus(id, DownloadStatus.FAILED, msg)
                        if (settings.notifyOnComplete) {
                            DownloadNotifications.showFailedNotification(context, id, entity.fileName, msg)
                        }
                        DownloadRecoveryWorker.schedule(context, settings.wifiOnly)
                        return@launch
                    }

                    val optimalConn = SegmentPlanner.calculateOptimalConnections(
                        contentLength = probe.contentLength,
                        supportsRange = probe.supportsRange,
                        requestedConnections = entity.requestedConnections
                    )

                    entity = entity.copy(
                        resolvedUrl = probe.resolvedUrl,
                        mimeType = probe.mimeType,
                        category = probe.category.name,
                        totalBytes = probe.contentLength,
                        supportsRange = probe.supportsRange,
                        connectionCount = optimalConn,
                        eTag = probe.eTag,
                        lastModified = probe.lastModified,
                        serverName = probe.serverName,
                        status = DownloadStatus.DOWNLOADING.name,
                        updatedAt = System.currentTimeMillis()
                    )
                    repository.updateDownload(entity)
                    activeTotalBytes[id] = entity.totalBytes
                } else {
                    repository.updateStatus(id, DownloadStatus.DOWNLOADING)
                }

                val targetFile = File(entity.localPath)
                val partFile = File(entity.partPath)

                val result = engine.execute(
                    spec = SegmentedDownloadEngine.RequestSpec(
                        downloadId = id,
                        url = entity.resolvedUrl,
                        partFile = partFile,
                        finalFile = targetFile,
                        totalBytes = entity.totalBytes,
                        supportsRange = entity.supportsRange,
                        targetConnections = entity.connectionCount.coerceAtLeast(1),
                        dynamicOptimization = settings.dynamicOptimization,
                        eTag = entity.eTag,
                        lastModified = entity.lastModified,
                        existingSegments = existingSegments
                    ),
                    handle = handle,
                    listener = object : SegmentedDownloadEngine.Listener {
                        override fun onBytesRead(downloadId: String, segmentDbId: Long, deltaBytes: Long) {
                            totalWindowBytes.addAndGet(deltaBytes)
                            sessionDownloadedBytes.addAndGet(deltaBytes)
                            perDownloadWindowBytes.getOrPut(downloadId) { AtomicLong(0L) }.addAndGet(deltaBytes)
                            if (segmentDbId > 0L) {
                                perSegmentWindowBytes.getOrPut(segmentDbId) { AtomicLong(0L) }.addAndGet(deltaBytes)
                            }
                            activeDownloadedBytes[downloadId]?.addAndGet(deltaBytes)
                        }

                        override suspend fun onSegmentsInitialized(
                            downloadId: String,
                            segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
                        ): List<SegmentedDownloadEngine.SegmentStateSnapshot> {
                            val entities = segments.map {
                                DownloadSegmentEntity(
                                    downloadId = downloadId,
                                    segmentIndex = it.segmentIndex,
                                    startByte = it.startByte,
                                    endByte = it.endByte,
                                    downloadedBytes = it.downloadedBytes,
                                    status = it.status.name,
                                    speedBytesPerSec = 0L
                                )
                            }
                            repository.replaceSegments(downloadId, entities)
                            val saved = repository.getSegments(downloadId)
                            return saved.map {
                                SegmentedDownloadEngine.SegmentStateSnapshot(
                                    dbId = it.id,
                                    segmentIndex = it.segmentIndex,
                                    startByte = it.startByte,
                                    endByte = it.endByte,
                                    downloadedBytes = it.downloadedBytes,
                                    status = runCatching { SegmentStatus.valueOf(it.status) }.getOrDefault(SegmentStatus.PENDING),
                                    speedBytesPerSec = it.speedBytesPerSec
                                )
                            }
                        }

                        override suspend fun onSegmentAdded(
                            downloadId: String,
                            segment: SegmentedDownloadEngine.SegmentStateSnapshot
                        ): Long {
                            return repository.insertSegment(
                                DownloadSegmentEntity(
                                    downloadId = downloadId,
                                    segmentIndex = segment.segmentIndex,
                                    startByte = segment.startByte,
                                    endByte = segment.endByte,
                                    downloadedBytes = segment.downloadedBytes,
                                    status = segment.status.name,
                                    speedBytesPerSec = 0L
                                )
                            )
                        }

                        override suspend fun onProgressPersist(
                            downloadId: String,
                            totalDownloaded: Long,
                            segments: List<SegmentedDownloadEngine.SegmentStateSnapshot>
                        ) {
                            val speed = _telemetry.value.perDownloadSpeeds[downloadId] ?: 0L
                            val currentStatus = when {
                                handle.cancelled.get() -> DownloadStatus.CANCELLED
                                handle.paused.get() -> DownloadStatus.PAUSED
                                else -> DownloadStatus.DOWNLOADING
                            }
                            repository.updateProgress(downloadId, totalDownloaded, currentStatus, speed)
                            segments.forEach { seg ->
                                if (seg.dbId > 0L) {
                                    repository.updateSegmentProgress(
                                        segmentId = seg.dbId,
                                        downloadedBytes = seg.downloadedBytes,
                                        endByte = seg.endByte,
                                        status = seg.status.name,
                                        speedBytesPerSec = seg.speedBytesPerSec
                                    )
                                }
                            }
                        }
                    }
                )

                when (result) {
                    is SegmentedDownloadEngine.EngineResult.Completed -> {
                        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000.0).coerceAtLeast(0.1)
                        val avgSpeed = (result.totalBytes / elapsedSec).toLong()

                        var sha: String? = null
                        var integrityStatus = IntegrityStatus.PENDING
                        if (settings.verifySha256OnComplete || !entity.expectedSha256.isNullOrBlank()) {
                            repository.updateProgress(id, result.totalBytes, DownloadStatus.VERIFYING, 0L)
                            sha = runCatching { IntegrityVerifier.computeSha256(result.file) }.getOrNull()
                            integrityStatus = when (IntegrityVerifier.matchesExpected(sha.orEmpty(), entity.expectedSha256)) {
                                true -> IntegrityStatus.VERIFIED
                                false -> IntegrityStatus.MISMATCH
                                null -> if (sha != null) IntegrityStatus.COMPUTED else IntegrityStatus.FAILED
                            }
                        }

                        val exportedUri = if (settings.exportToPublicDownloads) {
                            storage.exportToPublicDownloads(result.file, entity.fileName, entity.mimeType)
                        } else null

                        repository.updateDownload(
                            entity.copy(
                                totalBytes = result.totalBytes,
                                downloadedBytes = result.totalBytes,
                                status = DownloadStatus.COMPLETED.name,
                                publicUri = exportedUri,
                                actualSha256 = sha,
                                integrityStatus = integrityStatus.name,
                                errorMessage = null,
                                completedAt = System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis(),
                                averageSpeedBytesPerSec = avgSpeed,
                                peakSpeedBytesPerSec = maxOf(entity.peakSpeedBytesPerSec, peakSpeedBytesPerSec.get())
                            )
                        )

                        if (settings.notifyOnComplete) {
                            DownloadNotifications.showCompletedNotification(
                                context = context,
                                downloadId = id,
                                fileName = entity.fileName,
                                totalBytes = result.totalBytes,
                                verified = integrityStatus == IntegrityStatus.VERIFIED,
                                mismatch = integrityStatus == IntegrityStatus.MISMATCH
                            )
                        }
                    }

                    is SegmentedDownloadEngine.EngineResult.Paused -> {
                        repository.updateProgress(id, result.downloadedBytes, DownloadStatus.PAUSED, 0L)
                    }

                    SegmentedDownloadEngine.EngineResult.Cancelled -> {
                        repository.updateStatus(id, DownloadStatus.CANCELLED)
                    }

                    is SegmentedDownloadEngine.EngineResult.Failed -> {
                        repository.updateProgress(id, result.downloadedBytes, DownloadStatus.FAILED, 0L)
                        repository.updateStatus(id, DownloadStatus.FAILED, result.message)
                        if (settings.notifyOnComplete) {
                            DownloadNotifications.showFailedNotification(context, id, entity.fileName, result.message)
                        }
                        DownloadRecoveryWorker.schedule(context, settings.wifiOnly)
                    }
                }
            } finally {
                activeHandles.remove(id)
                activeJobs.remove(id)
                activeTitles.remove(id)
                activeTotalBytes.remove(id)
                activeDownloadedBytes.remove(id)
                if (activeJobs.isEmpty()) {
                    DownloadForegroundService.stopIfIdle(context)
                }
                pumpQueue()
            }
        }

        activeJobs[id] = job
    }

    private fun isOnUnmeteredWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val activeNetwork = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    companion object {
        private const val SAMPLE_INTERVAL_MS = 500L
        private const val MAX_GRAPH_SAMPLES = 60 // 30-second rolling telemetry window
    }
}
