package com.example.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.pavi2410.appupdater.AppUpdater
import com.pavi2410.appupdater.UpdateState
import com.pavi2410.appupdater.github
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppUpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val store = UpdateConfigStore(context)

    private val _config = MutableStateFlow(store.load())
    val config: StateFlow<UpdateConfig> = _config.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _hasUnseenUpdate = MutableStateFlow(false)
    val hasUnseenUpdate: StateFlow<Boolean> = _hasUnseenUpdate.asStateFlow()

    private var updater: AppUpdater? = null
    private var collectorJob: Job? = null
    private var activeUpdaterKey: String = ""
    private var pendingInstallPath: String? = null

    init {
        UpdateNotificationHelper.ensureChannel(context)
        UpdateScheduler.sync(context, _config.value.autoCheckEnabled && _config.value.isConfigured)
        rebuildUpdaterIfNeeded(_config.value)
    }

    private fun rebuildUpdaterIfNeeded(cfg: UpdateConfig): AppUpdater? {
        if (!cfg.isConfigured) {
            collectorJob?.cancel()
            collectorJob = null
            runCatching { updater?.close() }
            updater = null
            activeUpdaterKey = ""
            return null
        }

        val key = "${cfg.githubOwner}/${cfg.githubRepo}#${cfg.includePreReleases}"
        if (updater != null && key == activeUpdaterKey) {
            return updater
        }

        collectorJob?.cancel()
        runCatching { updater?.close() }

        val created = AppUpdater.github(
            context = context,
            owner = cfg.githubOwner,
            repo = cfg.githubRepo,
            includePreReleases = cfg.includePreReleases,
            assetMatcher = ::matchesAndroidApk,
        )
        updater = created
        activeUpdaterKey = key

        collectorJob = scope.launch {
            created.state.collect { state ->
                _updateState.value = state
            }
        }
        return created
    }

    fun saveRepository(
        owner: String,
        repo: String,
        includePreReleases: Boolean,
    ): UpdateConfig {
        val next = store.saveRepository(owner, repo, includePreReleases)
        _config.value = next
        _hasUnseenUpdate.value = false
        _updateState.value = UpdateState.Idle
        rebuildUpdaterIfNeeded(next)
        UpdateScheduler.sync(context, next.autoCheckEnabled && next.isConfigured)
        return next
    }

    fun setAutoCheckEnabled(enabled: Boolean): UpdateConfig {
        val next = store.setAutoCheckEnabled(enabled)
        _config.value = next
        UpdateScheduler.sync(context, next.autoCheckEnabled && next.isConfigured)
        return next
    }

    fun setAutoInstallEnabled(enabled: Boolean): UpdateConfig {
        val next = store.setAutoInstallEnabled(enabled)
        _config.value = next
        return next
    }

    fun setIncludePreReleases(include: Boolean): UpdateConfig {
        val next = store.setIncludePreReleases(include)
        _config.value = next
        rebuildUpdaterIfNeeded(next)
        return next
    }

    fun markUpdatesViewed() {
        _hasUnseenUpdate.value = false
    }

    fun checkForUpdates(
        manual: Boolean,
        onMessage: (String) -> Unit = {},
    ) {
        val cfg = _config.value
        if (!cfg.isConfigured) {
            if (manual) {
                onMessage("أدخل اسم المالك والمستودع على GitHub أولاً")
            }
            return
        }

        val activeUpdater = rebuildUpdaterIfNeeded(cfg) ?: return

        scope.launch(Dispatchers.IO) {
            try {
                val release = activeUpdater.checkForUpdate()
                val updatedCfg = store.markChecked()
                _config.value = updatedCfg

                when (val state = activeUpdater.state.value) {
                    is UpdateState.UpdateAvailable -> {
                        val versionTag = release?.tagName?.ifBlank { release.version }
                            ?: state.release.tagName.ifBlank { state.release.version }
                        _hasUnseenUpdate.value = true

                        if (manual || versionTag != updatedCfg.lastNotifiedVersion) {
                            val posted = UpdateNotificationHelper.showUpdateAvailable(
                                context = context,
                                versionLabel = versionTag,
                                changelog = state.release.changelog,
                            )
                            if (posted) {
                                _config.value = store.markNotified(versionTag)
                            }
                        }
                        if (manual) {
                            onMessage("يتوفر تحديث جديد لـ Mezu Controller X: $versionTag")
                        }
                    }

                    UpdateState.UpToDate -> {
                        _hasUnseenUpdate.value = false
                        if (manual) {
                            onMessage("تطبيق Mezu Controller X محدّث إلى آخر إصدار (v${com.example.BuildConfig.VERSION_NAME})")
                        }
                    }

                    is UpdateState.Error -> {
                        if (manual) {
                            onMessage(state.message.ifBlank { "تعذر التحقق من التحديثات" })
                        }
                    }

                    else -> Unit
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال بمستودع التحديثات"
                _updateState.value = UpdateState.Error(msg, e)
                if (manual) {
                    onMessage(msg)
                }
            }
        }
    }

    fun downloadUpdate(onMessage: (String) -> Unit = {}) {
        val activeUpdater = updater ?: run {
            onMessage("تحقق من التحديثات أولاً")
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                activeUpdater.downloadUpdate()
                val ready = activeUpdater.state.value as? UpdateState.ReadyToInstall
                if (ready != null) {
                    if (_config.value.autoInstallEnabled) {
                        onMessage("اكتمل تنزيل التحديث — جاري فتح مثبّت النظام تلقائياً...")
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            installUpdate(ready.filePath, onMessage)
                        }
                    } else {
                        onMessage("اكتمل تنزيل التحديث — جاهز للتثبيت")
                    }
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "فشل تنزيل ملف التحديث"
                _updateState.value = UpdateState.Error(msg, e)
                onMessage(msg)
            }
        }
    }

    fun retryPendingInstallIfAllowed(onMessage: (String) -> Unit = {}) {
        val path = pendingInstallPath ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return
        }
        pendingInstallPath = null
        installUpdate(path, onMessage)
    }

    fun installUpdate(filePath: String, onMessage: (String) -> Unit = {}) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingInstallPath = filePath
            onMessage("اسمح بتثبيت التطبيقات من هذا المصدر ثم ارجع وسيبدأ التثبيت تلقائياً")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
            return
        }
        pendingInstallPath = null
        val activeUpdater = updater ?: return
        runCatching {
            activeUpdater.installUpdate(filePath)
        }.onFailure { err ->
            val msg = err.localizedMessage?.takeIf { it.isNotBlank() } ?: "تعذر فتح مثبّت التحديث"
            _updateState.value = UpdateState.Error(msg, err)
            onMessage(msg)
        }
    }

    fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun reset() {
        updater?.reset()
        _updateState.value = UpdateState.Idle
    }

    fun close() {
        collectorJob?.cancel()
        runCatching { updater?.close() }
        updater = null
    }
}
