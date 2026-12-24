package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.handler.NexLang
import com.v2ray.ang.handler.NexLanguage
import com.v2ray.ang.ui.mobile.compose.nexBackgroundBrush
import com.v2ray.ang.ui.mobile.compose.nexBlue
import com.v2ray.ang.ui.mobile.compose.nexGlass
import com.v2ray.ang.ui.mobile.compose.nexGlassBorder
import com.v2ray.ang.ui.mobile.compose.nexTeal
import com.v2ray.ang.ui.mobile.main.MainAction
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val nexRed = Color(0xFFFF5252)
private val nexAmber = Color(0xFFFFB300)

/**
 * NexVPN home (reference-layout redesign, own dark+teal brand): DURATION
 * timer, circular logo emblem over a faint dotted globe, compact status
 * pill, pill Network row, download/upload pill with live speed + session
 * total, and a large circular power button near the bottom. Config
 * version lives in the Network sheet, not on Home.
 */
@Composable
fun MainHome(
    displayText: String,
    isRunning: Boolean,
    isDarkTheme: Boolean,
    selectedName: String?,
    selectedProtocol: String?,
    selectedPingMillis: Long = 0L,
    selectedPingTimeMillis: Long = 0L,
    hasConfigs: Boolean = true,
    hasSelectedConfig: Boolean = true,
    onAction: (MainAction) -> Unit,
    onOpenNetworkList: () -> Unit,
    onConfigUpdate: () -> Unit = onOpenNetworkList,
    modifier: Modifier = Modifier,
    // Spotlight-tour targets (bounds reporting only, no behaviour change).
    networkRowModifier: Modifier = Modifier,
    powerButtonModifier: Modifier = Modifier
) {
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    var uploadBytes by remember { mutableLongStateOf(0L) }
    var downloadSpeed by remember { mutableLongStateOf(0L) }
    var uploadSpeed by remember { mutableLongStateOf(0L) }
    var showNoConfigDialog by remember { mutableStateOf(false) }
    // 0 = idle, 1 = connecting, 2 = disconnecting. Taps are ignored
    // during a transition so a second tap cannot cancel the first.
    var transition by remember { mutableStateOf(0) }
    var transitionMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isRunning, transition) {
        if ((transition == 1 && isRunning) || (transition == 2 && !isRunning)) {
            transition = 0
            transitionMessage = null
        } else if (transition != 0) {
            delay(45_000)
            // Timed out: clear the state and say so plainly.
            transitionMessage = NexLanguage.strings.connectionFailed
            transition = 0
        }
    }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            elapsedSeconds = 0L
            downloadBytes = 0L
            uploadBytes = 0L
            downloadSpeed = 0L
            uploadSpeed = 0L
            return@LaunchedEffect
        }
        // Totals/speed come from the core's proxy-outbound counters
        // (accumulated in CoreServiceManager), so they show VPN traffic
        // only - not the app's own direct traffic (Config Update,
        // update checks) that the old TrafficStats UID totals included.
        // The counters refresh on the notification poll (~3s); speed is
        // the delta over the real elapsed time between changes.
        var prevRx = CoreServiceManager.sessionDownloadBytes()
        var prevTx = CoreServiceManager.sessionUploadBytes()
        var prevTime = System.currentTimeMillis()
        // Duration comes from the persisted core start time, so it
        // survives closing and reopening the app.
        val startTime = CoreServiceManager.sessionStartMillis()
            .takeIf { it > 0L } ?: prevTime
        elapsedSeconds = ((prevTime - startTime) / 1000).coerceAtLeast(0L)
        while (true) {
            delay(500)
            val now = System.currentTimeMillis()
            elapsedSeconds = ((now - startTime) / 1000).coerceAtLeast(0L)
            val rx = CoreServiceManager.sessionDownloadBytes()
            val tx = CoreServiceManager.sessionUploadBytes()
            downloadBytes = rx
            uploadBytes = tx
            if (rx != prevRx || tx != prevTx) {
                val dtSeconds = ((now - prevTime) / 1000.0).coerceAtLeast(0.1)
                downloadSpeed = ((rx - prevRx).coerceAtLeast(0) / dtSeconds).toLong()
                uploadSpeed = ((tx - prevTx).coerceAtLeast(0) / dtSeconds).toLong()
                prevRx = rx
                prevTx = tx
                prevTime = now
            } else if (now - prevTime > 6000) {
                downloadSpeed = 0L
                uploadSpeed = 0L
            }
        }
    }

    val powerEnabled = isRunning || hasSelectedConfig
    val accent by animateColorAsState(
        targetValue = when {
            transition != 0 -> nexAmber
            isRunning -> nexTeal
            !powerEnabled -> Color(0xFF4A5552)
            else -> nexRed
        },
        animationSpec = tween(450),
        label = "powerAccent"
    )
    val pulse = rememberInfiniteTransition(label = "powerPulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
        label = "pulseScale"
    )
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
        label = "pulseAlpha"
    )

    if (showNoConfigDialog) {
        AlertDialog(
            onDismissRequest = { showNoConfigDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(NexLanguage.strings.noNetworkSelected) },
            text = {
Text(NexLanguage.strings.chooseNetworkFirstBody)
            },
            confirmButton = {
                TextButton(onClick = {
                    showNoConfigDialog = false
                    onOpenNetworkList()
                }) { Text(NexLanguage.strings.chooseNetwork) }
            },
            dismissButton = {
                TextButton(onClick = { showNoConfigDialog = false }) { Text(NexLanguage.strings.ok) }
            }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(nexBackgroundBrush)
    ) {
        // Fit-to-screen sizing: emblem, power button and gaps scale with the
        // available height so a normal portrait phone shows everything with
        // no scrolling. Scrolling is only a fallback on very short screens.
        val availH = maxHeight
        val fontScale = LocalDensity.current.fontScale
        val shrink = when {
            availH < 560.dp -> 0.70f
            availH < 640.dp -> 0.85f
            else -> 1f
        } / fontScale.coerceIn(1f, 1.3f)
        // Reference proportions: tall pill rows and a large power button.
        // The emblem stays clearly smaller than the power button so it
        // does not dominate the screen. Height-relative with clamps so
        // one screen still fits without scrolling on a normal portrait
        // phone; Arrangement.SpaceBetween distributes the freed space
        // between sections.
        val emblemBoxH = (availH * 0.235f).coerceIn(96.dp, 180.dp) * shrink *
            if (hasConfigs) 1f else 0.60f
        val emblemSize = emblemBoxH * 0.80f
        val powerOuter = (availH * 0.22f).coerceIn(112.dp, 176.dp) * shrink.coerceAtLeast(0.8f)
        val powerInner = powerOuter * 0.86f
        // Always scrollable, but at least one screen tall so it looks
        // SpaceBetween when everything fits (large fonts / small
        // heights scroll instead of half-cutting the power button).
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = (availH - 12.dp).coerceAtLeast(0.dp))
                .padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = NexLanguage.strings.duration,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                // letterSpacing breaks Sinhala shaping ("කාලය").
                letterSpacing = if (NexLanguage.current == NexLang.SI) 0.sp else 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = formatElapsed(elapsedSeconds),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (displayText.isNotBlank() && !isRunning &&
                !displayText.contains("not connected", ignoreCase = true) &&
                !displayText.contains("disconnected", ignoreCase = true)
            ) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))

            // Logo emblem over a faint dotted globe.
            Box(
                modifier = Modifier.fillMaxWidth().height(emblemBoxH),
                contentAlignment = Alignment.Center
            ) {
                DottedGlobe(
                    color = if (isRunning) nexTeal else nexBlue,
                    modifier = Modifier.fillMaxWidth().height(emblemBoxH)
                )
                Box(
                    Modifier
                        .size(emblemSize)
                        .shadow(18.dp, CircleShape, ambientColor = accent, spotColor = accent)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF0B1F1C), Color(0xFF04090A))
                            )
                        )
                        .border(2.5.dp, accent.copy(alpha = 0.75f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.foundation.Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(emblemSize * 0.62f)
                        )
                        Text(
                            text = "NexVPN",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Compact status pill: dot + Connected/Disconnected. The
            // power button colour says the same thing at a glance.
            Surface(
                modifier = Modifier.border(
                    1.dp,
                    (when {
                        transition != 0 -> nexAmber
                        isRunning -> nexTeal
                        else -> nexRed
                    }).copy(alpha = 0.45f),
                    RoundedCornerShape(50)
                ),
                shape = RoundedCornerShape(50),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (transition != 0) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = nexAmber,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Box(
                            Modifier.size(9.dp).clip(CircleShape)
                                .background(if (isRunning) nexTeal else nexRed)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (transition) {
                            1 -> NexLanguage.strings.connecting
                            2 -> NexLanguage.strings.disconnecting
                            else -> if (isRunning) NexLanguage.strings.connected
                            else NexLanguage.strings.disconnected
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            transition != 0 -> nexAmber
                            isRunning -> nexTeal
                            else -> nexRed
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (!hasConfigs) {
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .border(1.dp, nexAmber.copy(alpha = 0.5f), RoundedCornerShape(18.dp)),
                    shape = RoundedCornerShape(18.dp),
                    color = nexAmber.copy(alpha = 0.10f)
                ) {
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = NexLanguage.strings.noConfigsYet,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onConfigUpdate,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = nexTeal,
                                contentColor = Color(0xFF00332C)
                            )
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_cloud_download_24dp),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(NexLanguage.strings.configUpdate, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Full-width pill Network row.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(networkRowModifier)
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(50))
                    .semantics {
                        role = Role.Button
                        contentDescription = NexLanguage.strings.openNetworkList
                        stateDescription =
                            selectedName?.takeIf { it.isNotBlank() }
                                ?: NexLanguage.strings.selectNetwork
                    }
                    .clickable { onOpenNetworkList() },
                shape = RoundedCornerShape(50),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(nexTeal.copy(alpha = 0.16f)),
                        Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_globe_24dp),
                            contentDescription = null,
                            tint = nexTeal,
                            modifier = Modifier.size(27.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = selectedName?.takeIf { it.isNotBlank() } ?: NexLanguage.strings.selectNetwork,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val pingAge = NexLanguage.pingAgeText(selectedPingTimeMillis)
                        val pingPart = when {
                            selectedPingMillis > 0 ->
                                "${selectedPingMillis} ms" +
                                    (pingAge?.let { " \u00b7 $it" } ?: "")
                            selectedPingMillis < 0 -> NexLanguage.strings.timeout
                            else -> null
                        }
                        // Ping only - protocol (e.g. VLESS) means nothing to users.
                        val sub = pingPart ?: if (selectedName.isNullOrBlank()) {
                            NexLanguage.strings.tapToChoose
                        } else {
                            NexLanguage.strings.noPingYet
                        }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                selectedPingMillis < 0 -> nexRed
                                selectedPingMillis in 1..150 -> nexTeal
                                selectedPingMillis in 151..350 -> nexAmber
                                selectedPingMillis > 350 -> nexRed
                                else -> nexBlue
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        Modifier.size(42.dp).clip(CircleShape)
                            .background(nexTeal.copy(alpha = 0.18f))
                            .border(1.dp, nexTeal.copy(alpha = 0.45f), CircleShape),
                        Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back_24dp),
                            contentDescription = NexLanguage.strings.openNetworkList,
                            tint = nexTeal,
                            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f }
                        )
                    }
                }
            }

            if (hasConfigs) {
            Spacer(Modifier.height(12.dp))

            // Download / Upload pill, split in the middle: live speed + total.
            Surface(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(50)),
                shape = RoundedCornerShape(50),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpeedColumn(
                        arrow = "\u2193",
                        label = NexLanguage.strings.download,
                        speed = downloadSpeed,
                        total = downloadBytes,
                        color = nexTeal,
                        modifier = Modifier.weight(1f)
                    )
                    Box(Modifier.width(1.dp).height(52.dp).background(nexGlassBorder))
                    SpeedColumn(
                        arrow = "\u2191",
                        label = NexLanguage.strings.upload,
                        speed = uploadSpeed,
                        total = uploadBytes,
                        color = nexBlue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            }
            Spacer(Modifier.height(16.dp))

            // Large circular power button with outer ring.
            Box(contentAlignment = Alignment.Center) {
                if (isRunning) {
                    Box(
                        Modifier
                            .size(powerOuter * 0.9f)
                            .graphicsLayer { scaleX = pulseScale; scaleY = pulseScale }
                            .border(2.dp, nexTeal.copy(alpha = pulseAlpha), CircleShape)
                    )
                }
                Box(
                    Modifier
                        .size(powerOuter)
                        .border(3.dp, accent.copy(alpha = if (powerEnabled) 0.55f else 0.25f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .then(powerButtonModifier)
                        .size(powerInner)
                        .shadow(
                            elevation = if (isRunning) 24.dp else 8.dp,
                            shape = CircleShape,
                            ambientColor = accent,
                            spotColor = accent
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                when {
                                    transition != 0 -> listOf(Color(0xFF3A2C10), Color(0xFF1D1608))
                                    isRunning -> listOf(nexTeal, nexBlue)
                                    !powerEnabled -> listOf(Color(0xFF232B29), Color(0xFF121716))
                                    else -> listOf(Color(0xFF33201F), Color(0xFF1A1212))
                                }
                            )
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = when (transition) {
                                1 -> NexLanguage.strings.connecting
                                2 -> NexLanguage.strings.disconnecting
                                else -> if (isRunning) NexLanguage.strings.tapToDisconnect
                                else NexLanguage.strings.tapToConnect
                            }
                            stateDescription = when (transition) {
                                1 -> NexLanguage.strings.connecting
                                2 -> NexLanguage.strings.disconnecting
                                else -> if (isRunning) NexLanguage.strings.connected
                                else NexLanguage.strings.disconnected
                            }
                        }
                        .clickable(enabled = transition == 0) {
                            if (powerEnabled) {
                                transitionMessage = null
                                transition = if (isRunning) 2 else 1
                                onAction(MainAction.ToggleService)
                            } else showNoConfigDialog = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (transition != 0) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(powerInner * 0.72f),
                            color = nexAmber,
                            strokeWidth = 4.dp
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_power_24dp),
                        contentDescription = null,
                        // Dark icon on the teal gradient: contrast > 3:1
                        // (white on teal was ~2.2:1).
                        tint = when {
                            transition != 0 -> nexAmber
                            isRunning -> Color(0xFF00332C)
                            !powerEnabled -> Color(0xFF8A9A96)
                            else -> nexRed
                        },
                        modifier = Modifier.size(powerInner * 0.46f)
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = transitionMessage ?: when {
                    transition == 1 -> NexLanguage.strings.connecting
                    transition == 2 -> NexLanguage.strings.disconnecting
                    isRunning -> NexLanguage.strings.tapToDisconnect
                    !hasConfigs -> NexLanguage.strings.getConfigsFirst
                    !hasSelectedConfig -> NexLanguage.strings.selectNetworkFirst
                    else -> NexLanguage.strings.tapToConnect
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (powerEnabled) MaterialTheme.colorScheme.onSurfaceVariant else nexAmber,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun SpeedColumn(
    arrow: String,
    label: String,
    speed: Long,
    total: Long,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "$arrow $label",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${formatBytes(speed)}/s",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false
        )
        Text(
            text = "${NexLanguage.strings.total} ${formatBytes(total)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false
        )
    }
}

/** Faint dotted globe with latitude/longitude arcs, drawn in Compose. */
@Composable
private fun DottedGlobe(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = minOf(size.width, size.height) / 2f * 0.96f
        // Longitude ellipses
        for (i in -3..3) {
            val w = r * 2f * (1f - kotlin.math.abs(i) * 0.24f)
            drawOval(
                color = color.copy(alpha = 0.10f),
                topLeft = Offset(cx - w / 2f, cy - r),
                size = Size(w, r * 2f),
                style = Stroke(width = 1.2f)
            )
        }
        // Latitude ellipses
        for (i in -2..2) {
            val yOff = i * r * 0.38f
            val halfChord = kotlin.math.sqrt((r * r - yOff * yOff).coerceAtLeast(0f))
            drawOval(
                color = color.copy(alpha = 0.10f),
                topLeft = Offset(cx - halfChord, cy + yOff - r * 0.16f),
                size = Size(halfChord * 2f, r * 0.32f),
                style = Stroke(width = 1.2f)
            )
        }
        drawCircle(
            color = color.copy(alpha = 0.16f),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 1.4f)
        )
        // Deterministic dots scattered on the globe (abstract world map feel).
        var seed = 42L
        fun next(): Float {
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            return (seed % 10000L) / 10000f
        }
        repeat(260) {
            val angle = next() * 2f * Math.PI.toFloat()
            val dist = kotlin.math.sqrt(next()) * r * 0.97f
            val x = cx + cos(angle) * dist * 1.55f
            val y = cy + sin(angle) * dist
            if (x in 0f..size.width) {
                drawCircle(
                    color = color.copy(alpha = 0.20f),
                    radius = 2.2f,
                    center = Offset(x, y)
                )
            }
        }
        // A soft arc sweeping across, like a route line.
        drawArc(
            color = color.copy(alpha = 0.28f),
            startAngle = 200f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(cx - r * 1.35f, cy - r * 0.75f),
            size = Size(r * 2.7f, r * 1.5f),
            style = Stroke(width = 2f, cap = StrokeCap.Round)
        )
    }
}

private fun formatElapsed(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
