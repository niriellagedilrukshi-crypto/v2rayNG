package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * NexVPN announcements.
 *
 * Tharuka publishes announcements from the web dashboard, which writes
 * announcement.json on the `configs` branch of the project repo. The app
 * fetches it (throttled on launch, fresh on manual Config Update / drawer
 * item, and periodically in the background via [AnnouncementCheckWorker])
 * and shows each announcement once: an announcement whose id is newer
 * than the last-seen id stored in settings pops up, and dismissing it
 * marks it seen. Fetch failures are silent and never block connecting.
 *
 * Missed-announcement access: the latest announcement content is cached
 * in MMKV, so the Home bell badge and the drawer re-read work offline.
 * Background delivery is periodic (WorkManager, about every 30 minutes),
 * not instant push: there is no FCM/server involved.
 *
 * State, all in MMKV settings:
 * - last-seen id: set when the announcement dialog is dismissed, however
 *   it was opened (launch popup, bell, drawer, notification tap).
 * - last-notified id: set when a system notification was actually
 *   posted, so each announcement notifies at most once.
 * - cached announcement (id/title/message): last active announcement
 *   fetched, cleared when the dashboard clears the announcement.
 */
object AnnouncementManager {

    const val ANNOUNCEMENT_URL =
        "https://raw.githubusercontent.com/niriellagedilrukshi-crypto/v2rayNG/configs/announcement.json"

    private const val KEY_LAST_SEEN_ID = "announcement_last_seen_id"
    private const val KEY_LAST_NOTIFIED_ID = "announcement_last_notified_id"
    private const val KEY_LAST_CHECK = "announcement_last_check"
    private const val KEY_CACHED_ID = "announcement_cached_id"
    private const val KEY_CACHED_TITLE = "announcement_cached_title"
    private const val KEY_CACHED_MESSAGE = "announcement_cached_message"
    private const val KEY_CACHED_UPDATED_AT = "announcement_cached_updated_at"

    /** Launch check runs at most this often. */
    private const val CHECK_INTERVAL_MS = 25L * 60L * 1000L

    data class Announcement(
        val id: Long,
        val title: String,
        val message: String,
        val updatedAt: String,
    )

    /**
     * Set by MainActivity when the app is opened from an announcement
     * notification; MainScreen collects it and shows the dialog. Holds
     * the announcement id from the notification (0 = latest, whatever
     * it is), or null when there is no pending request.
     */
    private val _pendingShowAnnouncementId = MutableStateFlow<Long?>(null)
    val pendingShowAnnouncementId: StateFlow<Long?> = _pendingShowAnnouncementId

    fun requestShowAnnouncement(id: Long) {
        _pendingShowAnnouncementId.value = id
    }

    fun consumeShowAnnouncementRequest() {
        _pendingShowAnnouncementId.value = null
    }

    /**
     * Fetches the latest announcement. Blocking; call from IO dispatcher.
     * Returns the active announcement, or the cached copy when the
     * launch throttle is active or the fetch fails (so launch still
     * pops up a cached unseen announcement instead of only lighting
     * the bell); null only when there is nothing cached and no active
     * announcement. A successful fetch updates the offline cache; a
     * fetch that finds the announcement cleared (id 0) clears the
     * cache, while a failed fetch leaves the cache untouched.
     *
     * The throttle is stamped only on a successful fetch+parse: a
     * failed attempt must not suppress the next launch/worker check
     * for 25 minutes.
     *
     * @param force true to ignore the launch throttle (manual Config
     * Update, drawer item, background worker).
     */
    fun fetchLatest(force: Boolean): Announcement? {
        val now = System.currentTimeMillis()
        if (!force) {
            val lastCheck = MmkvManager.decodeSettingsLong(KEY_LAST_CHECK, 0L)
            if (lastCheck > 0L && now - lastCheck < CHECK_INTERVAL_MS) {
                return cachedAnnouncement()
            }
        }
        val text = fetchText() ?: return cachedAnnouncement()
        return try {
            val json = JSONObject(text)
            val announcement = Announcement(
                id = json.optLong("id", 0L),
                title = json.optString("title", "").trim(),
                message = json.optString("message", "").trim(),
                updatedAt = json.optString("updated_at", "").trim(),
            )
            // Fetch+parse succeeded (active or cleared): only now
            // stamp the throttle.
            MmkvManager.encodeSettings(KEY_LAST_CHECK, now)
            if (announcement.id <= 0L || announcement.message.isBlank()) {
                clearCached()
                null
            } else {
                cache(announcement)
                announcement
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Announcement parse failed: ${e.message}")
            cachedAnnouncement()
        }
    }

    /** Last active announcement fetched, for offline re-read/badge. */
    fun cachedAnnouncement(): Announcement? {
        val id = MmkvManager.decodeSettingsLong(KEY_CACHED_ID, 0L)
        val message = MmkvManager.decodeSettingsString(KEY_CACHED_MESSAGE).orEmpty()
        if (id <= 0L || message.isBlank()) return null
        return Announcement(
            id = id,
            title = MmkvManager.decodeSettingsString(KEY_CACHED_TITLE).orEmpty(),
            message = message,
            updatedAt = MmkvManager.decodeSettingsString(KEY_CACHED_UPDATED_AT).orEmpty(),
        )
    }

    private fun cache(announcement: Announcement) {
        val cachedId = MmkvManager.decodeSettingsLong(KEY_CACHED_ID, 0L)
        if (announcement.id < cachedId) return
        MmkvManager.encodeSettings(KEY_CACHED_ID, announcement.id)
        MmkvManager.encodeSettings(KEY_CACHED_TITLE, announcement.title)
        MmkvManager.encodeSettings(KEY_CACHED_MESSAGE, announcement.message)
        MmkvManager.encodeSettings(KEY_CACHED_UPDATED_AT, announcement.updatedAt)
    }

    private fun clearCached() {
        MmkvManager.encodeSettings(KEY_CACHED_ID, 0L)
        MmkvManager.encodeSettings(KEY_CACHED_TITLE, "")
        MmkvManager.encodeSettings(KEY_CACHED_MESSAGE, "")
        MmkvManager.encodeSettings(KEY_CACHED_UPDATED_AT, "")
    }

    /** True when this announcement has not been shown/dismissed yet. */
    fun isUnseen(announcement: Announcement): Boolean =
        announcement.id > MmkvManager.decodeSettingsLong(KEY_LAST_SEEN_ID, 0L)

    /** True when a cached announcement is still unseen (bell badge). */
    fun hasUnseenCached(): Boolean =
        cachedAnnouncement()?.let { isUnseen(it) } == true

    /**
     * Marks the announcement seen (dialog dismissed via popup, bell,
     * drawer or notification tap) and clears its system notification.
     */
    fun markSeen(announcement: Announcement, context: Context? = null) {
        val seen = MmkvManager.decodeSettingsLong(KEY_LAST_SEEN_ID, 0L)
        if (announcement.id > seen) {
            MmkvManager.encodeSettings(KEY_LAST_SEEN_ID, announcement.id)
        }
        if (context != null) {
            AnnouncementNotifier.cancel(context)
        }
    }

    /**
     * True when a system notification should be posted for this
     * announcement: not notified before and not already seen in-app.
     */
    fun shouldNotify(announcement: Announcement): Boolean =
        announcement.id > MmkvManager.decodeSettingsLong(KEY_LAST_NOTIFIED_ID, 0L) &&
            isUnseen(announcement)

    /** Records that a notification was actually posted for this id. */
    fun markNotified(announcement: Announcement) {
        val notified = MmkvManager.decodeSettingsLong(KEY_LAST_NOTIFIED_ID, 0L)
        if (announcement.id > notified) {
            MmkvManager.encodeSettings(KEY_LAST_NOTIFIED_ID, announcement.id)
        }
    }

    private fun fetchText(): String? {
        // Cache-buster: raw.githubusercontent.com is CDN-cached for a
        // few minutes, which delayed fresh announcements.
        val url = ANNOUNCEMENT_URL + "?t=" + System.currentTimeMillis()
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
                LogUtil.w(AppConfig.TAG, "Announcement fetch attempt failed: ${e.message}")
            }
        }
        return null
    }
}
