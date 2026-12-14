package com.nezyops.bar.ui.screens

import android.app.Activity
import android.content.pm.PackageManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionStateModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.PermissionRequestOutcome
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.theme.BARDesignSystem
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARPerformanceMode
import com.nezyops.bar.ui.theme.BARThemePresets
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class SettingsScreen(private val host: ScreenHost) {
    private val ctx get() = host.activity
    val root = ScrollView(ctx)
    private var prefs: BARFrontendPrefs = BARFrontendPrefs()
    private var theme: BARVisualTheme = host.currentFrontend().activeTheme()
    private var frontend: BARFrontendState = host.currentFrontend()
    private var app: BARApplicationModel? = null
    private var binding = false
    private var coreEnabled: Boolean = false

    private lateinit var permissionsBox: LinearLayout
    private lateinit var storageBox: LinearLayout
    private lateinit var generalEnableSwitchHolder: LinearLayout

    init {
        prefs = frontend.prefs
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 18f))
        }
        root.addView(col)
        col.addView(sectionCard("General", buildGeneral()))
        col.addView(sectionCard("Permissions", buildPermissions()))
        col.addView(sectionCard("Behaviour", buildBehaviour()))
        col.addView(sectionCard("Appearance", buildAppearance()))
        col.addView(sectionCard("Performance", buildPerformance()))
        col.addView(sectionCard("Storage and data", buildStorage()))
        col.addView(sectionCard("About BAR", buildAbout()))
        col.addView(BARUiKit.hint(ctx, theme, "There are no account settings in BAR — everything here is stored on this device only."))
    }

    private fun sectionCard(title: String, body: LinearLayout): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        val header = BARUiKit.button(ctx, "▾  $title") {
            body.visibility = if (body.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE
        }.apply { gravity = android.view.Gravity.START }
        card.addView(header)
        card.addView(body)
        return card
    }

    fun setCoreEnabled(enabled: Boolean) {
        coreEnabled = enabled
        bind(app, frontend)
    }

    fun bind(appModel: BARApplicationModel?, f: BARFrontendState) {
        binding = true
        app = appModel; frontend = f; prefs = f.prefs; theme = f.activeTheme()
        rebuildPermissions()
        rebuildStorage()
        binding = false
    }

    fun refreshTheme(t: BARVisualTheme, p: BARFrontendPrefs) {
        theme = t; prefs = p
        BARUiKit.applyTheme(root, theme, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
    }

    fun scrollHintToPermissions() {
        host.showMessage("Permissions are in the Permissions section below (tap its header if collapsed).")
        root.post { root.scrollTo(0, BARUiKit.dp(ctx, 260f)) }
    }

    private fun buildGeneral(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        generalEnableSwitchHolder = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(generalEnableSwitchHolder)
        body.addView(BARUiKit.switchRow(ctx, theme, "Start on boot",
            "When BAR is enabled, its boot receiver starts the core service after restart. Android may delay background starts — BAR never claims otherwise.",
            coreEnabled) { checked ->
            if (!binding) {
                if (checked) host.startBar() else host.stopBar()
                host.showMessage("Start-on-boot follows Enable BAR: ${if (checked) "BAR enabled." else "BAR disabled."}")
            }
        })
        body.addView(BARUiKit.button(ctx, "Language (system: ${Locale.getDefault().displayLanguage})…") {
            host.openLocaleSettings()
        })
        body.addView(BARUiKit.hint(ctx, theme, "BAR follows your Android system language. The button opens Android's system language screen."))
        body.addView(BARUiKit.button(ctx, "Theme…") { host.switchTab(3) })
        body.addView(BARUiKit.spinnerRow(ctx, theme, "Default screen on launch",
            listOf("Home", "Island", "Status Bar", "Themes", "Settings"),
            listOf("Home", "Island", "Status Bar", "Themes", "Settings").getOrElse(prefs.defaultTab) { "Home" }) { chosen ->
            val idx = listOf("Home", "Island", "Status Bar", "Themes", "Settings").indexOf(chosen)
            prefs = prefs.copy(defaultTab = idx); host.savePrefs(prefs)
            host.showMessage("Default screen saved: $chosen (applies next time BAR opens).")
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Island enabled (BARFacade)", null, app?.settings?.islandEnabled ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(islandEnabled = checked), "Island enabled")
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Notifications enabled (BARFacade)", null, app?.settings?.notificationsEnabled ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(notificationsEnabled = checked), "Notifications")
        })
        return body
    }

    private fun rebuildGeneralEnableSwitch() {
        generalEnableSwitchHolder.removeAllViews()
        generalEnableSwitchHolder.addView(BARUiKit.switchRow(ctx, theme, "Enable BAR",
            "Starts/stops the BAR core service. This is the same switch as Home → Enable/Disable BAR.",
            coreEnabled) { checked ->
            if (!binding) { if (checked) host.startBar() else host.stopBar() }
        })
    }

    private fun buildPermissions(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        permissionsBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(permissionsBox)
        body.addView(BARUiKit.hint(ctx, theme,
            "BAR requests nothing up front. Notification access, overlay and Shizuku are only needed for the features that use them, and BAR never reports a permission granted falsely."))
        return body
    }

    private fun rebuildPermissions() {
        if (!::permissionsBox.isInitialized) return
        permissionsBox.removeAllViews()
        rebuildGeneralEnableSwitch()
        val a = app
        val perms = a?.permissions.orEmpty()
        if (perms.isEmpty()) {
            permissionsBox.addView(BARUiKit.hint(ctx, theme, "Permission states not reported yet…"))
            return
        }
        for (p in perms) {
            val cell = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, BARUiKit.dp(ctx, 6f), 0, BARUiKit.dp(ctx, 6f)) }
            val stateText = when (p.state) {
                BARPermissionStateModel.GRANTED -> "GRANTED"
                BARPermissionStateModel.NOT_REQUIRED -> "NOT REQUIRED"
                BARPermissionStateModel.DENIED -> "NEEDS PERMISSION"
                BARPermissionStateModel.UNKNOWN -> "UNKNOWN"
                BARPermissionStateModel.UNAVAILABLE -> "UNAVAILABLE"
            }
            cell.addView(BARUiKit.text(ctx, "${p.kind.name.replace("_", " ")}: $stateText", 14f, theme.primaryText, bold = true))
            if (p.purpose.isNotBlank()) cell.addView(BARUiKit.hint(ctx, theme, p.purpose))
            if (p.instructions.isNotBlank()) cell.addView(BARUiKit.hint(ctx, theme, p.instructions))
            when (p.kind) {
                BARPermissionKindModel.SHIZUKU -> cell.addView(BARUiKit.button(ctx, "Request Shizuku permission") { requestPermissionFlow(p.kind) })
                BARPermissionKindModel.NOTIFICATION_ACCESS -> cell.addView(BARUiKit.button(ctx, "Open Notification access settings") {
                    requestPermissionFlow(p.kind)
                })
                BARPermissionKindModel.OVERLAY -> cell.addView(BARUiKit.button(ctx, "Open Overlay permission settings") {
                    requestPermissionFlow(p.kind)
                })
                BARPermissionKindModel.POST_NOTIFICATIONS -> cell.addView(BARUiKit.button(ctx, "Allow notifications") {
                    host.requestPostNotifications()
                })
                BARPermissionKindModel.ACCESSIBILITY_FUTURE -> cell.addView(BARUiKit.hint(ctx, theme,
                    "BAR deliberately never uses Accessibility. There is nothing to enable here."))
            }
            permissionsBox.addView(cell)
        }
    }

    private fun requestPermissionFlow(kind: BARPermissionKindModel) {
        val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return }
        host.scope.launch {
            when (val r = facade.requestPermission(kind)) {
                is BARResult.Success -> {
                    val req = r.value
                    when (req.outcome) {
                        PermissionRequestOutcome.PROMPT_SHOWN ->
                            host.showMessage(req.message + " Approve BAR in the Shizuku prompt, then the state will update.")
                        PermissionRequestOutcome.OPEN_SYSTEM_SETTINGS -> {
                            host.showMessage(req.message)
                            when (kind) {
                                BARPermissionKindModel.NOTIFICATION_ACCESS -> host.openNotificationAccessSettings()
                                BARPermissionKindModel.OVERLAY -> host.openOverlaySettings()
                                else -> Unit
                            }
                        }
                        PermissionRequestOutcome.RUNTIME_PERMISSION_IN_ACTIVITY -> {
                            host.showMessage(req.message)
                            if (kind == BARPermissionKindModel.POST_NOTIFICATIONS) host.requestPostNotifications()
                        }
                        PermissionRequestOutcome.NOT_SUPPORTED -> host.showMessage(req.message)
                    }
                }
                is BARResult.Failure -> host.showMessage(r.error.userMessage)
            }
        }
    }

    private fun buildBehaviour(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(BARUiKit.hint(ctx, theme,
            "Background operation: BAR's core foreground service keeps providers running while enabled. Android battery optimisation can still delay it — use the guidance button below."))
        body.addView(BARUiKit.button(ctx, "Battery optimisation guidance…") { host.openBatteryOptimizationSettings() })
        body.addView(BARUiKit.button(ctx, "Restart BAR services") {
            val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@button }
            host.scope.launch {
                when (val r = facade.restartServices()) {
                    is BARResult.Success -> host.showMessage("Services restart requested (only services you had enabled are restarted).")
                    is BARResult.Failure -> host.showMessage(r.error.userMessage)
                }
            }
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Media items (BARFacade)", null, app?.settings?.mediaItemsEnabled ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(mediaItemsEnabled = checked), "Media items")
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Show battery health (BARFacade)", null, app?.settings?.showBatteryHealth ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showBatteryHealth = checked), "Battery health")
        })
        body.addView(BARUiKit.hint(ctx, theme, "Event handling, notification behaviour and Island behaviour live in the Island tab (Behaviour + Modules)."))
        body.addView(BARUiKit.button(ctx, "Open Island behaviour…") { host.switchTab(1) })
        return body
    }

    private fun buildAppearance(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(BARUiKit.spinnerRow(ctx, theme, "Global design style",
            BARDesignSystem.entries.map { it.label }, theme.system.label) { chosen ->
            val sys = BARDesignSystem.entries.first { it.label == chosen }
            host.applyTheme(BARThemePresets.defaultFor(sys), saveCustom = false)
            host.showMessage("Applied the first ${sys.label} preset globally. Fine-tune presets in Themes.")
        })
        body.addView(BARUiKit.button(ctx, "Accent colour: ${app?.settings?.accentColorArgb?.let { BARUiKit.hex(it) } ?: "theme default"}…") {
            BARUiKit.pickColor(host.activity, "Accent colour", app?.settings?.accentColorArgb ?: theme.accent) { picked ->
                updateSettings(BARSettingsUpdate(accentColorArgb = picked), "Accent colour")
            }
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Use system dynamic colour (Android 12+)",
            "When on, the accent follows Android's system accent. When off, your theme accent (or the custom accent above) is used.",
            prefs.useSystemDynamicColor) { checked ->
            if (!binding) {
                prefs = prefs.copy(useSystemDynamicColor = checked); host.savePrefs(prefs)
                if (checked) updateSettings(BARSettingsUpdate(clearAccentColor = true), "System dynamic colour")
                host.showMessage(if (checked) "System dynamic colour on." else "System dynamic colour off — theme accent used.")
            }
        })
        body.addView(BARUiKit.spinnerRow(ctx, theme, "Light / dark mode", listOf("System", "Light", "Dark"),
            when (app?.settings?.themeMode) { "light" -> "Light"; "dark" -> "Dark"; else -> "System" }) { chosen ->
            val mode = chosen.lowercase()
            updateSettings(BARSettingsUpdate(themeMode = mode), "Theme mode")
            // switch to a matching preset of the same system when Light/Dark is explicit
            val presets = BARThemePresets.bySystem(theme.system)
            val lightPreset = presets.firstOrNull { BARUiKit.luminance(it.background) > 0.5 }
            val darkPreset = presets.firstOrNull { BARUiKit.luminance(it.background) <= 0.5 }
            when (mode) {
                "light" -> lightPreset?.let { host.applyTheme(it, saveCustom = false) }
                "dark" -> darkPreset?.let { host.applyTheme(it, saveCustom = false) }
                else -> Unit
            }
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Animations enabled (BARFacade)", null, app?.settings?.animationEnabled ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(animationEnabled = checked), "Animations")
        })
        body.addView(BARUiKit.sliderRow(ctx, theme, "Animation duration", null, 0f, 2000f,
            (app?.settings?.animationDurationMs ?: 300).toFloat(), { "${it.toInt()}ms" },
            onLive = {}, onDone = { v -> updateSettings(BARSettingsUpdate(animationDurationMs = v.toInt()), "Animation duration") }))
        body.addView(BARUiKit.switchRow(ctx, theme, "Reduce animations (frontend)", "Shortens preview motion regardless of theme speed.", prefs.reduceAnimations) { checked ->
            if (!binding) { prefs = prefs.copy(reduceAnimations = checked); host.savePrefs(prefs) }
        })
        body.addView(BARUiKit.button(ctx, "Open Themes…") { host.switchTab(3) })
        return body
    }

    private fun buildPerformance(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(BARUiKit.hint(ctx, theme,
            "Performance: minimal blur/shadows, reduced animation, low resource use.\n" +
            "Balanced: moderate blur and normal animations.\n" +
            "High Quality: fuller supported glass/reflection/shadow effects."))
        body.addView(BARUiKit.spinnerRow(ctx, theme, "Performance mode",
            BARPerformanceMode.entries.map { it.label }, prefs.performanceMode.label) { chosen ->
            val mode = BARPerformanceMode.entries.first { it.label == chosen }
            prefs = prefs.copy(performanceMode = mode, batterySavingMode = prefs.batterySavingMode && mode == BARPerformanceMode.PERFORMANCE)
            host.savePrefs(prefs)
            host.showMessage("Performance mode: ${mode.label}. Effects update everywhere immediately.")
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Reduce animations", null, prefs.reduceAnimations) { checked ->
            if (!binding) { prefs = prefs.copy(reduceAnimations = checked); host.savePrefs(prefs) }
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Reduce blur", "Sets blur intensity to zero in rendering.", prefs.reduceBlur) { checked ->
            if (!binding) { prefs = prefs.copy(reduceBlur = checked); host.savePrefs(prefs) }
        })
        body.addView(BARUiKit.switchRow(ctx, theme, "Battery-saving preferences",
            "Forces the performance-minded rendering caps (no blur/gradients).", prefs.batterySavingMode) { checked ->
            if (!binding) {
                prefs = prefs.copy(batterySavingMode = checked,
                    performanceMode = if (checked) BARPerformanceMode.PERFORMANCE else prefs.performanceMode)
                host.savePrefs(prefs)
                host.showMessage(if (checked) "Battery-saving on — Performance mode applied." else "Battery-saving off.")
            }
        })
        return body
    }

    private fun buildStorage(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        storageBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        body.addView(storageBox)
        body.addView(BARUiKit.button(ctx, "Export settings (local text)…") {
            val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@button }
            host.scope.launch {
                when (val r = facade.exportConfiguration()) {
                    is BARResult.Success -> BARUiKit.exportDialog(host.activity, "Export BAR settings", r.value)
                    is BARResult.Failure -> host.showMessage(r.error.userMessage)
                }
            }
        })
        body.addView(BARUiKit.button(ctx, "Import settings from text…") {
            BARUiKit.textDialog(host.activity, "Import BAR settings (paste exported text)", "", "Import") { text ->
                val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@textDialog }
                host.scope.launch {
                    when (val r = facade.importConfiguration(text)) {
                        is BARResult.Success -> host.showMessage("Settings imported and saved on this device.")
                        is BARResult.Failure -> BARUiKit.messageDialog(host.activity, "Import failed", r.error.userMessage + "\n\nYour current settings were kept.")
                    }
                }
            }
        })
        body.addView(BARUiKit.button(ctx, "Reset preferences…") {
            BARUiKit.confirm(host.activity, "Reset BAR preferences?",
                "This resets BARFacade settings to defaults. Your custom themes are kept (delete them in Themes if you want them gone). The stock-bar restore point is preserved.",
                "Reset preferences") {
                val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@confirm }
                host.scope.launch {
                    when (val r = facade.resetSettings()) {
                        is BARResult.Success -> host.showMessage("Preferences reset to defaults.")
                        is BARResult.Failure -> host.showMessage(r.error.userMessage)
                    }
                }
            }
        })
        body.addView(BARUiKit.button(ctx, "Clear local event history…") {
            BARUiKit.confirm(host.activity, "Clear local event history?",
                "Local BAR event history is cleared. Notification/media backend data is not uploaded anywhere.", "Clear") {
                val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@confirm }
                host.scope.launch {
                    when (val r = facade.clearEventHistory()) {
                        is BARResult.Success -> host.showMessage("Local event history cleared.")
                        is BARResult.Failure -> host.showMessage(r.error.userMessage)
                    }
                }
            }
        })
        return body
    }

    private fun rebuildStorage() {
        if (!::storageBox.isInitialized) return
        storageBox.removeAllViews()
        val a = app
        storageBox.addView(BARUiKit.text(ctx, "Local storage (this device only)", 14f, theme.primaryText, bold = true))
        storageBox.addView(BARUiKit.hint(ctx, theme, buildString {
            appendLine("• Custom themes saved locally: ${frontend.customThemes.size}")
            appendLine("• Active theme: ${theme.name} (${theme.system.label})")
            appendLine("• Active notifications tracked: ${a?.notifications?.size ?: "not reported yet"}")
            appendLine("• Excluded apps: ${a?.settings?.excludedPackages?.size ?: "not reported yet"}")
            appendLine("• Settings last updated: ${if ((a?.settings?.updatedAtMs ?: 0L) > 0) java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(a!!.settings.updatedAtMs) else "not saved yet"}")
            append("• Accounts/cloud: none. Nothing leaves this device automatically.")
        }))
    }

    private fun buildAbout(): LinearLayout {
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val versionText = try {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val pName = info.versionName ?: "unknown"
            val pCode = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            "$pName (versionCode $pCode)"
        } catch (_: Throwable) { "unknown" }
        body.addView(BARUiKit.text(ctx, "BAR $versionText", 15f, theme.primaryText, bold = true))
        val dev = app?.system?.device
        body.addView(BARUiKit.hint(ctx, theme,
            if (dev == null) "Device compatibility info not reported yet."
            else "Device: ${dev.manufacturer} ${dev.model} · Android ${dev.androidRelease} (API ${dev.sdkInt}) · ABIs ${dev.supportedAbis.joinToString(", ").ifBlank { "unknown" }}"))
        body.addView(BARUiKit.button(ctx, "Open-source licences…") {
            BARUiKit.messageDialog(host.activity, "Open-source licences",
                "BAR is built with open-source components, used under their licences:\n\n" +
                "• AndroidX (Core, Room, DataStore, Lifecycle, Test) — Apache License 2.0\n" +
                "• Kotlin & kotlinx.coroutines — Apache License 2.0\n" +
                "• Shizuku API/Provider (dev.rikka.shizuku) — Apache License 2.0\n" +
                "• JUnit — Eclipse Public License 2.0\n\n" +
                "Full licence texts ship with each library. No proprietary account or cloud service is used by BAR.")
        })
        body.addView(BARUiKit.button(ctx, "Diagnostic information…") {
            host.scope.launch {
                val snap = withContext(Dispatchers.IO) {
                    try { host.engine.diagnosticSnapshot() }
                    catch (t: Throwable) { "Diagnostic snapshot failed: ${t.javaClass.simpleName}" }
                }
                BARUiKit.messageDialog(host.activity, "BAR diagnostics (this device)", snap)
            }
        })
        body.addView(BARUiKit.hint(ctx, theme, "Stage 3 frontend on the Stage 1 backend + Stage 2 BARFacade. No Stage 4 work has been started."))
        return body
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

    companion object {
        fun versionLabel(activity: Activity): String = try {
            val info = activity.packageManager.getPackageInfo(activity.packageName, PackageManager.GET_META_DATA)
            info.versionName ?: "unknown"
        } catch (_: Throwable) { "unknown" }
    }
}
