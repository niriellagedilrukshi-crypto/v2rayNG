package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.v2ray.ang.ui.mobile.compose.nexTeal

/** MMKV flag: first-open guide has been shown. */
const val NEX_GUIDE_SHOWN_KEY = "nexvpn_guide_shown"

/**
 * First-open guide (Sinhala + English), also reopened from Dashboard Help.
 * Three steps only: Config Update, choose a network, tap power,
 * plus a short Play Protect install note.
 */
@Composable
fun NexGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(
                    "Welcome to NexVPN",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "NexVPN \u0dc0\u0dd9\u0dad \u0dc3\u0dcf\u0daf\u0dbb\u0dba\u0dd9\u0dca\u0db1\u0dca \u0db4\u0dd2\u0dc5\u0dd2\u0d9c\u0db1\u0dca\u0db1\u0dc0\u0dcf",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column {
                GuideStep(
                    number = "1",
                    english = "Tap Config Update to get configs",
                    sinhala = "Config Update \u0d94\u0db6\u0dbd\u0dcf config \u0d9c\u0db1\u0dca\u0db1"
                )
                Spacer(Modifier.height(14.dp))
                GuideStep(
                    number = "2",
                    english = "Choose a network",
                    sinhala = "Network \u0d91\u0d9a\u0d9a\u0dca \u0dad\u0ddd\u0dbb\u0db1\u0dca\u0db1"
                )
                Spacer(Modifier.height(14.dp))
                GuideStep(
                    number = "3",
                    english = "Tap the power button to connect",
                    sinhala = "Power button \u0d91\u0d9a \u0d94\u0db6\u0dbd\u0dcf connect \u0dc0\u0dd9\u0db1\u0dca\u0db1"
                )
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(nexTeal.copy(alpha = 0.10f))
                        .padding(12.dp)
                ) {
                    Text(
                        "Installing or updating? If Google Play Protect " +
                            "says 'App scan recommended', that is normal " +
                            "for apps outside Play Store - tap " +
                            "'Install without scanning'.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Install/update \u0d9a\u0dbb\u0daf\u0dca\u0daf\u0dd2 'App scan recommended' \u0d9a\u0dd2\u0dba\u0dbd\u0dcf \u0d86\u0dc0\u0ddc\u0dad\u0dca, \u0d92\u0d9a Play Store \u0d91\u0d9a\u0dd9\u0db1\u0dca \u0db4\u0dd2\u0da7 app \u0dc0\u0dbd\u0da7 \u0dc3\u0dcf\u0db8\u0dcf\u0db1\u0dca\u200d\u0dba \u0daf\u0dd9\u0dba\u0d9a\u0dca \u2014 'Install without scanning' \u0d94\u0db6\u0db1\u0dca\u0db1.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                Text(
                    "Start / \u0db4\u0da7\u0d82 \u0d9c\u0db1\u0dca\u0db1",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}

@Composable
private fun GuideStep(number: String, english: String, sinhala: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(nexTeal.copy(alpha = 0.18f)),
            Alignment.Center
        ) {
            Text(number, fontWeight = FontWeight.Bold, color = nexTeal)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 4.dp)) {
            Text(english, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                sinhala,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
