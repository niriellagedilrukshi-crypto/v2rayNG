package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import org.json.JSONObject

/**
 * NexVPN announcements.
 *
 * Tharuka publishes announcements from the web dashboard, which writes
 * announcement.json on the `configs` branch of the project repo. The app
 * fetches it (throttled on launch, fresh on manual Config Update / drawer
 * item) and shows each announcement once: an announcement whose id is newer
 * than the last-seen id stored in settings pops up, and dismissing it marks
 * it seen. Fetch failures are silent and never block connecting.
 */
object AnnouncementManager {

    const val ANNOUNCEMENT_URL =
        "https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/announcement.json"

    private const val KEY_LAST_SEEN_ID = "announcement_last_seen_id"
    private const val KEY_LAST_CHECK = "announcement_last_check"

    /** Launch check runs at most this often. */
    private const val CHECK_INTERVAL_MS = 3L * 60L * 60L * 1000L

    data class Announcement(
        val id: Long,
        val title: String,
        val message: String,
        val updatedAt: String,
    )

    /**
     * Fetches the latest announcement. Blocking; call from IO dispatcher.
     * Returns null on any failure or when no announcement is active.
     *
     * @param force true to ignore the launch throttle (manual Config
     * Update, drawer item).
     */
    fun fetchLatest(force: Boolean): Announcement? {
        val now = System.currentTimeMillis()
        if (!force) {
            val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
            if (lastCheck > 0L && now - lastCheck < CHECK_INTERVAL_MS) return null
        }
        MmkvManager.encodeSettings(KEY_LAST_CHECK, now)
        val text = fetchText() ?: return null
        return try {
            val json = JSONObject(text)
            val announcement = Announcement(
                id = json.optLong("id", 0L),
                title = json.optString("title", "").trim(),
                message = json.optString("message", "").trim(),
                updatedAt = json.optString("updated_at", "").trim(),
            )
            if (announcement.id <= 0L || announcement.message.isBlank()) null else announcement
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Announcement parse failed: ${e.message}")
            null
        }
    }

    /** True when this announcement has not been shown/dismissed yet. */
    fun isUnseen(announcement: Announcement): Boolean =
        announcement.id > MmkvManager.decodeSettingsLong(KEY_LAST_SEEN_ID, 0L)

    fun markSeen(announcement: Announcement) {
        val seen = MmkvManager.decodeSettingsLong(KEY_LAST_SEEN_ID, 0L)
        if (announcement.id > seen) {
            MmkvManager.encodeSettings(KEY_LAST_SEEN_ID, announcement.id)
        }
    }

    private fun fetchText(): String? {
        val attempts = listOf(
            UrlContentRequest(
                url = ANNOUNCEMENT_URL,
                timeout = 8000,
                httpPort = SettingsManager.getHttpPort(),
                proxyUsername = SettingsManager.getSocksUsername(),
                proxyPassword = SettingsManager.getSocksPassword()
            ),
            UrlContentRequest(url = ANNOUNCEMENT_URL, timeout = 15000)
        )
        for (request in attempts) {
            try {
                val text = HttpUtil.getUrlContentWithUserAgent(request)
                if (text.isNotBlank()) return text
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "Announcement fetch attempt failed: ${e.message}")
            }
        }
        return null
    }
}
