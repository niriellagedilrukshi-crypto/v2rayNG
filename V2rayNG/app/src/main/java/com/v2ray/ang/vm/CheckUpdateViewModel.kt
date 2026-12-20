package com.v2ray.ang.vm

import android.app.Application
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.handler.MmkvManager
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
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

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
    @Volatile private var downloadConnection: HttpURLConnection? = null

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
        downloadConnection?.disconnect()
        downloadJob?.cancel()
        _downloadState.value = DownloadState()
    }

    fun clearDownloadState() {
        _downloadState.value = DownloadState()
    }

    private suspend fun downloadApk(url: String, expectedSize: Long): File {
        val dir = File(app.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "NexVPN-update.apk")
        val partial = File(dir, "NexVPN-update.apk.part")
        partial.delete()

        var currentUrl = url
        var connection: HttpURLConnection? = null
        try {
            // Follow redirects manually (GitHub -> signed storage URL).
            for (hop in 0..5) {
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "NexVPN")
                }
                downloadConnection = connection
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("Redirect without location")
                    currentUrl = URL(URL(currentUrl), location).toString()
                    connection.disconnect()
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                break
            }
            val conn = connection ?: throw IllegalStateException("Download failed")
            val total = if (expectedSize > 0) expectedSize else conn.contentLengthLong
            var downloaded = 0L
            var lastPercent = -1
            conn.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (!kotlin.coroutines.coroutineContext.isActive) {
                            throw CancellationException("Download cancelled")
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val percent = if (total > 0) ((downloaded * 100) / total).toInt() else 0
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
            // Verify completeness before offering install.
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
            return target
        } catch (e: Exception) {
            partial.delete()
            throw e
        } finally {
            downloadConnection = null
            connection?.disconnect()
        }
    }
}
