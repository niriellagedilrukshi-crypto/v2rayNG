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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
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
import com.v2ray.ang.handler.NexLanguage
import com.v2ray.ang.handler.AnnouncementManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.handler.OnlineUpdateManager
import com.v2ray.ang.handler.UpdateCheckerManager
import com.v2ray.ang.handler.UpdateNotifier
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
    val displayText = if (
        uiState.status is MainStatus.Connected || uiState.status is MainStatus.Disconnected
    ) "" else mainViewModel.formatStatus(uiState.status)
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
    val closeNetworkList = {
        showNetworkList = false
        onAction(MainAction.Search(""))
    }
    BackHandler(enabled = showNetworkList) { closeNetworkList() }
    val selectedProfile = remember(selectedGuid, groups) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val storedPing = remember(selectedGuid, groups) {
        selectedGuid?.let { MmkvManager.decodeServerAffiliationInfo(it) }
    }
    // Live result of the automatic connection test below (ping). A
    // failed live test replaces the stored value (shows timeout)
    // instead of leaving a stale good ping on screen.
    val liveTest = (uiState.status as? MainStatus.ConnectionTest)?.result
    val selectedPingMillis = liveTest?.delayMillis ?: storedPing?.testDelayMillis ?: 0L
    val selectedPingTimeMillis = if (liveTest != null) {
        System.currentTimeMillis()
    } else {
        storedPing?.testDelayTimeMillis ?: 0L
    }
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
                val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                NexLanguage.strings.configUpdated.format(
                    version?.takeIf { it.isNotBlank() } ?: "\u2014",
                    fmt.format(java.util.Date(updatedAt))
                )
            }
            else -> "Config: $version"
        }
    }
    val hasConfigs = remember(groups, selectedGuid) {
        (groups.map { it.id } + AppConfig.DEFAULT_SUBSCRIPTION_ID).distinct()
            .any { MmkvManager.decodeServerList(it).isNotEmpty() }
    }
    // Language picker: first open, and once after the upgrade that
    // introduced it. Everything else waits behind it.
    var showLanguagePicker by remember {
        mutableStateOf(!NexLanguage.hasChosen())
    }
    if (showLanguagePicker) {
        NexLanguagePickerDialog(onPicked = { lang ->
            showLanguagePicker = false
            NexLanguage.set(lang)
        })
    }
    // First-open guide, shown once; Dashboard Help reopens it.
    var showGuide by remember {
        mutableStateOf(!MmkvManager.decodeSettingsBool(NEX_GUIDE_SHOWN_KEY, false))
    }
    if (showGuide && !showLanguagePicker) {
        NexGuideDialog(onDismiss = {
            MmkvManager.encodeSettings(NEX_GUIDE_SHOWN_KEY, true)
            showGuide = false
        })
    }
    // Spotlight tour: shown once (including once after the upgrade that
    // introduced it, so existing users see it), replayable from Help.
    // Queued after the first-open guide; popups below wait for it too.
    var showTour by remember {
        mutableStateOf(!MmkvManager.decodeSettingsBool(NEX_TOUR_SHOWN_KEY, false))
    }
    var tourStep by rememberSaveable { mutableIntStateOf(0) }
    val tourActive = showTour && !showGuide && !showLanguagePicker
    val tourTargets = remember { mutableStateMapOf<String, Rect>() }
    val tourTarget: (String) -> Modifier = { key ->
        Modifier.onGloballyPositioned { tourTargets[key] = it.boundsInRoot() }
    }
    val finishTour = {
        MmkvManager.encodeSettings(NEX_TOUR_SHOWN_KEY, true)
        showTour = false
        tourStep = 0
        showNetworkList = false
    }
    // The Config Update step opens the real Network sheet so the actual
    // button is highlighted; other steps keep it closed.
    LaunchedEffect(tourActive, tourStep) {
        if (tourActive) {
            showNetworkList = tourStep == NEX_TOUR_CONFIG_STEP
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
    var showOnlineUpdateInfo by remember { mutableStateOf(false) }
    // Update popups, queued behind the announcement popup:
    // announcement first, then app update, then config update.
    var appUpdate by remember { mutableStateOf<CheckUpdateResult?>(null) }
    var configUpdateVersion by remember { mutableStateOf<Int?>(null) }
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
    LaunchedEffect(showGuide, showTour, showLanguagePicker) {
        if (showGuide || showTour || showLanguagePicker) return@LaunchedEffect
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
    // Launch checks, in popup priority order: announcement, then app
    // update, then config update. Each is throttled inside its manager
    // and failures are silent. Dialogs render one at a time below.
    LaunchedEffect(showGuide, showTour, showLanguagePicker) {
        if (showGuide || showTour || showLanguagePicker) return@LaunchedEffect
        delay(2500)
        val latest = withContext(Dispatchers.IO) {
            AnnouncementManager.fetchLatest(force = false)
        }
        refreshAnnouncementBadge()
        if (latest != null && AnnouncementManager.isUnseen(latest)) {
            announcement = latest
        }
        appUpdate = UpdateCheckerManager.checkForLaunchPopup()
        val configCheck = withContext(Dispatchers.IO) {
            OnlineUpdateManager.checkOnLaunch()
        }
        if (configCheck.appliedChanged) {
            onAction(MainAction.RefreshGroups)
            mainViewModel.refreshSelectedGuid()
        }
        configUpdateVersion = configCheck.availableVersion
    }
    // Update notification taps: show the matching popup (queued
    // behind any announcement by the render conditions below).
    val pendingConfigPopup by OnlineUpdateManager.pendingShowConfigPopup
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingConfigPopup, showGuide, showTour, showLanguagePicker) {
        if (!pendingConfigPopup || showGuide || showTour || showLanguagePicker) return@LaunchedEffect
        OnlineUpdateManager.consumeShowConfigPopupRequest()
        val check = withContext(Dispatchers.IO) {
            OnlineUpdateManager.checkOnLaunch(fromNotification = true)
        }
        if (check.appliedChanged) {
            onAction(MainAction.RefreshGroups)
            mainViewModel.refreshSelectedGuid()
        }
        configUpdateVersion = check.availableVersion
    }
    val pendingAppPopup by UpdateCheckerManager.pendingShowAppPopup
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingAppPopup, showGuide, showTour, showLanguagePicker) {
        if (!pendingAppPopup || showGuide || showTour || showLanguagePicker) return@LaunchedEffect
        UpdateCheckerManager.consumeShowAppPopupRequest()
        appUpdate = UpdateCheckerManager.knownUpdateResult()
            ?: UpdateCheckerManager.checkForLaunchPopup()
    }
    // Popup shown = seen: clear its system notification.
    LaunchedEffect(appUpdate) {
        if (appUpdate != null) UpdateNotifier.cancelApp(context)
    }
    LaunchedEffect(configUpdateVersion) {
        if (configUpdateVersion != null) UpdateNotifier.cancelConfig(context)
    }
    // Announcement notification tap: MainActivity parks the request in
    // AnnouncementManager; show the dialog (cached copy first, fresh
    // fetch only when the cache cannot cover it).
    val pendingAnnouncementId by AnnouncementManager.pendingShowAnnouncementId
        .collectAsStateWithLifecycle()
    LaunchedEffect(pendingAnnouncementId, showGuide, showTour, showLanguagePicker) {
        val requestedId = pendingAnnouncementId ?: return@LaunchedEffect
        if (showGuide || showTour || showLanguagePicker) return@LaunchedEffect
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
    if (!tourActive && !showLanguagePicker && !showAnnouncements &&
        !showOnlineUpdateInfo
    ) announcement?.let { item ->
        AnnouncementDialog(
            announcement = item,
            onOk = {
                AnnouncementManager.markSeen(item, context)
                announcement = null
                refreshAnnouncementBadge()
            },
            onDismiss = {
                // Outside-tap: not marked seen.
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
    // App update popup (queued behind any announcement).
    if (announcement == null && !tourActive && !showAnnouncements && !showOnlineUpdateInfo) {
        appUpdate?.let { update ->
            AlertDialog(
                onDismissRequest = {
                    UpdateCheckerManager.snoozeAppUpdate(update.latestBuild)
                    appUpdate = null
                },
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(NexLanguage.strings.appUpdateTitle)
                },
                text = {
                    Text(
                        NexLanguage.strings.appUpdateBody.format(update.latestBuild)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        appUpdate = null
                        UpdateCheckerManager.pendingAutoDownload = true
                        onNavigate(MainDestination.CheckUpdate)
                    }) { Text(NexLanguage.strings.updateNow) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        UpdateCheckerManager.snoozeAppUpdate(update.latestBuild)
                        appUpdate = null
                    }) { Text(NexLanguage.strings.laterTomorrow) }
                }
            )
        }
    }
    // Config update popup (queued behind announcement + app update).
    if (announcement == null && appUpdate == null && !tourActive && !showAnnouncements && !showOnlineUpdateInfo) {
        configUpdateVersion?.let { version ->
            AlertDialog(
                onDismissRequest = {
                    OnlineUpdateManager.snoozeConfigUpdate(version)
                    configUpdateVersion = null
                },
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(NexLanguage.strings.configUpdateTitle)
                },
                text = {
                    Text(
                        NexLanguage.strings.configUpdateBody.format(version)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        configUpdateVersion = null
                        showOnlineUpdateInfo = true
                    }) { Text(NexLanguage.strings.updateNow) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        OnlineUpdateManager.snoozeConfigUpdate(version)
                        configUpdateVersion = null
                    }) { Text(NexLanguage.strings.laterTomorrow) }
                }
            )
        }
    }
    val searchQuery = uiState.searchQuery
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
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.ClearAllData) },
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
                onAnnouncementSeen = refreshAnnouncementBadge,
                onReplayTour = {
                    scope.launch { drawerState.close() }
                    tourStep = 0
                    showTour = true
                }
            )
        }
    ) {
      Box(Modifier.fillMaxSize()) {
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
                    actionsEnabled = !showNetworkList,
                    onMenuClick = { scope.launch { drawerState.open() } },
                    menuButtonModifier = tourTarget(NexTourTarget.MENU),
                    bellButtonModifier = tourTarget(NexTourTarget.BELL),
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
                    selectedPingTimeMillis = selectedPingTimeMillis,
                    hasConfigs = hasConfigs,
                    hasSelectedConfig = !selectedGuid.isNullOrEmpty(),
                    onAction = onAction,
                    onOpenNetworkList = { showNetworkList = true },
                    onConfigUpdate = { showOnlineUpdateInfo = true },
                    modifier = Modifier.padding(innerPadding),
                    networkRowModifier = tourTarget(NexTourTarget.NETWORK),
                    powerButtonModifier = tourTarget(NexTourTarget.POWER)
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
                            .imePadding()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { closeNetworkList() }
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .widthIn(max = 560.dp)
                                .fillMaxWidth()
                                .fillMaxHeight(0.94f)
                                .padding(horizontal = 16.dp, vertical = 16.dp)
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
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            // Drag handle: drag down to dismiss the sheet.
                            var dragTotal by remember { mutableStateOf(0f) }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .semantics {
                                        contentDescription =
                                            NexLanguage.strings.dragToClose
                                    }
                                    .pointerInput(Unit) {
                                        detectVerticalDragGestures(
                                            onDragStart = { dragTotal = 0f },
                                            onDragEnd = {
                                                if (dragTotal > 120f) closeNetworkList()
                                                dragTotal = 0f
                                            },
                                            onVerticalDrag = { _, amount ->
                                                dragTotal += amount
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    Modifier
                                        .width(44.dp)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.35f))
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    NexLanguage.strings.network,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { showOnlineUpdateInfo = true },
                                    modifier = tourTarget(NexTourTarget.CONFIG_UPDATE)
                                        .heightIn(min = 48.dp),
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
                                        if (showOnlineUpdateInfo) NexLanguage.strings.updating
                                        else NexLanguage.strings.configUpdate,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        softWrap = false
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                IconButton(onClick = { closeNetworkList() }) {
                                    Icon(painterResource(R.drawable.ic_close_24dp), contentDescription = NexLanguage.strings.close)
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
                            val keyboardController = LocalSoftwareKeyboardController.current
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { onAction(MainAction.Search(it)) },
                                placeholder = {
                                    Text(
                                        NexLanguage.strings.searchNetworkName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { onAction(MainAction.Search("")) }
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_close_24dp),
                                                contentDescription =
                                                    NexLanguage.strings.clearSearch
                                            )
                                        }
                                    } else {
                                        Icon(
                                            painterResource(R.drawable.ic_search_24dp),
                                            contentDescription = null
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    imeAction = ImeAction.Search
                                ),
                                keyboardActions = KeyboardActions(
                                    onSearch = { keyboardController?.hide() }
                                ),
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
                                listOf(NexLanguage.strings.recommended, NexLanguage.strings.allNetworks).forEachIndexed { index, label ->
                                    val tabSelected = networkTab == index
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (tabSelected) MaterialTheme.colorScheme.primary
                                                else Color.Transparent
                                            )
                                            .heightIn(min = 48.dp)
                                            .clickable { networkTabChoice = index }
                                            .padding(vertical = 12.dp, horizontal = 8.dp),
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (groups.isEmpty()) {
                                Box(
                                    Modifier.weight(1f).fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 24.dp),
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
                                            NexLanguage.strings.noNetworksYet,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            if (isLoading) NexLanguage.strings.loading
                                            else NexLanguage.strings.tapConfigUpdateToGetConfigs,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                    }
                                }
                            } else {
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                                if (groups.size > 1) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        groups.indices.forEach { i ->
                                            Box(
                                                Modifier
                                                    .size(if (i == pagerState.currentPage) 9.dp else 7.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(
                                                        if (i == pagerState.currentPage) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            Color.White.copy(alpha = 0.3f)
                                                        }
                                                    )
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tourActive) {
            NexSpotlightTour(
                step = tourStep,
                targets = tourTargets,
                onStepChange = { tourStep = it },
                onFinish = finishTour
            )
        }
      }
    }
}
