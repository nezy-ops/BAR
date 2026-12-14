package com.nezyops.bar.ui.preview

import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.ui.frontend.BARFrontendPrefs

/**
 * Stage 3 live preview engine (pure).
 *
 * Every preview here is explicitly either REAL (built from a BARApplicationModel
 * snapshot that came through BARFacade) or SIMULATED (sample content chosen by
 * the user from the preview-state chips). Simulated content is always labelled
 * as simulated in the UI and never triggers a real system operation.
 */

enum class BARIslandPreviewKind(val label: String) {
    IDLE("Idle"), NOTIFICATION("Notification"), MUSIC("Music"), CHARGING("Charging"),
    EXPANDED("Expanded"), TIMER("Timer"), INCOMING_CALL("Incoming call"),
    MULTIPLE("Multiple events")
}

data class BARIslandPreviewContent(
    val kind: BARIslandPreviewKind,
    val simulated: Boolean,
    /** e.g. "SIMULATED PREVIEW — not a real event" or "LIVE — real data via BARFacade". */
    val label: String,
    val heading: String,
    val detail: String,
    val iconText: String,
    val expanded: Boolean = false,
    val secondaryHeading: String? = null,
    val secondaryDetail: String? = null,
    val progressPercent: Int? = null,
    val batteryPercent: Int? = null,
    val charging: Boolean = false
)

object BARPreviewEngine {

    val previewStates: List<BARIslandPreviewKind> = BARIslandPreviewKind.entries.toList()

    fun kindByLabel(label: String): BARIslandPreviewKind =
        BARIslandPreviewKind.entries.firstOrNull { it.label == label } ?: BARIslandPreviewKind.IDLE

    /** Simulated sample content. Clearly fake-by-design: used only when the user picks a preview state. */
    fun simulated(kind: BARIslandPreviewKind, batteryPercent: Int? = null, charging: Boolean = false): BARIslandPreviewContent {
        val label = "SIMULATED PREVIEW — test content, not a real event"
        return when (kind) {
            BARIslandPreviewKind.IDLE -> BARIslandPreviewContent(
                kind, true, label, "Idle", "No active event", "●")
            BARIslandPreviewKind.NOTIFICATION -> BARIslandPreviewContent(
                kind, true, label, "Messages", "New message · tap to expand", "◉")
            BARIslandPreviewKind.MUSIC -> BARIslandPreviewContent(
                kind, true, label, "Night Drive", "Nezy Waves · playing", "♪",
                progressPercent = 42)
            BARIslandPreviewKind.CHARGING -> BARIslandPreviewContent(
                kind, true, label, "Charging", "${batteryPercent ?: 68}% · charging", "⚡",
                batteryPercent = batteryPercent ?: 68, charging = true)
            BARIslandPreviewKind.EXPANDED -> BARIslandPreviewContent(
                kind, true, label, "Messages", "New message from a friend", "◉", expanded = true,
                secondaryHeading = "Now playing", secondaryDetail = "Night Drive — Nezy Waves")
            BARIslandPreviewKind.TIMER -> BARIslandPreviewContent(
                kind, true, label, "Timer", "04:32 remaining", "◷", progressPercent = 38)
            BARIslandPreviewKind.INCOMING_CALL -> BARIslandPreviewContent(
                kind, true, label, "Incoming call", "Caller (simulated — BAR has no live call data)", "☎")
            BARIslandPreviewKind.MULTIPLE -> BARIslandPreviewContent(
                kind, true, label, "Messages", "New message · highest priority", "◉",
                secondaryHeading = "Music", secondaryDetail = "Night Drive — paused behind notification")
        }
    }

    /**
     * Real content from the facade snapshot. Returns null when there is no real
     * island event, so the UI falls back to a labelled simulated idle preview
     * instead of inventing a fake "live" event.
     */
    fun real(app: BARApplicationModel): BARIslandPreviewContent? {
        val island = app.island
        val current = island.current
        val battery = app.battery.levelPercent
        if (current == null) {
            return if (island.charging || app.battery.charging) {
                BARIslandPreviewContent(
                    BARIslandPreviewKind.CHARGING, false, "LIVE — real data via BARFacade",
                    "Charging", "${battery ?: "?"}% · charging", "⚡",
                    batteryPercent = battery, charging = true)
            } else null
        }
        val kind = when (current.kind.name) {
            "MUSIC" -> BARIslandPreviewKind.MUSIC
            "CHARGING" -> BARIslandPreviewKind.CHARGING
            else -> BARIslandPreviewKind.NOTIFICATION
        }
        val icon = when (kind) {
            BARIslandPreviewKind.MUSIC -> "♪"
            BARIslandPreviewKind.CHARGING -> "⚡"
            else -> "◉"
        }
        return BARIslandPreviewContent(
            kind = kind, simulated = false, label = "LIVE — real data via BARFacade",
            heading = current.heading, detail = current.detail, iconText = icon,
            batteryPercent = battery, charging = island.charging || app.battery.charging)
    }

    /** What Home/Island should show: explicit user simulation wins; otherwise real, else simulated idle. */
    fun islandContent(
        app: BARApplicationModel,
        selectedPreview: BARIslandPreviewKind?,
        prefs: BARFrontendPrefs
    ): BARIslandPreviewContent {
        if (selectedPreview != null && selectedPreview != BARIslandPreviewKind.IDLE) {
            return simulated(selectedPreview, app.battery.levelPercent, app.battery.charging)
        }
        real(app)?.let { return it }
        return simulated(BARIslandPreviewKind.IDLE, app.battery.levelPercent, prefs.previewState.let { app.battery.charging })
    }

    /** Blend a colour toward white/black by brightness 0..1 (0.5 = unchanged). */
    fun applyBrightness(argb: Int, brightness: Float): Int {
        val b = brightness.coerceIn(0f, 1f)
        val f = (b - 0.5f) * 1.6f
        fun ch(v: Int): Int {
            val nv = if (f >= 0) v + ((255 - v) * f).toInt() else (v * (1f + f)).toInt()
            return nv.coerceIn(0, 255)
        }
        val a = (argb ushr 24) and 0xFF
        val r = ch((argb shr 16) and 0xFF); val g = ch((argb shr 8) and 0xFF); val bl = ch(argb and 0xFF)
        return (a shl 24) or (r shl 16) or (g shl 8) or bl
    }

    fun withAlpha(argb: Int, alphaFloat: Float): Int {
        val a = (alphaFloat.coerceIn(0f, 1f) * 255).toInt()
        return (argb and 0x00FFFFFF) or (a shl 24)
    }
}
