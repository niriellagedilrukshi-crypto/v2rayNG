package com.v2ray.ang.core

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.handler.CertificateFingerprintManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NexLanguage
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.root.RootManager
import com.v2ray.ang.service.CoreProxyOnlyService
import com.v2ray.ang.service.CoreRootService
import com.v2ray.ang.service.CoreVpnService
import com.v2ray.ang.ui.mobile.main.MainActivity
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Single start/stop path for every entry point: Home power button, QS
 * tile, widget, shortcuts, Tasker, boot and restart-after-switch all go
 * through here, so VpnService.prepare handling and certificate
 * auto-pinning apply everywhere.
 *
 * Every start/stop/restart takes a new intent token. Async steps (the
 * auto-pin fetch, waiting for the old core to stop, start recovery)
 * only act while their token is still the latest, so a cancelled or
 * superseded start is abandoned instead of connecting after the user
 * already tapped disconnect or picked another network.
 */
object LauncherManager {

    private val autoPinScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val startRecoveryInProgress = AtomicBoolean(false)
    private val intentToken = AtomicLong(0)

    /** Upper bound on how long connecting waits for the auto-pin fetch. */
    private const val AUTO_PIN_WAIT_MS = 10_000L

    /** Upper bound on waiting for a stopping core before reconnecting. */
    private const val STOP_WAIT_MS = 5_000L

    /** MMKV flag: a start was requested but VPN permission is missing;
     * MainActivity picks it up on next open and asks for permission. */
    const val KEY_PENDING_VPN_START = "nexvpn_pending_vpn_start"

    private fun nextToken(): Long = intentToken.incrementAndGet()

    private fun isCurrent(token: Long): Boolean = intentToken.get() == token

    /** True when VPN permission still has to be granted by the user. */
    fun needsVpnPermission(context: Context): Boolean =
        SettingsManager.isVpnMode() && !SettingsManager.isRootMode() &&
            VpnService.prepare(context) != null

    fun startServiceFromToggle(context: Context): Boolean {
        if (MmkvManager.getSelectServer().isNullOrEmpty()) {
            context.toast(R.string.app_tile_first_use)
            return false
        }
        return startServiceInternal(context)
    }

    fun startService(context: Context, guid: String? = null) {
        LogUtil.i(AppConfig.TAG, "LauncherManager: startService from ${context::class.java.simpleName}")

        if (guid != null) {
            MmkvManager.setSelectServer(guid)
        }
        startServiceInternal(context)
    }

    private fun startServiceInternal(context: Context): Boolean {
        val token = nextToken()
        if (needsVpnPermission(context)) {
            // Tile/widget/boot/shortcut starts cannot show the system
            // permission dialog themselves. Park the request and open
            // the app, which asks for permission and then connects;
            // never leave a silent Starting-then-stop behind.
            MmkvManager.encodeSettings(KEY_PENDING_VPN_START, true)
            context.toast(NexLanguage.strings.vpnPermissionNeeded)
            openAppForVpnPermission(context)
            return false
        }
        try {
            startContextService(context, token)
            refreshTileAndWidget(context)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: ${e.message}", e)
            context.toast(NexLanguage.strings.connectionFailed)
            return false
        }
        return true
    }

    private fun openAppForVpnPermission(context: Context) {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(AppConfig.EXTRA_START_VPN, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            // Background start blocked (e.g. boot): the pending flag
            // makes the next manual app open ask and connect.
            LogUtil.w(AppConfig.TAG, "LauncherManager: could not open app for VPN permission: ${e.message}")
        }
    }

    fun stopService(context: Context) {
        // Invalidate any in-flight start/restart so it cannot connect
        // after this disconnect.
        nextToken()
        MmkvManager.encodeSettings(KEY_PENDING_VPN_START, false)
        MessageHelper.sendMsg2Service(context, AppConfig.MSG_STATE_STOP, "")
        refreshTileAndWidget(context)
    }

    /**
     * Ask Android to rebind the QS tile and redraw the widget so their
     * icon/state never lag the real core state (stale tile/widget made
     * the first tap do the opposite of what the icon suggested).
     */
    fun refreshTileAndWidget(context: Context) {
        runCatching {
            android.service.quicksettings.TileService.requestListeningState(
                context,
                android.content.ComponentName(
                    context, com.v2ray.ang.service.QSTileService::class.java
                )
            )
        }
        runCatching {
            val manager = android.appwidget.AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                android.content.ComponentName(
                    context, com.v2ray.ang.receiver.WidgetProvider::class.java
                )
            )
            if (ids.isNotEmpty()) {
                context.sendBroadcast(
                    Intent(context, com.v2ray.ang.receiver.WidgetProvider::class.java).apply {
                        action = android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE
                        putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    }
                )
            }
        }
    }

    /** Restarts the active daemon without starting a stopped service. */
    fun restartService(context: Context) {
        val token = nextToken()
        val guid = MmkvManager.getSelectServer()
        val config = guid?.let { MmkvManager.decodeServerConfig(it) }
        if (guid != null && config != null) {
            // Persist the load-time allowInsecure migration before restart.
            MmkvManager.encodeServerConfig(guid, config)
        }
        if (guid == null || config == null || !CertificateFingerprintManager.needsAutoPin(config)) {
            MessageHelper.sendMsg2Service(context, AppConfig.MSG_STATE_RESTART, "")
            return
        }
        // Switching to a profile with no pinned fingerprint: pin it first
        // (the fetch goes through the still-running tunnel), then restart.
        val appContext = context.applicationContext
        autoPinThen(appContext, guid, config, token) {
            MessageHelper.sendMsg2Service(appContext, AppConfig.MSG_STATE_RESTART, "")
        }
    }

    /**
     * Trust-on-first-use certificate pinning, off the main thread: fetch and
     * store the selected profile's certificate fingerprint, then run [next]
     * on the main thread — but only while [token] is still the latest
     * intent. Connecting never waits longer than [AUTO_PIN_WAIT_MS] for
     * the fetch, and a failed fetch leaves the profile unchanged so the
     * connect proceeds exactly as stock.
     */
    private fun autoPinThen(
        context: Context,
        guid: String,
        config: ProfileItem,
        token: Long,
        next: () -> Unit
    ) {
        context.toast(R.string.toast_auto_pin_fetching)
        autoPinScope.launch {
            try {
                val pinned = withTimeoutOrNull(AUTO_PIN_WAIT_MS) {
                    withContext(Dispatchers.IO) {
                        CertificateFingerprintManager.ensurePinned(config)
                    }
                }
                if (pinned == true) {
                    MmkvManager.encodeServerConfig(guid, config)
                    LogUtil.i(AppConfig.TAG, "LauncherManager: auto-pinned fingerprint for ${config.remarks}")
                } else {
                    LogUtil.w(AppConfig.TAG, "LauncherManager: auto-pin fetch failed or timed out, connecting as-is")
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "LauncherManager: auto-pin failed", e)
            }
            withContext(Dispatchers.Main) {
                if (isCurrent(token)) {
                    next()
                } else {
                    LogUtil.i(AppConfig.TAG, "LauncherManager: start superseded during auto-pin, abandoning")
                }
            }
        }
    }

    /** Restarts the active daemon, or delegates to the caller's permission-aware start flow. */
    fun restartServiceOrStart(context: Context, startIfStopped: () -> Unit) {
        MessageHelper.sendMsg2ServiceForResult(context, AppConfig.MSG_STATE_RESTART, "") { handled ->
            if (!handled) startIfStopped()
        }
    }

    @Throws(Exception::class)
    private fun startContextService(context: Context, token: Long) {
        // Note: no isRunning check here; CoreServiceManager performs it
        // when the service starts (same main process since build 39).

        val guid = MmkvManager.getSelectServer()
            ?: run {
                LogUtil.e(AppConfig.TAG, "LauncherManager: No server selected")
                error(context.getString(R.string.app_tile_first_use))
            }

        val config = MmkvManager.decodeServerConfig(guid)
            ?: run {
                LogUtil.e(AppConfig.TAG, "LauncherManager: Failed to decode server config")
                error(context.getString(R.string.toast_config_file_invalid))
            }

        if (!config.configType.isComplexType()
            && !Utils.isValidUrl(config.server)
            && !Utils.isPureIpAddress(config.server.orEmpty())
        ) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: Invalid server configuration")
            error(context.getString(R.string.toast_config_file_invalid))
        }

        // decodeServerConfig already cleared any legacy allowInsecure flag;
        // persist that migration so the stored profile is clean too. This
        // also makes formerly-insecure profiles eligible for auto-pinning.
        MmkvManager.encodeServerConfig(guid, config)

        // Pin the certificate fingerprint before the tunnel comes up, while
        // the fetch can still reach the server directly. Profiles that do
        // not need it start immediately, exactly as stock.
        if (CertificateFingerprintManager.needsAutoPin(config)) {
            val appContext = context.applicationContext
            autoPinThen(appContext, guid, config, token) {
                startWhenStopped(appContext, config, token)
            }
            return
        }

        startWhenStopped(context, config, token)
    }

    /**
     * Disconnect -> reconnect: wait for the old core to actually stop
     * before starting again. Starting into a half-stopped core used to
     * fail with "already running" and tear the new attempt down.
     */
    private fun startWhenStopped(context: Context, config: ProfileItem, token: Long) {
        if (!CoreServiceManager.isStopping() && !CoreServiceManager.isRunning()) {
            startNowOrToast(context, config, token)
            return
        }
        if (CoreServiceManager.isRunning() && !CoreServiceManager.isStopping()) {
            if (CoreServiceManager.getRunningGuid() == MmkvManager.getSelectServer()) {
                // Already connected to this config (e.g. tile tap raced
                // the state): do not restart it here.
                LogUtil.i(AppConfig.TAG, "LauncherManager: core already running, start ignored")
            } else {
                // Connected to a different config: restart onto the
                // newly selected one instead of silently keeping the old.
                LogUtil.i(AppConfig.TAG, "LauncherManager: restarting onto newly selected config")
                restartService(context)
            }
            return
        }
        val appContext = context.applicationContext
        autoPinScope.launch {
            val deadline = System.currentTimeMillis() + STOP_WAIT_MS
            while (System.currentTimeMillis() < deadline &&
                (CoreServiceManager.isStopping() || CoreServiceManager.isRunning())
            ) {
                delay(100)
            }
            withContext(Dispatchers.Main) {
                if (!isCurrent(token)) {
                    LogUtil.i(AppConfig.TAG, "LauncherManager: reconnect superseded while waiting for stop")
                    return@withContext
                }
                startNowOrToast(appContext, config, token)
            }
        }
    }

    private fun startNowOrToast(context: Context, config: ProfileItem, token: Long) {
        try {
            startContextServiceNow(context, config, token)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: ${e.message}", e)
            context.toast(NexLanguage.strings.connectionFailed)
        }
    }

    @Throws(Exception::class)
    private fun startContextServiceNow(context: Context, config: ProfileItem, token: Long) {

        SettingsManager.refreshRuntimeSocksPort()

        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_PROXY_SHARING)) {
            context.toast(R.string.toast_warning_pref_proxysharing_short)
        } else {
            context.toast(R.string.toast_services_start)
        }

        val isRootMode = SettingsManager.isRootMode()
        if (isRootMode && !RootManager.isRootAvailable()) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: root mode requires root but none available")
            error(context.getString(R.string.toast_root_required))
        }

        val intent = if (isRootMode) {
            LogUtil.i(AppConfig.TAG, "LauncherManager: Starting Root service")
            Intent(context.applicationContext, CoreRootService::class.java)
        } else if (SettingsManager.isVpnMode()) {
            LogUtil.i(AppConfig.TAG, "LauncherManager: Starting VPN service")
            Intent(context.applicationContext, CoreVpnService::class.java)
        } else {
            LogUtil.i(AppConfig.TAG, "LauncherManager: Starting Proxy service")
            Intent(context.applicationContext, CoreProxyOnlyService::class.java)
        }

        startForegroundServiceWithRecovery(context, intent, token)
    }

    /**
     * Starts the foreground service, recovering once from a failed start.
     * The service runs in the main process (build 39): the old separate
     * :daemon process could be marked "bad" by Android after an update or
     * crash and then refuse to launch at all, leaving users unable to
     * connect even after force-stop.
     * The first failure stops any half-started service, waits briefly and
     * retries once automatically. Raw Android error text is logged only;
     * users get a plain localized message with a Retry action, and
     * the UI is told the service is not running so it never stays stuck.
     * A superseded intent (user disconnected meanwhile) is not retried.
     */
    private fun startForegroundServiceWithRecovery(context: Context, intent: Intent, token: Long) {
        try {
            ContextCompat.startForegroundService(context, intent)
            return
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: service start failed, attempting recovery", e)
        }

        if (!startRecoveryInProgress.compareAndSet(false, true)) {
            LogUtil.w(AppConfig.TAG, "LauncherManager: start recovery already in progress")
            return
        }
        val appContext = context.applicationContext
        recoveryScope.launch {
            try {
                if (!isCurrent(token)) return@launch
                // Clear any half-started service, then retry.
                runCatching { MessageHelper.sendMsg2Service(appContext, AppConfig.MSG_STATE_STOP, "") }
                runCatching { appContext.stopService(intent) }
                delay(800)
                if (!isCurrent(token)) return@launch
                ContextCompat.startForegroundService(appContext, intent)
                LogUtil.i(AppConfig.TAG, "LauncherManager: service start recovered on retry")
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "LauncherManager: service start failed after recovery retry", e)
                if (isCurrent(token)) {
                    // Return UI to Disconnected; power button stays usable.
                    MessageHelper.sendMsg2UI(appContext, AppConfig.MSG_STATE_NOT_RUNNING, "")
                    appContext.toastError(
                        NexLanguage.strings.connectionFailed,
                        NexLanguage.pick("ආපහු try කරන්න", "Retry")
                    ) {
                        startService(appContext)
                    }
                }
            } finally {
                startRecoveryInProgress.set(false)
            }
        }
    }
}
