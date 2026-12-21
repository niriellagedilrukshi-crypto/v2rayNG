package com.v2ray.ang.ui.mobile

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.VersionInfoBlock
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import androidx.core.content.FileProvider
import com.v2ray.ang.util.Utils
import java.io.File
import com.v2ray.ang.handler.UpdateCheckerManager
import com.v2ray.ang.handler.UpdateNotifier
import com.v2ray.ang.vm.CheckUpdateViewModel

class CheckUpdateActivity : BaseComponentActivity() {

    private val viewModel: CheckUpdateViewModel by viewModels()

    private var autoDownload = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Arrived from the launch app-update popup's Update button:
        // start the in-app download as soon as the update is confirmed.
        autoDownload = UpdateCheckerManager.pendingAutoDownload
        UpdateCheckerManager.pendingAutoDownload = false
        if (autoDownload) UpdateNotifier.cancelApp(this)
        if (savedInstanceState == null) {
            viewModel.checkForUpdates()
        }
    }

    @Composable
    override fun ScreenContent() {
        CheckUpdateScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
            autoDownload = autoDownload
        )
    }
}

@Composable
fun CheckUpdateScreen(
    viewModel: CheckUpdateViewModel,
    onBackClick: () -> Unit,
    autoDownload: Boolean = false
) {
    val context = LocalContext.current

    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateResult by viewModel.updateResult.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    var showInstallPermissionDialog by remember { mutableStateOf(false) }

    // From the launch popup: start downloading without another tap.
    LaunchedEffect(showUpdateDialog, autoDownload) {
        if (autoDownload && showUpdateDialog) {
            if (canInstallPackages(context)) {
                viewModel.startDownload()
            } else {
                viewModel.dismissUpdateDialog()
                showInstallPermissionDialog = true
            }
        }
    }

    // Download finished and verified: launch the system installer.
    LaunchedEffect(downloadState.status) {
        if (downloadState.status == CheckUpdateViewModel.DownloadStatus.READY) {
            val path = downloadState.filePath
            viewModel.clearDownloadState()
            if (path != null) {
                installApk(context, File(path))
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.update_check_for_update),
                onBackClick = onBackClick,
                isLoading = isLoading
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_check_update_24dp),
                title = stringResource(R.string.update_check_for_update),
                onClick = { viewModel.checkForUpdates() }
            )
            VersionInfoBlock(versionText = viewModel.versionText)
            NavigationBarsSpacer()
        }
    }

    if (showUpdateDialog && updateResult != null) {
        val result = updateResult!!
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            title = { Text(stringResource(R.string.update_new_version_found, result.latestVersion ?: "")) },
            text = {
                val scrollState = rememberScrollState()
                Text(
                    text = result.releaseNotes.orEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .verticalScrollbar(scrollState)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (canInstallPackages(context)) {
                        viewModel.startDownload()
                    } else {
                        viewModel.dismissUpdateDialog()
                        showInstallPermissionDialog = true
                    }
                }) {
                    Text(stringResource(R.string.update_now))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }

    if (showInstallPermissionDialog) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { showInstallPermissionDialog = false },
            title = { Text("Allow installs") },
            text = {
                Text(
                    "To update NexVPN from inside the app, Android needs your " +
                        "permission to install apps from NexVPN. Tap Open settings, " +
                        "turn on \"Allow from this source\", then come back and " +
                        "tap Check for update again."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showInstallPermissionDialog = false
                    openInstallPermissionSettings(context)
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = { showInstallPermissionDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }

    when (downloadState.status) {
        CheckUpdateViewModel.DownloadStatus.DOWNLOADING -> {
            AlertDialog(
            shape = RoundedCornerShape(24.dp),
                onDismissRequest = { },
                title = { Text("Downloading update") },
                text = {
                    Column {
                        LinearProgressIndicator(
                            progress = { downloadState.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${downloadState.progressPercent}%  " +
                                "(${formatMb(downloadState.downloadedBytes)} / " +
                                "${formatMb(downloadState.totalBytes)})",
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                },
                confirmButton = { },
                dismissButton = {
                    TextButton(onClick = { viewModel.cancelDownload() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
        CheckUpdateViewModel.DownloadStatus.FAILED -> {
            AlertDialog(
            shape = RoundedCornerShape(24.dp),
                onDismissRequest = { viewModel.clearDownloadState() },
                title = { Text("Update download failed") },
                text = {
                    Text(
                        (downloadState.error ?: "Something went wrong.") +
                            "\n\nYou can download the update in your browser instead."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val url = updateResult?.downloadUrl
                        viewModel.clearDownloadState()
                        url?.let { Utils.openUri(context, it) }
                    }) { Text("Open in browser") }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.clearDownloadState() }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
        else -> { }
    }
}

private fun formatMb(bytes: Long): String =
    if (bytes <= 0) "?" else String.format("%.1f MB", bytes / 1024.0 / 1024.0)

private fun canInstallPackages(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        context.packageManager.canRequestPackageInstalls()

private fun openInstallPermissionSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + context.packageName)
        )
        context.startActivity(intent)
    } catch (e: Exception) {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
        } catch (_: Exception) {
        }
    }
}

private fun installApk(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(
        context,
        context.packageName + ".cache",
        file
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
