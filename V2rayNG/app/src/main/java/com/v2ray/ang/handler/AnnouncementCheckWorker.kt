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
        // This runs in the :bg process, which may hold a stale language
        // from before the user picked/changed it in the main process.
        NexLanguage.refresh()
        // Each check has its own try/catch: one failing (e.g. a bad
        // announcement fetch) must never skip the config/app checks
        // behind it, which is how update notifications got delayed.
        try {
            val latest = AnnouncementManager.fetchLatest(force = true)
            if (latest != null && AnnouncementManager.shouldNotify(latest)) {
                if (AnnouncementNotifier.notify(applicationContext, latest)) {
                    AnnouncementManager.markNotified(latest)
                }
            }
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Announcement background check failed: ${e.message}")
        }
        try {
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
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Config background check failed: ${e.message}")
        }
        try {
            // App update: force a fresh raw-file check on every worker
            // run (the manager's failure backoff still applies); known
            // newer build notifies once per build.
            val appUpdate = UpdateCheckerManager.checkForLaunchPopup(forceNetwork = true)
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
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "App update background check failed: ${e.message}")
        }
        // Never retry-storm: the next periodic run checks again.
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "nexvpn_announcement_check"

        /** Background check interval. */
        private const val INTERVAL_MINUTES = 30L

        /**
         * Enqueues the periodic check (unique work, KEEP). Safe to call
         * on every app open: KEEP leaves an existing schedule untouched,
         * so opening the app never resets the initial delay / next run
         * (the old UPDATE policy restarted the 30-minute clock on every
         * open, and frequent opens could starve the worker entirely).
         * The first run after install is delayed a little so an
         * announcement the user is about to see as the launch popup
         * does not also notify; after that it runs about every
         * 30 minutes. Tradeoff: changing INTERVAL_MINUTES in a future
         * build will not move existing installs' schedules; rename
         * UNIQUE_WORK_NAME if that is ever needed.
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
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
