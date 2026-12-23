package com.example.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.PulseDLApp
import com.example.R
import com.example.data.model.DownloadStatus
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private lateinit var notificationManager: NotificationManager

    companion object {
        const val CHANNEL_ACTIVE = "pulsedl_active"
        const val CHANNEL_DONE = "pulsedl_done"
        const val NOTIF_ID_ACTIVE = 1001

        const val ACTION_START_TASK = "com.example.pulsedl.START_TASK"
        const val ACTION_PAUSE_TASK = "com.example.pulsedl.PAUSE_TASK"
        const val ACTION_PAUSE_ALL = "com.example.pulsedl.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.example.pulsedl.RESUME_ALL"
        const val EXTRA_TASK_ID = "extra_task_id"

        fun startTask(context: Context, taskId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pauseTask(context: Context, taskId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE_TASK
                putExtra(EXTRA_TASK_ID, taskId)
            }
            context.startService(intent)
        }

        fun pauseAll(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE_ALL
            }
            context.startService(intent)
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val activeChannel = NotificationChannel(
                    CHANNEL_ACTIVE,
                    context.getString(R.string.notification_channel_active),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notification_channel_active_desc)
                    setShowBadge(false)
                }
                val doneChannel = NotificationChannel(
                    CHANNEL_DONE,
                    context.getString(R.string.notification_channel_done),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notification_channel_done_desc)
                }
                nm.createNotificationChannel(activeChannel)
                nm.createNotificationChannel(doneChannel)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as PulseDLApp
        val engine = app.downloadEngine
        val repo = app.downloadRepository

        when (intent?.action) {
            ACTION_START_TASK -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                promoteToForeground(buildNotification("Starting turbo transfer…", 0, 100, true))
                if (taskId > 0L) {
                    engine.startOrResume(taskId)
                }
                startMonitorLoop(engine, repo)
            }

            ACTION_PAUSE_TASK -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                if (taskId > 0L) engine.pause(taskId)
            }

            ACTION_PAUSE_ALL -> {
                engine.pauseAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }

            ACTION_RESUME_ALL -> {
                promoteToForeground(buildNotification("Resuming downloads…", 0, 100, true))
                serviceScope.launch {
                    val active = repo.getActiveTasks()
                    active.forEach { engine.startOrResume(it.id) }
                }
                startMonitorLoop(engine, repo)
            }
        }

        return START_NOT_STICKY
    }

    private fun startMonitorLoop(
        engine: TurboDownloadEngine,
        repo: com.example.data.local.DownloadRepository
    ) {
        if (monitorJob?.isActive == true) return
        var previousActiveIds = setOf<Long>()
        val seenCompleted = mutableSetOf<Long>()
        monitorJob = serviceScope.launch {
            while (true) {
                delay(700L)
                val active = repo.getActiveTasks()
                val currentActiveIds = active.map { it.id }.toSet()

                // Check tasks that left active set to see if they completed
                val finishedIds = previousActiveIds - currentActiveIds
                if (finishedIds.isNotEmpty()) {
                    val allowNotify = (application as PulseDLApp).settingsRepository.settings.first().notifyOnComplete
                    finishedIds.forEach { fid ->
                        if (seenCompleted.add(fid) && allowNotify) {
                            val entity = repo.getById(fid)
                            if (entity?.statusEnum == DownloadStatus.COMPLETED) {
                                showCompletedNotification(fid.toInt(), entity.title)
                            }
                        }
                    }
                }
                previousActiveIds = currentActiveIds

                if (active.isEmpty() && !engine.hasRunningJobs()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }

                val totalSpeed = active.sumOf { it.speedBps }
                val totalTarget = active.filter { it.totalBytes > 0L }.sumOf { it.totalBytes }
                val totalDone = active.filter { it.totalBytes > 0L }.sumOf { it.downloadedBytes }
                val percent = if (totalTarget > 0L) ((totalDone * 100L) / totalTarget).toInt().coerceIn(0, 100) else 0
                val title = if (active.size == 1) {
                    active.first().title
                } else {
                    "${active.size} active downloads"
                }
                val subtitle = "${Formatters.formatSpeed(totalSpeed)} • ${if (totalTarget > 0) "$percent%" else "streaming"}"
                val notif = buildNotification(
                    text = subtitle,
                    progress = percent,
                    max = 100,
                    indeterminate = totalTarget <= 0L,
                    title = title
                )
                notificationManager.notify(NOTIF_ID_ACTIVE, notif)
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_ACTIVE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID_ACTIVE, notification)
        }
    }

    private fun buildNotification(
        text: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean,
        title: String = "PulseDL Turbo"
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseAllIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).apply { action = ACTION_PAUSE_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ACTIVE)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(max, progress, indeterminate)
            .addAction(0, getString(R.string.action_pause_all), pauseAllIntent)
            .build()
    }

    private fun showCompletedNotification(id: Int, title: String) {
        val openIntent = PendingIntent.getActivity(
            this,
            id,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download Complete")
            .setContentText(title)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(2000 + id, notif)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
