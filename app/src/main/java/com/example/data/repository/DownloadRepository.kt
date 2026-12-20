package com.example.data.repository

import com.example.data.db.DownloadDao
import com.example.data.db.DownloadEntity
import com.example.data.db.DownloadSegmentEntity
import com.example.data.db.DownloadStatus
import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val dao: DownloadDao) {

    val allDownloads: Flow<List<DownloadEntity>> = dao.observeAllDownloads()
    val allSegments: Flow<List<DownloadSegmentEntity>> = dao.observeAllSegments()

    fun observeDownload(id: String): Flow<DownloadEntity?> = dao.observeDownloadById(id)
    fun observeSegments(downloadId: String): Flow<List<DownloadSegmentEntity>> = dao.observeSegments(downloadId)

    suspend fun getDownload(id: String): DownloadEntity? = dao.getDownloadById(id)

    suspend fun getByStatuses(vararg statuses: DownloadStatus): List<DownloadEntity> =
        dao.getDownloadsByStatuses(statuses.map { it.name })

    suspend fun getSegments(downloadId: String): List<DownloadSegmentEntity> =
        dao.getSegmentsForDownload(downloadId)

    suspend fun insertDownload(entity: DownloadEntity) = dao.insertDownload(entity)

    suspend fun updateDownload(entity: DownloadEntity) = dao.updateDownload(entity)

    suspend fun updateProgress(id: String, downloadedBytes: Long, status: DownloadStatus, speed: Long) =
        dao.updateProgress(id, downloadedBytes, status.name, speed)

    suspend fun updateStatus(id: String, status: DownloadStatus, errorMessage: String? = null) =
        dao.updateStatus(id, status.name, errorMessage)

    suspend fun updateQueueOrder(id: String, queueOrder: Long) =
        dao.updateQueueOrder(id, queueOrder)

    suspend fun replaceSegments(downloadId: String, segments: List<DownloadSegmentEntity>) =
        dao.replaceSegments(downloadId, segments)

    suspend fun insertSegment(segment: DownloadSegmentEntity): Long = dao.insertSegment(segment)

    suspend fun updateSegment(segment: DownloadSegmentEntity) = dao.updateSegment(segment)

    suspend fun updateSegmentProgress(
        segmentId: Long,
        downloadedBytes: Long,
        endByte: Long,
        status: String,
        speedBytesPerSec: Long
    ) = dao.updateSegmentProgress(segmentId, downloadedBytes, endByte, status, speedBytesPerSec)

    suspend fun deleteDownload(id: String) = dao.deleteDownloadById(id)

    suspend fun clearCompleted() = dao.deleteByStatus(DownloadStatus.COMPLETED.name)
}
