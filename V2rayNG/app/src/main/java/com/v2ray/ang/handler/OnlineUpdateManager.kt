package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import java.security.MessageDigest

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

    /** Silent auto-check on app open runs at most this often. */
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L

    data class Result(
        val success: Boolean,
        val changed: Boolean,
        val count: Int,
        val message: String,
    )

    private val versionMarker = Regex(
        """(?im)^#\s*(?:nexvpn\s+)?config\s+version\s*:\s*(\S+)"""
    )

    /**
     * Runs an online update. Blocking; call from a background dispatcher.
     *
     * @param manual true for the Config Update / Online Update buttons
     * (always fetches and applies), false for the silent auto-check on app
     * open (throttled, applies only when the file content changed).
     */
    @Synchronized
    fun update(manual: Boolean): Result {
        val now = System.currentTimeMillis()
        if (!manual) {
            val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
            if (lastCheck > 0L && now - lastCheck < AUTO_CHECK_INTERVAL_MS) {
                return Result(true, changed = false, count = 0, message = "Auto-check skipped")
            }
        }
        MmkvManager.encodeSettings(KEY_LAST_CHECK, now)

        val text = fetchConfigText()
        if (text.isNullOrBlank()) {
            return failure("Check your internet connection and try again. / " +
                    "Internet connection \u0d91\u0d9a \u0db6\u0dbd\u0dbd\u0dcf \u0d86\u0bba\u0dd9\u0dad\u0dca try \u0d9a\u0dbb\u0db1\u0dca\u0db1.")
        }

        val hash = sha256(text)
        if (!manual && hash == MmkvManager.decodeSettingsString(KEY_CONTENT_HASH)) {
            return Result(true, changed = false, count = 0, message = "Configs already up to date")
        }

        return try {
            applyConfigText(text, hash, now)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Online update failed", e)
            failure("Please try again in a little while. / \u0da7\u0dd2\u0d9a\u0d9a\u0dd2\u0db1\u0dca \u0d86\u0bba\u0dd9\u0dad\u0dca try \u0d9a\u0dbb\u0db1\u0dca\u0db1.")
        }
    }

    private fun applyConfigText(text: String, hash: String, now: Long): Result {
        val groupId = AppConfig.DEFAULT_SUBSCRIPTION_ID
        val before = MmkvManager.decodeServerList(groupId).toSet()
        val previousOnline = MmkvManager.decodeSettingsStringSet(KEY_ONLINE_GUIDS)
            ?.toSet() ?: emptySet()
        val selectedBefore = MmkvManager.getSelectServer()

        // Append the new configs first; nothing is removed until the import
        // has succeeded, so a bad file can never wipe existing configs.
        val (count, _) = AngConfigManager.importBatchConfig(text, "", true)
        if (count <= 0) {
            return failure("The config list was not valid. Try again later. / " +
                "Config list \u0d91\u0d9a \u0dc4\u0dbb\u0dd2 \u0db1\u0dd0\u0dad. \u0da7\u0dd2\u0d9a\u0d9a\u0dd2\u0db1\u0dca \u0d86\u0bba\u0dd9\u0dad\u0dca try \u0d9a\u0dbb\u0db1\u0dca\u0db1.")
        }

        val after = MmkvManager.decodeServerList(groupId)
        val newGuids = after.filter { it !in before }
        if (newGuids.isEmpty()) {
            return failure("The config list was not valid. Try again later. / " +
                "Config list \u0d91\u0d9a \u0dc4\u0dbb\u0dd2 \u0db1\u0dd0\u0dad. \u0da7\u0dd2\u0d9a\u0d9a\u0dd2\u0db1\u0dca \u0d86\u0bba\u0dd9\u0dad\u0dca try \u0d9a\u0dbb\u0db1\u0dca\u0db1.")
        }

        // Remove exactly the configs the previous online update added.
        val stale = previousOnline.filter { it !in newGuids }
        if (stale.isNotEmpty()) {
            MmkvManager.removeServers(stale, groupId)
        }

        // Keep the selection sensible: if the selected config was one of the
        // replaced online configs (or there is no valid selection), select
        // the first new online config. A user-imported selection is kept.
        val selectionGone = selectedBefore.isNullOrBlank() ||
            selectedBefore in previousOnline ||
            MmkvManager.decodeServerConfig(selectedBefore) == null
        if (selectionGone) {
            MmkvManager.setSelectServer(newGuids.first())
        }

        MmkvManager.encodeSettings(KEY_ONLINE_GUIDS, newGuids.toMutableSet())
        val version = versionMarker.find(text)?.groupValues?.getOrNull(1)
        MmkvManager.encodeSettings(
            KEY_CONFIG_VERSION,
            version?.let { if (it.all(Char::isDigit)) "v$it" else it } ?: ""
        )
        MmkvManager.encodeSettings(KEY_LAST_TIME, now)
        MmkvManager.encodeSettings(KEY_CONTENT_HASH, hash)

        LogUtil.i(AppConfig.TAG, "Online update applied: ${newGuids.size} configs")
        return Result(
            success = true,
            changed = true,
            count = newGuids.size,
            message = "Updated ${newGuids.size} config(s). / Config ${newGuids.size}\u0d9a\u0dca update \u0dc0\u0dd4\u0dab\u0dcf."
        )
    }

    private fun failure(reason: String): Result =
        Result(
            success = false,
            changed = false,
            count = 0,
            message = "Update failed. Existing configs were kept.\n" +
                "Update \u0d91\u0d9a \u0dc4\u0dbb\u0dd2 \u0d9c\u0dd2\u0dba\u0dda \u0db1\u0dd0\u0dad. " +
                "\u0dad\u0dd2\u0db6\u0dd4\u0dab\u0dd4 config \u0d91\u0dc4ෙමම \u0dadියෙනවා.\n\n$reason"
        )

    /** Fetches via the local proxy first (works when the tunnel is up and the
     * direct route is blocked), then directly, like subscription updates. */
    private fun fetchConfigText(): String? {
        val attempts = listOf(
            UrlContentRequest(
                url = CONFIG_URL,
                timeout = 8000,
                httpPort = SettingsManager.getHttpPort(),
                proxyUsername = SettingsManager.getSocksUsername(),
                proxyPassword = SettingsManager.getSocksPassword()
            ),
            UrlContentRequest(url = CONFIG_URL, timeout = 15000)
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
