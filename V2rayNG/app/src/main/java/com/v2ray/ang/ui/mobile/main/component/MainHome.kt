package com.v2ray.ang.ui.mobile.main.component

import android.net.TrafficStats
import android.os.Process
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.ui.mobile.compose.nexBackgroundBrush
import com.v2ray.ang.ui.mobile.compose.nexBlue
import com.v2ray.ang.ui.mobile.compose.nexGlass
import com.v2ray.ang.ui.mobile.compose.nexGlassBorder
import com.v2ray.ang.ui.mobile.compose.nexTeal
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val nexRed = Color(0xFFFF5252)
private val nexAmber = Color(0xFFFFB300)

/**
 * NexVPN home (reference-layout redesign, own dark+teal brand): DURATION
 * timer, circular logo emblem over a faint dotted globe, Config/Status/IP
 * row, pill Network row, download/upload pill with live speed + session
 * total, and a large circular power button near the bottom.
 */
@Composable
fun MainHome(
    displayText: String,
    isRunning: Boolean,
    isDarkTheme: Boolean,
    selectedName: String?,
    selectedProtocol: String?,
    selectedPingMillis: Long = 0L,
    configInfoText: String = "Config: \u2014",
    configVersionText: String = "\u2014",
    externalIpInfoText: String? = null,
    hasConfigs: Boolean = true,
    hasSelectedConfig: Boolean = true,
    onAction: (MainAction) -> Unit,
    onOpenNetworkList: () -> Unit,
    onConfigUpdate: () -> Unit = onOpenNetworkList,
    modifier: Modifier = Modifier
) {
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    var uploadBytes by remember { mutableLongStateOf(0L) }
    var downloadSpeed by remember { mutableLongStateOf(0L) }
    var uploadSpeed by remember { mutableLongStateOf(0L) }
    var showNoConfigDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            elapsedSeconds = 0L
            downloadBytes = 0L
            uploadBytes = 0L
            downloadSpeed = 0L
            uploadSpeed = 0L
            return@LaunchedEffect
        }
        val uid = Process.myUid()
        val startRx = TrafficStats.getUidRxBytes(uid)
        val startTx = TrafficStats.getUidTxBytes(uid)
        var prevRx = startRx
        var prevTx = startTx
        var prevTime = System.currentTimeMillis()
        val startTime = prevTime
        while (true) {
            delay(1000)
            val now = System.currentTimeMillis()
            elapsedSeconds = (now - startTime) / 1000
            val rx = TrafficStats.getUidRxBytes(uid)
            val tx = TrafficStats.getUidTxBytes(uid)
            downloadBytes = if (rx >= 0 && startRx >= 0) (rx - startRx).coerceAtLeast(0) else 0L
            uploadBytes = if (tx >= 0 && startTx >= 0) (tx - startTx).coerceAtLeast(0) else 0L
            val dtSeconds = ((now - prevTime) / 1000.0).coerceAtLeast(0.1)
            downloadSpeed = if (rx >= 0 && prevRx >= 0) ((rx - prevRx).coerceAtLeast(0) / dtSeconds).toLong() else 0L
            uploadSpeed = if (tx >= 0 && prevTx >= 0) ((tx - prevTx).coerceAtLeast(0) / dtSeconds).toLong() else 0L
            prevRx = rx
            prevTx = tx
            prevTime = now
        }
    }

    // Public IP/country through the tunnel (via the local proxy), with
    // retries + backoff (see debug-12 fix).
    var ipInfoText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isRunning) {
        if (!isRunning) {
            ipInfoText = null
            return@LaunchedEffect
        }
        for (waitMs in listOf(1500L, 3000L, 6000L, 10000L, 15000L)) {
            delay(waitMs)
            val fetched = withContext(Dispatchers.IO) {
                try {
                    val info = SpeedtestManager.getRemoteIPInfo()
                    val ip = info?.ipAddress
                    when {
                        ip.isNullOrBlank() -> null
                        info.country.isNullOrBlank() -> "IP: $ip"
                        else -> "IP: $ip \u00b7 ${info.country}"
                    }
                } catch (e: Exception) {
                    LogUtil.w(AppConfig.TAG, "Home IP fetch failed: ${e.message}")
                    null
                }
            }
            if (fetched != null) {
                ipInfoText = fetched
                break
            }
        }
    }

    val powerEnabled = isRunning || hasSelectedConfig
    val accent by animateColorAsState(
        targetValue = when {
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

    val rawIp = (ipInfoText ?: externalIpInfoText)?.removePrefix("IP:")?.trim()
    val ipValue = rawIp?.substringBefore("\u00b7")?.trim()?.takeIf { it.isNotBlank() } ?: "\u2014"
    val ipCountry = rawIp?.substringAfter("\u00b7", "")?.trim()?.takeIf { it.isNotBlank() }

    if (showNoConfigDialog) {
        AlertDialog(
            onDismissRequest = { showNoConfigDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("No network selected") },
            text = {
                Text(
                    "Choose a network first, then tap the power button.\n" +
                        "\u0db8\u0dd4\u0dbd\u0dd2\u0db1\u0dca Network \u0d91\u0d9a\u0d9a\u0dca " +
                        "\u0dad\u0ddd\u0dbb\u0db1\u0dca\u0db1. \u0d8a\u0da7 \u0db4\u0dc3\u0dca\u0dc3\u0dda " +
                        "power button \u0d91\u0d9a \u0d94\u0db6\u0db1\u0dca\u0db1."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showNoConfigDialog = false
                    onOpenNetworkList()
                }) { Text("Choose network") }
            },
            dismissButton = {
                TextButton(onClick = { showNoConfigDialog = false }) { Text("OK") }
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
        val scrollable = availH < 600.dp
        val emblemBoxH = (availH * 0.235f).coerceIn(126.dp, 190.dp) *
            if (hasConfigs) 1f else 0.52f
        val emblemSize = emblemBoxH * 0.76f
        val powerOuter = (availH * 0.165f).coerceIn(102.dp, 132.dp)
        val powerInner = powerOuter * 0.85f
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (scrollable) Modifier.verticalScroll(rememberScrollState())
                    else Modifier
                )
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (scrollable) Arrangement.Top else Arrangement.SpaceBetween
        ) {
            Text(
                text = "DURATION",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = formatElapsed(elapsedSeconds),
                style = MaterialTheme.typography.headlineLarge,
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

            Spacer(Modifier.height(4.dp))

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
                        .border(2.dp, accent.copy(alpha = 0.75f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "N",
                            fontSize = (emblemSize.value * 0.43f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = nexTeal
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

            Spacer(Modifier.height(6.dp))

            // Three-column row: Config Version | Status | IP
            Surface(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(22.dp)),
                shape = RoundedCornerShape(22.dp),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InfoColumn(
                        label = "CONFIG",
                        value = configVersionText,
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    InfoDivider()
                    InfoColumn(
                        label = "STATUS",
                        value = if (isRunning) "Connected" else "Disconnected",
                        valueColor = if (isRunning) nexTeal else nexRed,
                        modifier = Modifier.weight(1.2f)
                    )
                    InfoDivider()
                    InfoColumn(
                        label = "IP",
                        value = if (isRunning) ipValue else "\u2014",
                        valueColor = nexBlue,
                        subValue = if (isRunning) ipCountry else null,
                        modifier = Modifier.weight(1.2f)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = configInfoText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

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
                            text = "No configs yet. Tap Config Update to get configs.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Config \u0db1\u0dd0\u0dad. Config Update \u0d94\u0db6\u0dbd\u0dcf config \u0d9c\u0db1\u0dca\u0db1.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            Text("Config Update", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Full-width pill Network row.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(50))
                    .clickable { onOpenNetworkList() },
                shape = RoundedCornerShape(50),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(nexTeal.copy(alpha = 0.16f)),
                        Alignment.Center
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_globe_24dp),
                            contentDescription = null,
                            tint = nexTeal,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = selectedName?.takeIf { it.isNotBlank() } ?: "Select a network",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val pingPart = when {
                            selectedPingMillis > 0 -> "${selectedPingMillis} ms"
                            selectedPingMillis < 0 -> "timeout"
                            else -> null
                        }
                        val sub = listOfNotNull(
                            selectedProtocol?.takeIf { it.isNotBlank() },
                            pingPart
                        ).joinToString(" \u00b7 ")
                        Text(
                            text = sub.ifBlank { "Tap to choose / \u0dad\u0ddd\u0dbb\u0db1\u0dca\u0db1 tap \u0d9a\u0dbb\u0db1\u0dca\u0db1" },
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
                        Modifier.size(36.dp).clip(CircleShape)
                            .background(nexTeal.copy(alpha = 0.18f))
                            .border(1.dp, nexTeal.copy(alpha = 0.45f), CircleShape),
                        Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back_24dp),
                            contentDescription = "Open network list",
                            tint = nexTeal,
                            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 180f }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Download / Upload pill, split in the middle: live speed + total.
            Surface(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(50)),
                shape = RoundedCornerShape(50),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpeedColumn(
                        arrow = "\u2193",
                        label = "Download",
                        speed = downloadSpeed,
                        total = downloadBytes,
                        color = nexTeal,
                        modifier = Modifier.weight(1f)
                    )
                    Box(Modifier.width(1.dp).height(46.dp).background(nexGlassBorder))
                    SpeedColumn(
                        arrow = "\u2191",
                        label = "Upload",
                        speed = uploadSpeed,
                        total = uploadBytes,
                        color = nexBlue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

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
                        .border(2.dp, accent.copy(alpha = if (powerEnabled) 0.55f else 0.25f), CircleShape)
                )
                Box(
                    modifier = Modifier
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
                                    isRunning -> listOf(nexTeal, nexBlue)
                                    !powerEnabled -> listOf(Color(0xFF232B29), Color(0xFF121716))
                                    else -> listOf(Color(0xFF33201F), Color(0xFF1A1212))
                                }
                            )
                        )
                        .clickable {
                            if (powerEnabled) onAction(MainAction.ToggleService)
                            else showNoConfigDialog = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_power_24dp),
                        contentDescription = if (isRunning) "Disconnect" else "Connect",
                        tint = when {
                            isRunning -> Color.White
                            !powerEnabled -> Color(0xFF6B7A76)
                            else -> nexRed
                        },
                        modifier = Modifier.size(powerInner * 0.46f)
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = when {
                    isRunning -> "Tap to disconnect"
                    !hasConfigs -> "Get configs first / \u0db8\u0dd4\u0dbd\u0dd2\u0db1\u0dca config \u0d9c\u0db1\u0dca\u0db1"
                    !hasSelectedConfig -> "Select a network first / \u0db8\u0dd4\u0dbd\u0dd2\u0db1\u0dca Network \u0d91\u0d9a\u0d9a\u0dca \u0dad\u0ddd\u0dbb\u0db1\u0dca\u0db1"
                    else -> "Tap to connect"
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
private fun InfoColumn(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    subValue: String? = null
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        if (!subValue.isNullOrBlank()) {
            Text(
                text = subValue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun InfoDivider() {
    Box(Modifier.width(1.dp).height(40.dp).background(nexGlassBorder))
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
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${formatBytes(speed)}/s",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Text(
            text = "Total ${formatBytes(total)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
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
