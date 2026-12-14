package com.nezyops.bar.ui.screens

import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.theme.BARDesignSystem
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARPerformanceMode
import com.nezyops.bar.ui.theme.BARThemeCodec
import com.nezyops.bar.ui.theme.BARThemePresets
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.launch
import java.util.UUID

class ThemesScreen(private val host: ScreenHost) {
    private val ctx get() = host.activity
    val root = ScrollView(ctx)
    private var frontend: BARFrontendState = host.currentFrontend()
    private var theme: BARVisualTheme = frontend.activeTheme()
    private var prefs: BARFrontendPrefs = frontend.prefs
    private var app: BARApplicationModel? = null

    private lateinit var systemsBox: LinearLayout
    private lateinit var presetsBox: LinearLayout
    private lateinit var myThemesBox: LinearLayout
    private lateinit var previewBox: LinearLayout
    private lateinit var builderBox: LinearLayout
    private lateinit var activeLabel: TextView

    private var selectedSystem: BARDesignSystem = theme.system
    private var previewTheme: BARVisualTheme = theme
    private var builderTheme: BARVisualTheme = theme
    private var builderIsNew: Boolean = false

    init {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 18f))
        }
        root.addView(col)
        col.addView(buildIntroCard(col))
        systemsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(systemsBox)
        presetsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(presetsBox)
        val previewCard = BARUiKit.card(ctx, theme, theme.spacingDp)
        previewCard.addView(BARUiKit.sectionTitle(ctx, theme, "Theme preview"))
        previewCard.addView(BARUiKit.hint(ctx, theme, "PREVIEW ONLY until you tap Apply. This sample shows surfaces, buttons, a switch, an Island pill and text in the previewed design system."))
        previewBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        previewCard.addView(previewBox)
        col.addView(previewCard)
        val mineCard = BARUiKit.card(ctx, theme, theme.spacingDp)
        mineCard.addView(BARUiKit.sectionTitle(ctx, theme, "My themes (saved on this device)"))
        myThemesBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        mineCard.addView(myThemesBox)
        val importRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        importRow.addView(BARUiKit.button(ctx, "Import theme from text…") { importThemeFlow() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        mineCard.addView(importRow)
        col.addView(mineCard)
        builderBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(builderBox)
        rebuildSystems(); rebuildPresets(); rebuildMyThemes(); rebuildPreview(previewTheme); rebuildBuilder()
    }

    private fun buildIntroCard(col: LinearLayout): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Themes"))
        activeLabel = BARUiKit.text(ctx, "Active: ${theme.name} (${theme.system.label})", 13.5f, theme.accent, tag = "accenttext")
        card.addView(activeLabel)
        card.addView(BARUiKit.hint(ctx, theme,
            "Four real, global design systems — not just a background colour:\n" +
            "• Neumorphism: soft raised/recessed monochromatic surfaces with light-direction shadows.\n" +
            "• Glassmorphism: translucent panels, bright thin borders, glow and gradient wash.\n" +
            "• Liquid Glass: deeper translucent layered surfaces with a simulated reflective highlight gradient (Android has no physical refraction API used here — labelled simulated).\n" +
            "• Apple Modern: flat, spacious, pill/rounded shapes with strong hierarchy. Exact presets: Snow #F5F5F7 · Midnight #1D1D1F · Silver #AAAAAA · Electric Blue #007AFF.\n" +
            "Applying a theme restyles Home, Island, Status Bar, Settings, dialogs/menus we build, previews and the bottom navigation."))
        return card
    }

    fun bind(appModel: BARApplicationModel?, f: BARFrontendState) {
        app = appModel; frontend = f; theme = f.activeTheme(); prefs = f.prefs
        activeLabel.text = "Active: ${theme.name} (${theme.system.label})"
        if (previewTheme.id == theme.id) previewTheme = theme
        rebuildSystems(); rebuildPresets(); rebuildMyThemes(); rebuildPreview(previewTheme)
    }

    fun refreshTheme(t: BARVisualTheme, p: BARFrontendPrefs) {
        theme = t; prefs = p
        BARUiKit.applyTheme(root, theme, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
    }

    private fun miniPreview(t: BARVisualTheme): LinearLayout {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, BARUiKit.dp(ctx, 6f), 0, BARUiKit.dp(ctx, 6f)) }
        val eff = BARUiKit.effective(t, prefs.performanceMode, prefs)
        fun swatch(role: String, weight: Float): View {
            val v = View(ctx).apply {
                background = BARUiKit.surfaceDrawable(ctx, t, eff, role)
                elevation = BARUiKit.dp(ctx, BARUiKit.elevationFor(t, eff, role)).toFloat()
            }
            v.layoutParams = LinearLayout.LayoutParams(0, BARUiKit.dp(ctx, 44f), weight).apply {
                setMargins(BARUiKit.dp(ctx, 4f), 0, BARUiKit.dp(ctx, 4f), 0)
            }
            return v
        }
        row.addView(swatch("card", 1f)); row.addView(swatch("elevated", 1f)); row.addView(swatch("recessed", 1f))
        val pill = View(ctx).apply {
            background = BARUiKit.surfaceDrawable(ctx, t, eff, "elevated")
            layoutParams = LinearLayout.LayoutParams(BARUiKit.dp(ctx, 90f), BARUiKit.dp(ctx, 28f)).apply {
                gravity = Gravity.CENTER_VERTICAL; setMargins(BARUiKit.dp(ctx, 6f), 0, 0, 0)
            }
            elevation = BARUiKit.dp(ctx, BARUiKit.elevationFor(t, eff, "elevated")).toFloat()
        }
        row.addView(pill)
        return row
    }

    private fun rebuildSystems() {
        systemsBox.removeAllViews()
        for (system in BARDesignSystem.entries) {
            val rep = BARThemePresets.defaultFor(system)
            val card = BARUiKit.card(ctx, theme, theme.spacingDp)
            val isActive = theme.system == system
            val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            header.addView(BARUiKit.sectionTitle(ctx, theme, system.label).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            if (isActive) header.addView(BARUiKit.text(ctx, "● ACTIVE SYSTEM", 11f, theme.accent, bold = true, tag = "accenttext"))
            card.addView(header)
            card.addView(BARUiKit.hint(ctx, theme, systemDescription(system)))
            card.addView(miniPreview(rep))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(BARUiKit.button(ctx, if (isActive) "Active" else "Apply first preset", primary = !isActive) {
                selectedSystem = system
                host.applyTheme(rep, saveCustom = false)
                previewTheme = rep
                rebuildSystems(); rebuildPresets(); rebuildPreview(rep)
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, BARUiKit.dp(ctx, 6f), 0) } })
            row.addView(BARUiKit.button(ctx, "See presets") {
                selectedSystem = system; rebuildSystems(); rebuildPresets()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            card.addView(row)
            systemsBox.addView(card)
        }
    }

    private fun systemDescription(s: BARDesignSystem): String = when (s) {
        BARDesignSystem.NEUMORPHISM -> "Soft raised + recessed monochromatic surfaces, light-direction outer light edge and shadows, large soft radius. Controls: shadow intensity, light direction, surface brightness, raised/recessed, radius, background."
        BARDesignSystem.GLASSMORPHISM -> "Translucent floating panels, thin illuminated borders, glow and optional gradient wash. Controls: transparency, blur, border brightness, gradients, glow, depth, reflection."
        BARDesignSystem.LIQUID_GLASS -> "Deeper layered translucency with a simulated diagonal reflective highlight (not physical refraction). Controls: transparency, reflections, highlight, blur, depth, animation intensity, thickness."
        BARDesignSystem.APPLE_MODERN -> "Minimal flat surfaces, clean type hierarchy, geometric/pill shapes, spacious padding. Includes exact presets Snow #F5F5F7, Midnight #1D1D1F, Silver #AAAAAA, Electric Blue #007AFF."
    }

    private fun rebuildPresets() {
        presetsBox.removeAllViews()
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "${selectedSystem.label} presets"))
        card.addView(BARUiKit.hint(ctx, theme, "Preview shows it in the preview area below. Apply makes it global everywhere."))
        for (preset in BARThemePresets.bySystem(selectedSystem)) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, BARUiKit.dp(ctx, 4f), 0, BARUiKit.dp(ctx, 4f)) }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            texts.addView(BARUiKit.text(ctx, preset.name, 14f, theme.primaryText, bold = preset.id == theme.id))
            texts.addView(BARUiKit.hint(ctx, theme,
                (if (preset.id == theme.id) "ACTIVE · " else "") +
                "bg ${BARUiKit.hex(preset.background)} · accent ${BARUiKit.hex(preset.accent)} · radius ${preset.cornerRadiusDp.toInt()}dp"))
            row.addView(texts)
            row.addView(BARUiKit.button(ctx, "Preview") { previewTheme = preset; rebuildPreview(preset) })
            row.addView(BARUiKit.button(ctx, "Apply", primary = true) {
                previewTheme = preset; host.applyTheme(preset, saveCustom = false); rebuildPreview(preset)
            })
            card.addView(row)
            card.addView(miniPreview(preset))
        }
        presetsBox.addView(card)
    }

    private fun rebuildMyThemes() {
        myThemesBox.removeAllViews()
        val customs = frontend.customThemes
        if (customs.isEmpty()) {
            myThemesBox.addView(BARUiKit.hint(ctx, theme, "No custom themes yet. Build one below and tap Save."))
            return
        }
        for (t in customs) {
            val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, BARUiKit.dp(ctx, 6f), 0, BARUiKit.dp(ctx, 6f)) }
            val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            header.addView(BARUiKit.text(ctx, t.name, 14.5f, theme.primaryText, bold = true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            if (t.id == theme.id) header.addView(BARUiKit.text(ctx, "ACTIVE", 11f, theme.accent, bold = true, tag = "accenttext"))
            cell.addView(header)
            cell.addView(BARUiKit.hint(ctx, theme, "${t.system.label} · bg ${BARUiKit.hex(t.background)} · accent ${BARUiKit.hex(t.accent)}"))
            cell.addView(miniPreview(t))
            val row1 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            fun smallBtn(label: String, primary: Boolean = false, act: () -> Unit): View =
                BARUiKit.button(ctx, label, primary = primary) { act() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(BARUiKit.dp(ctx, 3f), 0, BARUiKit.dp(ctx, 3f), 0) }
                    textSize = 11.5f
                }
            row1.addView(smallBtn("Apply", primary = true) { host.applyTheme(t, saveCustom = false); previewTheme = t; rebuildPreview(t) })
            row1.addView(smallBtn("Preview") { previewTheme = t; rebuildPreview(t) })
            row1.addView(smallBtn("Edit") { builderTheme = t; builderIsNew = false; rebuildBuilder(); host.showMessage("Loaded '${t.name}' into the Custom Theme Builder.") })
            row1.addView(smallBtn("Duplicate") {
                val copy = t.copy(id = "custom_${UUID.randomUUID().toString().take(8)}", name = "${t.name} copy", isPreset = false)
                host.scope.launch { host.currentFrontend().let { }; saveCustomTheme(copy, activate = false); host.showMessage("Duplicated as '${copy.name}'.") }
            })
            cell.addView(row1)
            val row2 = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row2.addView(smallBtn("Rename") {
                BARUiKit.textDialog(host.activity, "Rename theme", t.name, "Rename") { new ->
                    if (new.isBlank()) host.showMessage("Name was empty — nothing changed.")
                    else saveCustomTheme(t.withName(new), activate = t.id == theme.id) { host.showMessage("Renamed to '${new.trim()}'.") }
                }
            })
            row2.addView(smallBtn("Reset") {
                val base = BARThemePresets.byId(t.basePresetId) ?: BARThemePresets.defaultFor(t.system)
                val reset = t.copy(
                    background = base.background, secondaryBackground = base.secondaryBackground, surface = base.surface,
                    elevatedSurface = base.elevatedSurface, accent = base.accent, accentSecondary = base.accentSecondary,
                    primaryText = base.primaryText, secondaryText = base.secondaryText, divider = base.divider,
                    borderColor = base.borderColor, glowColor = base.glowColor, iconColor = base.iconColor,
                    transparency = base.transparency, blurIntensity = base.blurIntensity, shadowIntensity = base.shadowIntensity,
                    borderThicknessDp = base.borderThicknessDp, borderBrightness = base.borderBrightness,
                    glowIntensity = base.glowIntensity, reflectionIntensity = base.reflectionIntensity,
                    gradientAmount = base.gradientAmount, highlightIntensity = base.highlightIntensity, depthDp = base.depthDp,
                    cornerRadiusDp = base.cornerRadiusDp, spacingDp = base.spacingDp, paddingDp = base.paddingDp,
                    animationSpeed = base.animationSpeed, animationIntensity = base.animationIntensity,
                    animationDurationMs = base.animationDurationMs, transitionStyle = base.transitionStyle)
                saveCustomTheme(reset, activate = t.id == theme.id) { host.showMessage("Reset '${t.name}' to its preset base colours/effects.") }
            })
            row2.addView(smallBtn("Export") {
                BARUiKit.exportDialog(host.activity, "Export theme (local text)", BARThemeCodec.encode(t))
            })
            row2.addView(smallBtn("Delete") {
                BARUiKit.confirm(host.activity, "Delete custom theme?", "'${t.name}' will be removed from this device. Built-in presets stay.", "Delete") {
                    host.scope.launch {
                        val store = themeStoreForHost()
                        store.deleteTheme(t.id)
                        host.showMessage("Deleted '${t.name}'.")
                    }
                }
            })
            cell.addView(row2)
            myThemesBox.addView(cell)
        }
    }

    private fun saveCustomTheme(t: BARVisualTheme, activate: Boolean, done: (() -> Unit)? = null) {
        host.scope.launch {
            themeStoreForHost().upsertTheme(t, activate)
            if (activate) host.applyTheme(t, saveCustom = false)
            done?.invoke()
        }
    }

    private fun themeStoreForHost(): com.nezyops.bar.ui.theme.BARThemeStore =
        (host.activity.application as com.nezyops.bar.BARApplication).themeStore

    private fun importThemeFlow() {
        BARUiKit.textDialog(host.activity, "Import theme (paste exported text)", "", "Import") { text ->
            val decoded = BARThemeCodec.decode(text)
            if (decoded == null) {
                host.showMessage("That text is not a valid BAR theme export. Nothing was imported.")
            } else {
                var imported = decoded.copy(isPreset = false)
                if (frontend.customThemes.any { it.id == imported.id } || BARThemePresets.byId(imported.id) != null) {
                    imported = imported.copy(id = "custom_${UUID.randomUUID().toString().take(8)}")
                }
                saveCustomTheme(imported, activate = false) {
                    host.showMessage("Imported '${imported.name}' (${imported.system.label}). Tap Apply in My themes to use it.")
                }
            }
        }
    }

    private fun rebuildPreview(t: BARVisualTheme) {
        previewBox.removeAllViews()
        val sample = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            tag = "card"
            setPadding(BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 14f))
        }
        sample.addView(BARUiKit.text(ctx, t.name, 16f, t.primaryText, bold = true))
        sample.addView(BARUiKit.text(ctx, "Preview text in ${t.system.label}. Secondary text stays readable without effects.", 13f, t.secondaryText, tag = "subtext"))
        sample.addView(miniPreview(t))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val pb = BARUiKit.button(ctx, "Primary button", primary = true) { host.showMessage("Preview button — nothing was applied.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(0, 0, BARUiKit.dp(ctx, 6f), 0) }
        }
        val sb = BARUiKit.button(ctx, "Normal") { host.showMessage("Preview button — nothing was applied.") }.apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        row.addView(pb); row.addView(sb); sample.addView(row)
        // Island pill sample (simulated, labelled)
        val pillLabel = BARUiKit.text(ctx, "SIMULATED PREVIEW — Island pill sample", 11f, t.accent, bold = true, tag = "accenttext")
        sample.addView(pillLabel)
        val a = app
        val islandPrefs = prefs.copy(islandBackgroundArgb = t.surface, islandTextArgb = t.primaryText,
            islandIconArgb = t.accent, islandBorderArgb = t.borderColor)
        val content = com.nezyops.bar.ui.preview.BARPreviewEngine.simulated(
            com.nezyops.bar.ui.preview.BARIslandPreviewKind.MUSIC)
        sample.addView(com.nezyops.bar.ui.BARPreviewViews.islandPill(ctx, content, islandPrefs,
            a?.settings ?: com.nezyops.bar.integration.model.BARSettingsModel(), t, prefs.performanceMode))
        val wrapper = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(sample)
        // style the sample with the PREVIEW theme (not the active one)
        val eff = BARUiKit.effective(t, prefs.performanceMode, prefs)
        sample.background = BARUiKit.surfaceDrawable(ctx, t, eff, "card")
        sample.elevation = BARUiKit.dp(ctx, BARUiKit.elevationFor(t, eff, "card")).toFloat()
        BARUiKit.applyTheme(wrapper, t, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
        // re-apply sample surface after walk (walk used roles) — keep preview theme surface:
        sample.background = BARUiKit.surfaceDrawable(ctx, t, eff, "card")
        previewBox.addView(wrapper)
        previewBox.addView(BARUiKit.hint(ctx, theme,
            "Previewing: ${t.name} · ${t.system.label} · bg ${BARUiKit.hex(t.background)} · surface ${BARUiKit.hex(t.surface)} · accent ${BARUiKit.hex(t.accent)}" +
            if (t.id == theme.id) " · this is the ACTIVE theme" else " · not applied yet"))
    }

    // ---- Custom theme builder -------------------------------------------------

    private fun rebuildBuilder() {
        builderBox.removeAllViews()
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Custom Theme Builder"))
        card.addView(BARUiKit.hint(ctx, theme,
            "Edit colours, effects, shape and animation. The preview below updates live. Save stores it on this device under My themes; Apply makes it global. Cancel discards builder edits and reloads the active theme."))
        val nameInput = EditText(ctx).apply {
            setText(builderTheme.name); hint = "Theme name"
            setTextColor(theme.primaryText); setHintTextColor(theme.secondaryText)
        }
        card.addView(nameInput)
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Design system", BARDesignSystem.entries.map { it.label },
            builderTheme.system.label) { chosen ->
            val sys = BARDesignSystem.entries.first { it.label == chosen }
            val base = BARThemePresets.defaultFor(sys)
            builderTheme = base.copy(id = if (builderIsNew) builderTheme.id else builderTheme.id,
                name = nameInput.text.toString().ifBlank { base.name }, isPreset = false, basePresetId = base.id)
            builderIsNew = true
            rebuildBuilder()
        })
        fun bColor(label: String, get: (BARVisualTheme) -> Int, set: (BARVisualTheme, Int) -> BARVisualTheme) {
            card.addView(BARUiKit.colorRow(host.activity, theme, label, get(builderTheme)) { c ->
                builderTheme = set(builderTheme, c)
                rebuildPreview(builderTheme)
                rebuildBuilder()
            })
        }
        card.addView(BARUiKit.text(ctx, "Colours", 14f, theme.primaryText, bold = true))
        bColor("Background", { it.background }) { t, v -> t.copy(background = v) }
        bColor("Primary surface", { it.surface }) { t, v -> t.copy(surface = v) }
        bColor("Secondary surface", { it.secondaryBackground }) { t, v -> t.copy(secondaryBackground = v) }
        bColor("Primary accent", { it.accent }) { t, v -> t.copy(accent = v) }
        bColor("Secondary accent", { it.accentSecondary }) { t, v -> t.copy(accentSecondary = v) }
        bColor("Text", { it.primaryText }) { t, v -> t.copy(primaryText = v) }
        bColor("Borders", { it.borderColor }) { t, v -> t.copy(borderColor = v) }
        bColor("Icons", { it.iconColor }) { t, v -> t.copy(iconColor = v) }
        bColor("Glow", { it.glowColor }) { t, v -> t.copy(glowColor = v) }

        card.addView(BARUiKit.text(ctx, "Effects", 14f, theme.primaryText, bold = true))
        fun bSlider(label: String, min: Float, max: Float, v0: Float, fmt: (Float) -> String, set: (BARVisualTheme, Float) -> BARVisualTheme) {
            card.addView(BARUiKit.sliderRow(ctx, theme, label, null, min, max, v0, fmt,
                onLive = { builderTheme = set(builderTheme, it); rebuildPreview(builderTheme) },
                onDone = { builderTheme = set(builderTheme, it) }))
        }
        bSlider("Transparency", 0f, 1f, builderTheme.transparency, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(transparency = v) }
        bSlider("Blur (where supported)", 0f, 1f, builderTheme.blurIntensity, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(blurIntensity = v) }
        bSlider("Shadows", 0f, 1f, builderTheme.shadowIntensity, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(shadowIntensity = v) }
        bSlider("Border brightness", 0f, 1f, builderTheme.borderBrightness, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(borderBrightness = v) }
        bSlider("Glow", 0f, 1f, builderTheme.glowIntensity, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(glowIntensity = v) }
        bSlider("Reflections / highlights", 0f, 1f, maxOf(builderTheme.reflectionIntensity, builderTheme.highlightIntensity), { "${(it * 100).toInt()}%" }) { t, v -> t.copy(reflectionIntensity = v, highlightIntensity = v) }
        bSlider("Gradient amount", 0f, 1f, builderTheme.gradientAmount, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(gradientAmount = v) }
        bSlider("Border thickness", 0f, 4f, builderTheme.borderThicknessDp, { "${it.toInt()}dp" }) { t, v -> t.copy(borderThicknessDp = v) }
        bSlider("Surface depth", 0f, 20f, builderTheme.depthDp, { "${it.toInt()}dp" }) { t, v -> t.copy(depthDp = v) }
        bSlider("Light direction (Neumorphism)", 0f, 360f, builderTheme.lightDirectionDegrees, { "${it.toInt()}°" }) { t, v -> t.copy(lightDirectionDegrees = v) }

        card.addView(BARUiKit.text(ctx, "Shape", 14f, theme.primaryText, bold = true))
        bSlider("Corner radius", 0f, 48f, builderTheme.cornerRadiusDp, { "${it.toInt()}dp" }) { t, v -> t.copy(cornerRadiusDp = v) }
        bSlider("Component size", 0.7f, 1.4f, builderTheme.componentScale, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(componentScale = v) }
        bSlider("Spacing", 4f, 32f, builderTheme.spacingDp, { "${it.toInt()}dp" }) { t, v -> t.copy(spacingDp = v) }
        bSlider("Padding", 8f, 32f, builderTheme.paddingDp, { "${it.toInt()}dp" }) { t, v -> t.copy(paddingDp = v) }

        card.addView(BARUiKit.text(ctx, "Animation", 14f, theme.primaryText, bold = true))
        bSlider("Animation speed", 0.25f, 3f, builderTheme.animationSpeed, { "${"%.2f".format(it)}x" }) { t, v -> t.copy(animationSpeed = v) }
        bSlider("Animation intensity", 0f, 1f, builderTheme.animationIntensity, { "${(it * 100).toInt()}%" }) { t, v -> t.copy(animationIntensity = v) }
        bSlider("Animation duration", 0f, 2000f, builderTheme.animationDurationMs.toFloat(), { "${it.toInt()}ms" }) { t, v -> t.copy(animationDurationMs = v.toInt()) }
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Transition style", listOf("Smooth", "Soft", "Fluid", "Clean", "Snappy"),
            builderTheme.transitionStyle) { chosen -> builderTheme = builderTheme.copy(transitionStyle = chosen) })

        card.addView(BARUiKit.hint(ctx, theme,
            "Changes above affect the PREVIEW only until Save/Apply. Blur/reflection values are capped by Performance mode " +
            "(Performance minimises blur/shadows). Liquid Glass highlight is a simulated gradient, not physical refraction."))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun actBtn(label: String, primary: Boolean = false, act: () -> Unit): View =
            BARUiKit.button(ctx, label, primary = primary) { act() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(BARUiKit.dp(ctx, 3f), 0, BARUiKit.dp(ctx, 3f), 0) }
                textSize = 12f
            }
        fun currentBuilderTheme(): BARVisualTheme {
            val nm = nameInput.text.toString().trim()
            var t = builderTheme.copy(name = nm.ifBlank { builderTheme.name }, isPreset = false)
            if (builderIsNew || BARThemePresets.byId(t.id) != null) {
                t = t.copy(id = if (frontend.customThemes.any { it.id == t.id }) t.id else "custom_${UUID.randomUUID().toString().take(8)}",
                    basePresetId = t.basePresetId ?: BARThemePresets.defaultFor(t.system).id)
            }
            return t
        }
        row.addView(actBtn("Save") {
            val t = currentBuilderTheme(); builderTheme = t; builderIsNew = false
            saveCustomTheme(t, activate = false) { host.showMessage("Saved '${t.name}' to My themes (device only). Tap Apply to use it globally.") }
        })
        row.addView(actBtn("Apply", primary = true) {
            val t = currentBuilderTheme(); builderTheme = t; builderIsNew = false
            saveCustomTheme(t, activate = true); host.applyTheme(t, saveCustom = true)
            host.showMessage("Applied '${t.name}' globally.")
        })
        row.addView(actBtn("Reset") {
            val src = if (BARThemePresets.byId(builderTheme.id) != null) builderTheme else
                (BARThemePresets.byId(builderTheme.basePresetId) ?: BARThemePresets.defaultFor(builderTheme.system))
            builderTheme = src.copy(id = builderTheme.id, name = builderTheme.name, isPreset = false, basePresetId = src.id)
            rebuildBuilder(); rebuildPreview(builderTheme)
            host.showMessage("Builder reset to the base preset values (not applied until you tap Apply).")
        })
        row.addView(actBtn("Cancel") {
            builderTheme = theme; builderIsNew = false
            rebuildBuilder(); rebuildPreview(builderTheme)
            host.showMessage("Builder edits discarded. Active theme unchanged: ${theme.name}.")
        })
        card.addView(row)
        builderBox.addView(card)
    }
}
