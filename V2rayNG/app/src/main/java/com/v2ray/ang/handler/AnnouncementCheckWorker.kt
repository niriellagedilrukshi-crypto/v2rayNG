package com.v2ray.ang.handler

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil
import java.util.concurrent.TimeUnit

/**
 * Periodic background check: announcements, config updates, app updates.
 *
 * There is no push server/FCM: WorkManager runs this about every
 * 30 minutes (network required, system-scheduled, battery friendly),
 * so a notification can arrive up to ~30 minutes after it is
 * published while the app stays closed. Opening the app or tapping
 * Config Update checks immediately instead.
 *
 * Each announcement notifies at most once: only when it is newer than
 * the last-notified id and not already seen in-app. The fetch reuses
 * AnnouncementManager's proxy-then-direct route; when the VPN is on
 * the app bypasses its own VPN, so the direct attempt works too.
 */
class AnnouncementCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val latest = AnnouncementManager.fetchLatest(force = true)
            if (latest != null && AnnouncementManager.shouldNotify(latest)) {
                if (AnnouncementNotifier.notify(applicationContext, latest)) {
                    AnnouncementManager.markNotified(latest)
                }
            }
            // Config update: offer via notification once per version.
            // checkOnLaunch respects the popup snooze, so "Later" does
            // not immediately re-notify; first install auto-applies.
            val configCheck = OnlineUpdateManager.checkOnLaunch()
            val configVersion = configCheck.availableVersion
            if (configVersion != null &&
                OnlineUpdateManager.shouldNotify(configVersion)
            ) {
                if (UpdateNotifier.notifyConfigUpdate(
                        applicationContext, configVersion
                    )
                ) {
                    OnlineUpdateManager.markNotified(configVersion)
                }
            }
            // App update: network check at most hourly inside the
            // manager; known newer build notifies once per build.
            val appUpdate = UpdateCheckerManager.checkForLaunchPopup()
            if (appUpdate != null &&
                UpdateCheckerManager.shouldNotify(appUpdate.latestBuild)
            ) {
                if (UpdateNotifier.notifyAppUpdate(
                        applicationContext, appUpdate.latestBuild
                    )
                ) {
                    UpdateCheckerManager.markNotified(appUpdate.latestBuild)
                }
            }
            Result.success()
        } catch (e: Exception) {
            // Never retry-storm: the next periodic run checks again.
            LogUtil.w(AppConfig.TAG, "Announcement background check failed: ${e.message}")
            Result.success()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "nexvpn_announcement_check"

        /** Background check interval. */
        private const val INTERVAL_MINUTES = 30L

        /**
         * Enqueues the periodic check (unique work, UPDATE so an
         * interval change replaces the schedule existing installs
         * already have). Safe to call on every app open. The first run
         * is delayed a little so an announcement the user is about to
         * see as the launch popup does not also notify; after that it
         * runs about every 30 minutes.
         */
        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<AnnouncementCheckWorker>(
                INTERVAL_MINUTES, TimeUnit.MINUTES
            )
                .setInitialDelay(30, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
