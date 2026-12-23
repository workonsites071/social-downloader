package com.example.data.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.data.local.DownloadEntity
import com.example.data.local.DownloadRepository
import com.example.data.local.SettingsRepository
import com.example.data.model.DownloadStatus
import com.example.data.network.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

class TurboDownloadEngine(
    private val context: Context,
    private val repository: DownloadRepository,
    private val settingsRepository: SettingsRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val pausedByUser = ConcurrentHashMap.newKeySet<Long>()
    private val autoPausedForNetwork = ConcurrentHashMap.newKeySet<Long>()

    private val _totalSpeedBps = MutableStateFlow(0L)
    val totalSpeedBps: StateFlow<Long> = _totalSpeedBps.asStateFlow()

    private val _speedHistory = MutableStateFlow<List<Float>>(List(24) { 0f })
    val speedHistory: StateFlow<List<Float>> = _speedHistory.asStateFlow()

    private val _activeCount = MutableStateFlow(0)
    val activeCount: StateFlow<Int> = _activeCount.asStateFlow()

    private val tempRoot: File by lazy {
        File(context.filesDir, "pulsedl_segments").apply { mkdirs() }
    }

    private var telemetryJob: Job? = null

    init {
        registerNetworkCallback()
    }

    /**
     * Watches real connectivity changes (e.g., incoming call disconnecting mobile data,
     * weak signal drops, or Wi-Fi handoff). Never deletes partial files — auto-pauses
     * cleanly and automatically resumes as soon as valid internet returns.
     */
    private fun registerNetworkCallback() {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()

            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        delay(800L) // allow DNS/routing to settle after call/handoff
                        resumeAutoPausedTasksIfAllowed()
                    }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        scope.launch { resumeAutoPausedTasksIfAllowed() }
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch {
                        delay(400L)
                        if (!isNetworkConnected()) {
                            autoPauseActiveForNetwork("Waiting for network — will auto-resume")
                        }
                    }
                }
            })
        }
    }

    private suspend fun autoPauseActiveForNetwork(reason: String) {
        val ids = activeJobs.keys.toList()
        ids.forEach { id ->
            if (!pausedByUser.contains(id)) {
                autoPausedForNetwork.add(id)
                activeJobs.remove(id)?.cancel()
                repository.updateStatus(id, DownloadStatus.PAUSED, reason)
            }
        }
        _activeCount.value = activeJobs.size
        if (activeJobs.isEmpty()) _totalSpeedBps.value = 0L
    }

    private suspend fun resumeAutoPausedTasksIfAllowed() {
        if (!isNetworkConnected()) return
        val settings = settingsRepository.settings.first()
        if (settings.wifiOnly && !isOnWifi()) return

        val toResume = autoPausedForNetwork.toList()
        toResume.forEach { id ->
            if (!pausedByUser.contains(id) && !activeJobs.containsKey(id)) {
                autoPausedForNetwork.remove(id)
                DownloadService.startTask(context, id)
            }
        }
    }

    private fun startTelemetryIfNeeded() {
        if (telemetryJob?.isActive == true) return
        telemetryJob = scope.launch {
            while (true) {
                delay(500L)
                val tasks = repository.getActiveTasks()
                val speed = tasks.sumOf { it.speedBps }
                _totalSpeedBps.value = speed
                _activeCount.value = activeJobs.size
                val current = _speedHistory.value.toMutableList()
                current.add(speed / (1024f * 1024f))
                if (current.size > 28) current.removeAt(0)
                _speedHistory.value = current
                if (activeJobs.isEmpty() && speed == 0L) {
                    delay(800L)
                    if (activeJobs.isEmpty()) break
                }
            }
        }
    }

    /**
     * Automatically selects the optimal number of parallel connections based on
     * file size, HTTP Range support, and stream type so users never have to guess.
     */
    private fun chooseOptimalDirectConnections(totalSizeBytes: Long, supportsRange: Boolean): Int {
        if (!supportsRange || totalSizeBytes <= 512L * 1024L) return 1
        return when {
            totalSizeBytes < 2L * 1024L * 1024L -> 2
            totalSizeBytes < 15L * 1024L * 1024L -> 4
            totalSizeBytes < 60L * 1024L * 1024L -> 8
            else -> 12
        }
    }

    private fun chooseOptimalHlsWorkers(segmentCount: Int): Int {
        return when {
            segmentCount <= 3 -> 1
            segmentCount <= 10 -> 3
            segmentCount <= 30 -> 6
            else -> 10
        }
    }

    private fun isNetworkError(t: Throwable): Boolean {
        return t is IOException ||
            t is UnknownHostException ||
            t is SocketTimeoutException ||
            t is SocketException ||
            t is SSLException
    }

    fun startOrResume(taskId: Long) {
        if (activeJobs.containsKey(taskId)) return
        pausedByUser.remove(taskId)
        autoPausedForNetwork.remove(taskId)

        val job = scope.launch {
            try {
                val task = repository.getById(taskId) ?: return@launch
                val settings = settingsRepository.settings.first()

                if (!isNetworkConnected()) {
                    autoPausedForNetwork.add(taskId)
                    repository.updateStatus(taskId, DownloadStatus.PAUSED, "Waiting for network — will auto-resume")
                    return@launch
                }

                if (settings.wifiOnly && !isOnWifi()) {
                    autoPausedForNetwork.add(taskId)
                    repository.updateStatus(taskId, DownloadStatus.PAUSED, "Waiting for Wi-Fi — will auto-resume")
                    return@launch
                }

                while (activeJobs.size > settings.maxConcurrentDownloads && !pausedByUser.contains(taskId)) {
                    repository.updateStatus(taskId, DownloadStatus.QUEUED, null)
                    delay(600L)
                }

                if (pausedByUser.contains(taskId)) {
                    repository.updateStatus(taskId, DownloadStatus.PAUSED, null)
                    return@launch
                }

                startTelemetryIfNeeded()

                val speedLimitBps = if (settings.speedLimitMbps > 0) {
                    settings.speedLimitMbps * 1024L * 1024L
                } else {
                    0L
                }

                if (task.isHls || task.url.contains(".m3u8", ignoreCase = true)) {
                    downloadHlsStream(task, speedLimitBps, settings.customDownloadUri)
                } else {
                    downloadDirectSegmented(task, speedLimitBps, settings.customDownloadUri)
                }
            } catch (_: CancellationException) {
                if (pausedByUser.contains(taskId)) {
                    repository.updateStatus(taskId, DownloadStatus.PAUSED, null)
                } else if (autoPausedForNetwork.contains(taskId)) {
                    repository.updateStatus(taskId, DownloadStatus.PAUSED, "Waiting for network — will auto-resume")
                }
            } catch (e: Exception) {
                if (isNetworkError(e)) {
                    // Never lose or delete downloaded segments on weak/dropped network or phone call
                    autoPausedForNetwork.add(taskId)
                    repository.updateStatus(
                        taskId,
                        DownloadStatus.PAUSED,
                        "Network interrupted — auto-resumes when back"
                    )
                } else {
                    repository.updateStatus(
                        taskId,
                        DownloadStatus.FAILED,
                        e.message?.take(120) ?: "Download failed"
                    )
                }
            } finally {
                activeJobs.remove(taskId)
                _activeCount.value = activeJobs.size
                if (activeJobs.isEmpty()) {
                    _totalSpeedBps.value = 0L
                }
            }
        }
        activeJobs[taskId] = job
        _activeCount.value = activeJobs.size
        startTelemetryIfNeeded()
    }

    fun pause(taskId: Long) {
        pausedByUser.add(taskId)
        autoPausedForNetwork.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            repository.updateStatus(taskId, DownloadStatus.PAUSED, null)
        }
        _activeCount.value = activeJobs.size
    }

    fun pauseAll() {
        val ids = activeJobs.keys.toList()
        ids.forEach { pause(it) }
    }

    fun cancelAndCleanup(taskId: Long) {
        pausedByUser.add(taskId)
        autoPausedForNetwork.remove(taskId)
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            cleanupTempDir(taskId)
            repository.deleteById(taskId)
        }
    }

    fun hasRunningJobs(): Boolean = activeJobs.isNotEmpty()

    private fun taskTempDir(taskId: Long): File =
        File(tempRoot, "task_$taskId").apply { mkdirs() }

    private fun cleanupTempDir(taskId: Long) {
        runCatching { File(tempRoot, "task_$taskId").deleteRecursively() }
    }

    private suspend fun downloadDirectSegmented(
        task: DownloadEntity,
        speedLimitBps: Long,
        customDownloadUri: String
    ) {
        repository.updateStatus(task.id, DownloadStatus.ANALYZING, null)
        val probe = probeResource(task.url, task.referer)
        val totalSize = probe.contentLength
        val canRange = probe.supportsRange && totalSize > 512L * 1024L

        val dir = taskTempDir(task.id)
        // If partial segment files already exist from a paused/interrupted run, preserve exact count to resume seamlessly
        val existingParts = dir.listFiles { f -> f.name.startsWith("part_") && f.name.endsWith(".bin") }?.size ?: 0
        val numSegments = if (canRange && existingParts > 0 && task.threads > 0) {
            task.threads.coerceIn(1, 16)
        } else {
            chooseOptimalDirectConnections(totalSize, canRange)
        }

        // Record chosen auto-tuned thread count in DB
        if (task.threads != numSegments) {
            repository.update(task.copy(threads = numSegments))
        }

        val segmentBytes = Array(numSegments) { AtomicLong(0L) }
        val segmentTargets = LongArray(numSegments)
        val segmentStarts = LongArray(numSegments)
        val segmentEnds = LongArray(numSegments)

        if (canRange) {
            val baseSize = totalSize / numSegments
            for (i in 0 until numSegments) {
                val start = i * baseSize
                val end = if (i == numSegments - 1) totalSize - 1 else (start + baseSize - 1)
                segmentStarts[i] = start
                segmentEnds[i] = end
                segmentTargets[i] = end - start + 1
                val partFile = File(dir, "part_$i.bin")
                val existing = if (partFile.exists()) partFile.length().coerceAtMost(segmentTargets[i]) else 0L
                segmentBytes[i].set(existing)
            }
        } else {
            segmentStarts[0] = 0L
            segmentEnds[0] = if (totalSize > 0) totalSize - 1 else -1L
            segmentTargets[0] = if (totalSize > 0) totalSize else -1L
            val partFile = File(dir, "part_0.bin")
            if (partFile.exists()) partFile.delete()
        }

        val totalDownloadedInit = segmentBytes.sumOf { it.get() }
        val targetCsv = segmentTargets.joinToString(",")
        repository.updateProgress(
            id = task.id,
            downloaded = totalDownloadedInit,
            total = totalSize,
            speed = 0L,
            eta = -1L,
            segDone = segmentBytes.joinToString(",") { it.get().toString() },
            segTarget = targetCsv,
            status = DownloadStatus.DOWNLOADING,
            supportsRange = canRange
        )

        coroutineScope {
            val ticker = launch(Dispatchers.IO) {
                var lastBytes = segmentBytes.sumOf { it.get() }
                var lastTime = System.currentTimeMillis()
                var smoothedSpeed = 0.0
                while (true) {
                    delay(350L)
                    val now = System.currentTimeMillis()
                    val currentBytes = segmentBytes.sumOf { it.get() }
                    val dt = ((now - lastTime).coerceAtLeast(1L)) / 1000.0
                    val instantSpeed = ((currentBytes - lastBytes).coerceAtLeast(0L)) / dt
                    smoothedSpeed = if (smoothedSpeed == 0.0) instantSpeed else (smoothedSpeed * 0.65 + instantSpeed * 0.35)
                    val speedLong = smoothedSpeed.toLong()
                    val eta = if (totalSize > 0L && speedLong > 0L) {
                        ((totalSize - currentBytes).coerceAtLeast(0L) / speedLong)
                    } else -1L

                    repository.updateProgress(
                        id = task.id,
                        downloaded = currentBytes,
                        total = totalSize,
                        speed = speedLong,
                        eta = eta,
                        segDone = segmentBytes.joinToString(",") { it.get().toString() },
                        segTarget = targetCsv,
                        status = DownloadStatus.DOWNLOADING,
                        supportsRange = canRange
                    )
                    lastBytes = currentBytes
                    lastTime = now
                }
            }

            try {
                val perThreadLimit = if (speedLimitBps > 0L) (speedLimitBps / numSegments).coerceAtLeast(16_384L) else 0L
                val jobs = (0 until numSegments).map { idx ->
                    async(Dispatchers.IO) {
                        downloadSegmentWithRetry(
                            url = task.url,
                            referer = task.referer,
                            partFile = File(dir, "part_$idx.bin"),
                            segStart = segmentStarts[idx],
                            segEnd = segmentEnds[idx],
                            segTarget = segmentTargets[idx],
                            segCounter = segmentBytes[idx],
                            canRange = canRange,
                            perThreadLimit = perThreadLimit
                        )
                    }
                }
                jobs.awaitAll()
            } finally {
                ticker.cancel()
            }
        }

        repository.updateStatus(task.id, DownloadStatus.MERGING, null)
        val mergedFile = File(dir, "merged_output.bin")
        withContext(Dispatchers.IO) {
            BufferedOutputStream(FileOutputStream(mergedFile), 64 * 1024).use { out ->
                for (i in 0 until numSegments) {
                    val part = File(dir, "part_$i.bin")
                    if (part.exists()) {
                        FileInputStream(part).use { input -> input.copyTo(out, bufferSize = 64 * 1024) }
                    }
                }
                out.flush()
            }
        }

        val finalSize = mergedFile.length()
        val export = MediaStoreExporter.exportToMediaStore(
            context = context,
            sourceFile = mergedFile,
            fileName = task.fileName,
            mimeType = task.mimeType,
            category = task.categoryEnum,
            customTreeUri = customDownloadUri
        )
        cleanupTempDir(task.id)
        repository.markCompleted(
            id = task.id,
            finalSize = finalSize,
            outputUri = export.contentUri.toString(),
            localPath = export.localPath
        )
    }

    private suspend fun downloadSegmentWithRetry(
        url: String,
        referer: String?,
        partFile: File,
        segStart: Long,
        segEnd: Long,
        segTarget: Long,
        segCounter: AtomicLong,
        canRange: Boolean,
        perThreadLimit: Long
    ) {
        var attempt = 0
        while (true) {
            try {
                val already = segCounter.get()
                if (canRange && already >= segTarget) return

                val rangeStart = segStart + already
                val reqBuilder = NetworkClient.requestBuilder(url, referer)
                if (canRange) reqBuilder.header("Range", "bytes=$rangeStart-$segEnd")

                NetworkClient.client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IllegalStateException("Empty response body")
                    val append = canRange && resp.code == 206 && already > 0L
                    if (!append && already > 0L) segCounter.set(0L)

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, append).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var windowStart = System.nanoTime()
                            var windowBytes = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                segCounter.addAndGet(read.toLong())

                                if (perThreadLimit > 0L) {
                                    windowBytes += read
                                    val elapsedMs = (System.nanoTime() - windowStart) / 1_000_000L
                                    val expectedMs = (windowBytes * 1000L) / perThreadLimit
                                    if (expectedMs > elapsedMs) {
                                        delay((expectedMs - elapsedMs).coerceAtMost(250L))
                                    }
                                    if (elapsedMs > 500L) {
                                        windowStart = System.nanoTime()
                                        windowBytes = 0L
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                }
                return
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                attempt++
                if (!isNetworkError(e) || attempt >= 3 || !isNetworkConnected()) throw e
                delay(700L * attempt)
            }
        }
    }

    private suspend fun downloadHlsStream(
        task: DownloadEntity,
        speedLimitBps: Long,
        customDownloadUri: String
    ) {
        repository.updateStatus(task.id, DownloadStatus.ANALYZING, null)
        val playlistText = NetworkClient.client.newCall(
            NetworkClient.requestBuilder(task.url, task.referer).build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HLS HTTP ${resp.code}")
            resp.body?.string() ?: throw IllegalStateException("Empty HLS playlist")
        }

        val segments = parseHlsSegmentUrls(task.url, playlistText)
        if (segments.isEmpty()) throw IllegalStateException("No playable segments found in HLS playlist")

        val workers = chooseOptimalHlsWorkers(segments.size)
        if (task.threads != workers) {
            repository.update(task.copy(threads = workers))
        }

        val dir = taskTempDir(task.id)
        val totalSegments = segments.size
        val bucketCount = workers.coerceIn(1, 10).coerceAtMost(totalSegments)
        val downloadedBytes = AtomicLong(0L)
        val completedPerBucket = Array(bucketCount) { AtomicLong(0L) }
        val targetPerBucket = LongArray(bucketCount)
        for (i in segments.indices) {
            val b = i % bucketCount
            targetPerBucket[b]++
            val segFile = File(dir, "seg_$i.ts")
            if (segFile.exists() && segFile.length() > 0L) {
                downloadedBytes.addAndGet(segFile.length())
                completedPerBucket[b].incrementAndGet()
            }
        }
        val targetCsv = targetPerBucket.joinToString(",")

        coroutineScope {
            val ticker = launch(Dispatchers.IO) {
                var lastBytes = downloadedBytes.get()
                var lastTime = System.currentTimeMillis()
                var smoothedSpeed = 0.0
                while (true) {
                    delay(400L)
                    val now = System.currentTimeMillis()
                    val cur = downloadedBytes.get()
                    val doneCount = completedPerBucket.sumOf { it.get() }
                    val dt = ((now - lastTime).coerceAtLeast(1L)) / 1000.0
                    val inst = ((cur - lastBytes).coerceAtLeast(0L)) / dt
                    smoothedSpeed = if (smoothedSpeed == 0.0) inst else smoothedSpeed * 0.65 + inst * 0.35
                    val estTotal = if (doneCount > 0L) (cur * totalSegments) / doneCount else -1L
                    val speedLong = smoothedSpeed.toLong()
                    val eta = if (estTotal > 0L && speedLong > 0L) {
                        ((estTotal - cur).coerceAtLeast(0L) / speedLong)
                    } else -1L

                    repository.updateProgress(
                        id = task.id,
                        downloaded = cur,
                        total = estTotal,
                        speed = speedLong,
                        eta = eta,
                        segDone = completedPerBucket.joinToString(",") { it.get().toString() },
                        segTarget = targetCsv,
                        status = DownloadStatus.DOWNLOADING,
                        supportsRange = true
                    )
                    lastBytes = cur
                    lastTime = now
                }
            }

            try {
                val sem = Semaphore(workers)
                val perWorkerLimit = if (speedLimitBps > 0L) (speedLimitBps / workers.coerceAtLeast(1)).coerceAtLeast(16_384L) else 0L
                segments.mapIndexed { idx, segUrl ->
                    async(Dispatchers.IO) {
                        val segFile = File(dir, "seg_$idx.ts")
                        if (segFile.exists() && segFile.length() > 0L) return@async
                        sem.withPermit {
                            NetworkClient.client.newCall(
                                NetworkClient.requestBuilder(segUrl, task.referer).build()
                            ).execute().use { resp ->
                                if (!resp.isSuccessful) throw IllegalStateException("Segment $idx HTTP ${resp.code}")
                                val body = resp.body ?: throw IllegalStateException("Empty segment $idx")
                                body.byteStream().use { input ->
                                    FileOutputStream(segFile).use { out ->
                                        val buf = ByteArray(16 * 1024)
                                        var windowStart = System.nanoTime()
                                        var windowBytes = 0L
                                        while (true) {
                                            val r = input.read(buf)
                                            if (r == -1) break
                                            out.write(buf, 0, r)
                                            downloadedBytes.addAndGet(r.toLong())
                                            if (perWorkerLimit > 0L) {
                                                windowBytes += r
                                                val elapsed = (System.nanoTime() - windowStart) / 1_000_000L
                                                val expected = (windowBytes * 1000L) / perWorkerLimit
                                                if (expected > elapsed) delay((expected - elapsed).coerceAtMost(200L))
                                            }
                                        }
                                    }
                                }
                            }
                            completedPerBucket[idx % bucketCount].incrementAndGet()
                        }
                    }
                }.awaitAll()
            } finally {
                ticker.cancel()
            }
        }

        repository.updateStatus(task.id, DownloadStatus.MERGING, null)
        val mergedFile = File(dir, "merged_hls.ts")
        withContext(Dispatchers.IO) {
            BufferedOutputStream(FileOutputStream(mergedFile), 64 * 1024).use { out ->
                for (i in segments.indices) {
                    val segFile = File(dir, "seg_$i.ts")
                    if (segFile.exists()) {
                        FileInputStream(segFile).use { it.copyTo(out, 64 * 1024) }
                    }
                }
                out.flush()
            }
        }

        val finalSize = mergedFile.length()
        val export = MediaStoreExporter.exportToMediaStore(
            context = context,
            sourceFile = mergedFile,
            fileName = task.fileName,
            mimeType = "video/mp2t",
            category = task.categoryEnum,
            customTreeUri = customDownloadUri
        )
        cleanupTempDir(task.id)
        repository.markCompleted(
            id = task.id,
            finalSize = finalSize,
            outputUri = export.contentUri.toString(),
            localPath = export.localPath
        )
    }

    private fun parseHlsSegmentUrls(baseUrl: String, playlist: String): List<String> {
        val base = URL(baseUrl)
        return playlist.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { line ->
                if (line.startsWith("http://", ignoreCase = true) || line.startsWith("https://", ignoreCase = true)) {
                    line
                } else {
                    URL(base, line).toString()
                }
            }
            .toList()
    }

    private data class ProbeResult(
        val contentLength: Long,
        val supportsRange: Boolean,
        val contentType: String?
    )

    private fun probeResource(url: String, referer: String?): ProbeResult {
        return try {
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url, referer).head().build()
            ).execute().use { resp ->
                if (resp.isSuccessful) {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                    return ProbeResult(len, acceptRanges, resp.header("Content-Type"))
                }
            }
            NetworkClient.client.newCall(
                NetworkClient.requestBuilder(url, referer)
                    .header("Range", "bytes=0-0")
                    .get()
                    .build()
            ).execute().use { resp ->
                val cr = resp.header("Content-Range")
                val totalFromRange = cr?.substringAfter('/', "")?.toLongOrNull() ?: -1L
                val isPartial = resp.code == 206 || cr != null
                val len = if (totalFromRange > 0L) totalFromRange else resp.header("Content-Length")?.toLongOrNull() ?: -1L
                ProbeResult(len, isPartial, resp.header("Content-Type"))
            }
        } catch (_: Exception) {
            ProbeResult(-1L, false, null)
        }
    }

    private fun isNetworkConnected(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
