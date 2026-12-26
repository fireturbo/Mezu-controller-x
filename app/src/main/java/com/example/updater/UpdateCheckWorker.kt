package com.example.updater

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pavi2410.appupdater.AppUpdater
import com.pavi2410.appupdater.UpdateState
import com.pavi2410.appupdater.github
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = UpdateConfigStore(applicationContext)
        val config = store.load()
        if (!config.autoCheckEnabled || !config.isConfigured) {
            return Result.success()
        }

        val updater = AppUpdater.github(
            context = applicationContext,
            owner = config.githubOwner,
            repo = config.githubRepo,
            includePreReleases = config.includePreReleases,
            assetMatcher = ::matchesAndroidApk,
        )

        return try {
            val release = updater.checkForUpdate()
            store.markChecked()
            val currentState = updater.state.value
            if (release != null && currentState is UpdateState.UpdateAvailable) {
                val versionKey = release.tagName.ifBlank { release.version }
                if (versionKey != config.lastNotifiedVersion) {
                    val posted = UpdateNotificationHelper.showUpdateAvailable(
                        context = applicationContext,
                        versionLabel = versionKey,
                        changelog = release.changelog,
                    )
                    if (posted) {
                        store.markNotified(versionKey)
                    }
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            runCatching { updater.close() }
        }
    }
}

object UpdateScheduler {
    private const val UNIQUE_WORK_NAME = "ota_update_periodic_check"

    fun sync(context: Context, enabled: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (!enabled) {
            manager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        manager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

internal fun matchesAndroidApk(assetName: String): Boolean {
    val lower = assetName.lowercase()
    return lower.endsWith(".apk") &&
        lower.contains("release") &&
        !lower.contains("debug") &&
        !lower.contains("unsigned")
}
