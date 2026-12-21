package com.v2ray.ang.handler

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R

/**
 * System notifications for NexVPN announcements.
 *
 * Own channel ("Announcements / නිවේදන") so users can control
 * announcement alerts separately from the VPN service notification.
 * Tapping a notification opens the app with
 * [AppConfig.EXTRA_SHOW_ANNOUNCEMENT], which MainActivity turns into
 * the announcement dialog. One notification slot is reused, so a newer
 * announcement replaces an older unread one.
 */
object AnnouncementNotifier {

    private const val CHANNEL_ID = "announcements_channel"

    // 12/13 are taken by NotificationChannelType (core test / subscription).
    private const val NOTIFICATION_ID = 14

    private const val CHANNEL_NAME = "Announcements / \u0db1\u0dd2\u0dc0\u0dda\u0daf\u0db1"
    private const val DEFAULT_TITLE = "\u0db1\u0dd2\u0dc0\u0dda\u0daf\u0db1\u0dba / Announcement"

    // Brand teal (nexTeal in ui/mobile/compose/Theme.kt).
    private const val BRAND_TEAL = 0xFF00C2A8.toInt()

    /**
     * Posts the announcement notification. Returns true only when it
     * was actually posted; on Android 13+ without POST_NOTIFICATIONS
     * permission it returns false and the caller must not mark the
     * announcement notified, so a later grant can still alert. The
     * in-app popup and bell badge work either way.
     */
    fun notify(context: Context, announcement: AnnouncementManager.Announcement): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel(context)

        val launchIntent = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?: return false
        launchIntent.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AppConfig.EXTRA_SHOW_ANNOUNCEMENT, true)
            putExtra(AppConfig.EXTRA_ANNOUNCEMENT_ID, announcement.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = announcement.title.ifBlank { DEFAULT_TITLE }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_name)
            .setColor(BRAND_TEAL)
            .setContentTitle(title)
            .setContentText(announcement.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(announcement.message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
        return true
    }

    /** Clears the announcement notification, e.g. once seen in-app. */
    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.cancel(NOTIFICATION_ID)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }
}
