package com.nezyops.bar.ui.screens

import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.ui.BARPreviewViews
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.launch

class StatusBarScreen(private val host: ScreenHost) {
    private val ctx get() = host.activity
    val root = ScrollView(ctx)
    private var prefs: BARFrontendPrefs = BARFrontendPrefs()
    private var theme: BARVisualTheme = host.currentFrontend().activeTheme()
    private var app: BARApplicationModel? = null
    private var binding = false

    private lateinit var previewBox: LinearLayout
    private lateinit var stockStateText: TextView

    private val tickerHandler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            rebuildPreview()
            tickerHandler.postDelayed(this, 1000)
        }
    }

    init {
        prefs = host.currentFrontend().prefs
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 18f))
        }
        root.addView(col)
        col.addView(buildPreviewCard())
        col.addView(buildLayoutCard())
        col.addView(buildClockCard())
        col.addView(buildBatteryCard())
        col.addView(buildNetworkCard())
        col.addView(buildAppearanceCard())
        col.addView(buildStockCard())
        tickerHandler.post(ticker)
    }

    fun onDetached() { tickerHandler.removeCallbacks(ticker) }

    fun bind(appModel: BARApplicationModel?, frontend: BARFrontendState) {
        binding = true
        app = appModel
        prefs = frontend.prefs
        theme = frontend.activeTheme()
        val sb = appModel?.statusBar
        if (sb != null) {
            stockStateText.text = "Current state: ${sb.state.name.lowercase().replace("_", " ")}" +
                (if (sb.hiddenByBAR) " · hidden by BAR (restore point saved)" else "") +
                (if (sb.savedOriginalPresent) " · saved original present" else "")
        }
        rebuildPreview()
        binding = false
    }

    fun refreshTheme(t: BARVisualTheme, p: BARFrontendPrefs) {
        theme = t; prefs = p
        BARUiKit.applyTheme(root, theme, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
        rebuildPreview()
    }

    private fun rebuildPreview() {
        if (!::previewBox.isInitialized) return
        previewBox.removeAllViews()
        val a = app
        if (a == null) {
            previewBox.addView(BARUiKit.hint(ctx, theme, "Waiting for BAR state…")); return
        }
        previewBox.addView(BARPreviewViews.statusBarPreview(ctx, a, a.settings, prefs, theme))
    }

    private fun buildPreviewCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Live preview"))
        previewBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(previewBox)
        card.addView(BARUiKit.hint(ctx, theme,
            "Clock time and battery level are real device values (updated every second for the clock). " +
            "Wi-Fi/mobile/Bluetooth/DND/location/airplane appear only when you enable them below — BAR does not invent a signal value."))
        return card
    }

    private fun buildLayoutCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Layout"))
        val elements = listOf(
            "clock" to "Clock", "battery" to "Battery", "wifi" to "Wi-Fi", "mobile" to "Mobile",
            "bluetooth" to "Bluetooth", "airplane" to "Airplane mode", "dnd" to "Do not disturb", "location" to "Location"
        )
        for ((key, label) in elements) {
            card.addView(BARUiKit.spinnerRow(ctx, theme, label, listOf("LEFT", "CENTRE", "RIGHT", "HIDDEN"), prefs.sectionOf(key)) { chosen ->
                prefs = prefs.copy(
                    sectionClock = if (key == "clock") chosen else prefs.sectionClock,
                    sectionBattery = if (key == "battery") chosen else prefs.sectionBattery,
                    sectionWifi = if (key == "wifi") chosen else prefs.sectionWifi,
                    sectionMobile = if (key == "mobile") chosen else prefs.sectionMobile,
                    sectionBluetooth = if (key == "bluetooth") chosen else prefs.sectionBluetooth,
                    sectionAirplane = if (key == "airplane") chosen else prefs.sectionAirplane,
                    sectionDnd = if (key == "dnd") chosen else prefs.sectionDnd,
                    sectionLocation = if (key == "location") chosen else prefs.sectionLocation
                )
                host.savePrefs(prefs); rebuildPreview()
            })
        }
        card.addView(BARUiKit.hint(ctx, theme, "Element order within each section (move up/down — drag-and-drop equivalent for a 720p touch screen):"))
        val orderBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        orderBox.tag = "orderbox"
        card.addView(orderBox)
        rebuildOrderList(orderBox)
        fun sSlider(title: String, min: Float, max: Float, v0: Float, fmt: (Float) -> String, set: (Float) -> BARFrontendPrefs) {
            card.addView(BARUiKit.sliderRow(ctx, theme, title, null, min, max, v0, fmt,
                onLive = { prefs = set(it); rebuildPreview() },
                onDone = { prefs = set(it); host.savePrefs(prefs) }))
        }
        sSlider("Element spacing", 0f, 24f, prefs.statusElementSpacingDp, { "${it.toInt()}dp" }) { prefs.copy(statusElementSpacingDp = it) }
        sSlider("Icon size", 10f, 22f, prefs.statusIconSizeSp, { "${it.toInt()}sp" }) { prefs.copy(statusIconSizeSp = it) }
        sSlider("Text size", 9f, 20f, prefs.statusTextSizeSp, { "${it.toInt()}sp" }) { prefs.copy(statusTextSizeSp = it) }
        sSlider("Horizontal padding", 0f, 32f, prefs.statusBarPaddingDp, { "${it.toInt()}dp" }) { prefs.copy(statusBarPaddingDp = it) }
        sSlider("Status bar height", 20f, 48f, prefs.statusBarHeightDp, { "${it.toInt()}dp" }) { prefs.copy(statusBarHeightDp = it) }
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Vertical alignment", listOf("Centre", "Top", "Bottom"), prefs.statusVerticalAlignment) { chosen ->
            prefs = prefs.copy(statusVerticalAlignment = chosen); host.savePrefs(prefs); rebuildPreview()
        })
        card.addView(BARUiKit.button(ctx, "Reset layout") {
            val d = BARFrontendPrefs()
            prefs = prefs.copy(
                sectionClock = d.sectionClock, sectionBattery = d.sectionBattery, sectionWifi = d.sectionWifi,
                sectionMobile = d.sectionMobile, sectionBluetooth = d.sectionBluetooth, sectionAirplane = d.sectionAirplane,
                sectionDnd = d.sectionDnd, sectionLocation = d.sectionLocation, elementOrder = d.elementOrder,
                statusElementSpacingDp = d.statusElementSpacingDp, statusIconSizeSp = d.statusIconSizeSp,
                statusTextSizeSp = d.statusTextSizeSp, statusBarPaddingDp = d.statusBarPaddingDp,
                statusBarHeightDp = d.statusBarHeightDp, statusVerticalAlignment = d.statusVerticalAlignment)
            host.savePrefs(prefs); rebuildPreview(); rebuildOrderList(orderBox)
            host.showMessage("Status bar layout reset. Section dropdowns update on next bind — reopen the tab if needed.")
        })
        return card
    }

    private fun rebuildOrderList(box: LinearLayout) {
        box.removeAllViews()
        val order = prefs.orderedElements().toMutableList()
        val labels = mapOf("clock" to "Clock", "battery" to "Battery", "wifi" to "Wi-Fi", "mobile" to "Mobile",
            "bluetooth" to "Bluetooth", "airplane" to "Airplane", "dnd" to "DND", "location" to "Location")
        for ((idx, key) in order.withIndex()) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, BARUiKit.dp(ctx, 3f), 0, BARUiKit.dp(ctx, 3f))
            }
            row.addView(BARUiKit.text(ctx, labels[key] ?: key, 13.5f, theme.primaryText).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            if (idx > 0) row.addView(BARUiKit.button(ctx, "Move up") {
                val o = prefs.orderedElements().toMutableList()
                val t = o[idx - 1]; o[idx - 1] = o[idx]; o[idx] = t
                prefs = prefs.copy(elementOrder = o.joinToString(","))
                host.savePrefs(prefs); rebuildPreview(); rebuildOrderList(box)
            })
            if (idx < order.lastIndex) row.addView(BARUiKit.button(ctx, "Move down") {
                val o = prefs.orderedElements().toMutableList()
                val t = o[idx + 1]; o[idx + 1] = o[idx]; o[idx] = t
                prefs = prefs.copy(elementOrder = o.joinToString(","))
                host.savePrefs(prefs); rebuildPreview(); rebuildOrderList(box)
            })
            box.addView(row)
        }
    }

    private fun buildClockCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Clock"))
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Hour format", listOf("12-hour", "24-hour"),
            if (prefs.clock24Hour) "24-hour" else "12-hour") { chosen ->
            prefs = prefs.copy(clock24Hour = chosen == "24-hour"); host.savePrefs(prefs); rebuildPreview()
        })
        fun cToggle(title: String, initial: Boolean, set: (Boolean) -> BARFrontendPrefs) {
            card.addView(BARUiKit.switchRow(ctx, theme, title, null, initial) { checked ->
                if (!binding) { prefs = set(checked); host.savePrefs(prefs); rebuildPreview() }
            })
        }
        cToggle("Show seconds", prefs.clockShowSeconds) { prefs.copy(clockShowSeconds = it) }
        cToggle("Show date", prefs.clockShowDate) { prefs.copy(clockShowDate = it) }
        card.addView(BARUiKit.button(ctx, "Custom date format…") {
            BARUiKit.textDialog(host.activity, "Date format pattern",
                prefs.dateFormatPattern, "Save") { text ->
                if (text.isBlank()) { host.showMessage("Format was empty — nothing changed.") }
                else {
                    // validate pattern compiles
                    try { java.text.SimpleDateFormat(text, java.util.Locale.getDefault()).format(System.currentTimeMillis()); Unit }
                    catch (_: Throwable) { host.showMessage("That date pattern is invalid — nothing changed."); return@textDialog }
                    prefs = prefs.copy(dateFormatPattern = text.trim()); host.savePrefs(prefs); rebuildPreview()
                    host.showMessage("Date format saved: ${text.trim()}")
                }
            }
        })
        card.addView(BARUiKit.hint(ctx, theme, "Uses Android date patterns, e.g. EEE d MMM or dd/MM/yyyy. Invalid patterns are rejected."))
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Clock font", listOf("Default", "Monospace", "Serif", "Sans bold"), prefs.clockFont) { chosen ->
            prefs = prefs.copy(clockFont = chosen); host.savePrefs(prefs); rebuildPreview()
        })
        card.addView(BARUiKit.sliderRow(ctx, theme, "Clock size", null, 10f, 22f, prefs.clockSizeSp, { "${it.toInt()}sp" },
            onLive = { prefs = prefs.copy(clockSizeSp = it); rebuildPreview() },
            onDone = { prefs = prefs.copy(clockSizeSp = it); host.savePrefs(prefs) }))
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Clock alignment (preview section)", listOf("Start", "Centre", "End"), prefs.clockAlignment) { chosen ->
            prefs = prefs.copy(clockAlignment = chosen); host.savePrefs(prefs)
            host.showMessage("Clock alignment saved. Use the Layout section dropdowns to place Clock in Left/Centre/Right.")
        })
        return card
    }

    private fun buildBatteryCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Battery"))
        card.addView(BARUiKit.spinnerRow(ctx, theme, "Battery icon style", listOf("Bar + percentage", "Bar only", "Percentage only"), prefs.batteryIconStyle) { chosen ->
            prefs = prefs.copy(batteryIconStyle = chosen); host.savePrefs(prefs); rebuildPreview()
        })
        // facade-backed toggles
        card.addView(BARUiKit.switchRow(ctx, theme, "Show percentage (BARFacade)", null, app?.settings?.showBatteryPercentage ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showBatteryPercentage = checked), "Show percentage")
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Charging indicator (BARFacade)", null, app?.settings?.showChargingState ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showChargingState = checked), "Charging indicator")
        })
        card.addView(BARUiKit.sliderRow(ctx, theme, "Battery text size", null, 9f, 20f, prefs.batteryTextSizeSp, { "${it.toInt()}sp" },
            onLive = { prefs = prefs.copy(batteryTextSizeSp = it); rebuildPreview() },
            onDone = { prefs = prefs.copy(batteryTextSizeSp = it); host.savePrefs(prefs) }))
        card.addView(BARUiKit.colorRow(host.activity, theme, "Battery colour", prefs.batteryColorArgb) { c ->
            prefs = prefs.copy(batteryColorArgb = c); host.savePrefs(prefs); rebuildPreview()
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Low battery warning", "Preview turns the battery text red at/below your threshold when the real battery is low.", prefs.lowBatteryWarning) { checked ->
            if (!binding) { prefs = prefs.copy(lowBatteryWarning = checked); host.savePrefs(prefs); rebuildPreview() }
        })
        card.addView(BARUiKit.sliderRow(ctx, theme, "Low battery threshold", null, 5f, 50f, prefs.lowBatteryThreshold.toFloat(), { "${it.toInt()}%" },
            onLive = { prefs = prefs.copy(lowBatteryThreshold = it.toInt()); rebuildPreview() },
            onDone = { prefs = prefs.copy(lowBatteryThreshold = it.toInt()); host.savePrefs(prefs) }))
        return card
    }

    private fun buildNetworkCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Network"))
        card.addView(BARUiKit.switchRow(ctx, theme, "Wi-Fi indicator (BARFacade)", null, app?.settings?.showConnectivity ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showConnectivity = checked), "Wi-Fi indicator")
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Mobile indicator (preview element)", null, prefs.showMobileIndicator) { checked ->
            if (!binding) { prefs = prefs.copy(showMobileIndicator = checked); host.savePrefs(prefs); rebuildPreview() }
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Signal indicator element", null, prefs.showSignalIndicator) { checked ->
            if (!binding) { prefs = prefs.copy(showSignalIndicator = checked); host.savePrefs(prefs); rebuildPreview() }
        })
        card.addView(BARUiKit.hint(ctx, theme,
            "Network type (e.g. 4G/5G): not exposed to BAR by Android for this app, so it is not shown or faked. " +
            "Internet connectivity detail likewise is not invented. Indicators above only control whether the element appears in the preview."))
        card.addView(BARUiKit.switchRow(ctx, theme, "Bluetooth (BARFacade)", null, app?.settings?.showBluetoothState ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showBluetoothState = checked), "Bluetooth")
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Do not disturb (BARFacade)", null, app?.settings?.showDndState ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showDndState = checked), "Do not disturb")
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Location state (BARFacade)", null, app?.settings?.showLocationState ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(showLocationState = checked), "Location state")
        })
        return card
    }

    private fun buildAppearanceCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Status bar appearance"))
        card.addView(BARUiKit.colorRow(host.activity, theme, "Background colour", prefs.statusBackgroundArgb) { c ->
            prefs = prefs.copy(statusBackgroundArgb = c); host.savePrefs(prefs); rebuildPreview()
        })
        card.addView(BARUiKit.colorRow(host.activity, theme, "Icon colour", prefs.statusIconArgb) { c ->
            prefs = prefs.copy(statusIconArgb = c); host.savePrefs(prefs); rebuildPreview()
        })
        card.addView(BARUiKit.colorRow(host.activity, theme, "Text colour", prefs.statusTextArgb) { c ->
            prefs = prefs.copy(statusTextArgb = c); host.savePrefs(prefs); rebuildPreview()
        })
        fun aSlider(title: String, min: Float, max: Float, v0: Float, fmt: (Float) -> String, set: (Float) -> BARFrontendPrefs) {
            card.addView(BARUiKit.sliderRow(ctx, theme, title, null, min, max, v0, fmt,
                onLive = { prefs = set(it); rebuildPreview() },
                onDone = { prefs = set(it); host.savePrefs(prefs) }))
        }
        aSlider("Transparency", 0f, 0.95f, prefs.statusTransparency, { "${(it * 100).toInt()}%" }) { prefs.copy(statusTransparency = it) }
        aSlider("Blur (preview)", 0f, 1f, prefs.statusBlurIntensity, { "${(it * 100).toInt()}%" }) { prefs.copy(statusBlurIntensity = it) }
        card.addView(BARUiKit.switchRow(ctx, theme, "Show border", null, prefs.statusBorderEnabled) { checked ->
            if (!binding) { prefs = prefs.copy(statusBorderEnabled = checked); host.savePrefs(prefs); rebuildPreview() }
        })
        aSlider("Border thickness", 0f, 4f, prefs.statusBorderThicknessDp, { "${it.toInt()}dp" }) { prefs.copy(statusBorderThicknessDp = it) }
        aSlider("Shadow intensity", 0f, 1f, prefs.statusShadowIntensity, { "${(it * 100).toInt()}%" }) { prefs.copy(statusShadowIntensity = it) }
        aSlider("Custom spacing", 0f, 24f, prefs.statusElementSpacingDp, { "${it.toInt()}dp" }) { prefs.copy(statusElementSpacingDp = it) }
        card.addView(BARUiKit.hint(ctx, theme,
            "Blur note: Performance mode minimises blur. Real Android background blur needs a live overlay window (later rendering stage) — the preview shows transparency/border/shadow honestly instead of faking blur."))
        return card
    }

    private fun buildStockCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Stock status bar integration"))
        stockStateText = BARUiKit.text(ctx, "Current state: …", 13.5f, theme.primaryText)
        card.addView(stockStateText)
        card.addView(BARUiKit.hint(ctx, theme,
            "BAR only reports hidden/restored after verifying it. Restore is always available here."))
        card.addView(BARUiKit.button(ctx, "Check compatibility") {
            val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@button }
            host.scope.launch {
                when (val r = facade.refreshSystemCapabilities()) {
                    is BARResult.Success -> {
                        val body = r.value.joinToString("\n") { "${it.key}: supported=${it.supported ?: "unknown"}, available=${it.available}${if (it.detail.isNotBlank()) " — ${it.detail}" else ""}" }
                        BARUiKit.messageDialog(host.activity, "System capabilities", body.ifBlank { "No capabilities reported." })
                    }
                    is BARResult.Failure -> host.showMessage(r.error.userMessage)
                }
            }
        })
        card.addView(BARUiKit.button(ctx, "Check Shizuku connection") {
            val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@button }
            host.scope.launch {
                when (val r = facade.checkShizukuConnection()) {
                    is BARResult.Success -> BARUiKit.messageDialog(host.activity, "Shizuku",
                        "Binder alive: ${r.value.binderAlive}\nPermission: ${r.value.permissionState}\nGranted: ${r.value.permissionGranted ?: "unknown"}\nConnected: ${r.value.connected}")
                    is BARResult.Failure -> host.showMessage(r.error.userMessage)
                }
            }
        })
        card.addView(BARUiKit.button(ctx, "Hide stock status bar") {
            BARUiKit.confirm(host.activity, "Hide stock status bar?",
                "BAR will use Shizuku to hide the stock bar and verify the result. Nothing is reported hidden unless verified. You can restore it any time with the Restore button below.",
                "Hide") {
                val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@confirm }
                host.scope.launch {
                    when (val r = facade.hideStockStatusBar()) {
                        is BARResult.Success -> BARUiKit.messageDialog(host.activity, "Hide stock bar", r.value.message)
                        is BARResult.Failure -> host.showMessage(r.error.userMessage)
                    }
                }
            }
        })
        card.addView(BARUiKit.button(ctx, "Restore stock status bar", primary = true) {
            BARUiKit.confirm(host.activity, "Restore stock status bar?",
                "BAR will restore the stock status bar from its saved original value and verify the result.",
                "Restore") {
                val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@confirm }
                host.scope.launch {
                    when (val r = facade.restoreStockStatusBar()) {
                        is BARResult.Success -> BARUiKit.messageDialog(host.activity, "Restore stock bar", r.value.message)
                        is BARResult.Failure -> host.showMessage(r.error.userMessage)
                    }
                }
            }
        })
        card.addView(BARUiKit.button(ctx, "Verify current state") {
            val facade = host.facade() ?: run { host.showMessage("BAR integration unavailable."); return@button }
            host.scope.launch {
                when (val r = facade.getStatusBarState()) {
                    is BARResult.Success -> BARUiKit.messageDialog(host.activity, "Stock bar state",
                        "State: ${r.value.state.name}\nHidden by BAR: ${r.value.hiddenByBAR}\nSaved original present: ${r.value.savedOriginalPresent}\nStock integration enabled: ${r.value.stockIntegrationEnabled}")
                    is BARResult.Failure -> host.showMessage(r.error.userMessage)
                }
            }
        })
        card.addView(BARUiKit.switchRow(ctx, theme, "Stock bar integration enabled (BARFacade)", null, app?.statusBar?.stockIntegrationEnabled ?: true) { checked ->
            if (!binding) updateSettings(BARSettingsUpdate(stockBarIntegrationEnabled = checked), "Stock integration")
        })
        return card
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
}
