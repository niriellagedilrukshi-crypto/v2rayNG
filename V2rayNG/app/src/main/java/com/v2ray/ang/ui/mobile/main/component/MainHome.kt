package com.v2ray.ang.ui.mobile.main.component

import android.net.TrafficStats
import android.os.Process
import androidx.compose.foundation.background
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (isRunning) "Connected" else "Disconnected",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = if (isRunning) colorFabActive else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = formatElapsed(elapsedSeconds),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(40.dp))

        val buttonColor = if (isRunning) colorFabActive
        else if (isDarkTheme) colorFabInactiveDark
        else colorFabInactiveLight
        Box(
            modifier = Modifier
                .size(180.dp)
                .shadow(elevation = 8.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(buttonColor)
                .clickable { onAction(MainAction.ToggleService) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_power_24dp),
                contentDescription = if (isRunning) "Disconnect" else "Connect",
                tint = Color.White,
                modifier = Modifier.size(84.dp)
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = if (isRunning) "Tap to disconnect" else "Tap to connect",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(40.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { onOpenNetworkList() },
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Network",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = selectedName?.takeIf { it.isNotBlank() } ?: "Select a config",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedPingMillis != 0L) {
                        Text(
                            text = if (selectedPingMillis > 0) "Ping: ${selectedPingMillis} ms" else "Ping: timeout",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!selectedProtocol.isNullOrBlank()) {
                        Text(
                            text = selectedProtocol,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back_24dp),
                    contentDescription = "Open network list",
                    modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = 180f }
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Download",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatBytes(downloadBytes),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Upload",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatBytes(uploadBytes),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = configInfoText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
