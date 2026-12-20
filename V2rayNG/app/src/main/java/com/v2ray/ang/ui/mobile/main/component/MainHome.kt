package com.v2ray.ang.ui.mobile.main.component

import android.net.TrafficStats
import android.os.Process
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveDark
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveLight
import com.v2ray.ang.ui.mobile.compose.nexBackgroundBrush
import com.v2ray.ang.ui.mobile.compose.nexBlue
import com.v2ray.ang.ui.mobile.compose.nexGlass
import com.v2ray.ang.ui.mobile.compose.nexGlassBorder
import com.v2ray.ang.ui.mobile.compose.nexTeal
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.ui.mobile.main.MainAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 7NET-style home screen: one big circular power button, connection status and
 * timer, and a Network row showing the selected config. Tapping the Network row
 * opens the config list; the power button toggles the existing v2rayNG service
 * for the selected config. No server/country list here by design.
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
    externalIpInfoText: String? = null,
    onAction: (MainAction) -> Unit,
    onOpenNetworkList: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Session timer and traffic are measured from when this screen first sees the
    // service running; they reset on disconnect.
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var downloadBytes by remember { mutableLongStateOf(0L) }
    var uploadBytes by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            elapsedSeconds = 0L
            downloadBytes = 0L
            uploadBytes = 0L
            return@LaunchedEffect
        }
        val uid = Process.myUid()
        val startRx = TrafficStats.getUidRxBytes(uid)
        val startTx = TrafficStats.getUidTxBytes(uid)
        val startTime = System.currentTimeMillis()
        while (true) {
            elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000
            val rx = TrafficStats.getUidRxBytes(uid)
            val tx = TrafficStats.getUidTxBytes(uid)
            downloadBytes = if (rx >= 0 && startRx >= 0) (rx - startRx).coerceAtLeast(0) else 0L
            uploadBytes = if (tx >= 0 && startTx >= 0) (tx - startTx).coerceAtLeast(0) else 0L
            delay(1000)
        }
    }

    // Public IP/country through the tunnel (via the local proxy, since the
    // app itself is excluded from the VPN). Retries with backoff because a
    // single attempt 2s after connect often ran before the tunnel/DNS was
    // ready or hit a rate-limited endpoint, leaving "IP: \u2014" forever.
    var ipInfoText by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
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
        if (ipInfoText == null) {
            LogUtil.w(AppConfig.TAG, "Home IP fetch: all retries exhausted, showing placeholder")
        }
    }

    val accent by animateColorAsState(
        targetValue = if (isRunning) nexTeal else Color(0xFF5A6B68),
        animationSpec = tween(450),
        label = "powerAccent"
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (isRunning) 1f else 0.96f,
        animationSpec = tween(450),
        label = "powerScale"
    )
    val pulse = rememberInfiniteTransition(label = "powerPulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
        label = "pulseScale"
    )
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1600), RepeatMode.Restart),
        label = "pulseAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(nexBackgroundBrush)
    ) {
        // Soft teal glow behind the power button area.
        Box(
            Modifier
                .align(Alignment.Center)
                .size(340.dp)
                .background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (isRunning) 0.20f else 0.07f), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Status pill
            Surface(
                shape = RoundedCornerShape(50),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(accent)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isRunning) "Connected" else "Disconnected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = formatElapsed(elapsedSeconds),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (displayText.isNotBlank() && !isRunning) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isRunning) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = ipInfoText ?: externalIpInfoText ?: "IP: \u2014",
                    style = MaterialTheme.typography.bodyMedium,
                    color = nexBlue,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(34.dp))

            // Power button with pulsing ring + glow when connected.
            Box(contentAlignment = Alignment.Center) {
                if (isRunning) {
                    Box(
                        Modifier
                            .size(180.dp)
                            .graphicsLayer { scaleX = pulseScale; scaleY = pulseScale }
                            .border(2.dp, nexTeal.copy(alpha = pulseAlpha), CircleShape)
                    )
                }
                Box(
                    Modifier
                        .size(196.dp)
                        .border(1.dp, accent.copy(alpha = 0.35f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(180.dp)
                        .graphicsLayer { scaleX = buttonScale; scaleY = buttonScale }
                        .shadow(
                            elevation = if (isRunning) 24.dp else 8.dp,
                            shape = CircleShape,
                            ambientColor = accent,
                            spotColor = accent
                        )
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                if (isRunning) listOf(nexTeal, nexBlue)
                                else listOf(Color(0xFF2A3533), Color(0xFF161D1C))
                            )
                        )
                        .clickable { onAction(MainAction.ToggleService) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_power_24dp),
                        contentDescription = if (isRunning) "Disconnect" else "Connect",
                        tint = if (isRunning) Color.White else accent,
                        modifier = Modifier.size(84.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = if (isRunning) "Tap to disconnect" else "Tap to connect",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(34.dp))

            // Glass Network card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(20.dp))
                    .clickable { onOpenNetworkList() },
                shape = RoundedCornerShape(20.dp),
                color = nexGlass
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape)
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
                            text = "Network",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = selectedName?.takeIf { it.isNotBlank() } ?: "Select a config",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = listOfNotNull(
                            selectedProtocol?.takeIf { it.isNotBlank() },
                            when {
                                selectedPingMillis > 0 -> "Ping: ${selectedPingMillis} ms"
                                selectedPingMillis < 0 -> "Ping: timeout"
                                else -> null
                            }
                        ).joinToString(" \u00b7 ")
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = nexBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back_24dp),
                        contentDescription = "Open network list",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = 180f }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Glass stats card: download / upload / config line
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, nexGlassBorder, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                color = nexGlass
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "\u2193 Download",
                                style = MaterialTheme.typography.labelMedium,
                                color = nexTeal
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = formatBytes(downloadBytes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Box(
                            Modifier.width(1.dp).height(40.dp)
                                .background(nexGlassBorder)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "\u2191 Upload",
                                style = MaterialTheme.typography.labelMedium,
                                color = nexBlue
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = formatBytes(uploadBytes),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = configInfoText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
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
