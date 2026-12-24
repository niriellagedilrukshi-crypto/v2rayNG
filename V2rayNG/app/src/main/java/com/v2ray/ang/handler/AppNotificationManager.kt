package com.v2ray.ang.handler

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class AppNotificationType {
    NORMAL, SUCCESS, ERROR, INFO
}

/**
 * Calculates display duration based on text length. Long messages
 * (e.g. Sinhala errors) stay up to 10s; tap dismisses sooner.
 */
fun calculateNotificationDuration(message: CharSequence): Long {
    val length = message.length
    val calculated = 2000L + (length * 55L)
    return calculated.coerceIn(3000L, 10000L)
}

data class AppNotificationData(
    val message: CharSequence,
    val type: AppNotificationType = AppNotificationType.NORMAL,
    val durationMs: Long = calculateNotificationDuration(message),
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null
)

object AppNotificationManager {
    private val _notifications = MutableSharedFlow<AppNotificationData>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val notifications = _notifications.asSharedFlow()

    fun show(
        message: CharSequence,
        type: AppNotificationType = AppNotificationType.NORMAL,
        durationMs: Long = calculateNotificationDuration(message),
        actionLabel: String? = null,
        action: (() -> Unit)? = null
    ) {
        _notifications.tryEmit(
            AppNotificationData(
                message = message,
                type = type,
                durationMs = durationMs,
                actionLabel = actionLabel,
                action = action
            )
        )
    }
}
