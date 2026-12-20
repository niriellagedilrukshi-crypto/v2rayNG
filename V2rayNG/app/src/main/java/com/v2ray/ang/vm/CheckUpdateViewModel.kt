package com.v2ray.ang.vm

import android.app.Application
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.AppConfig.LOOPBACK
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.UpdateCheckerManager
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

class CheckUpdateViewModel(application: Application) : BaseViewModel(application) {

    private val _checkPreRelease = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)
    )
    val checkPreRelease: StateFlow<Boolean> = _checkPreRelease.asStateFlow()

    private val _updateResult = MutableStateFlow<CheckUpdateResult?>(null)
    val updateResult: StateFlow<CheckUpdateResult?> = _updateResult.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    val versionText: String by lazy {
        val libVersion = CoreNativeManager.getLibVersion()
        "NexVPN v${BuildConfig.VERSION_NAME} Build ${BuildConfig.BUILD_NUMBER} ($libVersion)"
    }

    fun toggleCheckPreRelease(enabled: Boolean) {
        _checkPreRelease.value = enabled
        MmkvManager.encodeSettings(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, enabled)
    }

    fun checkForUpdates() {
        launchLoading {
            try {
                val result = UpdateCheckerManager.checkForUpdate(_checkPreRelease.value)
                if (result.hasUpdate) {
                    _updateResult.value = result
                    _showUpdateDialog.value = true
                } else {
                    toastSuccess(R.string.update_already_latest_version)
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to check for updates", e)
                toastError(R.string.toast_failure)
            }
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    // ---- In-app update download ----

    enum class DownloadStatus { IDLE, DOWNLOADING, READY, FAILED }

    data class DownloadState(
        val status: DownloadStatus = DownloadStatus.IDLE,
        val progressPercent: Int = 0,
        val downloadedBytes: Long = 0,
        val totalBytes: Long = 0,
        val filePath: String? = null,
        val error: String? = null
    )

    private val _downloadState = MutableStateFlow(DownloadState())
    val downloadState: StateFlow<DownloadState> = _downloadState.asStateFlow()

    private var downloadJob: Job? = null
    @Volatile private var downloadCall: Call? = null

    fun startDownload() {
        val result = _updateResult.value ?: return
        val url = result.downloadUrl ?: return
        if (_downloadState.value.status == DownloadStatus.DOWNLOADING) return
        _showUpdateDialog.value = false
        _downloadState.value = DownloadState(
            status = DownloadStatus.DOWNLOADING,
            totalBytes = result.downloadSize
        )
        downloadJob = viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { downloadApk(url, result.downloadSize) }
                _downloadState.value = DownloadState(
                    status = DownloadStatus.READY,
                    progressPercent = 100,
                    downloadedBytes = file.length(),
                    totalBytes = file.length(),
                    filePath = file.absolutePath
                )
            } catch (e: CancellationException) {
                _downloadState.value = DownloadState()
                throw e
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Update download failed", e)
                _downloadState.value = DownloadState(
                    status = DownloadStatus.FAILED,
                    error = e.message ?: "Download failed"
                )
            }
        }
    }

    fun cancelDownload() {
        downloadCall?.cancel()
        downloadJob?.cancel()
        _downloadState.value = DownloadState()
    }

    fun clearDownloadState() {
        _downloadState.value = DownloadState()
    }

    /**
     * Downloads the update APK robustly on mobile connections:
     * - Tries the local proxy first (tunnel route; the app bypasses its own
     *   VPN, so a direct download can be slow/blocked on some carriers),
     *   then falls back to a direct connection, then retries the proxy.
     * - Generous timeouts: 30s connect, 90s read-stall (per-read, not total),
     *   so a slow 44 MB download is not killed mid-way.
     * - Resumes from the partial file with a Range request when possible.
     */
    private suspend fun downloadApk(url: String, expectedSize: Long): File {
        val dir = File(app.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "NexVPN-update.apk")
        val partial = File(dir, "NexVPN-update.apk.part")
        // Stale partial from a different (older) update must not be resumed.
        if (expectedSize > 0 && partial.length() > expectedSize) partial.delete()

        val routes = listOf(true, false, true) // proxy, direct, proxy again
        var lastError: Exception? = null
        for ((attempt, useProxy) in routes.withIndex()) {
            if (!kotlin.coroutines.coroutineContext.isActive) {
                throw CancellationException("Download cancelled")
            }
            try {
                downloadOnce(url, expectedSize, partial, useProxy)
                verifyAndPromote(partial, target, expectedSize)
                LogUtil.i(
                    AppConfig.TAG,
                    "Update download succeeded via ${if (useProxy) "proxy" else "direct"} " +
                        "(attempt ${attempt + 1})"
                )
                return target
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                LogUtil.w(
                    AppConfig.TAG,
                    "Update download attempt ${attempt + 1} " +
                        "(${if (useProxy) "proxy" else "direct"}) failed: ${e.message}"
                )
                // Corrupt content: restart clean. An incomplete download keeps
                // its partial file so the next attempt resumes from it.
                val msg = e.message ?: ""
                if (msg.contains("not a valid APK") || msg.contains("too small")) {
                    partial.delete()
                }
            }
        }
        throw lastError ?: IllegalStateException("Download failed")
    }

    private suspend fun downloadOnce(
        url: String,
        expectedSize: Long,
        partial: File,
        useProxy: Boolean
    ) {
        val builder = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (useProxy) {
            val port = SettingsManager.getHttpPort()
            if (port == 0) throw IllegalStateException("Proxy port unavailable")
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, port)))
            val user = SettingsManager.getSocksUsername()
            val pass = SettingsManager.getSocksPassword()
            if (!user.isNullOrBlank() && !pass.isNullOrBlank()) {
                builder.proxyAuthenticator { _, response ->
                    if (response.request.header("Proxy-Authorization") != null) null
                    else response.request.newBuilder()
                        .header("Proxy-Authorization", Credentials.basic(user, pass))
                        .build()
                }
            }
        }
        val client = builder.build()

        val resumeFrom = if (partial.exists()) partial.length() else 0L
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "NexVPN")
        if (resumeFrom > 0) {
            requestBuilder.header("Range", "bytes=$resumeFrom-")
        }
        val call = client.newCall(requestBuilder.build())
        downloadCall = call
        try {
            call.execute().use { response ->
                val append = resumeFrom > 0 && response.code == 206
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${response.code})")
                }
                val body = response.body
                    ?: throw IllegalStateException("Download failed (empty response)")
                val total = when {
                    expectedSize > 0 -> expectedSize
                    body.contentLength() > 0 ->
                        body.contentLength() + if (append) resumeFrom else 0
                    else -> 0L
                }
                var downloaded = if (append) resumeFrom else 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    FileOutputStream(partial, append).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!kotlin.coroutines.coroutineContext.isActive) {
                                throw CancellationException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val percent =
                                if (total > 0) ((downloaded * 100) / total).toInt() else 0
                            if (percent != lastPercent) {
                                lastPercent = percent
                                _downloadState.value = DownloadState(
                                    status = DownloadStatus.DOWNLOADING,
                                    progressPercent = percent.coerceIn(0, 100),
                                    downloadedBytes = downloaded,
                                    totalBytes = total
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            downloadCall = null
        }
    }

    private fun verifyAndPromote(partial: File, target: File, expectedSize: Long) {
        if (expectedSize > 0 && partial.length() != expectedSize) {
            throw IllegalStateException(
                "Download incomplete (${partial.length()} of $expectedSize bytes)"
            )
        }
        if (partial.length() < 1024 * 1024) {
            throw IllegalStateException("Downloaded file is too small to be an APK")
        }
        val magic = ByteArray(2)
        val magicRead = partial.inputStream().use { it.read(magic) }
        if (magicRead < 2 || magic[0] != 'P'.code.toByte() || magic[1] != 'K'.code.toByte()) {
            throw IllegalStateException("Downloaded file is not a valid APK")
        }
        target.delete()
        if (!partial.renameTo(target)) {
            partial.copyTo(target, overwrite = true)
            partial.delete()
        }
    }
}
