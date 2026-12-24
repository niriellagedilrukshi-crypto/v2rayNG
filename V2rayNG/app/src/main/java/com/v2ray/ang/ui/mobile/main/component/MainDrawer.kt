package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.handler.AnnouncementManager
import com.v2ray.ang.handler.NexLang
import com.v2ray.ang.handler.NexLanguage
import com.v2ray.ang.handler.OnlineUpdateManager
import com.v2ray.ang.handler.UpdateNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.v2ray.ang.ui.mobile.compose.AppDivider
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.ui.mobile.compose.nexBlue
import com.v2ray.ang.ui.mobile.compose.nexGlass
import com.v2ray.ang.ui.mobile.compose.nexGlassBorder
import com.v2ray.ang.ui.mobile.compose.nexTeal
import com.v2ray.ang.ui.mobile.main.MainAction

enum class MainDestination(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Subscriptions(R.drawable.ic_subscriptions_24dp, R.string.title_sub_setting),
    PerAppProxy(R.drawable.ic_per_apps_24dp, R.string.per_app_proxy_settings),
    Routing(R.drawable.ic_routing_24dp, R.string.routing_settings_title),
    UserAssets(R.drawable.ic_file_24dp, R.string.title_user_asset_setting),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
    Promotion(R.drawable.ic_promotion_24dp, R.string.title_pref_promotion),
    Logcat(R.drawable.ic_logcat_24dp, R.string.title_logcat),
    CheckUpdate(R.drawable.ic_check_update_24dp, R.string.update_check_for_update),
    BackupRestore(R.drawable.ic_restore_24dp, R.string.title_configuration_backup_restore),
    About(R.drawable.ic_about_24dp, R.string.title_about)
}

// Dashboard shows only these destinations; the rest of MainDestination is
// kept in code but hidden from users (7NET-style cleanup).
internal val drawerItems = listOf(
    MainDestination.CheckUpdate,
    MainDestination.Logcat
)

@Composable
fun MainDrawerContent(
    drawerState: DrawerState,
    onNavigate: (MainDestination) -> Unit,
    onAction: (MainAction) -> Unit = {},
    onClearData: () -> Unit = {},
    onOnlineUpdated: () -> Unit = {},
    onAnnouncementSeen: () -> Unit = {},
    onReplayTour: () -> Unit = {}
) {
    val drawerScrollState = rememberScrollState()
    var showOnlineUpdateInfo by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }
    if (showGuide) {
        NexHelpDialog(
            onDismiss = { showGuide = false },
            onReplayTour = {
                showGuide = false
                onReplayTour()
            },
            onConfigUpdate = {
                showGuide = false
                showOnlineUpdateInfo = true
            },
            onCheckUpdate = {
                showGuide = false
                onNavigate(MainDestination.CheckUpdate)
            }
        )
    }

    if (showLanguagePicker) {
        NexLanguagePickerDialog(
            onPicked = { lang ->
                showLanguagePicker = false
                if (lang != NexLanguage.current) NexLanguage.set(lang)
            },
            firstOpen = false,
            onClose = { showLanguagePicker = false }
        )
    }

    if (showOnlineUpdateInfo) {
        OnlineUpdateDialog(
            onDismiss = { showOnlineUpdateInfo = false },
            onUpdated = onOnlineUpdated,
            onAnnouncementSeen = onAnnouncementSeen
        )
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(NexLanguage.strings.exitConfirmTitle) },
            text = { Text(NexLanguage.strings.exitConfirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExitConfirm = false
                        onAction(MainAction.Exit)
                    },
                    colors = androidx.compose.material3.ButtonDefaults
                        .textButtonColors(contentColor = Color(0xFFFF5252))
                ) { Text(NexLanguage.strings.exit) }
            },
            dismissButton = {
                TextButton(onClick = { showExitConfirm = false }) {
                    Text(NexLanguage.strings.cancel)
                }
            }
        )
    }

    ModalDrawerSheet(
        drawerState = drawerState,
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.85f),
        drawerContainerColor = Color(0xFF050B0A),
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(drawerScrollState)
                .verticalScrollbar(drawerScrollState)
                .padding(bottom = 16.dp)
        ) {
            // Brand header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(nexTeal.copy(alpha = 0.22f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 24.dp)
            ) {
                Column {
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(18.dp))
                            .background(nexTeal.copy(alpha = 0.16f))
                            .border(1.dp, nexTeal.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
                        Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} \u00b7 Build ${BuildConfig.BUILD_NUMBER}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = NexLanguage.strings.dashboard,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = nexTeal,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
            DashboardItem(R.drawable.ic_cloud_download_24dp, NexLanguage.strings.configUpdate) {
                showOnlineUpdateInfo = true
            }
            DashboardItem(
                MainDestination.CheckUpdate.iconRes,
                NexLanguage.strings.checkForUpdate
            ) { onNavigate(MainDestination.CheckUpdate) }
            DashboardItem(R.drawable.ic_about_24dp, NexLanguage.strings.help) {
                showGuide = true
            }
            DashboardItem(
                R.drawable.ic_globe_24dp,
                NexLanguage.strings.language,
                trailing = if (NexLanguage.current == NexLang.SI) "සිංහල" else "English"
            ) {
                showLanguagePicker = true
            }
            DashboardItem(
                MainDestination.Logcat.iconRes,
                NexLanguage.strings.problemReport
            ) { onNavigate(MainDestination.Logcat) }
            Spacer(Modifier.height(10.dp))
            AppDivider()
            Spacer(Modifier.height(10.dp))
            DashboardItem(R.drawable.ic_delete_24dp, NexLanguage.strings.clearData) {
                onClearData()
            }
            DashboardItem(R.drawable.ic_exit_24dp, NexLanguage.strings.exit) {
                // Exiting disconnects: confirm first while connected so a
                // stray tap does not drop the VPN silently.
                if (CoreServiceManager.isRunning()) {
                    showExitConfirm = true
                } else {
                    onAction(MainAction.Exit)
                }
            }
        }
    }
}

@Composable
private fun DashboardItem(
    @DrawableRes iconRes: Int,
    label: String,
    trailing: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(nexGlass)
            .border(1.dp, nexGlassBorder, RoundedCornerShape(16.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
                if (trailing != null) stateDescription = trailing
            }
            .clickable { onClick() }
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape)
                .background(nexTeal.copy(alpha = 0.15f)),
            Alignment.Center
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                tint = nexTeal,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodyMedium,
                color = nexTeal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Shared Online Update entry point: Dashboard item and the Network sheet's
// Config Update button both show this. Fetches the fixed config list baked
// into the app (OnlineUpdateManager) and replaces only online-fetched
// configs; user-imported configs are kept, failures keep everything.
@Composable
internal fun OnlineUpdateDialog(
    onDismiss: () -> Unit,
    onUpdated: () -> Unit = {},
    onAnnouncementSeen: () -> Unit = {}
) {
    val context = LocalContext.current
    var resultMessage by remember { mutableStateOf<String?>(null) }
    var announcement by remember {
        mutableStateOf<AnnouncementManager.Announcement?>(null)
    }
    var resultDismissed by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            OnlineUpdateManager.update(manual = true)
        }
        if (result.success) {
            UpdateNotifier.cancelConfig(context)
            onUpdated()
            // The config in use was replaced: reconnect onto its
            // replacement so the name on screen and the traffic agree.
            if (result.replacedRunningConfig && CoreServiceManager.isRunning()) {
                LauncherManager.restartService(context)
            }
        }
        if (cancelled) return@LaunchedEffect
        resultMessage = result.message
        // Manual Config Update also checks for a new announcement.
        val latest = withContext(Dispatchers.IO) {
            AnnouncementManager.fetchLatest(force = true)
        }
        if (!cancelled && latest != null && AnnouncementManager.isUnseen(latest)) {
            announcement = latest
        }
    }

    // Announcement is queued behind this dialog, never stacked on it.
    val pendingAnnouncement = announcement
    if (resultDismissed && pendingAnnouncement != null) {
        AnnouncementDialog(
            announcement = pendingAnnouncement,
            onOk = {
                AnnouncementManager.markSeen(pendingAnnouncement, context)
                announcement = null
                onAnnouncementSeen()
                onDismiss()
            },
            onDismiss = {
                // Outside-tap: not seen, bell keeps the badge.
                announcement = null
                onDismiss()
            }
        )
        return
    }
    if (resultDismissed) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    AlertDialog(
        onDismissRequest = {
            if (resultMessage != null) {
                if (announcement != null) resultDismissed = true else onDismiss()
            }
        },
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(NexLanguage.strings.configUpdate) },
        text = {
            val message = resultMessage
            if (message == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(NexLanguage.strings.updatingConfigs)
                }
            } else {
                Text(message)
            }
        },
        confirmButton = {
            if (resultMessage == null) {
                // Cancel actually closes; the fetch result is discarded
                // and no announcement is queued from a cancelled run.
                TextButton(onClick = {
                    cancelled = true
                    onDismiss()
                }) { Text(NexLanguage.strings.cancel) }
            } else {
                TextButton(onClick = {
                    if (announcement != null) resultDismissed = true else onDismiss()
                }) { Text(NexLanguage.strings.ok) }
            }
        }
    )
}

// Announcement popup: title + message exactly as Tharuka authored them in
// the web dashboard (Sinhala/English as written).
@Composable
internal fun AnnouncementDialog(
    announcement: AnnouncementManager.Announcement,
    onDismiss: () -> Unit,
    onOk: () -> Unit = onDismiss
) {
    AlertDialog(
        // Outside-tap/back dismisses WITHOUT marking seen (callers
        // mark seen only in onOk).
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
announcement.title.ifBlank { NexLanguage.strings.announcement }
            )
        },
        text = {
            Text(
                announcement.message,
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            )
        },
        confirmButton = {
            TextButton(onClick = onOk) { Text(NexLanguage.strings.ok) }
        }
    )
}

// Bell icon: fetch fresh and show the latest announcement
// again (cached copy when offline), or a plain message when there is none.
@Composable
internal fun AnnouncementsDialog(
    onDismiss: () -> Unit,
    onAnnouncementSeen: () -> Unit = {}
) {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(false) }
    var announcement by remember {
        mutableStateOf<AnnouncementManager.Announcement?>(null)
    }

    LaunchedEffect(Unit) {
        // Fresh fetch first; offline, fall back to the cached copy so a
        // missed announcement can still be re-read.
        announcement = withContext(Dispatchers.IO) {
            AnnouncementManager.fetchLatest(force = true)
                ?: AnnouncementManager.cachedAnnouncement()
        }
        loaded = true
    }

    val item = announcement
    if (loaded && item != null) {
        AnnouncementDialog(
            announcement = item,
            onOk = {
                AnnouncementManager.markSeen(item, context)
                onAnnouncementSeen()
                onDismiss()
            },
            onDismiss = { onDismiss() }
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (loaded) onDismiss() },
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(NexLanguage.strings.announcements) },
        text = {
            if (!loaded) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(NexLanguage.strings.loading)
                }
            } else {
Text(NexLanguage.strings.noAnnouncement)
            }
        },
        confirmButton = {
            if (!loaded) {
                TextButton(onClick = onDismiss) { Text(NexLanguage.strings.cancel) }
            } else {
                TextButton(onClick = onDismiss) { Text(NexLanguage.strings.ok) }
            }
        }
    )
}
