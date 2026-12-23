package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DownloadEntity
import com.example.data.model.DownloadStatus
import com.example.data.model.MediaCategory
import com.example.ui.components.SegmentedProgressBar
import com.example.ui.components.SpeedGraph
import com.example.ui.theme.PulseAmber
import com.example.ui.theme.PulseEmerald
import com.example.ui.theme.PulseRose
import com.example.util.Formatters

private enum class DownloadsFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    VIDEO("Videos"),
    AUDIO("Audio")
}

@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    totalSpeedBps: Long,
    speedHistory: List<Float>,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onPlay: (DownloadEntity) -> Unit,
    onShare: (DownloadEntity) -> Unit
) {
    var filter by remember { mutableStateOf(DownloadsFilter.ALL) }

    // Always pin active / downloading / paused / queued / merging / failed items at the VERY TOP
    val activeItems = remember(downloads) {
        downloads.filter { it.statusEnum != DownloadStatus.COMPLETED }
            .sortedBy { task ->
                when (task.statusEnum) {
                    DownloadStatus.DOWNLOADING -> 0
                    DownloadStatus.MERGING -> 1
                    DownloadStatus.ANALYZING -> 2
                    DownloadStatus.QUEUED -> 3
                    DownloadStatus.PAUSED -> 4
                    DownloadStatus.FAILED -> 5
                    DownloadStatus.COMPLETED -> 6
                }
            }
    }
    val completedItems = remember(downloads) {
        downloads.filter { it.statusEnum == DownloadStatus.COMPLETED }
            .sortedByDescending { it.completedAt ?: it.createdAt }
    }

    val runningNowCount = activeItems.count {
        it.statusEnum == DownloadStatus.DOWNLOADING ||
            it.statusEnum == DownloadStatus.ANALYZING ||
            it.statusEnum == DownloadStatus.QUEUED ||
            it.statusEnum == DownloadStatus.MERGING
    }
    val pausedOrFailed = activeItems.any {
        it.statusEnum == DownloadStatus.PAUSED || it.statusEnum == DownloadStatus.FAILED
    }

    val visibleActive = remember(activeItems, filter) {
        when (filter) {
            DownloadsFilter.ALL, DownloadsFilter.ACTIVE -> activeItems
            DownloadsFilter.VIDEO -> activeItems.filter { it.categoryEnum == MediaCategory.VIDEO }
            DownloadsFilter.AUDIO -> activeItems.filter { it.categoryEnum == MediaCategory.AUDIO }
        }
    }
    val visibleCompleted = remember(completedItems, filter) {
        when (filter) {
            DownloadsFilter.ALL -> completedItems
            DownloadsFilter.ACTIVE -> emptyList()
            DownloadsFilter.VIDEO -> completedItems.filter { it.categoryEnum == MediaCategory.VIDEO }
            DownloadsFilter.AUDIO -> completedItems.filter { it.categoryEnum == MediaCategory.AUDIO }
        }
    }

    val totalSavedBytes = remember(completedItems) { completedItems.sumOf { it.totalBytes.coerceAtLeast(0L) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Unified Title + Summary
        item {
            Column {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${activeItems.size} in progress  •  ${completedItems.size} saved (${Formatters.formatBytes(totalSavedBytes)})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Live Speed Header (shown whenever active/paused items exist)
        if (activeItems.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (runningNowCount > 0) "LIVE SPEED" else "QUEUE PAUSED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (runningNowCount > 0) MaterialTheme.colorScheme.primary else PulseAmber,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = Formatters.formatSpeed(totalSpeedBps),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (runningNowCount > 0) {
                                TextButton(onClick = onPauseAll, modifier = Modifier.testTag("pause_all_button")) {
                                    Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pause All")
                                }
                            } else if (pausedOrFailed) {
                                TextButton(onClick = onResumeAll, modifier = Modifier.testTag("resume_all_button")) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Resume All")
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        SpeedGraph(samplesMbps = speedHistory)
                    }
                }
            }
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DownloadsFilter.entries.forEach { tab ->
                    FilterChip(
                        selected = filter == tab,
                        onClick = { filter = tab },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("downloads_filter_${tab.name.lowercase()}")
                    )
                }
            }
        }

        // Always pinned at top: Downloading / Paused / Waiting for Network / Failed
        if (visibleActive.isNotEmpty()) {
            item {
                Text(
                    text = "IN PROGRESS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            items(visibleActive, key = { "active_${it.id}" }) { task ->
                ActiveDownloadCard(
                    task = task,
                    onPause = { onPause(task.id) },
                    onResume = { onResume(task.id) },
                    onRetry = { onRetry(task.id) },
                    onDelete = { onDelete(task.id) }
                )
            }
        }

        // Directly below: Completed offline media files
        if (visibleCompleted.isNotEmpty()) {
            item {
                Text(
                    text = "COMPLETED",
                    style = MaterialTheme.typography.labelSmall,
                    color = PulseEmerald,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(visibleCompleted, key = { "done_${it.id}" }) { item ->
                CompletedMediaCard(
                    item = item,
                    onPlay = { onPlay(item) },
                    onShare = { onShare(item) },
                    onDelete = { onDelete(item.id) }
                )
            }
        }

        if (visibleActive.isEmpty() && visibleCompleted.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_empty_downloads),
                        contentDescription = stringResource(R.string.content_desc_empty_vault),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 210.dp, height = 154.dp)
                            .clip(RoundedCornerShape(22.dp))
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.empty_downloads_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Active downloads always appear at the top, followed by saved videos and audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ActiveDownloadCard(
    task: DownloadEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val status = task.statusEnum
    val isAudio = task.categoryEnum == MediaCategory.AUDIO
    val isWaitingForNet = status == DownloadStatus.PAUSED &&
        (task.errorMessage?.contains("network", true) == true || task.errorMessage?.contains("Wi-Fi", true) == true)

    val statusColor = when (status) {
        DownloadStatus.PAUSED -> PulseAmber
        DownloadStatus.FAILED -> PulseRose
        DownloadStatus.MERGING -> PulseEmerald
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, statusColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .testTag("download_task_card_${task.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            isWaitingForNet -> Icons.Rounded.WifiOff
                            status == DownloadStatus.FAILED -> Icons.Rounded.ErrorOutline
                            isAudio -> Icons.Rounded.Audiotrack
                            else -> Icons.Rounded.Videocam
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(5.dp)
                        ) {
                            Text(
                                text = task.qualityLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = task.platform,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            SegmentedProgressBar(
                segmentFractions = task.segmentFractions,
                overallFraction = task.progressFraction,
                status = status
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val telemetryText = when (status) {
                    DownloadStatus.DOWNLOADING -> {
                        val sizePart = if (task.totalBytes > 0L) {
                            "${Formatters.formatBytes(task.downloadedBytes)} / ${Formatters.formatBytes(task.totalBytes)}"
                        } else {
                            Formatters.formatBytes(task.downloadedBytes)
                        }
                        "$sizePart  •  ${Formatters.formatSpeed(task.speedBps)}  •  ${Formatters.formatEta(task.etaSeconds)}"
                    }
                    DownloadStatus.ANALYZING -> "Connecting & optimizing speed…"
                    DownloadStatus.MERGING -> "Finalizing video file…"
                    DownloadStatus.QUEUED -> "Queued — starting soon"
                    DownloadStatus.PAUSED -> task.errorMessage
                        ?: "Paused at ${(task.progressFraction * 100).toInt()}%  •  ${Formatters.formatBytes(task.downloadedBytes)}"
                    DownloadStatus.FAILED -> task.errorMessage ?: "Transfer failed"
                    DownloadStatus.COMPLETED -> "Saved"
                }

                Text(
                    text = telemetryText,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        status == DownloadStatus.FAILED -> PulseRose
                        isWaitingForNet -> PulseAmber
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                when (status) {
                    DownloadStatus.DOWNLOADING,
                    DownloadStatus.ANALYZING,
                    DownloadStatus.QUEUED -> {
                        IconButton(onClick = onPause, modifier = Modifier.testTag("pause_task_${task.id}")) {
                            Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.content_desc_pause), tint = PulseAmber)
                        }
                    }
                    DownloadStatus.PAUSED -> {
                        IconButton(onClick = onResume, modifier = Modifier.testTag("resume_task_${task.id}")) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.content_desc_resume), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    DownloadStatus.FAILED -> {
                        IconButton(onClick = onRetry, modifier = Modifier.testTag("retry_task_${task.id}")) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.content_desc_retry), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    else -> Unit
                }

                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_task_${task.id}")) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.content_desc_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletedMediaCard(
    item: DownloadEntity,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val isAudio = item.categoryEnum == MediaCategory.AUDIO
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .clickable(onClick = onPlay)
            .testTag("completed_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (isAudio) PulseAmber.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (isAudio) Icons.Rounded.Audiotrack else Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = if (isAudio) PulseAmber else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.content_desc_play),
                        tint = PulseEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${item.qualityLabel}  •  ${Formatters.formatBytes(item.totalBytes)}  •  ${item.platform}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            IconButton(onClick = onShare, modifier = Modifier.testTag("share_task_${item.id}")) {
                Icon(
                    Icons.Rounded.Share,
                    contentDescription = stringResource(R.string.content_desc_share),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_task_${item.id}")) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.content_desc_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
