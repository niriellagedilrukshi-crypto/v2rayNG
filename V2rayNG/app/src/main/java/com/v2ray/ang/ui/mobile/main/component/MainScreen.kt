package com.v2ray.ang.ui.mobile.main.component

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.AnnouncementManager
import com.v2ray.ang.handler.OnlineUpdateManager
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val groups = uiState.groups
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    val doubleColumnDisplay = uiState.doubleColumnDisplay
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap

    val isDarkTheme = LocalDarkTheme.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showSearch by rememberSaveable { mutableStateOf(false) }
    // Network sheet tabs: Recommended (online-update configs) | All Networks.
    // Default: Recommended when it has items, else All Networks.
    var networkTabChoice by rememberSaveable { mutableIntStateOf(-1) }
    val recommendedGuids = remember(groups, selectedGuid) {
        MmkvManager.decodeSettingsStringSet("online_update_guids")?.toSet() ?: emptySet()
    }
    val networkTab = if (networkTabChoice >= 0) networkTabChoice else if (recommendedGuids.isNotEmpty()) 0 else 1
    var showNetworkList by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showNetworkList) { showNetworkList = false }
    val selectedProfile = remember(selectedGuid, groups) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val storedPingMillis = remember(selectedGuid, groups) {
        selectedGuid?.let { MmkvManager.decodeServerAffiliationInfo(it)?.testDelayMillis } ?: 0L
    }
    // Live result of the automatic connection test below (ping).
    val liveTest = (uiState.status as? MainStatus.ConnectionTest)?.result
    val selectedPingMillis = liveTest?.delayMillis?.takeIf { it > 0 } ?: storedPingMillis
    // Auto-run one connection test shortly after connecting (and when the
    // selected config changes while connected) so Home shows the ping
    // without the user hunting for a test button.
    LaunchedEffect(isRunning, selectedGuid) {
        if (isRunning && !selectedGuid.isNullOrEmpty()) {
            delay(1500)
            onAction(MainAction.TestCurrentServer)
        }
    }
    // Filled by Online Update; shown in the Network sheet header area.
    // Recomputed whenever the group list refreshes.
    val configInfoText = remember(groups, selectedGuid) {
        val version = MmkvManager.decodeSettingsString("online_update_config_version")
        val updatedAt = MmkvManager.decodeSettingsLong("online_update_last_time", 0L)
        when {
            version.isNullOrBlank() && updatedAt <= 0L -> "Config: \u2014"
            updatedAt > 0L -> {
                val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                "Config: " + (version?.takeIf { it.isNotBlank() } ?: "\u2014") +
                    " \u00b7 Updated " + fmt.format(java.util.Date(updatedAt))
            }
            else -> "Config: $version"
        }
    }
    val hasConfigs = remember(groups, selectedGuid) {
        (groups.map { it.id } + AppConfig.DEFAULT_SUBSCRIPTION_ID).distinct()
            .any { MmkvManager.decodeServerList(it).isNotEmpty() }
    }
    // First-open guide (Sinhala + English), shown once; Dashboard Help reopens it.
    var showGuide by remember {
        mutableStateOf(!MmkvManager.decodeSettingsBool(NEX_GUIDE_SHOWN_KEY, false))
    }
    if (showGuide) {
        NexGuideDialog(onDismiss = {
            MmkvManager.encodeSettings(NEX_GUIDE_SHOWN_KEY, true)
            showGuide = false
        })
    }
    // Silent Online Update auto-check on app open (throttled inside
    // OnlineUpdateManager; applies only if the config file changed).
    LaunchedEffect(Unit) {
        delay(2000)
        val result = withContext(Dispatchers.IO) {
            OnlineUpdateManager.update(manual = false)
        }
        if (result.success && result.changed) {
            onAction(MainAction.RefreshGroups)
            mainViewModel.refreshSelectedGuid()
        }
    }
    // Announcements: check on app open (throttled inside
    // AnnouncementManager); a new announcement pops up once and
    // dismissing marks it seen. An unseen announcement found in the
    // background instead lights the bell badge on the top bar, and
    // tapping the bell re-opens it. Waits until
    // the first-open guide is dismissed.
    val context = LocalContext.current
    var announcement by remember {
        mutableStateOf<AnnouncementManager.Announcement?>(null)
    }
    var hasUnseenAnnouncement by remember {
        mutableStateOf(AnnouncementManager.hasUnseenCached())
    }
    var showAnnouncements by remember { mutableStateOf(false) }
    val refreshAnnouncementBadge = {
        hasUnseenAnnouncement = AnnouncementManager.hasUnseenCached()
    }
    // Android 13+ notification permission: asked once, after the
    // first-open guide, and never nagged again if denied. Without it
    // the popup and bell badge still work; only the system
    // notification is skipped.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(showGuide) {
        if (showGuide) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED &&
            !MmkvManager.decodeSettingsBool("announcement_notif_permission_asked", false)
        ) {
            MmkvManager.encodeSettings("announcement_notif_permission_asked", true)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(showGuide) {
        if (showGuide) return@LaunchedEffect
        delay(2500)
        val latest = withContext(Dispatchers.IO) {
            AnnouncementManager.fetchLatest(force = false)
        }
        refreshAnnouncementBadge()
        if (latest != null && AnnouncementManager.isUnseen(latest)) {
            announcement = latest
        }
    }
    // Announcement notification tap: MainActivity parks the request in
    // AnnouncementManager; show the dialog (cached copy first, fresh
    // fetch only when the cache cannot cover it).
    val pendingAnnouncementId by AnnouncementManager.pendingShowAnnouncementId
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingAnnouncementId, showGuide) {
        val requestedId = pendingAnnouncementId ?: return@LaunchedEffect
        if (showGuide) return@LaunchedEffect
        AnnouncementManager.consumeShowAnnouncementRequest()
        val cached = AnnouncementManager.cachedAnnouncement()
        val item = if (cached != null && cached.id >= requestedId) {
            cached
        } else {
            withContext(Dispatchers.IO) {
                AnnouncementManager.fetchLatest(force = true)
            } ?: cached
        }
        if (item != null) {
            announcement = item
        }
        refreshAnnouncementBadge()
    }
    announcement?.let { item ->
        AnnouncementDialog(
            announcement = item,
            onDismiss = {
                AnnouncementManager.markSeen(item, context)
                announcement = null
                refreshAnnouncementBadge()
            }
        )
    }
    if (showAnnouncements) {
        AnnouncementsDialog(
            onDismiss = { showAnnouncements = false },
            onAnnouncementSeen = refreshAnnouncementBadge
        )
    }
    val searchQuery = uiState.searchQuery
    var showOnlineUpdateInfo by remember { mutableStateOf(false) }
    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showDelInvalidConfirm by remember { mutableStateOf(false) }
    var showSubscriptionUpdateDialog by remember { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable(stateSaver = ServerDeleteTarget.Saver) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }

    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { groups.size.coerceAtLeast(1) }
    )

    LaunchedEffect(groups, uiState.selectedGroupId) {
        if (groups.isEmpty()) return@LaunchedEffect
        val selectedIndex = groups.indexOfFirst { it.id == uiState.selectedGroupId }
            .takeIf { it >= 0 } ?: 0
        if (!pagerState.isScrollInProgress && pagerState.settledPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    val latestGroups by rememberUpdatedState(groups)

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val currentGroups = latestGroups
                if (page in currentGroups.indices) {
                    onAction(MainAction.SelectGroup(currentGroups[page].id))
                }
            }
    }

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = { showDelAllConfirm = false },
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.RemoveAllServers) },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = { showDelDuplicateConfirm = false },
        onConfirmDelDuplicate = { showDelDuplicateConfirm = false; onAction(MainAction.RemoveDuplicateServers) },
        showDelInvalidConfirm = showDelInvalidConfirm,
        onDismissDelInvalid = { showDelInvalidConfirm = false },
        onConfirmDelInvalid = { showDelInvalidConfirm = false; onAction(MainAction.RemoveInvalidServers) },
        showRemoveConfirm = showRemoveConfirm,
        onDismissRemove = { showRemoveConfirm = null },
        onConfirmRemove = { guid -> showRemoveConfirm = null; onAction(MainAction.RemoveServer(guid)) }
    )

    if (showOnlineUpdateInfo) {
        OnlineUpdateDialog(
            onDismiss = { showOnlineUpdateInfo = false },
            onUpdated = {
                onAction(MainAction.RefreshGroups)
                mainViewModel.refreshSelectedGuid()
            },
            onAnnouncementSeen = refreshAnnouncementBadge
        )
    }

    if (showSubscriptionUpdateDialog) {
        SubscriptionUpdateDialog(
            onLoadingStateChanged = { loading -> mainViewModel.setLoading(loading) },
            onUpdated = {
                onAction(MainAction.RefreshGroups)
                mainViewModel.refreshSelectedGuid()
            },
            onDismiss = { showSubscriptionUpdateDialog = false }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MainDrawerContent(
                drawerState = drawerState,
                onNavigate = { route ->
                    scope.launch { drawerState.close() }
                    onNavigate(route)
                },
                onAction = { action ->
                    scope.launch { drawerState.close() }
                    onAction(action)
                },
                onClearData = {
                    scope.launch { drawerState.close() }
                    showDelAllConfirm = true
                },
                onOnlineUpdated = {
                    onAction(MainAction.RefreshGroups)
                    mainViewModel.refreshSelectedGuid()
                },
                onAnnouncementSeen = refreshAnnouncementBadge
            )
        }
    ) {
        Scaffold(
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            topBar = {
                MainTopBar(
                    title = null,
                    showListActions = false,
                    onBackToHome = null,
                    isLoading = isLoading,
                    showSearch = showSearch,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { onAction(MainAction.Search(it)) },
                    onSearchClose = {
                        onAction(MainAction.Search(""))
                        showSearch = false
                    },
                    onSearchToggle = { show: Boolean -> showSearch = show },
                    onMenuClick = { scope.launch { drawerState.open() } },
                    hasUnseenAnnouncement = hasUnseenAnnouncement,
                    onAnnouncementsClick = {
                        // Unseen cached announcement opens straight away;
                        // otherwise fetch/re-read like the drawer item.
                        val cached = AnnouncementManager.cachedAnnouncement()
                        if (cached != null && AnnouncementManager.isUnseen(cached)) {
                            announcement = cached
                        } else {
                            showAnnouncements = true
                        }
                    },
                    onAction = onAction,
                    onMoreMenuAction = { action ->
                        when (action) {
                            MainMoreMenuAction.RestartService -> onAction(MainAction.RestartService)
                            MainMoreMenuAction.DeleteAll -> showDelAllConfirm = true
                            MainMoreMenuAction.DeleteDuplicate -> showDelDuplicateConfirm = true
                            MainMoreMenuAction.DeleteInvalid -> showDelInvalidConfirm = true
                            MainMoreMenuAction.ExportAll -> onAction(MainAction.ExportAll)
                            MainMoreMenuAction.LocateSelected -> onAction(MainAction.LocateSelectedServer)
                            MainMoreMenuAction.SortByTestResults -> onAction(MainAction.SortByTestResults)
                            MainMoreMenuAction.TestAll -> onAction(MainAction.TestAllServers)
                            MainMoreMenuAction.TestAllRealPing -> onAction(MainAction.TestRealAllServers)
                            MainMoreMenuAction.UpdateSubscriptions -> onAction(MainAction.UpdateSubscriptions)
                            MainMoreMenuAction.UpdateSubscriptionsMore -> showSubscriptionUpdateDialog = true
                        }
                    }
                )
            },
            floatingActionButton = {},
        ) { innerPadding ->
            val layoutDirection = LocalLayoutDirection.current

            Box(Modifier.fillMaxSize()) {
                MainHome(
                    displayText = displayText,
                    isRunning = isRunning,
                    isDarkTheme = isDarkTheme,
                    selectedName = selectedProfile?.remarks,
                    selectedProtocol = selectedProfile?.configType?.name,
                    selectedPingMillis = selectedPingMillis,
                    hasConfigs = hasConfigs,
                    hasSelectedConfig = !selectedGuid.isNullOrEmpty(),
                    onAction = onAction,
                    onOpenNetworkList = { showNetworkList = true },
                    onConfigUpdate = { showOnlineUpdateInfo = true },
                    modifier = Modifier.padding(innerPadding)
                )

                AnimatedVisibility(
                    visible = showNetworkList,
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it / 12 }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 12 })
                ) {
                    // Network list as a sheet floating over Home: Home stays
                    // visible dimmed around it, like the reference app.
                    Box(
                        Modifier
                            .fillMaxSize()
                            // Respect the scaffold padding so the sheet starts
                            // below the top bar instead of sliding under it
                            // (which clipped the Config Update button).
                            .padding(innerPadding)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { showNetworkList = false }
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .fillMaxHeight(0.96f)
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                    RoundedCornerShape(28.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { }
                                .padding(horizontal = 16.dp, vertical = 16.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Network",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { showOnlineUpdateInfo = true },
                                    enabled = !showOnlineUpdateInfo,
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    if (showOnlineUpdateInfo) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            painterResource(R.drawable.ic_cloud_download_24dp),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (showOnlineUpdateInfo) "Updating\u2026" else "Config Update",
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = { showNetworkList = false }) {
                                    Icon(painterResource(R.drawable.ic_close_24dp), contentDescription = "Close")
                                }
                            }
                            // Config version + last update, moved here from Home.
                            Text(
                                text = configInfoText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { onAction(MainAction.Search(it)) },
                                placeholder = { Text("Search network name") },
                                trailingIcon = {
                                    Icon(painterResource(R.drawable.ic_search_24dp), contentDescription = null)
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(12.dp))
                            // Segmented tabs: Recommended | All Networks
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(
                                        1.dp,
                                        Color.White.copy(alpha = 0.10f),
                                        RoundedCornerShape(50)
                                    )
                                    .padding(4.dp)
                            ) {
                                listOf("Recommended", "All Networks").forEachIndexed { index, label ->
                                    val tabSelected = networkTab == index
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (tabSelected) MaterialTheme.colorScheme.primary
                                                else Color.Transparent
                                            )
                                            .clickable { networkTabChoice = index }
                                            .padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (tabSelected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (groups.isEmpty()) {
                                Box(
                                    Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            painterResource(R.drawable.ic_globe_24dp),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            "No networks yet",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            "Tap Config Update to get configs.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    userScrollEnabled = true,
                                    beyondViewportPageCount = 1,
                                    key = { page -> groups.getOrNull(page)?.id ?: "group-page-$page" }
                                ) { page ->
                                    val group = groups.getOrNull(page) ?: return@HorizontalPager
                                    GroupPagerPage(
                                        onlyRecommended = networkTab == 0,
                                        recommendedGuids = recommendedGuids,
                                        isRunning = isRunning,
                                        groupId = group.id,
                                        mainViewModel = mainViewModel,
                                        selectedGuid = selectedGuid,
                                        locateTarget = uiState.locateTarget,
                                        doubleColumnDisplay = doubleColumnDisplay,
                                        searchQuery = searchQuery,
                                        onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                                        onShareServer = { _, _ -> },
                                        onMoreServer = { _, _ -> },
                                        onRemoveServer = removeServer,
                                        contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
