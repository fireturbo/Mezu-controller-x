package com.example.updater

import android.content.Context
import androidx.compose.runtime.Immutable

@Immutable
data class UpdateConfig(
    val githubOwner: String = "",
    val githubRepo: String = "",
    val includePreReleases: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val lastCheckedAtMs: Long = 0L,
    val lastNotifiedVersion: String = "",
) {
    val isConfigured: Boolean
        get() = githubOwner.isNotBlank() && githubRepo.isNotBlank()

    val repositorySlug: String
        get() = if (isConfigured) "${githubOwner.trim()}/${githubRepo.trim()}" else ""
}

class UpdateConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UpdateConfig = UpdateConfig(
        githubOwner = prefs.getString(KEY_OWNER, "")?.trim().orEmpty(),
        githubRepo = prefs.getString(KEY_REPO, "")?.trim().orEmpty(),
        includePreReleases = prefs.getBoolean(KEY_PRE_RELEASES, false),
        autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
        lastCheckedAtMs = prefs.getLong(KEY_LAST_CHECKED, 0L),
        lastNotifiedVersion = prefs.getString(KEY_LAST_NOTIFIED, "").orEmpty(),
    )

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
        private const val KEY_LAST_CHECKED = "last_checked_ms"
        private const val KEY_LAST_NOTIFIED = "last_notified_version"
    }
}
