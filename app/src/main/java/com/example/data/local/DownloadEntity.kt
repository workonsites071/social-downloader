package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaCategory

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val fileName: String,
    val platform: String,
    val mimeType: String,
    val category: String = MediaCategory.VIDEO.name,
    val qualityLabel: String = "HD",
    val resolution: String = "",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val status: String = DownloadStatus.QUEUED.name,
    val threads: Int = 8,
    val supportsRange: Boolean = false,
    val segmentProgressCsv: String = "",
    val segmentTargetsCsv: String = "",
    val speedBps: Long = 0L,
    val peakSpeedBps: Long = 0L,
    val etaSeconds: Long = -1L,
    val errorMessage: String? = null,
    val outputUri: String? = null,
    val localFilePath: String? = null,
    val referer: String? = null,
    val isHls: Boolean = false,
    val thumbnailUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
) {
    val statusEnum: DownloadStatus
        get() = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.QUEUED)

    val categoryEnum: MediaCategory
        get() = runCatching { MediaCategory.valueOf(category) }.getOrDefault(MediaCategory.VIDEO)

    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val segmentFractions: List<Float>
        get() {
            if (segmentProgressCsv.isBlank() || segmentTargetsCsv.isBlank()) {
                return if (progressFraction > 0f) listOf(progressFraction) else emptyList()
            }
            val done = segmentProgressCsv.split(",").mapNotNull { it.toLongOrNull() }
            val targets = segmentTargetsCsv.split(",").mapNotNull { it.toLongOrNull() }
            if (done.isEmpty() || done.size != targets.size) return listOf(progressFraction)
            return done.zip(targets) { d, t ->
                if (t > 0L) (d.toFloat() / t.toFloat()).coerceIn(0f, 1f) else 0f
            }
        }
}
