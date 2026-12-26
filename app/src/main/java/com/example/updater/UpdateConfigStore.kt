package com.example.updater

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.BuildConfig

@Immutable
data class UpdateConfig(
    val githubOwner: String = "",
    val githubRepo: String = "",
    val includePreReleases: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val autoInstallEnabled: Boolean = true,
    val lastCheckedAtMs: Long = 0L,
    val lastNotifiedVersion: String = "",
    val isUsingDefaultRepo: Boolean = false,
) {
    val isConfigured: Boolean
        get() = githubOwner.isNotBlank() && githubRepo.isNotBlank()

    val repositorySlug: String
        get() = if (isConfigured) "${githubOwner.trim()}/${githubRepo.trim()}" else ""
}

class UpdateConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UpdateConfig {
        val savedOwner = prefs.getString(KEY_OWNER, "")?.trim().orEmpty()
        val savedRepo = prefs.getString(KEY_REPO, "")?.trim().orEmpty()
        val defaultOwner = BuildConfig.DEFAULT_UPDATE_OWNER.trim()
        val defaultRepo = BuildConfig.DEFAULT_UPDATE_REPO.trim()
        val hasSaved = savedOwner.isNotBlank() && savedRepo.isNotBlank()
        val hasDefault = defaultOwner.isNotBlank() && defaultRepo.isNotBlank()
        val useDefault = !hasSaved && hasDefault

        return UpdateConfig(
            githubOwner = if (useDefault) defaultOwner else savedOwner,
            githubRepo = if (useDefault) defaultRepo else savedRepo,
            includePreReleases = prefs.getBoolean(KEY_PRE_RELEASES, false),
            autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
            autoInstallEnabled = prefs.getBoolean(KEY_AUTO_INSTALL, true),
            lastCheckedAtMs = prefs.getLong(KEY_LAST_CHECKED, 0L),
            lastNotifiedVersion = prefs.getString(KEY_LAST_NOTIFIED, "").orEmpty(),
            isUsingDefaultRepo = useDefault,
        )
    }

    fun saveRepository(owner: String, repo: String, includePreReleases: Boolean): UpdateConfig {
        val cleanOwner = owner.trim().removePrefix("https://github.com/").trim('/')
        val cleanRepo = repo.trim().removeSuffix(".git").trim('/')
        prefs.edit()
            .putString(KEY_OWNER, cleanOwner)
            .putString(KEY_REPO, cleanRepo)
            .putBoolean(KEY_PRE_RELEASES, includePreReleases)
            .apply()
        return load()
    }

    fun setAutoCheckEnabled(enabled: Boolean): UpdateConfig {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        return load()
    }

    fun setAutoInstallEnabled(enabled: Boolean): UpdateConfig {
        prefs.edit().putBoolean(KEY_AUTO_INSTALL, enabled).apply()
        return load()
    }

    fun setIncludePreReleases(include: Boolean): UpdateConfig {
        prefs.edit().putBoolean(KEY_PRE_RELEASES, include).apply()
        return load()
    }

    fun markChecked(timestampMs: Long = System.currentTimeMillis()): UpdateConfig {
        prefs.edit().putLong(KEY_LAST_CHECKED, timestampMs).apply()
        return load()
    }

    fun markNotified(versionTag: String): UpdateConfig {
        prefs.edit().putString(KEY_LAST_NOTIFIED, versionTag).apply()
        return load()
    }

    companion object {
        private const val PREFS_NAME = "ota_updater_prefs"
        private const val KEY_OWNER = "github_owner"
        private const val KEY_REPO = "github_repo"
        private const val KEY_PRE_RELEASES = "include_prereleases"
        private const val KEY_AUTO_CHECK = "auto_check_enabled"
        private const val KEY_AUTO_INSTALL = "auto_install_enabled"
        private const val KEY_LAST_CHECKED = "last_checked_ms"
        private const val KEY_LAST_NOTIFIED = "last_notified_version"
    }
}
