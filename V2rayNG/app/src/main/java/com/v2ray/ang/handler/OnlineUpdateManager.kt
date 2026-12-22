package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * NexVPN Online Update / Config Update.
 *
 * Fetches the fixed config list baked into the app (a plain-text file in the
 * project GitHub repo, one config link per line) and replaces only the
 * configs that a previous online update brought in. Configs imported by the
 * user (clipboard / file / QR) are never touched, and a failed fetch or an
 * unparseable file never deletes anything.
 *
 * Online-fetched configs live in the default group alongside user imports;
 * their GUIDs are tracked in settings so the next update can remove exactly
 * those and nothing else.
 */
object OnlineUpdateManager {

    /** Fixed config list. Editing configs.txt on the `configs` branch of the
     * repo is how new configs are published; no app update needed. */
    const val CONFIG_URL =
        "https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/configs.txt"

    private const val KEY_ONLINE_GUIDS = "online_update_guids"
    private const val KEY_CONFIG_VERSION = "online_update_config_version"
    private const val KEY_LAST_TIME = "online_update_last_time"
    private const val KEY_LAST_CHECK = "online_update_last_check"
    private const val KEY_CONTENT_HASH = "online_update_content_hash"
    private const val KEY_PENDING_VERSION = "online_update_pending_version"
    private const val KEY_SNOOZE_VERSION = "online_update_snooze_version"
    private const val KEY_SNOOZE_UNTIL = "online_update_snooze_until"
    private const val KEY_NOTIFIED_VERSION = "online_update_notified_version"

    /** Launch check hits the network at most this often. */
    private const val AUTO_CHECK_INTERVAL_MS = 25L * 60L * 1000L

    /** "Later" on the config-update popup snoozes that version this long. */
    private const val SNOOZE_MS = 24L * 60L * 60L * 1000L

    /** Outcome of the launch check: a newer config version waiting for
     * the user's OK (popup), and/or configs applied automatically
     * (first install / no configs yet, no popup). */
    data class LaunchCheck(
        val availableVersion: Int? = null,
        val appliedChanged: Boolean = false,
    )

    data class Result(
        val success: Boolean,
        val changed: Boolean,
        val count: Int,
        val message: String,
        /** The config the core was running got replaced; caller should
         * reconnect so traffic and UI agree on the new config. */
        val replacedRunningConfig: Boolean = false,
    )

    /**
     * Clear Data: forget every online-update key so the next app open
     * behaves like a first install and auto-fetches configs again
     * (a leftover last-check/version would suppress that fetch).
     */
    fun clearState() {
        MmkvManager.removeSettingsKeys(
            listOf(
                KEY_ONLINE_GUIDS, KEY_CONFIG_VERSION, KEY_LAST_TIME,
                KEY_LAST_CHECK, KEY_CONTENT_HASH, KEY_PENDING_VERSION,
                KEY_SNOOZE_VERSION, KEY_SNOOZE_UNTIL, KEY_NOTIFIED_VERSION,
            )
        )
    }

    private val versionMarker = Regex(
        """(?im)^#\s*(?:nexvpn\s+)?config\s+version\s*:\s*(\S+)"""
    )

    /**
     * Runs an online update. Blocking; call from a background dispatcher.
     *
     * @param manual true for the Config Update / Online Update buttons
     * (always fetches and applies), false for the launch check (offers a
     * newer version as a popup instead of applying it silently).
     */
    @Synchronized
    fun update(manual: Boolean): Result {
        val now = System.currentTimeMillis()
        if (!manual) {
            // Launch path: never silently apply a newer config version;
            // that is offered as a popup instead (see checkOnLaunch).
            val check = checkOnLaunch()
            return Result(true, changed = check.appliedChanged, count = 0,
                message = "Launch check done")
        }
        // Manual fetch gets a cache-buster (raw CDN caching delayed
        // fresh config lists); the launch throttle is stamped only
        // after a successful fetch so a failure does not suppress
        // the next automatic check.
        val text = fetchConfigText(manual = true)
        if (text.isNullOrBlank()) {
            return failure(NexLanguage.strings.configCheckInternet)
        }
        MmkvManager.encodeSettings(KEY_LAST_CHECK, now)

        val hash = sha256(text)
        return try {
            applyConfigText(text, hash, now)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Online update failed", e)
            failure(NexLanguage.strings.configTryLater)
        }
    }

    /**
     * Launch check for a config update popup. Blocking; call from IO.
     * Network check at most every ~25 minutes. A newer remote version is NOT
     * applied silently: it is returned so the UI can offer it in a
     * popup, unless there are no configs yet (first install), in which
     * case it applies automatically. A version the user snoozed with
     * "Later" stays unapplied and unshown until the snooze expires.
     * Failures are silent (empty result).
     */
    @Synchronized
    fun checkOnLaunch(fromNotification: Boolean = false): LaunchCheck {
        val now = System.currentTimeMillis()
        val applied = appliedVersion()
        val pending = MmkvManager.decodeSettingsLong(KEY_PENDING_VERSION, 0L).toInt()
        if (pending > applied && (fromNotification || !isSnoozed(pending, now))) {
            // Known newer version, snooze expired: offer again without
            // needing a network check.
            return LaunchCheck(availableVersion = pending)
        }
        val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
        if (!fromNotification && lastCheck > 0L &&
            now - lastCheck < AUTO_CHECK_INTERVAL_MS
        ) {
            return LaunchCheck()
        }
        val text = fetchConfigText(manual = false) ?: return LaunchCheck()
        MmkvManager.encodeSettings(KEY_LAST_CHECK, now)
        val remote = versionMarker.find(text)?.groupValues?.getOrNull(1)
            ?.toIntOrNull() ?: return LaunchCheck()
        if (remote <= applied) {
            MmkvManager.encodeSettings(KEY_PENDING_VERSION, 0L)
            return LaunchCheck()
        }
        val hasConfigs = MmkvManager
            .decodeServerList(AppConfig.DEFAULT_SUBSCRIPTION_ID).isNotEmpty()
        if (!hasConfigs) {
            // First install: get configs in without asking.
            val result = try {
                applyConfigText(text, sha256(text), now)
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "First config fetch failed", e)
                null
            }
            return LaunchCheck(appliedChanged = result?.changed == true)
        }
        MmkvManager.encodeSettings(KEY_PENDING_VERSION, remote.toLong())
        if (!fromNotification && isSnoozed(remote, now)) return LaunchCheck()
        return LaunchCheck(availableVersion = remote)
    }

    /** True when a system notification should be posted for this
     * version: not notified before. Snooze is handled by checkOnLaunch
     * returning no available version while snoozed. */
    fun shouldNotify(version: Int): Boolean =
        version > MmkvManager.decodeSettingsLong(KEY_NOTIFIED_VERSION, 0L).toInt()

    fun markNotified(version: Int) {
        if (version > MmkvManager.decodeSettingsLong(KEY_NOTIFIED_VERSION, 0L)) {
            MmkvManager.encodeSettings(KEY_NOTIFIED_VERSION, version.toLong())
        }
    }

    /** Set by MainActivity on config-update notification tap. */
    private val _pendingShowConfigPopup = MutableStateFlow(false)
    val pendingShowConfigPopup: StateFlow<Boolean> = _pendingShowConfigPopup

    fun requestShowConfigPopup() { _pendingShowConfigPopup.value = true }
    fun consumeShowConfigPopupRequest() { _pendingShowConfigPopup.value = false }

    /** "Later" on the popup: don't offer or apply this version for a day. */
    fun snoozeConfigUpdate(version: Int) {
        MmkvManager.encodeSettings(KEY_SNOOZE_VERSION, version.toLong())
        MmkvManager.encodeSettings(
            KEY_SNOOZE_UNTIL, System.currentTimeMillis() + SNOOZE_MS
        )
    }

    private fun isSnoozed(version: Int, now: Long): Boolean =
        MmkvManager.decodeSettingsLong(KEY_SNOOZE_VERSION, 0L).toInt() == version &&
            now < MmkvManager.decodeSettingsLong(KEY_SNOOZE_UNTIL, 0L)

    private fun appliedVersion(): Int =
        MmkvManager.decodeSettingsString(KEY_CONFIG_VERSION)
            ?.trim()?.removePrefix("v")?.toIntOrNull() ?: 0

    private fun applyConfigText(text: String, hash: String, now: Long): Result {
        val groupId = AppConfig.DEFAULT_SUBSCRIPTION_ID
        val before = MmkvManager.decodeServerList(groupId).toSet()
        val previousOnline = MmkvManager.decodeSettingsStringSet(KEY_ONLINE_GUIDS)
            ?.toSet() ?: emptySet()
        val selectedBefore = MmkvManager.getSelectServer()
        // Running config GUID is persisted by CoreServiceManager; read
        // it from MMKV so this also works from a background process.
        val runningGuid = MmkvManager.decodeSettingsString("nexvpn_running_guid")
            ?.takeIf { it.isNotBlank() }
        // Certificate pins of the configs being replaced, keyed by
        // server identity, so a re-imported config keeps its pin
        // instead of needing a fresh trust-on-first-use fetch.
        // Captured before the stale configs are removed below.
        val replacedProfileBefore = (runningGuid?.takeIf { it in previousOnline }
            ?: selectedBefore?.takeIf { it in previousOnline })
            ?.let { MmkvManager.decodeServerConfig(it) }
        val pinsByIdentity = previousOnline
            .mapNotNull { MmkvManager.decodeServerConfig(it) }
            .filter { !it.pinnedCA256.isNullOrBlank() }
            .associate { pinIdentity(it) to it.pinnedCA256 }

        // Candidate config lines (distinct, non-blank, non-comment),
        // so invalid lines are reported instead of silently dropped.
        val totalLines = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .distinct().size

        // Append the new configs first; nothing is removed until the import
        // has succeeded, so a bad file can never wipe existing configs.
        val (count, _) = AngConfigManager.importBatchConfig(text, "", true)
        if (count <= 0) {
            return failure(
                NexLanguage.strings.configListInvalid +
                    partialNote(imported = 0, total = totalLines)
            )
        }

        val after = MmkvManager.decodeServerList(groupId)
        val newGuids = after.filter { it !in before }
        if (newGuids.isEmpty()) {
            return failure(NexLanguage.strings.configListInvalid)
        }

        // Carry certificate pins across the re-import.
        if (pinsByIdentity.isNotEmpty()) {
            newGuids.forEach { guid ->
                val profile = MmkvManager.decodeServerConfig(guid) ?: return@forEach
                if (profile.pinnedCA256.isNullOrBlank()) {
                    pinsByIdentity[pinIdentity(profile)]?.let { pin ->
                        profile.pinnedCA256 = pin
                        MmkvManager.encodeServerConfig(guid, profile)
                    }
                }
            }
        }

        // Remove exactly the configs the previous online update added.
        val stale = previousOnline.filter { it !in newGuids }
        if (stale.isNotEmpty()) {
            MmkvManager.removeServers(stale, groupId)
        }

        // Keep the selection sensible: if the selected config was one of the
        // replaced online configs (or there is no valid selection), select
        // the first new online config. A user-imported selection is kept.
        val replacedRunning = runningGuid != null && runningGuid in previousOnline
        val selectionGone = selectedBefore.isNullOrBlank() ||
            selectedBefore in previousOnline ||
            MmkvManager.decodeServerConfig(selectedBefore) == null
        if (replacedRunning || selectionGone) {
            // Select the replacement for the running/selected config
            // (same server identity) when there is one, else the first
            // new config. The caller reconnects when replacedRunning,
            // so the UI name and the traffic never disagree.
            val replacedProfile = replacedProfileBefore
            val replacement = replacedProfile?.let { old ->
                newGuids.firstOrNull { guid ->
                    MmkvManager.decodeServerConfig(guid)
                        ?.let { pinIdentity(it) == pinIdentity(old) } == true
                }
            }
            MmkvManager.setSelectServer(replacement ?: newGuids.first())
        }

        MmkvManager.encodeSettings(KEY_ONLINE_GUIDS, newGuids.toMutableSet())
        val version = versionMarker.find(text)?.groupValues?.getOrNull(1)
        MmkvManager.encodeSettings(
            KEY_CONFIG_VERSION,
            version?.let { if (it.all(Char::isDigit)) "v$it" else it } ?: ""
        )
        MmkvManager.encodeSettings(KEY_LAST_TIME, now)
        MmkvManager.encodeSettings(KEY_CONTENT_HASH, hash)
        MmkvManager.encodeSettings(KEY_PENDING_VERSION, 0L)
        MmkvManager.encodeSettings(KEY_SNOOZE_VERSION, 0L)
        MmkvManager.encodeSettings(KEY_SNOOZE_UNTIL, 0L)

        LogUtil.i(
            AppConfig.TAG,
            "Online update applied: ${newGuids.size} of $totalLines configs"
        )
        return Result(
            success = true,
            changed = true,
            count = newGuids.size,
            message = NexLanguage.strings.configsUpdated.format(newGuids.size) +
                partialNote(imported = newGuids.size, total = totalLines),
            replacedRunningConfig = replacedRunning
        )
    }

    /** Identity a certificate pin belongs to: same server endpoint. */
    private fun pinIdentity(profile: com.v2ray.ang.dto.entities.ProfileItem): String =
        listOf(
            profile.configType.name,
            profile.server.orEmpty().trim().lowercase(),
            profile.serverPort.orEmpty().trim(),
            profile.security.orEmpty(),
            profile.sni.orEmpty().trim().lowercase(),
        ).joinToString("|")

    /** Localized "X of Y imported, Z invalid skipped" note, or empty
     * when every candidate line imported. */
    private fun partialNote(imported: Int, total: Int): String {
        val invalid = total - imported
        if (total <= 0 || invalid <= 0) return ""
        return "\n" + NexLanguage.strings.configsPartial
            .format(imported, total, invalid)
    }

    private fun failure(reason: String): Result =
        Result(
            success = false,
            changed = false,
            count = 0,
            message = NexLanguage.strings.configUpdateFailed + "\n" + reason
        )

    /** Fetches via the local proxy first (works when the tunnel is up and the
     * direct route is blocked), then directly, like subscription updates.
     * Manual updates add a cache-buster so a just-published config list
     * is not hidden by raw CDN caching; automatic checks stay cacheable. */
    private fun fetchConfigText(manual: Boolean): String? {
        val url = if (manual) {
            CONFIG_URL + "?t=" + System.currentTimeMillis()
        } else {
            CONFIG_URL
        }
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
        for (request in attempts) {
            try {
                val text = HttpUtil.getUrlContentWithUserAgent(request)
                if (text.isNotBlank()) return text
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "Online update fetch attempt failed: ${e.message}")
            }
        }
        return null
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
