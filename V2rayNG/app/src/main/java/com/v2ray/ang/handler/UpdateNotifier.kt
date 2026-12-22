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
 * System notifications for config / app updates.
 *
 * Own channel ("Updates / යාවත්කාලීන") separate from announcements.
 * Posted by the periodic background check (about every 3 hours, no
 * push server), at most once per config version / app build.
 * Tapping opens the app and shows the matching update popup.
 * Returns false when POST_NOTIFICATIONS is denied so callers do not
 * mark the update notified; the in-app popup still works.
 */
object UpdateNotifier {

    private const val CHANNEL_ID = "updates_channel"
    private const val CONFIG_NOTIFICATION_ID = 15
    private const val APP_NOTIFICATION_ID = 16

    private const val BRAND_TEAL = 0xFF00C2A8.toInt()

    fun notifyConfigUpdate(context: Context, version: Int): Boolean =
        notify(
            context, CONFIG_NOTIFICATION_ID, "config",
            NexLanguage.strings.notifConfigTitle,
            NexLanguage.strings.notifConfigBody.format(version)
        )

    fun notifyAppUpdate(context: Context, build: Int): Boolean =
        notify(
            context, APP_NOTIFICATION_ID, "app",
            NexLanguage.strings.notifAppTitle,
            NexLanguage.strings.notifAppBody.format(build)
        )

    fun cancelConfig(context: Context) = cancel(context, CONFIG_NOTIFICATION_ID)
    fun cancelApp(context: Context) = cancel(context, APP_NOTIFICATION_ID)

    private fun cancel(context: Context, id: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.cancel(id)
    }

    private fun notify(
        context: Context,
        notificationId: Int,
        kind: String,
        title: String,
        text: String
    ): Boolean {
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
            putExtra(AppConfig.EXTRA_SHOW_UPDATE, kind)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_name)
            .setColor(BRAND_TEAL)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        manager.notify(notificationId, notification)
        return true
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            NexLanguage.strings.updatesChannel,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }
}
