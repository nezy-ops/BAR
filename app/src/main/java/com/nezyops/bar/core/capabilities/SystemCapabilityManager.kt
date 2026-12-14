package com.nezyops.bar.core.capabilities

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.core.permissions.PermissionManager
import com.nezyops.bar.data.db.SystemCapabilityEntity
import com.nezyops.bar.data.repo.BARRepository
import com.nezyops.bar.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Answers, honestly, what this device/firmware supports — without assuming
 * "Shizuku granted" means "every system API is available".
 *
 * `supported = null` means "cannot be known from this process" (typically: only a
 * Shizuku shell user-service could check). Unknown is reported as unknown, never as yes.
 */
class SystemCapabilityManager(
    private val context: Context,
    private val permissions: PermissionManager,
    private val shizuku: ShizukuManager
) {

    suspend fun snapshot(): List<SystemCapabilityEntity> = withContext(Dispatchers.Default) {
        val now = System.currentTimeMillis()
        val shizukuState = shizuku.state.value
        val notificationAccess = permissions.isNotificationAccessGranted()
        val overlayGranted = Settings.canDrawOverlays(context)

        fun entity(
            key: String,
            supported: Boolean?,
            available: Boolean,
            detail: String
        ) = SystemCapabilityEntity(
            capabilityKey = key,
            supported = supported,
            available = available,
            detail = detail,
            checkedAtMs = now
        )

        listOf(
            entity(
                key = KEY_SHIZUKU,
                supported = true,
                available = shizukuState.binderAlive,
                detail = if (shizukuState.binderAlive) {
                    "Shizuku binder alive (server version ${shizukuState.serverVersion ?: "?"})"
                } else {
                    "Shizuku server not reachable. BAR continues with ordinary permissions."
                }
            ),
            entity(
                key = KEY_STOCK_STATUS_BAR_HIDING,
                supported = null,
                available = false,
                detail = "Can only be confirmed by StockStatusBarController after a verified, read-back-checked change. Never assumed."
            ),
            entity(
                key = KEY_IMMERSIVE_STATUS_BAR,
                supported = true,
                available = false,
                detail = "Immersive window flags only affect the foreground Activity's own window; they do not hide the stock bar system-wide from a background service."
            ),
            entity(
                key = KEY_SYSTEM_SETTINGS_MODIFICATION,
                supported = null,
                available = shizukuState.permissionGranted == true,
                detail = if (shizukuState.permissionGranted == true) {
                    "Shizuku permission granted; individual writes still need the whitelisted user-service executor and read-back verification."
                } else {
                    "Needs Shizuku permission. Unavailable settings writes are skipped, not faked."
                }
            ),
            entity(
                key = KEY_NOTIFICATION_ACCESS,
                supported = true,
                available = notificationAccess,
                detail = if (notificationAccess) {
                    "Notification access granted for BAR."
                } else {
                    "User has not enabled BAR in Settings → Notification access."
                }
            ),
            entity(
                key = KEY_OVERLAY_DISPLAY,
                supported = Build.VERSION.SDK_INT >= 26,
                available = overlayGranted,
                detail = "TYPE_APPLICATION_OVERLAY surface. Permission granted: $overlayGranted. Stage 3 owns final rendering."
            ),
            entity(
                key = KEY_MEDIA_SESSIONS,
                supported = true,
                available = notificationAccess,
                detail = if (notificationAccess) {
                    "MediaSessionManager can see other apps' sessions because notification access is granted."
                } else {
                    "Other apps' media sessions need notification access; without it only metadata BAR can read directly would appear."
                }
            ),
            entity(
                key = KEY_BACKGROUND_EXECUTION,
                supported = true,
                available = true,
                detail = "Core service runs as a foreground service (specialUse). Android 12+ background-start limits and OEM battery savers (HyperOS) can still delay/kill it; see README limitations."
            ),
            entity(
                key = KEY_BATTERY_EVENTS,
                supported = true,
                available = true,
                detail = "ACTION_BATTERY_CHANGED + sticky intent; no polling."
            )
        )
    }

    suspend fun refreshAndPersist(repository: BARRepository, bus: BAREventBus) {
        val capabilities = snapshot()
        repository.saveCapabilities(capabilities)
        bus.publish(
            BAREvent(
                type = BAREventType.CAPABILITY_CHANGED,
                source = "SystemCapabilityManager",
                payload = mapOf(
                    "count" to capabilities.size.toString(),
                    "available" to capabilities.count { it.available }.toString()
                )
            )
        )
    }

    companion object {
        const val KEY_SHIZUKU = "shizuku"
        const val KEY_STOCK_STATUS_BAR_HIDING = "stock_status_bar_hiding"
        const val KEY_IMMERSIVE_STATUS_BAR = "immersive_status_bar"
        const val KEY_SYSTEM_SETTINGS_MODIFICATION = "system_settings_modification"
        const val KEY_NOTIFICATION_ACCESS = "notification_access"
        const val KEY_OVERLAY_DISPLAY = "overlay_display"
        const val KEY_MEDIA_SESSIONS = "media_sessions"
        const val KEY_BACKGROUND_EXECUTION = "background_execution"
        const val KEY_BATTERY_EVENTS = "battery_events"
    }
}
