package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY queueOrder ASC, createdAt DESC")
    fun observeAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observeDownloadById(id: String): Flow<DownloadEntity?>

    @Query("SELECT * FROM download_segments WHERE downloadId = :downloadId ORDER BY segmentIndex ASC")
    fun observeSegments(downloadId: String): Flow<List<DownloadSegmentEntity>>

    @Query("SELECT * FROM download_segments ORDER BY downloadId ASC, segmentIndex ASC")
    fun observeAllSegments(): Flow<List<DownloadSegmentEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getDownloadById(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY queueOrder ASC, createdAt ASC")
    suspend fun getDownloadsByStatuses(statuses: List<String>): List<DownloadEntity>

    @Query("SELECT * FROM download_segments WHERE downloadId = :downloadId ORDER BY segmentIndex ASC")
    suspend fun getSegmentsForDownload(downloadId: String): List<DownloadSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(download: DownloadEntity)

    @Update
    suspend fun updateDownload(download: DownloadEntity)

    @Query(
        """
        UPDATE downloads
        SET downloadedBytes = :downloadedBytes,
            status = :status,
            updatedAt = :updatedAt,
            peakSpeedBytesPerSec = CASE WHEN :speed > peakSpeedBytesPerSec THEN :speed ELSE peakSpeedBytesPerSec END
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        downloadedBytes: Long,
        status: String,
        speed: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE downloads
        SET status = :status,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET queueOrder = :queueOrder, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateQueueOrder(
        id: String,
        queueOrder: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownloadById(id: String)

    @Query("DELETE FROM downloads WHERE status = :status")
    suspend fun deleteByStatus(status: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: DownloadSegmentEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegments(segments: List<DownloadSegmentEntity>): List<Long>

    @Update
    suspend fun updateSegment(segment: DownloadSegmentEntity)

    @Query("DELETE FROM download_segments WHERE downloadId = :downloadId")
    suspend fun deleteSegmentsForDownload(downloadId: String)

    @Transaction
    suspend fun replaceSegments(downloadId: String, segments: List<DownloadSegmentEntity>) {
        deleteSegmentsForDownload(downloadId)
        insertSegments(segments)
    }

    @Query(
        """
        UPDATE download_segments
        SET downloadedBytes = :downloadedBytes,
            endByte = :endByte,
            status = :status,
            speedBytesPerSec = :speedBytesPerSec
        WHERE id = :segmentId
        """
    )
    suspend fun updateSegmentProgress(
        segmentId: Long,
        downloadedBytes: Long,
        endByte: Long,
        status: String,
        speedBytesPerSec: Long
    )
}
