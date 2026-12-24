package com.v2ray.ang.handler

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class NexLang(val code: String) { EN("en"), SI("si") }

/**
 * NexVPN UI language: Sinhala or English only (Tharuka, 2026-12-22).
 * Persisted in MMKV under [KEY]; absence of the key means the picker
 * has not been shown yet (first open, or first open after the upgrade
 * that introduced it). [current] is Compose state so visible UI
 * recomposes immediately when the language changes; non-Compose
 * callers (notifications, managers) read [strings] at use time.
 */
object NexLanguage {
    const val KEY = "nexvpn_language"

    var current: NexLang by mutableStateOf(load())
        private set

    private fun load(): NexLang =
        if (runCatching { MmkvManager.decodeSettingsString(KEY) }.getOrNull() == NexLang.SI.code) {
            NexLang.SI
        } else {
            NexLang.EN
        }

    fun hasChosen(): Boolean =
        runCatching { MmkvManager.decodeSettingsString(KEY) }.getOrNull() != null

    fun set(lang: NexLang) {
        // Re-tapping the current language must not recreate the app.
        if (hasChosen() && load() == lang) {
            current = lang
            return
        }
        MmkvManager.encodeSettings(KEY, lang.code)
        current = lang
        // Keep Android per-app locale in sync so resource strings
        // (values-si) and system UI follow the same choice. This may
        // recreate the activity; the choice is already persisted.
        runCatching { AppLocaleManager.setApplicationLanguage(lang.code) }
    }

    /**
     * Re-read the persisted choice. The background worker runs in the
     * `:bg` process, where this object may have been initialised before
     * the user picked (or changed) the language in the main process;
     * without this, background notifications kept the stale language.
     * MMKV is multi-process, so the stored value is always current.
     */
    fun refresh() {
        val stored = load()
        if (stored != current) current = stored
    }

    val strings: NexStrings
        get() {
            refresh()
            return if (current == NexLang.SI) NexStringsSi else NexStringsEn
        }

    /**
     * Age label for a stored ping ("just now" / "5m ago" / ...), or null
     * when the measurement time is unknown (pre-Phase-3 data).
     */
    fun pingAgeText(measuredAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String? {
        if (measuredAtMillis <= 0L) return null
        val ageMinutes = ((nowMillis - measuredAtMillis) / 60_000L).coerceAtLeast(0L)
        val s = strings
        return when {
            ageMinutes < 2L -> s.pingJustNow
            ageMinutes < 60L -> s.pingMinutesAgo.format(ageMinutes)
            ageMinutes < 60L * 24L -> s.pingHoursAgo.format(ageMinutes / 60L)
            else -> s.pingDaysAgo.format(ageMinutes / (60L * 24L))
        }
    }

    /** Pick the Sinhala or English variant of an existing string pair. */
    fun pick(si: String, en: String): String {
        refresh()
        return if (current == NexLang.SI) si else en
    }
}

data class NexStrings(
    val ok: String,
    val cancel: String,
    val close: String,
    val loading: String,
    val later: String,
    val updateNow: String,
    // Home
    val duration: String,
    val connected: String,
    val disconnected: String,
    val download: String,
    val upload: String,
    val total: String,
    val tapToConnect: String,
    val tapToDisconnect: String,
    val getConfigsFirst: String,
    val selectNetworkFirst: String,
    val selectNetwork: String,
    val tapToChoose: String,
    val openNetworkList: String,
    val noNetworkSelected: String,
    val chooseNetworkFirstBody: String,
    val chooseNetwork: String,
    val noConfigsYet: String,
    val updating: String,
    val timeout: String,
    // Network sheet
    val network: String,
    val searchNetworkName: String,
    val recommended: String,
    val allNetworks: String,
    val noNetworksYet: String,
    val tapConfigUpdateToGetConfigs: String,
    val noRecommendedNetworks: String,
    val noNetworksFound: String,
    val configUpdated: String, // "Config: %s · Updated %s"
    // Dashboard / drawer
    val dashboard: String,
    val checkForUpdate: String,
    val problemReport: String,
    val help: String,
    val language: String,
    val clearData: String,
    val exit: String,
    // Dialogs / popups
    val updatingConfigs: String,
    val announcement: String,
    val announcements: String,
    val noAnnouncement: String,
    val appUpdateTitle: String,
    val appUpdateBody: String, // %d build
    val configUpdateTitle: String,
    val configUpdateBody: String, // %d version
    // Guide / tour / help chrome
    val welcome: String,
    val guideStep1: String,
    val guideStep2: String,
    val guideStep3: String,
    val start: String,
    val replayTour: String,
    val havingProblem: String,
    val next: String,
    val done: String,
    val skip: String,
    val back: String,
    val playProtectNote: String,
    val runConfigUpdate: String,
    val checkUpdateAction: String,
    // Check update screen
    val newVersionFound: String, // %s
    val alreadyLatest: String,
    val allowInstalls: String,
    val allowInstallsBody: String,
    val openSettings: String,
    val downloadingUpdate: String,
    val downloadFailedTitle: String,
    val somethingWrong: String,
    val browserInstead: String,
    val openInBrowser: String,
    // Errors / toasts / notifications
    val connectionFailed: String,
    val connectedNoInternet: String,
    val vpnPermissionNeeded: String,
    val serviceStarted: String,
    val success: String,
    val failure: String,
    val testFailedDetail: String,
    val configCheckInternet: String,
    val configTryLater: String,
    val configListInvalid: String,
    val configsUpdated: String, // %d
    val configsPartial: String, // %1$d imported, %2$d total, %3$d invalid
    val configUpdateFailed: String, // %s reason appended after
    val notifConfigTitle: String,
    val notifConfigBody: String, // %d
    val notifAppTitle: String,
    val notifAppBody: String, // %d
    val updatesChannel: String,
    val announcementsChannel: String,
    val restartService: String,
    val deleteAllConfirm: String,
    val deleteDuplicateConfirm: String,
    val deleteInvalidConfirm: String,
    val deleteProfileConfirm: String,
    val configUpdate: String,
    val clearDataDone: String, // %d configs removed
    val exitConfirmTitle: String,
    val exitConfirmBody: String,
    val updateNotesGeneric: String,
    val logEmpty: String,
    val pingJustNow: String,
    val pingMinutesAgo: String, // %d
    val pingHoursAgo: String, // %d
    val pingDaysAgo: String, // %d
    val connecting: String = "Connecting\u2026",
    val disconnecting: String = "Disconnecting\u2026",
    val noPingYet: String = "No ping yet",
    val laterTomorrow: String = "Later (tomorrow)",
    val clearSearch: String = "Clear search",
    val newAnnouncement: String = "New announcement",
    val dragToClose: String = "Drag down to close"
)

private val NexStringsEn = NexStrings(
    ok = "OK",
    cancel = "Cancel",
    close = "Close",
    loading = "Loading…",
    later = "Later",
    updateNow = "Update now",
    duration = "DURATION",
    connected = "Connected",
    disconnected = "Disconnected",
    download = "Download",
    upload = "Upload",
    total = "Total",
    tapToConnect = "Tap to connect",
    tapToDisconnect = "Tap to disconnect",
    getConfigsFirst = "Get configs first",
    selectNetworkFirst = "Select a network first",
    selectNetwork = "Select a network",
    tapToChoose = "Tap to choose",
    openNetworkList = "Open network list",
    noNetworkSelected = "No network selected",
    chooseNetworkFirstBody = "Choose a network first, then tap the power button.",
    chooseNetwork = "Choose network",
    noConfigsYet = "No configs yet. Tap Config Update to get configs.",
    updating = "Updating…",
    timeout = "timeout",
    network = "Network",
    searchNetworkName = "Search network name",
    recommended = "Recommended",
    allNetworks = "All Networks",
    noNetworksYet = "No networks yet",
    tapConfigUpdateToGetConfigs = "Tap Config Update to get configs.",
    noRecommendedNetworks = "No recommended networks yet. Tap Config Update.",
    noNetworksFound = "No networks found",
    configUpdated = "Config: %s · Updated %s",
    dashboard = "Dashboard",
    checkForUpdate = "Check for update",
    problemReport = "Problem report",
    help = "Help",
    language = "Language",
    clearData = "Clear Data",
    exit = "Exit",
    updatingConfigs = "Updating configs…",
    announcement = "Announcement",
    announcements = "Announcements",
    noAnnouncement = "No announcement right now.",
    appUpdateTitle = "New app update available",
    appUpdateBody = "NexVPN Build %d is available. Update now?",
    configUpdateTitle = "New config update available",
    configUpdateBody = "Config v%d is available. Update to get the latest configs.",
    welcome = "Welcome to NexVPN",
    guideStep1 = "Tap Config Update in the Dashboard (menu) or the network list to get configs",
    guideStep2 = "Choose a network",
    guideStep3 = "Tap the power button to connect",
    start = "Start",
    replayTour = "Replay tour",
    havingProblem = "Having a problem?",
    next = "Next",
    done = "Done",
    skip = "Skip",
    back = "Back",
    playProtectNote = "Updating while connected is fine: the download needs internet, " +
        "the VPN may disconnect for a moment during install, then reconnect after - " +
        "your configs stay. If Google Play Protect says 'App scan recommended', " +
        "that is normal for apps outside Play Store - tap 'Install without scanning'.",
    runConfigUpdate = "Run Config Update",
    checkUpdateAction = "Check for update",
    newVersionFound = "New version found: %s",
    alreadyLatest = "Already on the latest version",
    allowInstalls = "Allow installs",
    allowInstallsBody = "To update NexVPN from inside the app, Android needs your " +
        "permission to install apps from NexVPN. Tap Open settings, " +
        "turn on \"Allow from this source\", then come back and " +
        "tap Check for update again.",
    openSettings = "Open settings",
    downloadingUpdate = "Downloading update",
    downloadFailedTitle = "Update download failed",
    somethingWrong = "Something went wrong.",
    browserInstead = "You can download the update in your browser instead.",
    openInBrowser = "Open in browser",
    connectionFailed = "Connection failed. Try another network or check your internet.",
    connectedNoInternet = "Connected, but no internet yet. Try Config Update, then reconnect - or choose another network.",
    vpnPermissionNeeded = "Open NexVPN and allow the VPN permission to connect.",
    serviceStarted = "Connected",
    success = "Success",
    failure = "Failure",
    testFailedDetail = "failed",
    configCheckInternet = "Check your internet connection and try again.",
    configTryLater = "Please try again in a little while.",
    configListInvalid = "The config list was not valid. Try again later.",
    configsUpdated = "Updated %d config(s).",
    configsPartial = "%1\$d of %2\$d config(s) imported; %3\$d invalid line(s) were skipped.",
    configUpdateFailed = "Update failed. Existing configs were kept.",
    notifConfigTitle = "New config update",
    notifConfigBody = "Config v%d is available. Tap to update.",
    notifAppTitle = "New app update",
    notifAppBody = "NexVPN Build %d is available. Tap to update.",
    updatesChannel = "Updates",
    announcementsChannel = "Announcements",
    restartService = "Restart",
    deleteAllConfirm = "Delete all configs and groups? You can get configs back with Config Update.",
    deleteDuplicateConfirm = "Delete duplicate configs currently shown?",
    deleteInvalidConfirm = "Please test the configs first. Delete invalid configs currently shown?",
    deleteProfileConfirm = "Delete this config?",
    configUpdate = "Config Update",
    clearDataDone = "Data cleared. %d config(s) removed.",
    exitConfirmTitle = "Exit NexVPN?",
    exitConfirmBody = "You are connected. Exiting will disconnect the VPN.",
    updateNotesGeneric = "A new NexVPN version is ready. Tap Update now to install it - your configs stay.",
    logEmpty = "No log yet. Use the app, then open the problem report again.",
    pingJustNow = "just now",
    pingMinutesAgo = "%dm ago",
    pingHoursAgo = "%dh ago",
    pingDaysAgo = "%dd ago"
)

private val NexStringsSi = NexStrings(
    ok = "හරි",
    cancel = "අවලංගු කරන්න",
    close = "වහන්න",
    loading = "පූරණය වෙනවා…",
    later = "පස්සේ",
    updateNow = "දැන් update කරන්න",
    duration = "කාලය",
    connected = "Connect වෙලා",
    disconnected = "Disconnect වෙලා",
    download = "Download",
    upload = "Upload",
    total = "එකතුව",
    tapToConnect = "Connect වෙන්න ඔබන්න",
    tapToDisconnect = "Disconnect වෙන්න ඔබන්න",
    getConfigsFirst = "මුලින් config ගන්න",
    selectNetworkFirst = "මුලින් network එකක් තෝරන්න",
    selectNetwork = "Network එකක් තෝරන්න",
    tapToChoose = "තෝරන්න ඔබන්න",
    openNetworkList = "Network list එක අරින්න",
    noNetworkSelected = "Network එකක් තෝරලා නැහැ",
    chooseNetworkFirstBody = "මුලින් network එකක් තෝරන්න. ඊට පස්සේ power button එක ඔබන්න.",
    chooseNetwork = "Network එක තෝරන්න",
    noConfigsYet = "Config නැහැ. Config Update ඔබලා config ගන්න.",
    updating = "Update වෙනවා…",
    timeout = "timeout",
    network = "Network",
    searchNetworkName = "Network නම හොයන්න",
    recommended = "නිර්දේශිත",
    allNetworks = "සියලුම network",
    noNetworksYet = "තවම network නැහැ",
    tapConfigUpdateToGetConfigs = "Config ගන්න Config Update ඔබන්න.",
    noRecommendedNetworks = "තවම නිර්දේශිත network නැහැ. Config Update ඔබන්න.",
    noNetworksFound = "Network හමු වුණේ නැහැ",
    configUpdated = "Config: %s · Update කළේ %s",
    dashboard = "Dashboard",
    checkForUpdate = "Update තියේද බලන්න",
    problemReport = "ගැටලු වාර්තාව",
    help = "උපදෙස්",
    language = "භාෂාව",
    clearData = "Data මකන්න",
    exit = "ඉවත් වෙන්න",
    updatingConfigs = "Config update වෙනවා…",
    announcement = "නිවේදනය",
    announcements = "නිවේදන",
    noAnnouncement = "දැනට නිවේදනයක් නැහැ.",
    appUpdateTitle = "අලුත් app update එකක් තියෙනවා",
    appUpdateBody = "NexVPN Build %d එක දැන් තියෙනවා. Update කරන්න කැමතිද?",
    configUpdateTitle = "අලුත් config update එකක් තියෙනවා",
    configUpdateBody = "Config v%d එක දැන් තියෙනවා. Update කළාම අලුත්ම config ටික එනවා.",
    welcome = "NexVPN වෙත සාදරයෙන් පිළිගන්නවා",
    guideStep1 = "Dashboard (menu) එකේ හරි network list එකේ හරි Config Update ඔබලා config ගන්න",
    guideStep2 = "Network එකක් තෝරන්න",
    guideStep3 = "Power button එක ඔබලා connect වෙන්න",
    start = "පටන් ගන්න",
    replayTour = "App එක පෙන්නන tour එක ආයෙ බලන්න",
    havingProblem = "ප්‍රශ්නයක් තියෙනවද?",
    next = "ඊළඟ",
    done = "හරි",
    skip = "මඟ හරින්න",
    back = "ආපසු",
    playProtectNote = "Connect වෙලා ඉද්දිම update කරන්න පුළුවන්: download කරන්න internet ඕනේ, " +
        "install වෙනකොට VPN එක මොහොතකට disconnect වෙන්න පුළුවන්, ඉවර වුණාම ආයෙ connect වෙන්න - " +
        "config ටික එහෙමම තියෙනවා. 'App scan recommended' කියලා ආවොත්, ඒක Play Store එකෙන් " +
        "පිට app වලට සාමාන්‍ය දෙයක් - 'Install without scanning' ඔබන්න.",
    runConfigUpdate = "Config Update කරන්න",
    checkUpdateAction = "Update තියේද බලන්න",
    newVersionFound = "අලුත් version එකක් තියෙනවා: %s",
    alreadyLatest = "දැනටමත් අලුත්ම version එකේ ඉන්නේ",
    allowInstalls = "Install කරන්න අවසර දෙන්න",
    allowInstallsBody = "App එක ඇතුළෙන්ම NexVPN update කරන්න, NexVPN එකෙන් app install " +
        "කරන්න Android එකට ඔබේ අවසරය ඕනේ. Settings අරින්න ඔබලා, " +
        "\"Allow from this source\" on කරලා, ආපහු ඇවිත් update තියේද ආයෙ බලන්න.",
    openSettings = "Settings අරින්න",
    downloadingUpdate = "Update එක download වෙනවා",
    downloadFailedTitle = "Update එක download වුණේ නැහැ",
    somethingWrong = "මොකක් හරි අවුලක් වුණා.",
    browserInstead = "ඒ වෙනුවට browser එකෙන් update එක download කරන්න පුළුවන්.",
    openInBrowser = "Browser එකේ අරින්න",
    connectionFailed = "Connect වෙන්න බැරි වුණා. වෙන network එකක් තෝරන්න, නැත්නම් internet එක බලන්න.",
    connectedNoInternet = "Connect වෙලා, ඒත් internet නැහැ. Config Update කරලා ආයෙ connect වෙන්න - නැත්නම් වෙන network එකක් තෝරන්න.",
    vpnPermissionNeeded = "Connect වෙන්න NexVPN ඇරලා VPN permission එක දෙන්න.",
    serviceStarted = "Connect වුණා",
    success = "සාර්ථකයි",
    failure = "අසාර්ථකයි",
    testFailedDetail = "හරි ගියේ නැහැ",
    configCheckInternet = "Internet connection එක බලලා ආයෙත් try කරන්න.",
    configTryLater = "ටිකකින් ආයෙත් try කරන්න.",
    configListInvalid = "Config list එක හරි නැහැ. ටිකකින් ආයෙත් try කරන්න.",
    configsUpdated = "Config %dක් update වුණා.",
    configsPartial = "Config %2\$dන් %1\$dක් import වුණා; වැරදි line %3\$dක් skip වුණා.",
    configUpdateFailed = "Update එක හරි ගියේ නැහැ. තිබුණු config එහෙමම තියෙනවා.",
    notifConfigTitle = "අලුත් config update එකක් තියෙනවා",
    notifConfigBody = "Config v%d එක දැන් තියෙනවා. Update කරන්න ඔබන්න.",
    notifAppTitle = "අලුත් app update එකක් තියෙනවා",
    notifAppBody = "NexVPN Build %d එක දැන් තියෙනවා. Update කරන්න ඔබන්න.",
    updatesChannel = "යාවත්කාලීන",
    announcementsChannel = "නිවේදන",
    restartService = "ආයෙ පටන් ගන්න",
    deleteAllConfirm = "Config සහ group ඔක්කොම මකන්නද? Config Update එකෙන් config ආයෙ ගන්න පුළුවන්.",
    deleteDuplicateConfirm = "දැන් පේන duplicate config මකන්නද?",
    deleteInvalidConfirm = "මුලින් config test කරන්න. දැන් පේන invalid config මකන්නද?",
    deleteProfileConfirm = "මේ config එක මකන්නද?",
    configUpdate = "Config Update",
    clearDataDone = "Data මැකුණා. Config %dක් අයින් වුණා.",
    exitConfirmTitle = "NexVPN එකෙන් ඉවත් වෙන්නද?",
    exitConfirmBody = "ඔබ connect වෙලා ඉන්නේ. ඉවත් වුණොත් VPN එක disconnect වෙනවා.",
    updateNotesGeneric = "අලුත් NexVPN version එකක් ලෑස්තියි. Install කරන්න දැන් update කරන්න ඔබන්න - config ටික එහෙමම තියෙනවා.",
    logEmpty = "තවම log එකක් නැහැ. App එක පාවිච්චි කරලා ආයෙ ගැටලු වාර්තාව අරින්න.",
    pingJustNow = "දැන්",
    pingMinutesAgo = "මිනිත්තු %dකට කලින්",
    pingHoursAgo = "පැය %dකට කලින්",
    pingDaysAgo = "දින %dකට කලින්",
    connecting = "Connect වෙනවා\u2026",
    disconnecting = "Disconnect වෙනවා\u2026",
    noPingYet = "Ping එක තවම නැහැ",
    laterTomorrow = "පස්සේ (හෙට)",
    clearSearch = "Search එක මකන්න",
    newAnnouncement = "අලුත් නිවේදනයක් තියෙනවා",
    dragToClose = "වහන්න පහළට අදින්න"
)
