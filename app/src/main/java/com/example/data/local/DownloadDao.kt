package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY createdAt DESC")
    fun observeByStatus(status: String): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'ANALYZING', 'DOWNLOADING', 'MERGING')")
    suspend fun getActiveTasks(): List<DownloadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET downloadedBytes = :downloaded, totalBytes = :total, " +
            "speedBps = :speed, peakSpeedBps = MAX(peakSpeedBps, :speed), etaSeconds = :eta, " +
            "segmentProgressCsv = :segDone, segmentTargetsCsv = :segTarget, status = :status, " +
            "supportsRange = :supportsRange WHERE id = :id"
    )
    suspend fun updateProgress(
        id: Long,
        downloaded: Long,
        total: Long,
        speed: Long,
        eta: Long,
        segDone: String,
        segTarget: String,
        status: String,
        supportsRange: Boolean
    )

    @Query("UPDATE downloads SET status = :status, speedBps = 0, etaSeconds = -1, errorMessage = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, error: String? = null)

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', downloadedBytes = :finalSize, totalBytes = :finalSize, " +
            "speedBps = 0, etaSeconds = 0, outputUri = :outputUri, localFilePath = :localPath, " +
            "errorMessage = NULL, completedAt = :completedAt WHERE id = :id"
    )
    suspend fun markCompleted(
        id: Long,
        finalSize: Long,
        outputUri: String?,
        localPath: String?,
        completedAt: Long
    )

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun clearCompleted()

    @Query("DELETE FROM downloads WHERE status = 'FAILED'")
    suspend fun clearFailed()
}
