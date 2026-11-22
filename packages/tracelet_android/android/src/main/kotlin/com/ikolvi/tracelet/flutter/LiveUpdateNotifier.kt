package com.ikolvi.tracelet.flutter

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ikolvi.tracelet.sdk.ConfigManager
import com.ikolvi.tracelet.sdk.service.LocationService

/**
 * Re-posts the tracking foreground-service notification as an Android 16+
 * "Live Update" (a promoted ongoing notification), the Android counterpart of
 * the iOS Live Activity.
 *
 * The notification is built inside the closed `tracelet-sdk` AAR, which cannot
 * request promotion, so this posts a replacement under the *same id*. That is
 * the supported way to update a foreground-service notification: the service
 * stays foreground and the SDK only re-posts its own on an explicit
 * `ACTION_UPDATE_NOTIFICATION` or a service start, which the host app does not
 * trigger while a Live Update is active.
 *
 * The text is the app's "time · distance · speed" status line, passed through
 * `ForegroundServiceConfig.notificationText` as on iOS. Every case that cannot
 * be promoted returns `false` so the caller falls back to the SDK's own
 * notification and behaviour is unchanged.
 */
internal object LiveUpdateNotifier {
    private const val STATS_SEPARATOR = " · "
    private const val MIN_SDK_INT = 36
    private const val IMPORTANCE_MIN_PRIORITY = -2

    /** Second segment of a "time · distance · speed" status line (the distance), for the status-bar chip. */
    internal fun chipText(text: String): String? =
        text.split(STATS_SEPARATOR)
            .takeIf { it.size > 2 }
            ?.get(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    /**
     * Whether a notification built from this state may be promoted. Split out
     * so the rules (all from the Live Updates requirements) are testable
     * without a device.
     */
    @Suppress("LongParameterList")
    internal fun canPromote(
        sdkInt: Int,
        systemAllows: Boolean,
        hasActions: Boolean,
        priority: Int,
        notificationId: Int?,
        title: String,
    ): Boolean =
        sdkInt >= MIN_SDK_INT &&
            systemAllows &&
            // The SDK owns action-button wiring; do not drop configured actions.
            !hasActions &&
            // IMPORTANCE_MIN channels are never promoted.
            priority > IMPORTANCE_MIN_PRIORITY &&
            // Null until the service has promoted itself to foreground.
            notificationId != null &&
            title.isNotBlank()

    /** Returns `true` when a promoted notification was posted, `false` to use the SDK's. */
    @SuppressLint("MissingPermission")
    fun post(context: Context, config: ConfigManager, sdkInt: Int): Boolean {
        val notificationId = (LocationService.foregroundServiceHealth()["foregroundNotificationId"] as? Number)?.toInt()
        val systemAllows = sdkInt >= MIN_SDK_INT &&
            NotificationManagerCompat.from(context).canPostPromotedNotifications()
        if (!canPromote(
                sdkInt = sdkInt,
                systemAllows = systemAllows,
                hasActions = config.getFgActions().isNotEmpty(),
                priority = config.getFgNotificationPriority(),
                notificationId = notificationId,
                title = config.getFgNotificationTitle(),
            )
        ) {
            return false
        }

        val notification = build(context, config, System.currentTimeMillis())
        // Last line of defence: the system's own check of the documented requirements.
        if (!NotificationCompat.hasPromotableCharacteristics(notification)) return false

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notificationId!!, notification)
        return true
    }

    private fun build(context: Context, config: ConfigManager, now: Long): Notification {
        val text = config.getFgNotificationText()
        val builder = NotificationCompat.Builder(context, config.getFgChannelId())
            .setContentTitle(config.getFgNotificationTitle())
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(config.getFgNotificationPriority())
            .setOnlyAlertOnce(config.getFgNotificationOnlyAlertOnce())
            .setRequestPromotedOngoing(true)

        val iconName = config.getFgNotificationSmallIcon()
        val iconId = iconName?.let { context.resources.getIdentifier(it, "drawable", context.packageName) } ?: 0
        builder.setSmallIcon(if (iconId != 0) iconId else context.applicationInfo.icon)

        config.getFgNotificationColor()?.let {
            try {
                builder.color = android.graphics.Color.parseColor(it)
            } catch (_: IllegalArgumentException) {
            }
        }

        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            builder.setContentIntent(
                PendingIntent.getActivity(
                    context, 0, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        }

        // Status-bar chip: a self-ticking timer when the app configured one (the
        // iOS timer ticks itself the same way), otherwise the distance segment.
        val startedAt = config.getFgNotificationStartedAt()
        if (config.getFgNotificationShowTimer() && startedAt != null) {
            builder.setWhen(minOf(startedAt, now)).setShowWhen(true).setUsesChronometer(true)
        } else {
            chipText(text)?.let { builder.setShortCriticalText(it) }
        }
        return builder.build()
    }
}
