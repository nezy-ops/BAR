package com.nezyops.bar.integration.model

/**
 * Stage 2 frontend-facing models.
 *
 * These are the ONLY shapes the future Stage 3 frontend receives. They are plain
 * immutable Kotlin data classes: no Android framework types, no Room entities, no
 * Binder/Shizuku types, no Bitmaps. Android-bound Stage 1 state is mapped into
 * these by `FrontendMappers` (raw notification title/text is still only ever
 * present here for on-device display — it is never persisted by this layer).
 */

// ---------------------------------------------------------------------------------------------
// Enums
// ---------------------------------------------------------------------------------------------

enum class BARPermissionKindModel {
    SHIZUKU,
    NOTIFICATION_ACCESS,
    OVERLAY,
    POST_NOTIFICATIONS,
    ACCESSIBILITY_FUTURE
}

enum class BARPermissionStateModel {
    GRANTED,
    DENIED,
    NOT_REQUIRED,
    UNKNOWN,
    UNAVAILABLE
}

enum class PermissionRequestOutcome {
    /** A real permission prompt was shown (Shizuku). */
    PROMPT_SHOWN,
    /** BAR cannot grant this itself; the frontend must open system Settings using [BARPermissionModel.instructions]. */
    OPEN_SYSTEM_SETTINGS,
    /** Runtime permission that only an Activity can request (POST_NOTIFICATIONS). */
    RUNTIME_PERMISSION_IN_ACTIVITY,
    /** Not supported at all (e.g. accessibility, which BAR deliberately never uses). */
    NOT_SUPPORTED
}

/** Transport/media commands the facade can send to the active media session, if one exists. */
enum class MediaCommand {
    PLAY,
    PAUSE,
    PLAY_PAUSE,
    NEXT,
    PREVIOUS,
    STOP
}

/** Every bridge-level event type from the Stage 2 spec, section 5. */
enum class BridgeEventType {
    NOTIFICATION_RECEIVED,
    NOTIFICATION_UPDATED,
    NOTIFICATION_REMOVED,
    MEDIA_STARTED,
    MEDIA_PAUSED,
    MEDIA_RESUMED,
    MEDIA_STOPPED,
    TRACK_CHANGED,
    CHARGING_STARTED,
    CHARGING_STOPPED,
    BATTERY_LEVEL_CHANGED,
    SHIZUKU_CONNECTED,
    SHIZUKU_DISCONNECTED,
    PERMISSION_GRANTED,
    PERMISSION_REVOKED,
    STATUS_BAR_HIDDEN,
    STATUS_BAR_RESTORED,
    SYSTEM_CAPABILITY_CHANGED,
    SERVICE_STARTED,
    SERVICE_STOPPED,
    SYSTEM_ERROR
}

/** Availability states from the Stage 2 spec, section 8. */
enum class FeatureAvailability {
    AVAILABLE,
    UNAVAILABLE,
    PERMISSION_REQUIRED,
    SHIZUKU_REQUIRED,
    UNSUPPORTED_DEVICE,
    TEMPORARILY_UNAVAILABLE,
    DISABLED_BY_USER,
    ERROR
}

enum class BARFeature {
    NOTIFICATION_MONITORING,
    MEDIA_MONITORING,
    DYNAMIC_ISLAND_EVENTS,
    DYNAMIC_ISLAND_RENDERING,
    CUSTOM_STATUS_BAR_DATA,
    CUSTOM_STATUS_BAR_RENDERING,
    STOCK_BAR_HIDE,
    STOCK_BAR_RESTORE,
    BATTERY_AND_CHARGING_EVENTS,
    OVERLAY_SURFACE,
    THEMES_AND_ANIMATION
}

enum class BARStockBarStateModel {
    UNKNOWN,
    SHOWN,
    HIDDEN_VERIFIED,
    HIDING_UNVERIFIED,
    RESTORED_VERIFIED,
    UNSUPPORTED,
    FAILED
}

enum class BARIslandKindModel {
    NOTIFICATION,
    MUSIC,
    CHARGING,
    CUSTOM
}

// ---------------------------------------------------------------------------------------------
// Models
// ---------------------------------------------------------------------------------------------

data class BARDeviceInfoModel(
    val manufacturer: String = "unknown",
    val brand: String = "unknown",
    val model: String = "unknown",
    val device: String = "unknown",
    val androidRelease: String = "unknown",
    val sdkInt: Int = 0,
    val supportedAbis: List<String> = emptyList()
)

data class BARCapabilityModel(
    val key: String,
    /** null = cannot be known from this process. Unknown is reported as unknown, never as yes. */
    val supported: Boolean? = null,
    val available: Boolean = false,
    val detail: String = "",
    val checkedAtMs: Long = 0L
)

data class BARSystemModel(
    val device: BARDeviceInfoModel? = null,
    val capabilities: List<BARCapabilityModel> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class BARShizukuModel(
    val binderAlive: Boolean = false,
    /** Stage 1 permission state name: GRANTED / DENIED / UNKNOWN / BINDER_DEAD. */
    val permissionState: String = "BINDER_DEAD",
    /** true/false when the state is known, null when unknown (binder dead). */
    val permissionGranted: Boolean? = null,
    val serverVersion: Int? = null,
    /** Connected for frontend purposes = binder alive AND permission granted. */
    val connected: Boolean = false,
    val updatedAtMs: Long = 0L
)

data class BARPermissionModel(
    val kind: BARPermissionKindModel,
    val state: BARPermissionStateModel,
    val required: Boolean = false,
    val purpose: String = "",
    val instructions: String = ""
)

data class BARPermissionRequestModel(
    val kind: BARPermissionKindModel,
    val outcome: PermissionRequestOutcome,
    val message: String
)

data class BARBatteryModel(
    val levelPercent: Int? = null,
    val status: String = "unknown",
    val plugged: String = "unknown",
    val charging: Boolean = false,
    val health: String = "unknown",
    val voltageMv: Int? = null,
    val temperatureTenthsCelsius: Int? = null,
    val present: Boolean = false,
    val updatedAtMs: Long = 0L
) {
    /** Display-ready percentage text; "?" when Android has not reported a level yet. Never faked. */
    val levelText: String get() = levelPercent?.let { "$it%" } ?: "?"
}

data class BARMediaModel(
    val packageName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /**
     * True when the session exposed artwork. The bitmap itself is deliberately NOT
     * exposed through the facade in Stage 2 (Stage 1 keeps bitmaps out of persisted
     * state); Stage 3 decides how artwork is decoded for display.
     */
    val hasArtwork: Boolean = false,
    val isPlaying: Boolean = false,
    val playbackState: Int? = null,
    val updatedAtMs: Long = 0L,
    /** Honest status text from the backend ("no active media sessions visible", etc.). */
    val detail: String = "not started"
) {
    val hasSession: Boolean get() = packageName != null
}

data class BARNotificationModel(
    val key: String,
    val packageName: String,
    val id: Int,
    /** Null for secret-visibility notifications, exactly as Android exposes them. */
    val title: String? = null,
    val text: String? = null,
    val category: String? = null,
    val priority: Int = 0,
    /** BAR island priority score (0..100), computed by the Stage 1 registry. */
    val score: Int = 0,
    val postTimeMs: Long = 0L,
    val ongoing: Boolean = false,
    val grouped: Boolean = false,
    val groupSummary: Boolean = false,
    val secret: Boolean = false
)

data class BARNotificationPreferenceModel(
    val packageName: String,
    val enabled: Boolean = true,
    val priority: Int = 5,
    val updatedAtMs: Long = 0L
)

data class BARIslandItemModel(
    val kind: BARIslandKindModel,
    val heading: String,
    val detail: String,
    val sourceKey: String,
    val priority: Int,
    val createdMs: Long,
    val packageName: String? = null,
    val notificationId: Int? = null,
    val expiresAfterMs: Long? = null
)

data class BARIslandModel(
    val current: BARIslandItemModel? = null,
    val queued: List<BARIslandItemModel> = emptyList(),
    val batteryPercent: Int? = null,
    val charging: Boolean = false,
    val islandEnabled: Boolean = true,
    val mediaItemsEnabled: Boolean = true,
    val updatedAtMs: Long = 0L
)

/** Island settings the frontend can read/update through the facade (section 6). */
data class BARIslandSettingsModel(
    val islandEnabled: Boolean = true,
    val mediaItemsEnabled: Boolean = true
)

data class BARStatusBarModel(
    val state: BARStockBarStateModel = BARStockBarStateModel.UNKNOWN,
    val hiddenByBAR: Boolean = false,
    val savedOriginalPresent: Boolean = false,
    val stockIntegrationEnabled: Boolean = true,
    // Display-indicator preferences are consumed by Stage 4 rendering; Stage 2
    // validates/persists/exposes them and does not pretend to render them.
    val showBatteryPercentage: Boolean = true,
    val showConnectivity: Boolean = true,
    val showBluetoothState: Boolean = true,
    val showDndState: Boolean = true,
    val showLocationState: Boolean = true,
    val showChargingState: Boolean = true,
    val showBatteryHealth: Boolean = true,
    val updatedAtMs: Long = 0L
)

data class BARStockBarOperationModel(
    /** "hide" or "restore". */
    val operation: String,
    val success: Boolean,
    val state: BARStockBarStateModel,
    val message: String
)

data class BARThemeModel(
    val mode: String = "system",
    val accentColorArgb: Int? = null,
    val islandCornerRadiusDp: Float = 24f
)

data class BARServiceStateModel(
    val coreServiceEnabled: Boolean = false,
    val overlayServiceEnabled: Boolean = false,
    /**
     * BARCoreService always starts BARSystemEventService + BARMediaService as children
     * (Stage 1 code path), so these mirror [coreServiceEnabled]. They are reported as
     * running only while the core service is enabled — never assumed otherwise.
     */
    val systemEventServiceRunning: Boolean = false,
    val mediaServiceRunning: Boolean = false,
    val overlayServiceRunning: Boolean = false,
    val activeServices: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

data class BARFeatureModel(
    val feature: BARFeature,
    val availability: FeatureAvailability,
    val detail: String = ""
)

/**
 * One frontend-facing bridge event (spec section 5/11).
 * [data] keys are defensively filtered by the bridge: notification titles/bodies,
 * SSIDs and similar content are stripped before anything reaches this model.
 */
data class BAREventModel(
    val id: String,
    val type: BridgeEventType,
    val timestampMs: Long,
    val sourceModule: String,
    val data: Map<String, String> = emptyMap()
)

/**
 * Flat user settings mirrored to the frontend (spec sections 7/11).
 * Every field is validated by BARConfigurationManager before persistence.
 */
data class BARSettingsModel(
    val islandEnabled: Boolean = true,
    val mediaItemsEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val stockBarIntegrationEnabled: Boolean = true,
    val showBatteryPercentage: Boolean = true,
    val showConnectivity: Boolean = true,
    val showBluetoothState: Boolean = true,
    val showDndState: Boolean = true,
    val showLocationState: Boolean = true,
    val showChargingState: Boolean = true,
    val showBatteryHealth: Boolean = true,
    val animationEnabled: Boolean = true,
    val animationDurationMs: Int = 300,
    val themeMode: String = "system",
    val accentColorArgb: Int? = null,
    val islandCornerRadiusDp: Float = 24f,
    /** Packages currently excluded from notification tracking (Room is the source of truth). */
    val excludedPackages: Set<String> = emptySet(),
    /** Always false: BAR deliberately never uses Accessibility (see PermissionManager). */
    val accessibilityFeaturesEnabled: Boolean = false,
    val updatedAtMs: Long = 0L
)

/**
 * Partial settings update: null means "leave unchanged".
 * [clearAccentColor] distinguishes "set accent to null" from "leave unchanged".
 */
data class BARSettingsUpdate(
    val islandEnabled: Boolean? = null,
    val mediaItemsEnabled: Boolean? = null,
    val notificationsEnabled: Boolean? = null,
    val stockBarIntegrationEnabled: Boolean? = null,
    val showBatteryPercentage: Boolean? = null,
    val showConnectivity: Boolean? = null,
    val showBluetoothState: Boolean? = null,
    val showDndState: Boolean? = null,
    val showLocationState: Boolean? = null,
    val showChargingState: Boolean? = null,
    val showBatteryHealth: Boolean? = null,
    val animationEnabled: Boolean? = null,
    val animationDurationMs: Int? = null,
    val themeMode: String? = null,
    val accentColorArgb: Int? = null,
    val clearAccentColor: Boolean = false,
    val islandCornerRadiusDp: Float? = null,
    val accessibilityFeaturesEnabled: Boolean? = null
)

/**
 * Central application state (spec section 2). One immutable snapshot the frontend
 * observes; every field is updated reactively from Stage 1 flows/events.
 */
data class BARApplicationModel(
    val isInitialized: Boolean = false,
    val shizuku: BARShizukuModel = BARShizukuModel(),
    val system: BARSystemModel = BARSystemModel(),
    val permissions: List<BARPermissionModel> = emptyList(),
    val statusBar: BARStatusBarModel = BARStatusBarModel(),
    val island: BARIslandModel = BARIslandModel(),
    val notifications: List<BARNotificationModel> = emptyList(),
    val media: BARMediaModel = BARMediaModel(),
    val battery: BARBatteryModel = BARBatteryModel(),
    val services: BARServiceStateModel = BARServiceStateModel(),
    val theme: BARThemeModel = BARThemeModel(),
    val settings: BARSettingsModel = BARSettingsModel(),
    val features: List<BARFeatureModel> = emptyList(),
    /** Last sanitized system error worth showing, or null when the last operation is healthy. */
    val lastError: String? = null,
    val updatedAtMs: Long = 0L
) {
    fun permission(kind: BARPermissionKindModel): BARPermissionModel? =
        permissions.firstOrNull { it.kind == kind }

    fun feature(feature: BARFeature): BARFeatureModel? =
        features.firstOrNull { it.feature == feature }
}
