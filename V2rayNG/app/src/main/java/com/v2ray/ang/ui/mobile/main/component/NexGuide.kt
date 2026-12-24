package com.v2ray.ang.ui.mobile.main.component

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.handler.NexLang
import com.v2ray.ang.handler.NexLanguage
import com.v2ray.ang.ui.mobile.compose.nexTeal
import kotlin.math.roundToInt

/** Light text on the dark-teal cards (default content color is dark). */
private val nexTextPrimary = Color(0xFFF2F7F6)
private val nexTextSecondary = Color(0xFFC4D8D4)

/** MMKV flag: first-open guide has been shown. */
const val NEX_GUIDE_SHOWN_KEY = "nexvpn_guide_shown"

/** MMKV flag: spotlight tour v1 has been shown (once, incl. after upgrade). */
const val NEX_TOUR_SHOWN_KEY = "nexvpn_tour_v1_shown"

/** Tour target keys; MainScreen registers real on-screen bounds per key. */
object NexTourTarget {
    const val POWER = "power"
    const val NETWORK = "network"
    const val CONFIG_UPDATE = "config_update"
    const val BELL = "bell"
    const val MENU = "menu"
}

private data class TourStep(
    val target: String,
    val titleEn: String,
    val titleSi: String,
    val bodyEn: String,
    val bodySi: String
)

private val tourSteps = listOf(
    TourStep(
        NexTourTarget.POWER,
        "Connect / disconnect",
        "Connect / disconnect කරන්න",
        "Tap the power button to connect. Tap it again to disconnect.",
        "Connect වෙන්න power button එක ඔබන්න. Disconnect වෙන්න ආයෙත් ඒකම ඔබන්න."
    ),
    TourStep(
        NexTourTarget.NETWORK,
        "Choose a network",
        "Network එක තෝරන්න",
        "Tap here to open the network list and choose a config. " +
            "The ping shows how fast it is - lower is better.",
        "Network list එක අරින්න මෙතන ඔබලා config එකක් තෝරන්න. " +
            "Ping එක අඩු නම් speed එක හොඳයි."
    ),
    TourStep(
        NexTourTarget.CONFIG_UPDATE,
        "Get new configs",
        "අලුත් config ගන්න",
        "Tap Config Update inside the network list to download the latest configs.",
        "අලුත්ම config ගන්න network list එක ඇතුලේ තියෙන Config Update එක ඔබන්න."
    ),
    TourStep(
        NexTourTarget.BELL,
        "Announcements",
        "නිවේදන",
        "Important news appears here. A dot means there is a new " +
            "announcement you have not seen yet.",
        "වැදගත් නිවේදන මෙතනින් බලන්න පුළුවන්. තිතක් තියෙනවා නම් " +
            "අලුත් නිවේදනයක් තියෙනවා."
    ),
    TourStep(
        NexTourTarget.MENU,
        "Dashboard",
        "Dashboard එක",
        "Open the dashboard for Config Update, Check for update, Help, Language and Exit.",
        "Config Update, update බලන එක, උපදෙස්, භාෂාව සහ ඉවත් වීම තියෙන්නේ " +
            "dashboard එකේ. ඒක අරින්න මෙතන ඔබන්න."
    )
)

val NEX_TOUR_STEP_COUNT: Int get() = tourSteps.size

/** Index of the Config Update step (MainScreen opens the sheet for it). */
val NEX_TOUR_CONFIG_STEP: Int
    get() = tourSteps.indexOfFirst { it.target == NexTourTarget.CONFIG_UPDATE }

/**
 * Spotlight tour: dims the whole screen, cuts a clear hole around one
 * real feature at a time and explains it in Sinhala + English.
 * Touches are consumed so the tour never triggers connect etc.
 */
@Composable
fun NexSpotlightTour(
    step: Int,
    targets: Map<String, Rect>,
    onStepChange: (Int) -> Unit,
    onFinish: () -> Unit
) {
    val current = tourSteps.getOrNull(step) ?: return
    var origin by remember { mutableStateOf(Offset.Zero) }
    BackHandler {
        if (step > 0) onStepChange(step - 1) else onFinish()
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
    ) {
        val density = LocalDensity.current
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()
        val pad = with(density) { 8.dp.toPx() }
        val rawTarget = targets[current.target]
        val hole = rawTarget?.let { r ->
            Rect(
                left = (r.left - origin.x - pad).coerceAtLeast(0f),
                top = (r.top - origin.y - pad).coerceAtLeast(0f),
                right = (r.right - origin.x + pad).coerceAtMost(maxW),
                bottom = (r.bottom - origin.y + pad).coerceAtMost(maxH)
            )
        }
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawRect(Color.Black.copy(alpha = 0.78f))
            if (hole != null && hole.width > 0f && hole.height > 0f) {
                val radius = minOf(hole.width, hole.height) / 2f
                    .coerceAtMost(with(density) { 28.dp.toPx() })
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(radius, radius),
                    blendMode = BlendMode.Clear
                )
                drawRoundRect(
                    color = nexTeal,
                    topLeft = hole.topLeft,
                    size = hole.size,
                    cornerRadius = CornerRadius(radius, radius),
                    style = Stroke(width = with(density) { 2.5.dp.toPx() })
                )
            }
        }
        // Explanation card: measured height, clamped inside the screen
        // (status/nav insets respected), scrollable when it cannot fit.
        var cardHeightPx by remember(step) { mutableIntStateOf(0) }
        val gapPx = with(density) { 16.dp.toPx() }
        val topInsetPx = WindowInsets.statusBars.getTop(density).toFloat() + gapPx
        val bottomInsetPx = WindowInsets.navigationBars.getBottom(density).toFloat() + gapPx
        val cardEstPx = if (cardHeightPx > 0) cardHeightPx.toFloat()
        else with(density) { 300.dp.toPx() }
        val maxCardY = (maxH - bottomInsetPx - cardEstPx).coerceAtLeast(topInsetPx)
        val cardY = when {
            hole == null -> maxCardY
            hole.bottom + gapPx + cardEstPx <= maxH - bottomInsetPx -> hole.bottom + gapPx
            else -> hole.top - gapPx - cardEstPx
        }.coerceIn(topInsetPx, maxCardY)
        val tourScroll = rememberScrollState()
        Column(
            Modifier
                .offset { IntOffset(0, cardY.roundToInt()) }
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .onSizeChanged { cardHeightPx = it.height }
                .heightIn(
                    max = with(density) {
                        (maxH - topInsetPx - bottomInsetPx).coerceAtLeast(0f).toDp()
                    }
                )
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, nexTeal.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                .verticalScroll(tourScroll)
                .verticalScrollbar(tourScroll)
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                tourSteps.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(if (i == step) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == step) nexTeal
                                else nexTextSecondary.copy(alpha = 0.4f)
                            )
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${step + 1} / ${tourSteps.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = nexTextSecondary
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                NexLanguage.pick(current.titleSi, current.titleEn),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = nexTextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                NexLanguage.pick(current.bodySi, current.bodyEn),
                style = MaterialTheme.typography.bodyMedium,
                color = nexTextPrimary
            )
            Spacer(Modifier.height(14.dp))
            // Back on the left, Next/Done on the right with a minimum
            // width so it never wraps or squeezes; Skip stays reachable.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0) {
                    TextButton(
                        onClick = { onStepChange(step - 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(NexLanguage.strings.back, maxLines = 1, softWrap = false)
                    }
                } else {
                    TextButton(
                        onClick = onFinish,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(NexLanguage.strings.skip, maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (step >= tourSteps.lastIndex) onFinish()
                        else onStepChange(step + 1)
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexTeal,
                        contentColor = Color(0xFF00332C)
                    ),
                    modifier = Modifier.widthIn(min = 128.dp).height(52.dp)
                ) {
                    Text(
                        if (step >= tourSteps.lastIndex) NexLanguage.strings.done
                        else NexLanguage.strings.next,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (step > 0) {
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(NexLanguage.strings.skip, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * First-open guide (Sinhala + English), shown once before the tour.
 * Three steps only: Config Update, choose a network, tap power,
 * plus a short Play Protect install note.
 */
@Composable
fun NexGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        // Outside-tap/back must not permanently dismiss the guide
        // before it is completed; only Start finishes it.
        onDismissRequest = { },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        ),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                NexLanguage.strings.welcome,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = nexTextPrimary
            )
        },
        text = {
            Column {
                GuideStep(
                    number = "1",
                    text = NexLanguage.strings.guideStep1
                )
                Spacer(Modifier.height(14.dp))
                GuideStep(
                    number = "2",
                    text = NexLanguage.strings.guideStep2
                )
                Spacer(Modifier.height(14.dp))
                GuideStep(
                    number = "3",
                    text = NexLanguage.strings.guideStep3
                )
                Spacer(Modifier.height(16.dp))
                PlayProtectNote()
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = nexTeal,
                    contentColor = Color(0xFF00332C)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(NexLanguage.strings.start, fontWeight = FontWeight.Bold)
            }
        }
    )
}

private enum class HelpAction { NONE, CONFIG_UPDATE, CHECK_UPDATE }

private data class HelpProblem(
    val titleSi: String,
    val titleEn: String,
    val steps: List<Pair<String, String>>, // Sinhala to English
    val action: HelpAction,
    val actionLabel: String? = null
)

private val helpProblems = listOf(
    HelpProblem(
        titleSi = "Internet වැඩ නෑ",
        titleEn = "Internet not working",
        steps = listOf(
            "Disconnect කරලා, VPN නැතුව සාමාන්‍ය internet වැඩද බලන්න." to
                "Disconnect and check that normal internet works without the VPN.",
            "Config Update ඔබලා, ආයෙ connect වෙන්න." to
                "Tap Config Update, then reconnect.",
            "වෙන network එකක් තෝරලා බලන්න." to
                "Try a different network.",
            "Phone එක restart කරලා ආයෙ try කරන්න." to
                "Restart the phone and try again."
        ),
        action = HelpAction.CONFIG_UPDATE,
        actionLabel = null
    ),
    HelpProblem(
        titleSi = "Connect වෙන්නේ නෑ",
        titleEn = "Cannot connect",
        steps = listOf(
            "Wi-Fi / mobile data on ද, සාමාන්‍ය internet වැඩද බලන්න." to
                "Check Wi-Fi / mobile data is on and normal internet works.",
            "Network එකක් තෝරලා තියෙනවද බලන්න." to
                "Make sure a network is selected.",
            "Config Update ඔබලා, ආයෙ connect වෙන්න." to
                "Tap Config Update, then reconnect.",
            "වෙන network එකක් try කරන්න." to
                "Try a different network.",
            "App එක close කරලා ආයෙ open කරලා connect වෙන්න." to
                "Close the app, open it again and connect."
        ),
        action = HelpAction.CONFIG_UPDATE,
        actionLabel = null
    ),
    HelpProblem(
        titleSi = "Speed අඩුයි",
        titleEn = "Speed is slow",
        steps = listOf(
            "Ping එක අඩු network එකක් තෝරන්න (teal පාට ping හොඳයි)." to
                "Choose a network with low ping (teal ping is good).",
            "Disconnect කරලා ආයෙ connect වෙන්න." to
                "Disconnect and connect again.",
            "Wi-Fi / data signal හොඳ තැනකට යන්න." to
                "Move somewhere with better Wi-Fi / data signal.",
            "Config Update කරලා අලුත් config ගන්න." to
                "Run Config Update to get fresh configs."
        ),
        action = HelpAction.CONFIG_UPDATE,
        actionLabel = null
    ),
    HelpProblem(
        titleSi = "App update / Play Protect",
        titleEn = "App update / Play Protect",
        steps = listOf(
            "Connect වෙලා ඉද්දිම update කරන්න පුළුවන්. Download කරන්න internet ඕනේ; install වෙනකොට VPN එක මොහොතකට disconnect වෙන්න පුළුවන්, ඉවර වුණාම ආයෙ connect වෙන්න. Config ටික එහෙමම තියෙනවා." to
                "Updating while connected is fine. The download needs internet; the VPN may disconnect for a moment during install, then reconnect after. Your configs stay.",
            "'App scan recommended' කියලා ආවොත් 'Install without scanning' ඔබන්න. " +
                "Play Store එකෙන් පිට app වලට ඒක සාමාන්‍ය දෙයක්." to
                "If 'App scan recommended' appears, tap 'Install without scanning'. " +
                "That is normal for apps outside the Play Store.",
            "Check for update එකෙන් අලුත්ම build එක ගන්න." to
                "Use Check for update to get the latest build."
        ),
        action = HelpAction.CHECK_UPDATE,
        actionLabel = null
    ),
    HelpProblem(
        titleSi = "Config නැහැ",
        titleEn = "No configs",
        steps = listOf(
            "Config Update ඔබන්න. Config ටික download වෙනවා." to
                "Tap Config Update. The configs will download.",
            "Internet වැඩද බලන්න. Config Update එකට internet ඕනේ." to
                "Check internet works - Config Update needs internet.",
            "Network list එක ඇරලා config ඇවිත්ද බලන්න." to
                "Open the network list and check the configs arrived."
        ),
        action = HelpAction.CONFIG_UPDATE,
        actionLabel = null
    )
)

/**
 * Help (Dashboard): quick steps, spotlight-tour replay and a
 * troubleshooting wizard - pick a problem, follow the steps, and use
 * the in-app action button where one exists.
 */
@Composable
fun NexHelpDialog(
    onDismiss: () -> Unit,
    onReplayTour: () -> Unit,
    onConfigUpdate: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    var openProblem by remember { mutableIntStateOf(-1) }
    val helpScroll = rememberScrollState()
    LaunchedEffect(openProblem) {
        if (openProblem >= 0) {
            // Bring the expanded problem into view.
            helpScroll.animateScrollTo(helpScroll.maxValue)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                NexLanguage.strings.help,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = nexTextPrimary
            )
        },
        text = {
            Column(
                Modifier
                    .heightIn(max = 540.dp)
                    .verticalScroll(helpScroll)
                    .verticalScrollbar(helpScroll)
            ) {
                GuideStep(
                    number = "1",
                    text = NexLanguage.strings.guideStep1
                )
                Spacer(Modifier.height(12.dp))
                GuideStep(
                    number = "2",
                    text = NexLanguage.strings.guideStep2
                )
                Spacer(Modifier.height(12.dp))
                GuideStep(
                    number = "3",
                    text = NexLanguage.strings.guideStep3
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onReplayTour,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexTeal,
                        contentColor = Color(0xFF00332C)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        NexLanguage.strings.replayTour,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    NexLanguage.strings.havingProblem,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = nexTextPrimary
                )
                Spacer(Modifier.height(8.dp))
                helpProblems.forEachIndexed { index, problem ->
                    val open = openProblem == index
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(nexTeal.copy(alpha = if (open) 0.14f else 0.07f))
                            .border(
                                1.dp,
                                nexTeal.copy(alpha = if (open) 0.5f else 0.22f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        // Only the header toggles; tapping the steps or
                        // the action button must not collapse the card.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { openProblem = if (open) -1 else index }
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    NexLanguage.pick(problem.titleSi, problem.titleEn),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = nexTextPrimary
                                )
                            }
                            Text(
                                if (open) "−" else "+",
                                style = MaterialTheme.typography.titleLarge,
                                color = nexTeal,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (open) {
                            Spacer(Modifier.height(10.dp))
                            problem.steps.forEachIndexed { i, (si, en) ->
                                Row {
                                    Text(
                                        "${i + 1}.",
                                        fontWeight = FontWeight.Bold,
                                        color = nexTeal
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        NexLanguage.pick(si, en),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = nexTextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (problem.action != HelpAction.NONE) {
                                Button(
                                    onClick = {
                                        when (problem.action) {
                                            HelpAction.CONFIG_UPDATE -> onConfigUpdate()
                                            HelpAction.CHECK_UPDATE -> onCheckUpdate()
                                            HelpAction.NONE -> Unit
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = nexTeal,
                                        contentColor = Color(0xFF00332C)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (problem.action == HelpAction.CHECK_UPDATE) {
                                            NexLanguage.strings.checkUpdateAction
                                        } else {
                                            NexLanguage.strings.runConfigUpdate
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                // Play Protect note lives in the wizard problem above
                // (and the first-open guide) - not repeated here.
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(NexLanguage.strings.close)
            }
        }
    )
}

@Composable
private fun PlayProtectNote() {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(nexTeal.copy(alpha = 0.10f))
            .padding(12.dp)
    ) {
        Text(
            NexLanguage.strings.playProtectNote,
            style = MaterialTheme.typography.bodySmall,
            color = nexTextPrimary
        )
    }
}

@Composable
private fun GuideStep(number: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(nexTeal.copy(alpha = 0.18f)),
            Alignment.Center
        ) {
            Text(number, fontWeight = FontWeight.Bold, color = nexTeal)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = nexTextPrimary,
            modifier = Modifier.weight(1f).padding(end = 4.dp)
        )
    }
}

/**
 * Language picker: shown once on first open (and once after the
 * upgrade that introduced it), and again from Dashboard > Language.
 * Option labels stay in their own language so either user can read them.
 */
@Composable
fun NexLanguagePickerDialog(
    onPicked: (NexLang) -> Unit,
    firstOpen: Boolean = true,
    onClose: () -> Unit = {}
) {
    val hasChosen = NexLanguage.hasChosen()
    AlertDialog(
        onDismissRequest = { if (!firstOpen) onClose() },
        properties = DialogProperties(
            dismissOnBackPress = !firstOpen,
            dismissOnClickOutside = !firstOpen
        ),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(
                    "භාෂාව තෝරන්න",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = nexTextPrimary
                )
                Text(
                    "Choose your language",
                    style = MaterialTheme.typography.bodyMedium,
                    color = nexTextSecondary
                )
            }
        },
        text = {
            Column {
                listOf(
                    NexLang.SI to "සිංහල",
                    NexLang.EN to "English"
                ).forEach { (lang, label) ->
                    val isCurrent = hasChosen && NexLanguage.current == lang
                    Button(
                        onClick = { onPicked(lang) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            // Neither option is pre-highlighted before
                            // the first choice.
                            containerColor = if (isCurrent) {
                                nexTeal
                            } else {
                                nexTeal.copy(alpha = 0.18f)
                            },
                            contentColor = if (isCurrent) {
                                Color(0xFF00332C)
                            } else {
                                nexTextPrimary
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().height(54.dp)
                    ) {
                        Text(
                            if (isCurrent) "\u2713 $label" else label,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        },
        confirmButton = { },
        dismissButton = if (!firstOpen) {
            {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(NexLanguage.strings.close, maxLines = 1, softWrap = false)
                }
            }
        } else null
    )
}
