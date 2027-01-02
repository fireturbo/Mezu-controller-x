package com.example.downloads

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
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Foreground Service (dataSync) keeping video/audio downloads running reliably
 * in the background with live progress, ETA, and cancel action notifications.
 */
class MediaDownloadService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runningJobs = ConcurrentHashMap<String, Job>()
    private var lastNotifyMs = 0L

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (!taskId.isNullOrBlank()) {
                    MediaDownloadEngine.cancelTask(taskId)
                    runningJobs.remove(taskId)?.cancel()
                }
                checkStopIfIdle()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return START_NOT_STICKY
                val task = MediaDownloadEngine.getTask(taskId) ?: return START_NOT_STICKY
                promoteToForeground(buildProgressNotification(task))

                if (!runningJobs.containsKey(taskId)) {
                    val job = serviceScope.launch {
                        try {
                            MediaDownloadEngine.runDownloadTask(
                                context = applicationContext,
                                taskId = taskId,
                                onProgressNotification = { updated ->
                                    val now = System.currentTimeMillis()
                                    val isTerminal = !updated.isActive
                                    if (isTerminal || now - lastNotifyMs >= 650L) {
                                        lastNotifyMs = now
                                        val manager = getSystemService(NotificationManager::class.java)
                                        if (isTerminal) {
                                            manager?.notify(
                                                completedNotificationId(updated.id),
                                                buildResultNotification(updated),
                                            )
                                        } else {
                                            manager?.notify(
                                                PROGRESS_NOTIFICATION_ID,
                                                buildProgressNotification(updated),
                                            )
                                        }
                                    }
                                },
                            )
                        } finally {
                            runningJobs.remove(taskId)
                            checkStopIfIdle()
                        }
                    }
                    runningJobs[taskId] = job
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                PROGRESS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(PROGRESS_NOTIFICATION_ID, notification)
        }
    }

    private fun checkStopIfIdle() {
        if (runningJobs.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.downloads_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "إشعارات تقدم واكتمال تحميل الفيديوهات والصوتيات"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildOpenDownloadsIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        }
        return PendingIntent.getActivity(
            this,
            901,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildProgressNotification(task: DownloadTaskItem): Notification {
        val cancelIntent = Intent(this, MediaDownloadService::class.java).apply {
            action = ACTION_CANCEL
            putExtra(EXTRA_TASK_ID, task.id)
        }
        val cancelPending = PendingIntent.getService(
            this,
            task.id.hashCode(),
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val progressInt = task.progressPercent.toInt().coerceIn(0, 100)
        val indeterminate = task.status == DownloadTaskStatus.PREPARING ||
            task.status == DownloadTaskStatus.MERGING ||
            progressInt == 0

        val etaText = formatEtaAr(task.etaSeconds)
        val contentText = when (task.status) {
            DownloadTaskStatus.PREPARING -> "جارٍ تجهيز التحميل..."
            DownloadTaskStatus.MERGING -> "جارٍ الدمج والتحويل عبر FFmpeg..."
            else -> listOf("$progressInt%", etaText).filter { it.isNotBlank() }.joinToString(" • ")
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(task.title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressInt, indeterminate)
            .setContentIntent(buildOpenDownloadsIntent())
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إلغاء", cancelPending)
            .build()
    }

    private fun buildResultNotification(task: DownloadTaskItem): Notification {
        val isSuccess = task.status == DownloadTaskStatus.COMPLETED
        val statusText = if (isSuccess) {
            "تم الحفظ في ${task.savedDisplayPath ?: "Downloads/MezuControllerX"}"
        } else {
            task.errorMessage ?: task.status.labelAr
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (isSuccess) android.R.drawable.stat_sys_download_done
                else android.R.drawable.stat_notify_error
            )
            .setContentTitle(task.title)
            .setContentText(statusText)
            .setAutoCancel(true)
            .setContentIntent(buildOpenDownloadsIntent())
            .build()
    }

    private fun completedNotificationId(taskId: String): Int =
        3100 + (taskId.hashCode() and 0x0FFF)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "mezu_downloads_channel"
        private const val PROGRESS_NOTIFICATION_ID = 3099
        private const val ACTION_START = "com.example.downloads.ACTION_START"
        private const val ACTION_CANCEL = "com.example.downloads.ACTION_CANCEL"
        private const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"

        fun startDownload(context: Context, taskId: String) {
            val intent = Intent(context, MediaDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TASK_ID, taskId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
