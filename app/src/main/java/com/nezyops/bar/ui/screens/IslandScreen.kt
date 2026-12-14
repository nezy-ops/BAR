package com.nezyops.bar.ui.screens

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARIslandSettingsModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.MediaCommand
import com.nezyops.bar.ui.BARPreviewViews
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.preview.BARIslandPreviewKind
import com.nezyops.bar.ui.preview.BARPreviewEngine
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARThemePresets
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.launch

class IslandScreen(private val host: ScreenHost) {
    private val ctx get() = host.activity
    val root = ScrollView(ctx)
    private var prefs: BARFrontendPrefs = BARFrontendPrefs()
    private var theme: BARVisualTheme = host.currentFrontend().activeTheme()
    private var app: BARApplicationModel? = null
    private var binding = false
    private var previewKind: BARIslandPreviewKind? = null

    private lateinit var previewBox: LinearLayout
    private lateinit var mediaBox: LinearLayout
    private lateinit var notifBox: LinearLayout
    private lateinit var chargingBox: LinearLayout

    // facade-backed switches kept for syncing
    private val facadeSwitches = mutableMapOf<String, Switch>()

    init {
        prefs = host.currentFrontend().prefs
        previewKind = BARPreviewEngine.kindByLabel(prefs.previewState)
            .takeIf { prefs.previewState != "Idle" }
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 18f))
        }
        root.addView(col)
        col.addView(buildPreviewCard())
        col.addView(buildShapeCard())
        col.addView(buildAppearanceCard())
        col.addView(buildAnimationCard())
        col.addView(buildBehaviourCard())
        col.addView(buildModulesCard())
    }

    fun bind(appModel: BARApplicationModel?, frontend: BARFrontendState) {
        binding = true
        app = appModel
        prefs = frontend.prefs
        theme = frontend.activeTheme()
        // sync facade switches
        val s = appModel?.settings
        facadeSwitches["Island enabled"]?.let { it.isChecked = s?.islandEnabled ?: true }
        facadeSwitches["Media items on Island"]?.let { it.isChecked = s?.mediaItemsEnabled ?: true }
        facadeSwitches["Notifications on Island"]?.let { it.isChecked = s?.notificationsEnabled ?: true }
        rebuildPreview()
        rebuildModules()
        binding = false
    }

    fun refreshTheme(t: BARVisualTheme, p: BARFrontendPrefs) {
        theme = t; prefs = p
        BARUiKit.applyTheme(root, theme, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
        rebuildPreview()
    }

    private fun rebuildPreview() {
        previewBox.removeAllViews()
        val a = app
        val content = if (a != null) BARPreviewEngine.islandContent(a, previewKind, prefs)
            else BARPreviewEngine.simulated(previewKind ?: BARIslandPreviewKind.IDLE)
        previewBox.addView(BARPreviewViews.islandPreviewCard(ctx, content, prefs,
            a?.settings ?: com.nezyops.bar.integration.model.BARSettingsModel(), theme, prefs.performanceMode))
        previewBox.addView(BARUiKit.hint(ctx, theme,
            if (content.simulated) "Simulated preview only — choosing a state never triggers a real Island event."
            else "Live preview from BARFacade. Tap the pill to toggle expanded (preview only)."))
        previewBox.getChildAt(0)?.setOnClickListener {
            if (previewKind == BARIslandPreviewKind.EXPANDED) { previewKind = null; savePrefsNow() }
            else { previewKind = BARIslandPreviewKind.EXPANDED; host.showMessage("Expanded is a preview state — no real event was sent.") }
            host.scope.launch { rebuildPreview() }
        }
    }

    private fun savePrefsNow() { prefs = prefs.copy(previewState = previewKind?.label ?: "Idle"); host.savePrefs(prefs) }

    private fun buildPreviewCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Island preview"))
        previewBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(previewBox)
        card.addView(BARUiKit.hint(ctx, theme, "Preview states:"))
        for (rowIdx in 0..1) {
            val chipsRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, BARUiKit.dp(ctx, 3f), 0, BARUiKit.dp(ctx, 3f))
            }
            for (i in (rowIdx * 4) until minOf(rowIdx * 4 + 4, BARPreviewEngine.previewStates.size)) {
                val kind = BARPreviewEngine.previewStates[i]
                val chip = BARUiKit.button(ctx, kind.label) {
                    previewKind = if (kind == BARIslandPreviewKind.IDLE) null else kind
                    if (prefs.previewState != kind.label) { prefs = prefs.copy(previewState = kind.label); host.savePrefs(prefs) }
                    rebuildPreview()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                        if (i % 4 > 0) setMargins(BARUiKit.dp(ctx, 4f), 0, 0, 0)
                    }
                    textSize = 11f
                    minHeight = BARUiKit.dp(ctx, 44f)
                }
                chipsRow.addView(chip)
            }
            card.addView(chipsRow)
        }
        card.addView(BARUiKit.hint(ctx, theme,
            "Simulated states (Notification/Music/Charging/Expanded/Timer/Call/Multiple) are test content. " +
            "Live content is marked LIVE and comes from BARFacade."))
        return card
    }

    private fun buildShapeCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Shape"))
        card.addView(BARUiKit.hint(ctx, theme, "Size/position values update the preview immediately and are saved locally. Corner radius also saves through BARFacade."))
        fun shapeSlider(title: String, min: Float, max: Float, get: (BARFrontendPrefs) -> Float, fmt: (Float) -> String, set: (BARFrontendPrefs, Float) -> BARFrontendPrefs) {
            card.addView(BARUiKit.sliderRow(ctx, theme, title, null, min, max, get(prefs), fmt,
                onLive = { v -> prefs = set(prefs, v); rebuildPreview() },
                onDone = { v -> prefs = set(prefs, v); host.savePrefs(prefs) }))
        }
        shapeSlider("Capsule width", 80f, 260f, { it.capsuleWidthDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(capsuleWidthDp = v) }
        shapeSlider("Capsule height", 24f, 80f, { it.capsuleHeightDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(capsuleHeightDp = v) }
        shapeSlider("Expanded width", 200f, 380f, { it.expandedWidthDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(expandedWidthDp = v) }
        shapeSlider("Expanded height", 60f, 200f, { it.expandedHeightDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(expandedHeightDp = v) }
        shapeSlider("Expanded corner radius", 0f, 48f, { it.expandedCornerRadiusDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(expandedCornerRadiusDp = v) }
        shapeSlider("Horizontal position", -120f, 120f, { it.horizontalPosition }, { "${it.toInt()}dp" }) { p, v -> p.copy(horizontalPosition = v) }
        shapeSlider("Vertical position", 0f, 90f, { it.verticalPositionDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(verticalPositionDp = v) }
        shapeSlider("Left spacing", 0f, 90f, { it.leftSpacingDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(leftSpacingDp = v) }
        shapeSlider("Right spacing", 0f, 90f, { it.rightSpacingDp }, { "${it.toInt()}dp" }) { p, v -> p.copy(rightSpacingDp = v) }
        // Corner radius is a real facade setting:
        card.addView(BARUiKit.sliderRow(ctx, theme, "Corner radius (saved via BARFacade)", null, 0f, 48f,
            app?.settings?.islandCornerRadiusDp ?: 24f, { "${it.toInt()}dp" },
            onLive = { rebuildPreview() },
            onDone = { v -> updateSettings(BARSettingsUpdate(islandCornerRadiusDp = v), "Corner radius") }))
        card.addView(BARUiKit.button(ctx, "Reset shape") {
            prefs = BARFrontendPrefs().let { d -> prefs.copy(
                capsuleWidthDp = d.capsuleWidthDp, capsuleHeightDp = d.capsuleHeightDp,
                horizontalPosition = 0f, verticalPositionDp = d.verticalPositionDp,
                leftSpacingDp = d.leftSpacingDp, rightSpacingDp = d.rightSpacingDp,
                expandedWidthDp = d.expandedWidthDp, expandedHeightDp = d.expandedHeightDp,
                expandedCornerRadiusDp = d.expandedCornerRadiusDp) }
            host.savePrefs(prefs)
            updateSettings(BARSettingsUpdate(islandCornerRadiusDp = 24f), "Corner radius reset")
            host.showMessage("Island shape reset to defaults. (Reopen this tab if slider positions look stale.)")
        })
        return card
    }

    private fun buildAppearanceCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Appearance"))
        card.addView(BARUiKit.hint(ctx, theme,
            "Preview appearance is saved locally. Blur follows your Performance mode: Performance mode minimises blur/shadows; " +
            "Android background blur for a live overlay window is a Stage 4 rendering concern and is not faked here."))
        // presets
        card.addView(BARUiKit.text(ctx, "Presets", 13.5f, theme.primaryText))
        val presetRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val presets = listOf(
            Triple("Midnight", 0xFF11161C.toInt(), 0xFF29313A.toInt()),
            Triple("Snow", 0xFFFFFFFF.toInt(), 0xFFAAAAAA.toInt()),
            Triple("Ocean", 0xFF0B2A44.toInt(), 0xFF55C8FF.toInt()),
            Triple("Carbon", 0xFF05070A.toInt(), 0xFF55C8FF.toInt())
        )
        for ((i, pr) in presets.withIndex()) {
            val b = BARUiKit.button(ctx, pr.first) {
                prefs = prefs.copy(islandBackgroundArgb = pr.second, islandBorderArgb = pr.third,
                    islandTransparency = 0f)
                host.savePrefs(prefs); rebuildPreview()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) setMargins(BARUiKit.dp(ctx, 6f), 0, 0, 0) }
                textSize = 12f
            }
            presetRow.addView(b)
        }
        card.addView(presetRow)
        fun colorRow(title: String, initial: Int, set: (Int) -> BARFrontendPrefs) {
            card.addView(BARUiKit.colorRow(host.activity, theme, title, initial) { c ->
                prefs = set(c); host.savePrefs(prefs); rebuildPreview()
            })
        }
        colorRow("Background colour", prefs.islandBackgroundArgb) { prefs.copy(islandBackgroundArgb = it) }
        colorRow("Border colour", prefs.islandBorderArgb) { prefs.copy(islandBorderArgb = it) }
        colorRow("Icon colour", prefs.islandIconArgb) { prefs.copy(islandIconArgb = it) }
        colorRow("Text colour", prefs.islandTextArgb) { prefs.copy(islandTextArgb = it) }
        fun fSlider(title: String, min: Float, max: Float, v0: Float, fmt: (Float) -> String, set: (Float) -> BARFrontendPrefs) {
            card.addView(BARUiKit.sliderRow(ctx, theme, title, null, min, max, v0, fmt,
                onLive = { prefs = set(it); rebuildPreview() },
                onDone = { prefs = set(it); host.savePrefs(prefs) }))
        }
        fSlider("Transparency", 0f, 0.95f, prefs.islandTransparency, { "${(it * 100).toInt()}%" }) { prefs.copy(islandTransparency = it) }
        fSlider("Blur intensity (preview)", 0f, 1f, prefs.islandBlurIntensity, { "${(it * 100).toInt()}%" }) { prefs.copy(islandBlurIntensity = it) }
        fSlider("Border thickness", 0f, 4f, prefs.islandBorderThicknessDp, { "${it.toInt()}dp" }) { prefs.copy(islandBorderThicknessDp = it) }
        fSlider("Shadow intensity", 0f, 1f, prefs.islandShadowIntensity, { "${(it * 100).toInt()}%" }) { prefs.copy(islandShadowIntensity = it) }
        fSlider("Glow intensity", 0f, 1f, prefs.islandGlowIntensity, { "${(it * 100).toInt()}%" }) { prefs.copy(islandGlowIntensity = it) }
        fSlider("Surface brightness", 0f, 1f, prefs.islandBrightness, { "${(it * 100).toInt()}%" }) { prefs.copy(islandBrightness = it) }
        card.addView(BARUiKit.button(ctx, "Reset appearance") {
            val d = BARFrontendPrefs()
            prefs = prefs.copy(islandBackgroundArgb = d.islandBackgroundArgb, islandTransparency = 0f,
                islandBlurIntensity = 0f, islandBorderArgb = d.islandBorderArgb,
                islandBorderThicknessDp = d.islandBorderThicknessDp, islandShadowIntensity = d.islandShadowIntensity,
                islandGlowIntensity = d.islandGlowIntensity, islandIconArgb = d.islandIconArgb,
                islandTextArgb = d.islandTextArgb, islandBrightness = d.islandBrightness)
            host.savePrefs(prefs); rebuildPreview()
        })
        return card
    }

    private fun buildAnimationCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Animation"))
        card.addView(BARUiKit.hint(ctx, theme,
            "Global animation on/off and duration are real BARFacade settings. Per-type toggles below are saved " +
            "preview/animation preferences. Reduced animation (Settings) and Performance mode shorten preview motion."))
        card.addView(facadeSwitch("Animations enabled (BARFacade)", app?.settings?.animationEnabled ?: true) { checked ->
            updateSettings(BARSettingsUpdate(animationEnabled = checked), "Animations")
        })
        card.addView(BARUiKit.sliderRow(ctx, theme, "Animation duration", null, 0f, 2000f,
            (app?.settings?.animationDurationMs ?: 300).toFloat(), { "${it.toInt()}ms" },
            onLive = { rebuildPreview() },
            onDone = { v -> updateSettings(BARSettingsUpdate(animationDurationMs = v.toInt()), "Animation duration") }))
        card.addView(BARUiKit.sliderRow(ctx, theme, "Animation intensity (preview)", null, 0f, 1f, prefs.animationIntensity,
            { "${(it * 100).toInt()}%" },
            onLive = { prefs = prefs.copy(animationIntensity = it); rebuildPreview() },
            onDone = { prefs = prefs.copy(animationIntensity = it); host.savePrefs(prefs) }))
        fun animToggle(title: String, initial: Boolean, set: (Boolean) -> BARFrontendPrefs) {
            val row = BARUiKit.switchRow(ctx, theme, title, null, initial) { checked ->
                if (!binding) { prefs = set(checked); host.savePrefs(prefs) }
            }
            card.addView(row)
        }
        animToggle("Opening animation", prefs.animOpening) { prefs.copy(animOpening = it) }
        animToggle("Closing animation", prefs.animClosing) { prefs.copy(animClosing = it) }
        animToggle("Expansion animation", prefs.animExpansion) { prefs.copy(animExpansion = it) }
        animToggle("Notification entrance", prefs.animNotificationIn) { prefs.copy(animNotificationIn = it) }
        animToggle("Notification exit", prefs.animNotificationOut) { prefs.copy(animNotificationOut = it) }
        animToggle("Music transition", prefs.animMusic) { prefs.copy(animMusic = it) }
        animToggle("Charging animation", prefs.animCharging) { prefs.copy(animCharging = it) }
        animToggle("Idle animation", prefs.animIdle) { prefs.copy(animIdle = it) }
        return card
    }

    private fun buildBehaviourCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Behaviour"))
        card.addView(facadeSwitch("Island enabled (BARFacade)", app?.settings?.islandEnabled ?: true) { checked ->
            updateSettings(BARSettingsUpdate(islandEnabled = checked), "Island enabled")
            updateIslandViaFacade()
        })
        card.addView(facadeSwitch("Media items on Island (BARFacade)", app?.settings?.mediaItemsEnabled ?: true) { checked ->
            updateSettings(BARSettingsUpdate(mediaItemsEnabled = checked), "Media items")
            updateIslandViaFacade()
        })
        card.addView(facadeSwitch("Notifications on Island (BARFacade)", app?.settings?.notificationsEnabled ?: true) { checked ->
            updateSettings(BARSettingsUpdate(notificationsEnabled = checked), "Notifications")
        })
        fun bToggle(title: String, initial: Boolean, desc: String?, set: (Boolean) -> BARFrontendPrefs) {
            card.addView(BARUiKit.switchRow(ctx, theme, title, desc, initial) { checked ->
                if (!binding) { prefs = set(checked); host.savePrefs(prefs) }
            })
        }
        bToggle("Automatic expansion", prefs.autoExpansion, "Saved preview/behaviour preference for Island events.", { prefs.copy(autoExpansion = it) })
        bToggle("Swipe interaction", prefs.swipeEnabled, null, { prefs.copy(swipeEnabled = it) })
        bToggle("Event dismissal", prefs.dismissalEnabled, "Allows eligible preview events to be dismissed.", { prefs.copy(dismissalEnabled = it) })
        card.addView(BARUiKit.sliderRow(ctx, theme, "Notification priority", null, 0f, 100f, prefs.notificationPriority.toFloat(),
            { it.toInt().toString() },
            onLive = {}, onDone = { prefs = prefs.copy(notificationPriority = it.toInt()); host.savePrefs(prefs) }))
        card.addView(BARUiKit.sliderRow(ctx, theme, "Event duration", null, 1f, 60f, prefs.eventDurationSec.toFloat(),
            { "${it.toInt()}s" },
            onLive = {}, onDone = { prefs = prefs.copy(eventDurationSec = it.toInt()); host.savePrefs(prefs) }))
        card.addView(BARUiKit.sliderRow(ctx, theme, "Idle timeout", null, 5f, 300f, prefs.idleTimeoutSec.toFloat(),
            { "${it.toInt()}s" },
            onLive = {}, onDone = { prefs = prefs.copy(idleTimeoutSec = it.toInt()); host.savePrefs(prefs) }))
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Multiple events", listOf("Queue by priority", "Highest priority first", "Newest replaces older", "Show combined"), prefs.multipleEventsMode) { chosen ->
            prefs = prefs.copy(multipleEventsMode = chosen); host.savePrefs(prefs)
            host.showMessage("Multiple-event handling preference saved: $chosen")
        })
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Tap behaviour", listOf("Expand", "Open related app", "Toggle media", "Do nothing"), prefs.tapBehaviour) { chosen ->
            prefs = prefs.copy(tapBehaviour = chosen); host.savePrefs(prefs)
            host.showMessage("Tap behaviour saved. It applies to the Island preview interaction in Stage 3; live overlay taps are a later rendering stage.")
        })
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Long-press behaviour", listOf("Show controls", "Dismiss event", "Expand", "Do nothing"), prefs.longPressBehaviour) { chosen ->
            prefs = prefs.copy(longPressBehaviour = chosen); host.savePrefs(prefs)
        })
        return card
    }

    private fun buildModulesCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Modules (real backend where available)"))
        // Notifications module
        card.addView(BARUiKit.text(ctx, "Notifications", 15f, theme.primaryText, bold = true))
        notifBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(notifBox)
        val nToggles = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun nToggle(title: String, initial: Boolean, set: (Boolean) -> BARFrontendPrefs) {
            nToggles.addView(BARUiKit.switchRow(ctx, theme, title, null, initial) { checked ->
                if (!binding) { prefs = set(checked); host.savePrefs(prefs); rebuildPreview() }
            })
        }
        nToggle("Show app name + title", prefs.showNotificationTitle) { prefs.copy(showNotificationTitle = it) }
        nToggle("Show notification preview text", prefs.showNotificationPreview) { prefs.copy(showNotificationPreview = it) }
        nToggle("Group notifications", prefs.notificationGrouping) { prefs.copy(notificationGrouping = it) }
        card.addView(nToggles)
        card.addView(BARUiKit.hint(ctx, theme, "Dismissal from the Island is only offered where Android allows it; BAR does not fake dismissals."))
        // Music
        card.addView(BARUiKit.text(ctx, "Music", 15f, theme.primaryText, bold = true))
        mediaBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(mediaBox)
        // Charging
        card.addView(BARUiKit.text(ctx, "Charging", 15f, theme.primaryText, bold = true))
        chargingBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(chargingBox)
        // Timers (simulated only in Stage 3 — no timer backend)
        card.addView(BARUiKit.text(ctx, "Timers", 15f, theme.primaryText, bold = true))
        card.addView(BARUiKit.hint(ctx, theme,
            "SIMULATED ONLY in Stage 3: BAR has no timer/alarm backend yet, so the Timer preview state uses test content " +
            "and never claims a real timer is running."))
        // Calls
        card.addView(BARUiKit.text(ctx, "Calls", 15f, theme.primaryText, bold = true))
        card.addView(BARUiKit.hint(ctx, theme,
            "UNAVAILABLE: Android call details are not exposed to BAR by the Stage 1/2 backend, so caller info and call " +
            "controls are not faked. The Incoming call preview state is simulated and labelled as such."))
        return card
    }

    private fun rebuildModules() {
        val a = app
        // notifications
        notifBox.removeAllViews()
        val notifs = a?.notifications.orEmpty()
        if (notifs.isEmpty()) {
            notifBox.addView(BARUiKit.hint(ctx, theme,
                "No active notifications reported. Grant Notification access in Settings if you use WhatsApp/Gmail/Telegram etc."))
        } else {
            for (n in notifs.take(8)) {
                val title = if (prefs.showNotificationTitle) (n.title ?: "(no title shown by Android)") else "(hidden by your setting)"
                val body = if (prefs.showNotificationPreview) (n.text ?: "") else "(preview hidden by your setting)"
                notifBox.addView(BARUiKit.text(ctx, "${n.packageName} · $title${if (body.isNotBlank()) " — $body" else ""}", 13f, theme.primaryText))
            }
            if (notifs.size > 8) notifBox.addView(BARUiKit.hint(ctx, theme, "…and ${notifs.size - 8} more"))
        }
        // media
        mediaBox.removeAllViews()
        val media = a?.media
        if (media == null || !media.hasSession) {
            mediaBox.addView(BARUiKit.hint(ctx, theme, media?.detail ?: "No media session reported yet."))
        } else {
            mediaBox.addView(BARUiKit.text(ctx, "${media.title ?: "Unknown title"} — ${media.artist ?: "Unknown artist"}", 13.5f, theme.primaryText))
            mediaBox.addView(BARUiKit.hint(ctx, theme, if (media.isPlaying) "Playing · artwork ${if (media.hasArtwork) "available in the session" else "not provided by the player"}" else "Paused · artwork ${if (media.hasArtwork) "available in the session" else "not provided by the player"}"))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            fun mBtn(label: String, cmd: MediaCommand) {
                row.addView(BARUiKit.button(ctx, label) { sendMedia(cmd) }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(BARUiKit.dp(ctx, 3f), 0, BARUiKit.dp(ctx, 3f), 0) }
                    textSize = 12f
                })
            }
            mBtn("Previous", MediaCommand.PREVIOUS); mBtn(if (media.isPlaying) "Pause" else "Play", if (media.isPlaying) MediaCommand.PAUSE else MediaCommand.PLAY); mBtn("Next", MediaCommand.NEXT)
            mediaBox.addView(row)
        }
        // charging
        chargingBox.removeAllViews()
        val bat = a?.battery
        if (bat == null) {
            chargingBox.addView(BARUiKit.hint(ctx, theme, "Battery state not reported yet."))
        } else {
            chargingBox.addView(BARUiKit.text(ctx,
                "Battery ${bat.levelText} · ${if (bat.charging) "charging" else "not charging"} · health ${bat.health}", 13.5f, theme.primaryText))
            chargingBox.addView(BARUiKit.switchRow(ctx, theme, "Show charging state (BARFacade)",
                "Adds the charging indicator to the Status Bar preview and Island.",
                a.settings.showChargingState) { checked ->
                if (!binding) updateSettings(BARSettingsUpdate(showChargingState = checked), "Show charging state")
            })
        }
    }

    private fun facadeSwitch(title: String, initial: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = BARUiKit.switchRow(ctx, theme, title, null, initial) { checked ->
            if (!binding) onChange(checked)
        }
        // capture the Switch instance for syncing
        fun walk(v: android.view.View) {
            if (v is Switch) { facadeSwitches[title] = v; return }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(row)
        return row
    }

    private fun updateIslandViaFacade() {
        val facade = host.facade() ?: run { host.showMessage("BAR integration is unavailable in this process."); return }
        val s = app?.settings ?: return
        host.scope.launch {
            val r = facade.updateIslandConfiguration(BARIslandSettingsModel(s.islandEnabled, s.mediaItemsEnabled))
            if (r is BARResult.Failure) host.showMessage(r.error.userMessage)
        }
    }

    private fun updateSettings(update: BARSettingsUpdate, label: String) {
        val facade = host.facade() ?: run { host.showMessage("BAR integration is unavailable in this process."); return }
        host.scope.launch {
            when (val r = facade.updateSettings(update)) {
                is BARResult.Success -> host.showMessage("$label saved.")
                is BARResult.Failure -> host.showMessage(r.error.userMessage)
            }
        }
    }

    private fun sendMedia(cmd: MediaCommand) {
        val facade = host.facade() ?: run { host.showMessage("BAR integration is unavailable in this process."); return }
        host.scope.launch {
            when (val r = facade.sendMediaCommand(cmd)) {
                is BARResult.Success -> host.showMessage(if (r.value.hasSession) "Media command sent." else r.value.detail)
                is BARResult.Failure -> host.showMessage(r.error.userMessage)
            }
        }
    }
}
