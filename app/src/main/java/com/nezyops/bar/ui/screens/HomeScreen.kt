package com.nezyops.bar.ui.screens

import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionStateModel
import com.nezyops.bar.ui.BARPreviewViews
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.preview.BARPreviewEngine
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARVisualTheme

class HomeScreen(private val host: ScreenHost) {
    private val ctx get() = host.activity
    val root = ScrollView(ctx)

    private var prefs: BARFrontendPrefs = BARFrontendPrefs()
    private var theme: BARVisualTheme = host.currentFrontend().activeTheme()
    private var app: BARApplicationModel? = null
    private var coreEnabled: Boolean = false
    private var binding = false

    private lateinit var deviceText: TextView
    private lateinit var statusSummary: TextView
    private lateinit var islandPreviewBox: LinearLayout
    private lateinit var statusPreviewBox: LinearLayout
    private lateinit var systemStatusBox: LinearLayout
    private lateinit var featuresBox: LinearLayout

    init {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 14f), BARUiKit.dp(ctx, 16f), BARUiKit.dp(ctx, 18f))
        }
        root.addView(col)
        col.addView(buildHeader())
        col.addView(buildIslandCard())
        col.addView(buildStatusCard())
        col.addView(buildSystemCard())
        col.addView(buildQuickCard())
        col.addView(buildFeaturesCard())
        col.tag = "rootcol"
    }

    fun setCoreEnabled(enabled: Boolean) {
        coreEnabled = enabled
        bind(app, host.currentFrontend())
    }

    fun bind(appModel: BARApplicationModel?, frontend: BARFrontendState) {
        binding = true
        app = appModel
        prefs = frontend.prefs
        theme = frontend.activeTheme()
        val dev = appModel?.system?.device
        deviceText.text = if (dev == null) "Device info not reported yet"
            else "${dev.manufacturer} ${dev.model} · Android ${dev.androidRelease} (API ${dev.sdkInt})"
        val shizuku = appModel?.shizuku
        statusSummary.text = buildString {
            appendLine(if (appModel == null) "BAR state: loading…" else if (appModel.isInitialized) "BAR is initialised." else "BAR is still initialising.")
            appendLine("Core service: ${if (coreEnabled) "enabled" else "not enabled — tap Enable BAR below"}")
        }.trimEnd()
        rebuildPreviews()
        rebuildSystemStatus()
        rebuildFeatures()
        binding = false
    }

    fun refreshTheme(theme: BARVisualTheme, prefs: BARFrontendPrefs) {
        this.theme = theme
        this.prefs = prefs
        rebuildPreviews()
    }

    private fun rebuildPreviews() {
        val a = app
        val content = if (a != null) BARPreviewEngine.islandContent(a, BARPreviewEngine.kindByLabel(prefs.previewState).takeIf { prefs.previewState != "Idle" }, prefs)
            else BARPreviewEngine.simulated(BARPreviewEngine.kindByLabel(prefs.previewState))
        islandPreviewBox.removeAllViews()
        islandPreviewBox.addView(
            BARPreviewViews.islandPreviewCard(ctx, content, prefs,
                a?.settings ?: com.nezyops.bar.integration.model.BARSettingsModel(), theme, prefs.performanceMode))
        statusPreviewBox.removeAllViews()
        if (a != null) {
            statusPreviewBox.addView(BARPreviewViews.statusBarPreview(ctx, a, a.settings, prefs, theme))
        } else {
            statusPreviewBox.addView(BARUiKit.hint(ctx, theme, "Waiting for BAR state…"))
        }
        stylePreviewCards()
    }

    private fun stylePreviewCards() {
        BARUiKit.applyTheme(root, theme, prefs.performanceMode, prefs,
            if (prefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(ctx) else null)
    }

    private fun buildHeader(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(BARUiKit.text(ctx, "BAR", 26f, theme.primaryText, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        val settingsBtn = BARUiKit.button(ctx, "Settings") { host.switchTab(4) }
        row.addView(settingsBtn)
        card.addView(row)
        deviceText = BARUiKit.text(ctx, "Device info not reported yet", 13.5f, theme.secondaryText, tag = "subtext")
        card.addView(deviceText)
        statusSummary = BARUiKit.text(ctx, "Loading state…", 13.5f, theme.primaryText)
        card.addView(statusSummary)
        card.addView(BARUiKit.hint(ctx, theme, "Everything on this screen is real data from BARFacade. Simulated previews are labelled."))
        return card
    }

    private fun buildIslandCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.tag = "elevated"
        val title = BARUiKit.sectionTitle(ctx, theme, "Dynamic Island preview")
        card.addView(title)
        islandPreviewBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(islandPreviewBox)
        card.addView(BARUiKit.button(ctx, "Customise Island") { host.switchTab(1) })
        return card
    }

    private fun buildStatusCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.tag = "elevated"
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Custom status bar preview"))
        statusPreviewBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(statusPreviewBox)
        card.addView(BARUiKit.hint(ctx, theme, "Clock and battery here are real device values. Indicator elements follow your Status Bar settings."))
        card.addView(BARUiKit.button(ctx, "Customise Status Bar") { host.switchTab(2) })
        return card
    }

    private fun stateChip(ctx: android.content.Context, theme: BARVisualTheme, label: String, state: BARPermissionStateModel?): TextView {
        val ok = state == BARPermissionStateModel.GRANTED || state == BARPermissionStateModel.NOT_REQUIRED
        val txt = when (state) {
            BARPermissionStateModel.GRANTED -> "$label: granted"
            BARPermissionStateModel.NOT_REQUIRED -> "$label: not required"
            BARPermissionStateModel.DENIED -> "$label: needs permission"
            BARPermissionStateModel.UNKNOWN -> "$label: unknown"
            BARPermissionStateModel.UNAVAILABLE -> "$label: unavailable"
            null -> "$label: …"
        }
        return BARUiKit.text(ctx, (if (ok) "● " else "○ ") + txt, 13.5f, theme.primaryText)
    }

    private fun buildSystemCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "System status"))
        systemStatusBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(systemStatusBox)
        return card
    }

    private fun rebuildSystemStatus() {
        systemStatusBox.removeAllViews()
        val a = app ?: run {
            systemStatusBox.addView(BARUiKit.hint(ctx, theme, "Waiting for BAR state…")); return
        }
        fun perm(kind: BARPermissionKindModel) = a.permission(kind)?.state
        systemStatusBox.addView(stateChip(ctx, theme, "Shizuku", if (a.shizuku.connected) BARPermissionStateModel.GRANTED
            else if (a.shizuku.binderAlive) BARPermissionStateModel.DENIED else BARPermissionStateModel.UNAVAILABLE))
        systemStatusBox.addView(BARUiKit.hint(ctx, theme, "Shizuku detail: binder ${if (a.shizuku.binderAlive) "alive" else "dead"} · permission ${a.shizuku.permissionState}"))
        systemStatusBox.addView(stateChip(ctx, theme, "Notification access", perm(BARPermissionKindModel.NOTIFICATION_ACCESS)))
        systemStatusBox.addView(stateChip(ctx, theme, "Overlay", perm(BARPermissionKindModel.OVERLAY)))
        systemStatusBox.addView(BARUiKit.text(ctx,
            "○ Stock status bar: ${a.statusBar.state.name.lowercase().replace("_", " ")}" +
                (if (a.statusBar.hiddenByBAR) " (hidden by BAR, restore point saved)" else ""), 13.5f, theme.primaryText))
        systemStatusBox.addView(BARUiKit.text(ctx,
            "○ Services: ${a.services.activeServices.ifEmpty { listOf("none active") }.joinToString(", ")}", 13.5f, theme.primaryText))
        systemStatusBox.addView(BARUiKit.hint(ctx, theme, "No state here is invented. Unknown/unavailable is shown as unknown/unavailable."))
        stylePreviewCards()
    }

    private fun buildQuickCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Quick actions"))
        fun rowBtns(aLabel: String, a: () -> Unit, bLabel: String, b: () -> Unit) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, BARUiKit.dp(ctx, 4f), 0, BARUiKit.dp(ctx, 4f))
            }
            val b1 = BARUiKit.button(ctx, aLabel, primary = false) { a() }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            val b2 = BARUiKit.button(ctx, bLabel, primary = false) { b() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    setMargins(BARUiKit.dp(ctx, 8f), 0, 0, 0)
                }
            }
            row.addView(b1); row.addView(b2)
            card.addView(row)
        }
        rowBtns("Enable BAR", { host.startBar() }, "Disable BAR", { host.stopBar() })
        rowBtns("Customise Island", { host.switchTab(1) }, "Customise Status Bar", { host.switchTab(2) })
        rowBtns("Open Themes", { host.switchTab(3) }, "Open Permissions", { host.switchTabAndScrollSettingsToPermissions() })
        return card
    }

    private fun buildFeaturesCard(): LinearLayout {
        val card = BARUiKit.card(ctx, theme, theme.spacingDp)
        card.addView(BARUiKit.sectionTitle(ctx, theme, "Feature overview"))
        featuresBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(featuresBox)
        return card
    }

    fun rebuildFeatures() {
        featuresBox.removeAllViews()
        val a = app ?: return
        if (a.features.isEmpty()) {
            featuresBox.addView(BARUiKit.hint(ctx, theme, "Feature availability not reported yet.")); return
        }
        for (f in a.features) {
            featuresBox.addView(BARUiKit.text(ctx,
                "${f.feature.name.lowercase().replace("_", " ")} — ${f.availability.name.lowercase().replace("_", " ")}" +
                    if (f.detail.isNotBlank()) " · ${f.detail}" else "", 13f, theme.primaryText))
        }
    }
}
