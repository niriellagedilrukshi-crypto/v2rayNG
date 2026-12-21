package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.GitHubRelease
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Checks OUR GitHub Releases (debug-N prereleases). The running
 * build number is embedded at build time
 * (BuildConfig.BUILD_NUMBER, fed from the Actions run number; 0 locally).
 */
object UpdateCheckerManager {

    private const val KEY_LAST_CHECK = "app_update_last_check"
    private const val KEY_KNOWN_BUILD = "app_update_known_build"
    private const val KEY_KNOWN_URL = "app_update_known_url"
    private const val KEY_KNOWN_SIZE = "app_update_known_size"
    private const val KEY_SNOOZE_BUILD = "app_update_snooze_build"
    private const val KEY_SNOOZE_UNTIL = "app_update_snooze_until"
    private const val KEY_NOTIFIED_BUILD = "app_update_notified_build"

    /** Launch check hits the network at most this often. */
    private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    /** "Later" on the app-update popup snoozes that build this long. */
    private const val SNOOZE_MS = 24L * 60L * 60L * 1000L

    /** Set when the user taps Update on the launch popup; consumed by
     * CheckUpdateActivity to start the in-app download right away. */
    @Volatile
    var pendingAutoDownload: Boolean = false

    /**
     * Launch check for the app-update popup. Network check at most
     * once a day; a known newer build is offered from cache in
     * between. Returns null when up to date, snoozed, or the check
     * fails (failures are silent). Never blocks app use.
     */
    suspend fun checkForLaunchPopup(): CheckUpdateResult? {
        val now = System.currentTimeMillis()
        val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
        if (lastCheck > 0L && now - lastCheck < CHECK_INTERVAL_MS) {
            return cachedResult(now)
        }
        return try {
            val result = checkForUpdate(includePreRelease = true)
            MmkvManager.encodeSettings(KEY_LAST_CHECK, now)
            if (result.hasUpdate && result.latestBuild > 0) {
                MmkvManager.encodeSettings(KEY_KNOWN_BUILD, result.latestBuild.toLong())
                MmkvManager.encodeSettings(KEY_KNOWN_URL, result.downloadUrl ?: "")
                MmkvManager.encodeSettings(KEY_KNOWN_SIZE, result.downloadSize)
                if (isSnoozed(result.latestBuild, now)) null else result
            } else {
                MmkvManager.encodeSettings(KEY_KNOWN_BUILD, 0L)
                null
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "App update launch check failed: ${e.message}")
            cachedResult(now)
        }
    }

    fun shouldNotify(build: Int): Boolean =
        build > MmkvManager.decodeSettingsLong(KEY_NOTIFIED_BUILD, 0L).toInt()

    fun markNotified(build: Int) {
        if (build > MmkvManager.decodeSettingsLong(KEY_NOTIFIED_BUILD, 0L)) {
            MmkvManager.encodeSettings(KEY_NOTIFIED_BUILD, build.toLong())
        }
    }

    /** Known newer build from cache, ignoring snooze (notification tap). */
    fun knownUpdateResult(): CheckUpdateResult? =
        cachedResult(System.currentTimeMillis(), ignoreSnooze = true)

    /** Set by MainActivity on app-update notification tap. */
    private val _pendingShowAppPopup = MutableStateFlow(false)
    val pendingShowAppPopup: StateFlow<Boolean> = _pendingShowAppPopup

    fun requestShowAppPopup() { _pendingShowAppPopup.value = true }
    fun consumeShowAppPopupRequest() { _pendingShowAppPopup.value = false }

    /** "Later" on the popup: don't offer this build again for a day. */
    fun snoozeAppUpdate(build: Int) {
        MmkvManager.encodeSettings(KEY_SNOOZE_BUILD, build.toLong())
        MmkvManager.encodeSettings(
            KEY_SNOOZE_UNTIL, System.currentTimeMillis() + SNOOZE_MS
        )
    }

    private fun isSnoozed(build: Int, now: Long): Boolean =
        MmkvManager.decodeSettingsLong(KEY_SNOOZE_BUILD, 0L).toInt() == build &&
            now < MmkvManager.decodeSettingsLong(KEY_SNOOZE_UNTIL, 0L)

    private fun cachedResult(now: Long, ignoreSnooze: Boolean = false): CheckUpdateResult? {
        val known = MmkvManager.decodeSettingsLong(KEY_KNOWN_BUILD, 0L).toInt()
        if (known <= BuildConfig.BUILD_NUMBER ||
            (!ignoreSnooze && isSnoozed(known, now))) return null
        return CheckUpdateResult(
            hasUpdate = true,
            latestVersion = "Build $known",
            downloadUrl = MmkvManager.decodeSettingsString(KEY_KNOWN_URL)
                ?.takeIf { it.isNotBlank() },
            downloadSize = MmkvManager.decodeSettingsLong(KEY_KNOWN_SIZE, 0L),
            latestBuild = known
        )
    }

    suspend fun checkForUpdate(includePreRelease: Boolean = true): CheckUpdateResult = withContext(Dispatchers.IO) {
        val url = AppConfig.APP_API_URL + "?per_page=20"

        var response = HttpUtil.getUrlContent(
            UrlContentRequest(url = url, timeout = 8000)
        )
        if (response.isNullOrEmpty()) {
            response = HttpUtil.getUrlContent(
                UrlContentRequest(
                    url = url,
                    timeout = 8000,
                    httpPort = SettingsManager.getHttpPort(),
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword()
                )
            ) ?: throw IllegalStateException("Failed to get response")
        }

        val releases = JsonUtil.fromJsonSafe(response, Array<GitHubRelease>::class.java)
            ?: throw IllegalStateException("Failed to parse releases")

        val latest = releases
            .mapNotNull { release ->
                val number = release.tagName.removePrefix("debug-").toIntOrNull()
                if (release.tagName.startsWith("debug-") && number != null) number to release else null
            }
            .maxByOrNull { it.first }
            ?: return@withContext CheckUpdateResult(hasUpdate = false)

        val (latestBuild, latestRelease) = latest
        LogUtil.i(
            AppConfig.TAG,
            "Latest build: $latestBuild (current: ${BuildConfig.BUILD_NUMBER})"
        )

        if (latestBuild > BuildConfig.BUILD_NUMBER) {
            // Prefer the current asset name (NexVPN_<version>_arm64-v8a.apk);
            // still recognize the pre-1.0.0 name (…-fdroid_arm64-v8a.apk)
            // so updates keep working across the rename.
            val asset = latestRelease.assets.firstOrNull {
                it.name.startsWith("NexVPN_", true) && it.name.contains("arm64", true)
            } ?: latestRelease.assets.firstOrNull {
                it.name.contains("fdroid", true) && it.name.contains("arm64", true)
            } ?: latestRelease.assets.firstOrNull { it.name.endsWith(".apk", true) }
            CheckUpdateResult(
                hasUpdate = true,
                latestVersion = "Build $latestBuild",
                releaseNotes = latestRelease.body,
                downloadUrl = asset?.browserDownloadUrl,
                downloadSize = asset?.size ?: 0,
                isPreRelease = latestRelease.prerelease,
                latestBuild = latestBuild
            )
        } else {
            CheckUpdateResult(hasUpdate = false)
        }
    }
}
