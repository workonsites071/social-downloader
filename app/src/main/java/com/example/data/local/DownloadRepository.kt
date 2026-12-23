package com.example.data.local

import com.example.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

class DownloadRepository(private val dao: DownloadDao) {
    val allDownloads: Flow<List<DownloadEntity>> = dao.observeAll()

    suspend fun getById(id: Long): DownloadEntity? = dao.getById(id)

    suspend fun getActiveTasks(): List<DownloadEntity> = dao.getActiveTasks()

    suspend fun insert(entity: DownloadEntity): Long = dao.insert(entity)

    suspend fun update(entity: DownloadEntity) = dao.update(entity)

    suspend fun updateProgress(
        id: Long,
        downloaded: Long,
        total: Long,
        speed: Long,
        eta: Long,
        segDone: String,
        segTarget: String,
        status: DownloadStatus,
        supportsRange: Boolean
    ) = dao.updateProgress(
        id = id,
        downloaded = downloaded,
        total = total,
        speed = speed,
        eta = eta,
        segDone = segDone,
        segTarget = segTarget,
        status = status.name,
        supportsRange = supportsRange
    )

    suspend fun updateStatus(id: Long, status: DownloadStatus, error: String? = null) =
        dao.updateStatus(id, status.name, error)

    suspend fun markCompleted(
        id: Long,
        finalSize: Long,
        outputUri: String?,
        localPath: String?
    ) = dao.markCompleted(
        id = id,
        finalSize = finalSize,
        outputUri = outputUri,
        localPath = localPath,
        completedAt = System.currentTimeMillis()
    )

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearCompleted() = dao.clearCompleted()

    suspend fun clearFailed() = dao.clearFailed()
}
