package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Checks for a newer NexVPN build via `latest-build.json` on the
 * `configs` branch (raw file, no GitHub API: the unauthenticated API
 * rate limit is per-IP and shared carrier IPs exhausted it, breaking
 * update checks). The CI workflow rewrites that file after every
 * successful release publish, so it always points at the newest
 * published build and its APK asset; the in-app download then fetches
 * the asset URL from the file exactly as before. The running build
 * number is embedded at build time (BuildConfig.BUILD_NUMBER, fed
 * from the Actions run number; 0 locally).
 */
object UpdateCheckerManager {

    const val LATEST_BUILD_URL =
        "https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/latest-build.json"

    private const val KEY_LAST_CHECK = "app_update_last_check"
    private const val KEY_KNOWN_BUILD = "app_update_known_build"
    private const val KEY_KNOWN_URL = "app_update_known_url"
    private const val KEY_KNOWN_SIZE = "app_update_known_size"
    private const val KEY_SNOOZE_BUILD = "app_update_snooze_build"
    private const val KEY_SNOOZE_UNTIL = "app_update_snooze_until"
    private const val KEY_NOTIFIED_BUILD = "app_update_notified_build"
    private const val KEY_FAIL_COUNT = "app_update_fail_count"
    private const val KEY_FAIL_UNTIL = "app_update_fail_until"

    /** Launch check hits the network at most this often (was 60 min,
     * which stacked on the 30-min worker and delayed notifications). */
    private const val CHECK_INTERVAL_MS = 25L * 60L * 1000L

    /** Failure backoff: 15 min, doubling per consecutive failure,
     * capped at 2 hours. Manual Check for update ignores it. */
    private const val FAIL_BACKOFF_BASE_MS = 15L * 60L * 1000L
    private const val FAIL_BACKOFF_MAX_MS = 2L * 60L * 60L * 1000L

    /** "Later" on the app-update popup snoozes that build this long. */
    private const val SNOOZE_MS = 24L * 60L * 60L * 1000L

    /** Set when the user taps Update on the launch popup; consumed by
     * CheckUpdateActivity to start the in-app download right away. */
    @Volatile
    var pendingAutoDownload: Boolean = false

    /**
     * Launch/worker check for the app-update popup/notification.
     * Network check at most once per [CHECK_INTERVAL_MS] unless
     * [forceNetwork] (background worker, so each ~30-min run really
     * checks); the failure backoff applies either way. A known newer
     * build is offered from cache in between. Returns null when up to
     * date, snoozed, or the check fails (failures are silent).
     */
    suspend fun checkForLaunchPopup(
        forceNetwork: Boolean = false
    ): CheckUpdateResult? {
        val now = System.currentTimeMillis()
        if (now < MmkvManager.decodeSettingsLong(KEY_FAIL_UNTIL, 0L)) {
            return cachedResult(now)
        }
        val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
        if (!forceNetwork && lastCheck > 0L &&
            now - lastCheck < CHECK_INTERVAL_MS
        ) {
            return cachedResult(now)
        }
        return try {
            val result = fetchLatestBuild()
            recordSuccess(result, now)
            if (result.hasUpdate && result.latestBuild > 0) {
                if (isSnoozed(result.latestBuild, now)) null else result
            } else {
                null
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "App update launch check failed: ${e.message}")
            recordFailure(now)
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

    private fun recordSuccess(result: CheckUpdateResult, now: Long) {
        MmkvManager.encodeSettings(KEY_LAST_CHECK, now)
        MmkvManager.encodeSettings(KEY_FAIL_COUNT, 0L)
        MmkvManager.encodeSettings(KEY_FAIL_UNTIL, 0L)
        if (result.hasUpdate && result.latestBuild > 0) {
            MmkvManager.encodeSettings(KEY_KNOWN_BUILD, result.latestBuild.toLong())
            MmkvManager.encodeSettings(KEY_KNOWN_URL, result.downloadUrl ?: "")
            MmkvManager.encodeSettings(KEY_KNOWN_SIZE, result.downloadSize)
        } else {
            MmkvManager.encodeSettings(KEY_KNOWN_BUILD, 0L)
            MmkvManager.encodeSettings(KEY_KNOWN_URL, "")
            MmkvManager.encodeSettings(KEY_KNOWN_SIZE, 0L)
        }
    }

    private fun recordFailure(now: Long) {
        val fails = MmkvManager.decodeSettingsLong(KEY_FAIL_COUNT, 0L) + 1
        MmkvManager.encodeSettings(KEY_FAIL_COUNT, fails)
        val backoff = minOf(
            FAIL_BACKOFF_BASE_MS shl (fails - 1).toInt().coerceAtMost(3),
            FAIL_BACKOFF_MAX_MS
        )
        MmkvManager.encodeSettings(KEY_FAIL_UNTIL, now + backoff)
    }

    /**
     * Manual Check for update. Always fetches fresh (cache-buster,
     * ignores throttle and failure backoff, so the button always
     * works); a failure still feeds the backoff for automatic checks
     * and is thrown so the UI can show it. [includePreRelease] is kept
     * for call-site compatibility: every NexVPN build is a prerelease
     * and latest-build.json always names the newest one.
     */
    suspend fun checkForUpdate(
        includePreRelease: Boolean = true
    ): CheckUpdateResult {
        val now = System.currentTimeMillis()
        return try {
            val result = fetchLatestBuild()
            recordSuccess(result, now)
            result
        } catch (e: Exception) {
            recordFailure(now)
            throw e
        }
    }

    /** Fetches and parses latest-build.json (proxy first, then direct,
     * like the other raw-file checks). Throws on any failure. */
    private suspend fun fetchLatestBuild(): CheckUpdateResult =
        withContext(Dispatchers.IO) {
            // Cache-buster: raw CDN caching must not hide a new build.
            val url = LATEST_BUILD_URL + "?t=" + System.currentTimeMillis()
            val attempts = listOf(
                UrlContentRequest(
                    url = url,
                    timeout = 8000,
                    httpPort = SettingsManager.getHttpPort(),
                    proxyUsername = SettingsManager.getSocksUsername(),
                    proxyPassword = SettingsManager.getSocksPassword()
                ),
                UrlContentRequest(url = url, timeout = 15000)
            )
            var text: String? = null
            for (request in attempts) {
                try {
                    val fetched = HttpUtil.getUrlContentWithUserAgent(request)
                    if (fetched.isNotBlank()) {
                        text = fetched
                        break
                    }
                } catch (e: Exception) {
                    LogUtil.w(
                        AppConfig.TAG,
                        "Latest-build fetch attempt failed: ${e.message}"
                    )
                }
            }
            val json = JSONObject(
                text ?: throw IllegalStateException("Failed to get response")
            )
            val latestBuild = json.optInt("build", 0)
            val downloadUrl = json.optString("download_url", "").trim()
            if (latestBuild <= 0 ||
                !downloadUrl.startsWith(
                    "https://github.com/niriellagedilrukshi-crypto/v2rayNG/releases/download/"
                ) ||
                !downloadUrl.endsWith(".apk", ignoreCase = true)
            ) {
                throw IllegalStateException("Invalid latest-build.json")
            }
            LogUtil.i(
                AppConfig.TAG,
                "Latest build: $latestBuild (current: ${BuildConfig.BUILD_NUMBER})"
            )
            if (latestBuild > BuildConfig.BUILD_NUMBER) {
                CheckUpdateResult(
                    hasUpdate = true,
                    latestVersion = "Build $latestBuild",
                    releaseNotes = json.optString("notes", "")
                        .takeIf { it.isNotBlank() },
                    downloadUrl = downloadUrl,
                    downloadSize = json.optLong("size", 0L),
                    isPreRelease = true,
                    latestBuild = latestBuild
                )
            } else {
                CheckUpdateResult(hasUpdate = false, latestBuild = latestBuild)
            }
        }
}
