package com.v2ray.ang.core

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.extension.toast
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.handler.CertificateFingerprintManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.root.RootManager
import com.v2ray.ang.service.CoreProxyOnlyService
import com.v2ray.ang.service.CoreRootService
import com.v2ray.ang.service.CoreVpnService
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

object LauncherManager {

    private val autoPinScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val autoPinInProgress = AtomicBoolean(false)
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val startRecoveryInProgress = AtomicBoolean(false)

    /** Upper bound on how long connecting waits for the auto-pin fetch. */
    private const val AUTO_PIN_WAIT_MS = 10_000L

    fun startServiceFromToggle(context: Context): Boolean {
        if (MmkvManager.getSelectServer().isNullOrEmpty()) {
            context.toast(R.string.app_tile_first_use)
            return false
        }
        try {
            startContextService(context)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: ${e.message}", e)
            context.toast(e.message ?: e.javaClass.simpleName)
            return false
        }
        return true
    }

    fun startService(context: Context, guid: String? = null) {
        LogUtil.i(AppConfig.TAG, "LauncherManager: startService from ${context::class.java.simpleName}")

        if (guid != null) {
            MmkvManager.setSelectServer(guid)
        }

        try {
            startContextService(context)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "LauncherManager: ${e.message}", e)
            context.toast(e.message ?: e.javaClass.simpleName)
        }
    }

    fun stopService(context: Context) {
        //context.toast(R.string.toast_services_stop)
        MessageHelper.sendMsg2Service(context, AppConfig.MSG_STATE_STOP, "")
    }

    /** Restarts the active daemon without starting a stopped service. */
    fun restartService(context: Context) {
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
        autoPinThen(appContext, guid, config) {
            MessageHelper.sendMsg2Service(appContext, AppConfig.MSG_STATE_RESTART, "")
        }
    }

    /**
     * Trust-on-first-use certificate pinning, off the main thread: fetch and
     * store the selected profile's certificate fingerprint, then run [next]
     * on the main thread. Connecting never waits longer than
     * [AUTO_PIN_WAIT_MS] for the fetch, and a failed fetch leaves the
     * profile unchanged so the connect proceeds exactly as stock.
     */
    private fun autoPinThen(context: Context, guid: String, config: ProfileItem, next: () -> Unit) {
        if (!autoPinInProgress.compareAndSet(false, true)) {
            LogUtil.w(AppConfig.TAG, "LauncherManager: auto-pin already in progress")
            next()
            return
        }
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
            } finally {
                autoPinInProgress.set(false)
            }
            withContext(Dispatchers.Main) { next() }
        }
    }

    /** Restarts the active daemon, or delegates to the caller's permission-aware start flow. */
    fun restartServiceOrStart(context: Context, startIfStopped: () -> Unit) {
        MessageHelper.sendMsg2ServiceForResult(context, AppConfig.MSG_STATE_RESTART, "") { handled ->
            if (!handled) startIfStopped()
        }
    }

    @Throws(Exception::class)
    private fun startContextService(context: Context) {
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
            autoPinThen(appContext, guid, config) {
                try {
                    startContextServiceNow(appContext, config)
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "LauncherManager: ${e.message}", e)
                    appContext.toast(e.message ?: e.javaClass.simpleName)
                }
            }
            return
        }

        startContextServiceNow(context, config)
    }

    @Throws(Exception::class)
    private fun startContextServiceNow(context: Context, config: ProfileItem) {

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

        startForegroundServiceWithRecovery(context, intent)
    }

    /**
     * Starts the foreground service, recovering once from a failed start.
     * The service runs in the main process (build 39): the old separate
     * :daemon process could be marked "bad" by Android after an update or
     * crash and then refuse to launch at all, leaving users unable to
     * connect even after force-stop.
     * The first failure stops any half-started service, waits briefly and
     * retries once automatically. Raw Android error text is logged only;
     * users get a plain Sinhala+English message with a Retry action, and
     * the UI is told the service is not running so it never stays stuck.
     */
    private fun startForegroundServiceWithRecovery(context: Context, intent: Intent) {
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
                // Clear any half-started service, then retry.
                runCatching { MessageHelper.sendMsg2Service(appContext, AppConfig.MSG_STATE_STOP, "") }
                runCatching { appContext.stopService(intent) }
                delay(800)
                ContextCompat.startForegroundService(appContext, intent)
                LogUtil.i(AppConfig.TAG, "LauncherManager: service start recovered on retry")
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "LauncherManager: service start failed after recovery retry", e)
                // Return UI to Disconnected; power button stays usable.
                MessageHelper.sendMsg2UI(appContext, AppConfig.MSG_STATE_NOT_RUNNING, "")
                appContext.toastError(
                    "Connect \u0dc0\u0dd9\u0db1\u0dca\u0db1 \u0db6\u0dd0\u0dbb\u0dd2 \u0dc0\u0dd4\u0dab\u0dcf. " +
                        "\u0d86\u0db4\u0dc4\u0dd4 try \u0d9a\u0dbb\u0db1\u0dca\u0db1.\n" +
                        "Couldn't connect. Please try again.",
                    "\u0d86\u0db4\u0dc4\u0dd4 try \u0d9a\u0dbb\u0db1\u0dca\u0db1 / Retry"
                ) {
                    startService(appContext)
                }
            } finally {
                startRecoveryInProgress.set(false)
            }
        }
    }
}
