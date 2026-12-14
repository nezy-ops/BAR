package com.nezyops.bar.ui.frontend

import com.nezyops.bar.ui.theme.BARPerformanceMode

/**
 * Stage 3 frontend-only preferences that have no Stage 2 BARConfiguration field.
 * Fields that DO exist in Stage 2 (island/media/notification toggles, indicator
 * toggles, animation enabled/duration, theme mode, accent, island corner radius)
 * are saved through BARFacade.updateSettings — this model only holds the extra
 * preview/customisation values (Island shape beyond corner radius, status-bar
 * layout, performance mode, default tab...). Persisted locally, pure encode/decode.
 */
data class BARFrontendPrefs(
    // Island shape (dp)
    val capsuleWidthDp: Float = 140f,
    val capsuleHeightDp: Float = 36f,
    val horizontalPosition: Float = 0f,
    val verticalPositionDp: Float = 8f,
    val leftSpacingDp: Float = 12f,
    val rightSpacingDp: Float = 12f,
    val expandedWidthDp: Float = 320f,
    val expandedHeightDp: Float = 110f,
    val expandedCornerRadiusDp: Float = 28f,
    // Island appearance (preview rendering values)
    val islandBackgroundArgb: Int = 0xFF11161C.toInt(),
    val islandTransparency: Float = 0f,
    val islandBlurIntensity: Float = 0f,
    val islandBorderArgb: Int = 0xFF29313A.toInt(),
    val islandBorderThicknessDp: Float = 1f,
    val islandShadowIntensity: Float = 0.5f,
    val islandGlowIntensity: Float = 0.2f,
    val islandIconArgb: Int = 0xFF55C8FF.toInt(),
    val islandTextArgb: Int = 0xFFF5F7FA.toInt(),
    val islandBrightness: Float = 0.5f,
    // Island animation toggles (preview animation preferences)
    val animOpening: Boolean = true,
    val animClosing: Boolean = true,
    val animExpansion: Boolean = true,
    val animNotificationIn: Boolean = true,
    val animNotificationOut: Boolean = true,
    val animMusic: Boolean = true,
    val animCharging: Boolean = true,
    val animIdle: Boolean = false,
    val animationIntensity: Float = 0.7f,
    // Island behaviour
    val autoExpansion: Boolean = true,
    val notificationPriority: Int = 70,
    val eventDurationSec: Int = 6,
    val idleTimeoutSec: Int = 30,
    val multipleEventsMode: String = "Queue by priority",
    val tapBehaviour: String = "Expand",
    val longPressBehaviour: String = "Show controls",
    val swipeEnabled: Boolean = true,
    val dismissalEnabled: Boolean = true,
    val showNotificationTitle: Boolean = true,
    val showNotificationPreview: Boolean = true,
    val notificationGrouping: Boolean = true,
    // Status bar layout/appearance
    val statusBarHeightDp: Float = 28f,
    val statusElementSpacingDp: Float = 8f,
    val statusBarPaddingDp: Float = 12f,
    val statusIconSizeSp: Float = 14f,
    val statusTextSizeSp: Float = 13f,
    val statusVerticalAlignment: String = "Centre",
    val statusBackgroundArgb: Int = 0xFF0B0D10.toInt(),
    val statusTransparency: Float = 0f,
    val statusBlurIntensity: Float = 0f,
    val statusBorderEnabled: Boolean = false,
    val statusBorderThicknessDp: Float = 1f,
    val statusShadowIntensity: Float = 0.3f,
    val statusIconArgb: Int = 0xFFF5F7FA.toInt(),
    val statusTextArgb: Int = 0xFFF5F7FA.toInt(),
    // section assignment per element: LEFT / CENTRE / RIGHT / HIDDEN
    val sectionClock: String = "LEFT",
    val sectionBattery: String = "RIGHT",
    val sectionWifi: String = "RIGHT",
    val sectionMobile: String = "RIGHT",
    val sectionBluetooth: String = "RIGHT",
    val sectionAirplane: String = "RIGHT",
    val sectionDnd: String = "RIGHT",
    val sectionLocation: String = "RIGHT",
    // ordered elements (comma list of keys) for preview order; move up/down edits this
    val elementOrder: String = "clock,battery,wifi,mobile,bluetooth,airplane,dnd,location",
    // Clock
    val clock24Hour: Boolean = false,
    val clockShowSeconds: Boolean = false,
    val clockShowDate: Boolean = false,
    val dateFormatPattern: String = "EEE d MMM",
    val clockFont: String = "Default",
    val clockSizeSp: Float = 14f,
    val clockAlignment: String = "Start",
    // Battery preview
    val batteryIconStyle: String = "Bar + percentage",
    val batteryTextSizeSp: Float = 13f,
    val batteryColorArgb: Int = 0xFFF5F7FA.toInt(),
    val lowBatteryWarning: Boolean = true,
    val lowBatteryThreshold: Int = 20,
    // Network preview toggles (display elements only; no faked signal values)
    val showMobileIndicator: Boolean = true,
    val showSignalIndicator: Boolean = true,
    // App behaviour / performance
    val performanceMode: BARPerformanceMode = BARPerformanceMode.BALANCED,
    val reduceAnimations: Boolean = false,
    val reduceBlur: Boolean = false,
    val batterySavingMode: Boolean = false,
    val useSystemDynamicColor: Boolean = false,
    val defaultTab: Int = 0,
    val previewState: String = "Idle"
) {
    fun orderedElements(): List<String> = elementOrder.split(",").filter { it.isNotBlank() }
    fun sectionOf(element: String): String = when (element) {
        "clock" -> sectionClock; "battery" -> sectionBattery; "wifi" -> sectionWifi
        "mobile" -> sectionMobile; "bluetooth" -> sectionBluetooth; "airplane" -> sectionAirplane
        "dnd" -> sectionDnd; else -> sectionLocation
    }
    fun elementsIn(section: String): List<String> =
        orderedElements().filter { sectionOf(it) == section }
}

object BARFrontendPrefsCodec {
    fun encode(p: BARFrontendPrefs): String {
        val lines = mutableListOf<String>()
        fun put(k: String, v: Any?) { if (v != null) lines.add("$k=$v") }
        put("v", 1)
        put("capsuleWidthDp", p.capsuleWidthDp); put("capsuleHeightDp", p.capsuleHeightDp)
        put("horizontalPosition", p.horizontalPosition); put("verticalPositionDp", p.verticalPositionDp)
        put("leftSpacingDp", p.leftSpacingDp); put("rightSpacingDp", p.rightSpacingDp)
        put("expandedWidthDp", p.expandedWidthDp); put("expandedHeightDp", p.expandedHeightDp)
        put("expandedCornerRadiusDp", p.expandedCornerRadiusDp)
        put("islandBackgroundArgb", p.islandBackgroundArgb); put("islandTransparency", p.islandTransparency)
        put("islandBlurIntensity", p.islandBlurIntensity); put("islandBorderArgb", p.islandBorderArgb)
        put("islandBorderThicknessDp", p.islandBorderThicknessDp); put("islandShadowIntensity", p.islandShadowIntensity)
        put("islandGlowIntensity", p.islandGlowIntensity); put("islandIconArgb", p.islandIconArgb)
        put("islandTextArgb", p.islandTextArgb); put("islandBrightness", p.islandBrightness)
        put("animOpening", p.animOpening); put("animClosing", p.animClosing); put("animExpansion", p.animExpansion)
        put("animNotificationIn", p.animNotificationIn); put("animNotificationOut", p.animNotificationOut)
        put("animMusic", p.animMusic); put("animCharging", p.animCharging); put("animIdle", p.animIdle)
        put("animationIntensity", p.animationIntensity)
        put("autoExpansion", p.autoExpansion); put("notificationPriority", p.notificationPriority)
        put("eventDurationSec", p.eventDurationSec); put("idleTimeoutSec", p.idleTimeoutSec)
        put("multipleEventsMode", p.multipleEventsMode); put("tapBehaviour", p.tapBehaviour)
        put("longPressBehaviour", p.longPressBehaviour); put("swipeEnabled", p.swipeEnabled)
        put("dismissalEnabled", p.dismissalEnabled); put("showNotificationTitle", p.showNotificationTitle)
        put("showNotificationPreview", p.showNotificationPreview); put("notificationGrouping", p.notificationGrouping)
        put("statusBarHeightDp", p.statusBarHeightDp); put("statusElementSpacingDp", p.statusElementSpacingDp)
        put("statusBarPaddingDp", p.statusBarPaddingDp); put("statusIconSizeSp", p.statusIconSizeSp)
        put("statusTextSizeSp", p.statusTextSizeSp); put("statusVerticalAlignment", p.statusVerticalAlignment)
        put("statusBackgroundArgb", p.statusBackgroundArgb); put("statusTransparency", p.statusTransparency)
        put("statusBlurIntensity", p.statusBlurIntensity); put("statusBorderEnabled", p.statusBorderEnabled)
        put("statusBorderThicknessDp", p.statusBorderThicknessDp); put("statusShadowIntensity", p.statusShadowIntensity)
        put("statusIconArgb", p.statusIconArgb); put("statusTextArgb", p.statusTextArgb)
        put("sectionClock", p.sectionClock); put("sectionBattery", p.sectionBattery); put("sectionWifi", p.sectionWifi)
        put("sectionMobile", p.sectionMobile); put("sectionBluetooth", p.sectionBluetooth)
        put("sectionAirplane", p.sectionAirplane); put("sectionDnd", p.sectionDnd); put("sectionLocation", p.sectionLocation)
        put("elementOrder", p.elementOrder)
        put("clock24Hour", p.clock24Hour); put("clockShowSeconds", p.clockShowSeconds); put("clockShowDate", p.clockShowDate)
        put("dateFormatPattern", p.dateFormatPattern); put("clockFont", p.clockFont)
        put("clockSizeSp", p.clockSizeSp); put("clockAlignment", p.clockAlignment)
        put("batteryIconStyle", p.batteryIconStyle); put("batteryTextSizeSp", p.batteryTextSizeSp)
        put("batteryColorArgb", p.batteryColorArgb); put("lowBatteryWarning", p.lowBatteryWarning)
        put("lowBatteryThreshold", p.lowBatteryThreshold); put("showMobileIndicator", p.showMobileIndicator)
        put("showSignalIndicator", p.showSignalIndicator); put("performanceMode", p.performanceMode.name)
        put("reduceAnimations", p.reduceAnimations); put("reduceBlur", p.reduceBlur)
        put("batterySavingMode", p.batterySavingMode); put("useSystemDynamicColor", p.useSystemDynamicColor)
        put("defaultTab", p.defaultTab); put("previewState", p.previewState)
        return lines.joinToString("\n")
    }

    fun decode(text: String?): BARFrontendPrefs {
        if (text.isNullOrBlank()) return BARFrontendPrefs()
        val m = HashMap<String, String>()
        for (raw in text.lineSequence()) {
            val i = raw.indexOf('='); if (i <= 0) continue
            m[raw.substring(0, i).trim()] = raw.substring(i + 1).trim()
        }
        val d = BARFrontendPrefs()
        fun f(k: String, fb: Float) = m[k]?.toFloatOrNull() ?: fb
        fun i(k: String, fb: Int) = m[k]?.toIntOrNull() ?: fb
        fun b(k: String, fb: Boolean) = when (m[k]) { "true" -> true; "false" -> false; else -> fb }
        fun s(k: String, fb: String) = m[k]?.ifBlank { null } ?: fb
        return BARFrontendPrefs(
            capsuleWidthDp = f("capsuleWidthDp", d.capsuleWidthDp).coerceIn(80f, 260f),
            capsuleHeightDp = f("capsuleHeightDp", d.capsuleHeightDp).coerceIn(24f, 80f),
            horizontalPosition = f("horizontalPosition", d.horizontalPosition).coerceIn(-120f, 120f),
            verticalPositionDp = f("verticalPositionDp", d.verticalPositionDp).coerceIn(0f, 90f),
            leftSpacingDp = f("leftSpacingDp", d.leftSpacingDp).coerceIn(0f, 90f),
            rightSpacingDp = f("rightSpacingDp", d.rightSpacingDp).coerceIn(0f, 90f),
            expandedWidthDp = f("expandedWidthDp", d.expandedWidthDp).coerceIn(200f, 380f),
            expandedHeightDp = f("expandedHeightDp", d.expandedHeightDp).coerceIn(60f, 200f),
            expandedCornerRadiusDp = f("expandedCornerRadiusDp", d.expandedCornerRadiusDp).coerceIn(0f, 48f),
            islandBackgroundArgb = i("islandBackgroundArgb", d.islandBackgroundArgb),
            islandTransparency = f("islandTransparency", d.islandTransparency).coerceIn(0f, 0.95f),
            islandBlurIntensity = f("islandBlurIntensity", d.islandBlurIntensity).coerceIn(0f, 1f),
            islandBorderArgb = i("islandBorderArgb", d.islandBorderArgb),
            islandBorderThicknessDp = f("islandBorderThicknessDp", d.islandBorderThicknessDp).coerceIn(0f, 4f),
            islandShadowIntensity = f("islandShadowIntensity", d.islandShadowIntensity).coerceIn(0f, 1f),
            islandGlowIntensity = f("islandGlowIntensity", d.islandGlowIntensity).coerceIn(0f, 1f),
            islandIconArgb = i("islandIconArgb", d.islandIconArgb),
            islandTextArgb = i("islandTextArgb", d.islandTextArgb),
            islandBrightness = f("islandBrightness", d.islandBrightness).coerceIn(0f, 1f),
            animOpening = b("animOpening", d.animOpening), animClosing = b("animClosing", d.animClosing),
            animExpansion = b("animExpansion", d.animExpansion),
            animNotificationIn = b("animNotificationIn", d.animNotificationIn),
            animNotificationOut = b("animNotificationOut", d.animNotificationOut),
            animMusic = b("animMusic", d.animMusic), animCharging = b("animCharging", d.animCharging),
            animIdle = b("animIdle", d.animIdle),
            animationIntensity = f("animationIntensity", d.animationIntensity).coerceIn(0f, 1f),
            autoExpansion = b("autoExpansion", d.autoExpansion),
            notificationPriority = i("notificationPriority", d.notificationPriority).coerceIn(0, 100),
            eventDurationSec = i("eventDurationSec", d.eventDurationSec).coerceIn(1, 60),
            idleTimeoutSec = i("idleTimeoutSec", d.idleTimeoutSec).coerceIn(5, 300),
            multipleEventsMode = s("multipleEventsMode", d.multipleEventsMode),
            tapBehaviour = s("tapBehaviour", d.tapBehaviour),
            longPressBehaviour = s("longPressBehaviour", d.longPressBehaviour),
            swipeEnabled = b("swipeEnabled", d.swipeEnabled), dismissalEnabled = b("dismissalEnabled", d.dismissalEnabled),
            showNotificationTitle = b("showNotificationTitle", d.showNotificationTitle),
            showNotificationPreview = b("showNotificationPreview", d.showNotificationPreview),
            notificationGrouping = b("notificationGrouping", d.notificationGrouping),
            statusBarHeightDp = f("statusBarHeightDp", d.statusBarHeightDp).coerceIn(20f, 48f),
            statusElementSpacingDp = f("statusElementSpacingDp", d.statusElementSpacingDp).coerceIn(0f, 24f),
            statusBarPaddingDp = f("statusBarPaddingDp", d.statusBarPaddingDp).coerceIn(0f, 32f),
            statusIconSizeSp = f("statusIconSizeSp", d.statusIconSizeSp).coerceIn(10f, 22f),
            statusTextSizeSp = f("statusTextSizeSp", d.statusTextSizeSp).coerceIn(9f, 20f),
            statusVerticalAlignment = s("statusVerticalAlignment", d.statusVerticalAlignment),
            statusBackgroundArgb = i("statusBackgroundArgb", d.statusBackgroundArgb),
            statusTransparency = f("statusTransparency", d.statusTransparency).coerceIn(0f, 0.95f),
            statusBlurIntensity = f("statusBlurIntensity", d.statusBlurIntensity).coerceIn(0f, 1f),
            statusBorderEnabled = b("statusBorderEnabled", d.statusBorderEnabled),
            statusBorderThicknessDp = f("statusBorderThicknessDp", d.statusBorderThicknessDp).coerceIn(0f, 4f),
            statusShadowIntensity = f("statusShadowIntensity", d.statusShadowIntensity).coerceIn(0f, 1f),
            statusIconArgb = i("statusIconArgb", d.statusIconArgb), statusTextArgb = i("statusTextArgb", d.statusTextArgb),
            sectionClock = s("sectionClock", d.sectionClock), sectionBattery = s("sectionBattery", d.sectionBattery),
            sectionWifi = s("sectionWifi", d.sectionWifi), sectionMobile = s("sectionMobile", d.sectionMobile),
            sectionBluetooth = s("sectionBluetooth", d.sectionBluetooth), sectionAirplane = s("sectionAirplane", d.sectionAirplane),
            sectionDnd = s("sectionDnd", d.sectionDnd), sectionLocation = s("sectionLocation", d.sectionLocation),
            elementOrder = s("elementOrder", d.elementOrder),
            clock24Hour = b("clock24Hour", d.clock24Hour), clockShowSeconds = b("clockShowSeconds", d.clockShowSeconds),
            clockShowDate = b("clockShowDate", d.clockShowDate), dateFormatPattern = s("dateFormatPattern", d.dateFormatPattern),
            clockFont = s("clockFont", d.clockFont), clockSizeSp = f("clockSizeSp", d.clockSizeSp).coerceIn(10f, 22f),
            clockAlignment = s("clockAlignment", d.clockAlignment),
            batteryIconStyle = s("batteryIconStyle", d.batteryIconStyle),
            batteryTextSizeSp = f("batteryTextSizeSp", d.batteryTextSizeSp).coerceIn(9f, 20f),
            batteryColorArgb = i("batteryColorArgb", d.batteryColorArgb),
            lowBatteryWarning = b("lowBatteryWarning", d.lowBatteryWarning),
            lowBatteryThreshold = i("lowBatteryThreshold", d.lowBatteryThreshold).coerceIn(5, 50),
            showMobileIndicator = b("showMobileIndicator", d.showMobileIndicator),
            showSignalIndicator = b("showSignalIndicator", d.showSignalIndicator),
            performanceMode = runCatching { BARPerformanceMode.valueOf(m["performanceMode"] ?: "") }.getOrNull() ?: d.performanceMode,
            reduceAnimations = b("reduceAnimations", d.reduceAnimations), reduceBlur = b("reduceBlur", d.reduceBlur),
            batterySavingMode = b("batterySavingMode", d.batterySavingMode),
            useSystemDynamicColor = b("useSystemDynamicColor", d.useSystemDynamicColor),
            defaultTab = i("defaultTab", d.defaultTab).coerceIn(0, 4),
            previewState = s("previewState", d.previewState)
        )
    }
}
