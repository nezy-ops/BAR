package com.nezyops.bar.core.permissions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.shizuku.ShizukuManager
import com.nezyops.bar.shizuku.ShizukuPermissionState

/** Permissions BAR may ever need. Accessibility is listed only to say, honestly, that Stage 1 does not need it. */
enum class BARPermissionKind {
    SHIZUKU,
    NOTIFICATION_ACCESS,
    OVERLAY,
    POST_NOTIFICATIONS,
    ACCESSIBILITY_FUTURE
}

enum class BARPermissionState {
    GRANTED,
    DENIED,
    NOT_REQUIRED,
    UNKNOWN,
    UNAVAILABLE
}

data class BARPermissionStatus(
    val kind: BARPermissionKind,
    val state: BARPermissionState,
    val required: Boolean,
    val purpose: String,
    val instructions: String
)

/**
 * Central permission truth for BAR.
 *
 * Rule (from the Stage 1 spec): never request a permission without a functional reason.
 * This class only *reports*; requesting happens in the Activity / Shizuku manager where
 * the user can see the prompt in context.
 */
class PermissionManager(private val context: Context) {

    private var lastSnapshot: Map<BARPermissionKind, BARPermissionState> = emptyMap()

    fun shizukuStatus(shizuku: ShizukuManager): BARPermissionStatus {
        val state = shizuku.state.value
        val permissionState = when (state.permissionState) {
            ShizukuPermissionState.GRANTED -> BARPermissionState.GRANTED
            ShizukuPermissionState.DENIED -> BARPermissionState.DENIED
            ShizukuPermissionState.UNKNOWN -> if (state.binderAlive) BARPermissionState.UNKNOWN else BARPermissionState.UNAVAILABLE
            ShizukuPermissionState.BINDER_DEAD -> BARPermissionState.UNAVAILABLE
        }
        return BARPermissionStatus(
            kind = BARPermissionKind.SHIZUKU,
            state = permissionState,
            required = false,
            purpose = "Only used to attempt the stock status bar hide/restore via a verified shell user-service. BAR works without it.",
            instructions = if (state.binderAlive) {
                "Tap Request Shizuku and approve BAR in the Shizuku prompt."
            } else {
                "Start the Shizuku server first (Shizuku app → Start via wireless debugging), then tap Request Shizuku."
            }
        )
    }

    fun notificationAccessStatus(): BARPermissionStatus {
        val granted = isNotificationAccessGranted()
        return BARPermissionStatus(
            kind = BARPermissionKind.NOTIFICATION_ACCESS,
            state = if (granted) BARPermissionState.GRANTED else BARPermissionState.DENIED,
            required = false,
            purpose = "Lets BAR's NotificationListenerService and MediaSession monitor see notifications and other apps' media sessions. Nothing is uploaded.",
            instructions = "Open Android Settings → Notification access, then enable BAR."
        )
    }

    fun overlayStatus(): BARPermissionStatus {
        val granted = Settings.canDrawOverlays(context)
        return BARPermissionStatus(
            kind = BARPermissionKind.OVERLAY,
            state = if (granted) BARPermissionState.GRANTED else BARPermissionState.DENIED,
            required = false,
            purpose = "Only for the Stage 3 Dynamic Island / custom status bar surface. Stage 1 never shows an overlay unprompted.",
            instructions = "Open Display over other apps, then enable BAR. BAR only starts its overlay service when you ask it to."
        )
    }

    fun postNotificationsStatus(): BARPermissionStatus {
        if (Build.VERSION.SDK_INT < 33) {
            return BARPermissionStatus(
                kind = BARPermissionKind.POST_NOTIFICATIONS,
                state = BARPermissionState.NOT_REQUIRED,
                required = false,
                purpose = "Android 13+ needs this to show the core service notification.",
                instructions = "Not needed on this Android version."
            )
        }
        val granted = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        return BARPermissionStatus(
            kind = BARPermissionKind.POST_NOTIFICATIONS,
            state = if (granted) BARPermissionState.GRANTED else BARPermissionState.DENIED,
            required = false,
            purpose = "Shows the BAR core foreground-service notification. It contains no notification content.",
            instructions = "Allow notifications for BAR when Android asks, or in Settings → Apps → BAR → Notifications."
        )
    }

    fun accessibilityStatus(): BARPermissionStatus = BARPermissionStatus(
        kind = BARPermissionKind.ACCESSIBILITY_FUTURE,
        state = BARPermissionState.NOT_REQUIRED,
        required = false,
        purpose = "Not used in Stage 1. Accessibility must never replace NotificationListenerService; a future feature would need its own justification.",
        instructions = "Do nothing. BAR declares no accessibility service in Stage 1."
    )

    fun isNotificationAccessGranted(): Boolean = try {
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    } catch (_: Throwable) {
        false
    }

    fun snapshot(shizuku: ShizukuManager): List<BARPermissionStatus> = listOf(
        shizukuStatus(shizuku),
        notificationAccessStatus(),
        overlayStatus(),
        postNotificationsStatus(),
        accessibilityStatus()
    )

    /** Publish a PERMISSION_CHANGED event for each kind whose state changed since the last snapshot. */
    fun publishChanges(bus: BAREventBus, shizuku: ShizukuManager) {
        val current = snapshot(shizuku)
        for (status in current) {
            if (lastSnapshot[status.kind] != status.state) {
                bus.publish(
                    BAREvent(
                        type = BAREventType.PERMISSION_CHANGED,
                        source = "PermissionManager",
                        payload = mapOf(
                            "permission" to status.kind.name.lowercase(),
                            "state" to status.state.name.lowercase(),
                            "required" to status.required.toString()
                        )
                    )
                )
            }
        }
        lastSnapshot = current.associate { it.kind to it.state }
    }

    // ---- Settings intents (the system screens the user must use; BAR cannot grant these itself) ----

    fun notificationAccessIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun overlaySettingsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    companion object {
        /** Pure classification table, unit-tested: nothing is required in Stage 1. */
        val REQUIRED_KINDS: Set<BARPermissionKind> = emptySet()
        fun isRequired(kind: BARPermissionKind): Boolean = kind in REQUIRED_KINDS
    }
}
