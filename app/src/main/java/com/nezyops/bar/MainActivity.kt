package com.nezyops.bar

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.nezyops.bar.core.engine.BAREngine
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.integration.facade.BARFacade
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.services.BARCoreService
import com.nezyops.bar.ui.BARUiKit
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.screens.HomeScreen
import com.nezyops.bar.ui.screens.IslandScreen
import com.nezyops.bar.ui.screens.ScreenHost
import com.nezyops.bar.ui.screens.SettingsScreen
import com.nezyops.bar.ui.screens.StatusBarScreen
import com.nezyops.bar.ui.screens.ThemesScreen
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARThemePresets
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Stage 3 frontend shell. Five equal tabs (Home, Island, Status Bar, Themes,
 * Settings) in one activity. Every screen talks to the Stage 2 [BARFacade]
 * through [com.nezyops.bar.ui.screens.ScreenHost]; local theme/frontend storage
 * goes through BARThemeStore. Tab containers are kept alive so screen state is
 * preserved and switching never reloads data.
 */
class MainActivity : Activity(), ScreenHost {

    override val engine: BAREngine get() = app.engine
    private val app get() = application as BARApplication
    override val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    override val activity: Activity get() = this

    private var frontendState: BARFrontendState = BARFrontendState()
    private var appState: BARApplicationModel? = null
    private var currentTheme: BARVisualTheme = BARThemePresets.defaultBarDark
    private var currentPrefs: BARFrontendPrefs = BARFrontendPrefs()
    private var currentTab: Int = 0
    private var initialTabApplied: Boolean = false

    private lateinit var contentFrame: FrameLayout
    private lateinit var navRow: LinearLayout
    private lateinit var homeScreen: HomeScreen
    private lateinit var islandScreen: IslandScreen
    private lateinit var statusBarScreen: StatusBarScreen
    private lateinit var themesScreen: ThemesScreen
    private lateinit var settingsScreen: SettingsScreen
    private val navButtons = mutableListOf<Button>()
    private lateinit var rootLayout: LinearLayout

    override fun facade(): BARFacade? = engine.integration?.facade

    override fun currentFrontend(): BARFrontendState = frontendState
    override fun currentApp(): BARApplicationModel? = appState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildShell()
        // Initialise the integration layer for the frontend (safe to call repeatedly).
        scope.launch {
            facade()?.initialise()
        }
        scope.launch {
            facade()?.observeApplicationState()?.collect { model ->
                appState = model
                bindAll()
            }
        }
        scope.launch {
            app.themeStore.state.collect { state ->
                frontendState = state
                currentTheme = state.activeTheme()
                currentPrefs = state.prefs
                if (!initialTabApplied) {
                    initialTabApplied = true
                    val tab = state.prefs.defaultTab.coerceIn(0, 4)
                    if (tab != 0) switchTab(tab)
                }
                applyThemeEverywhere()
                bindAll()
            }
        }
        scope.launch {
            engine.repository.preferences.coreServiceEnabled.collect { enabled ->
                if (::homeScreen.isInitialized) homeScreen.setCoreEnabled(enabled)
                if (::settingsScreen.isInitialized) settingsScreen.setCoreEnabled(enabled)
            }
        }
    }

    private fun buildShell() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "rootbg"
        }
        contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        rootLayout.addView(contentFrame)

        homeScreen = HomeScreen(this)
        islandScreen = IslandScreen(this)
        statusBarScreen = StatusBarScreen(this)
        themesScreen = ThemesScreen(this)
        settingsScreen = SettingsScreen(this)
        val screens = listOf(homeScreen.root, islandScreen.root, statusBarScreen.root, themesScreen.root, settingsScreen.root)
        for ((i, view) in screens.withIndex()) {
            view.visibility = if (i == 0) View.VISIBLE else View.GONE
            contentFrame.addView(view)
        }

        navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            tag = "nav"
            gravity = Gravity.CENTER
            setPadding(BARUiKit.dp(this@MainActivity, 6f), BARUiKit.dp(this@MainActivity, 6f),
                BARUiKit.dp(this@MainActivity, 6f), BARUiKit.dp(this@MainActivity, 6f))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val labels = listOf("⌂\nHome", "⬭\nIsland", "☰\nStatus Bar", "◐\nThemes", "⚙\nSettings")
        for ((i, label) in labels.withIndex()) {
            val b = Button(this).apply {
                text = label
                isAllCaps = false
                tag = if (i == 0) "navsel" else "nav"
                textSize = 12f
                minHeight = BARUiKit.dp(this@MainActivity, 58f)
                contentDescription = label.replace("\n", " ")
                setOnClickListener { switchTab(i) }
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (i > 0) setMargins(BARUiKit.dp(this@MainActivity, 6f), 0, 0, 0)
                }
            }
            navButtons.add(b)
            navRow.addView(b)
        }
        rootLayout.addView(navRow)
        setContentView(rootLayout)
        applyThemeEverywhere()
    }

    override fun switchTab(index: Int) {
        val tab = index.coerceIn(0, 4)
        currentTab = tab
        val screens = listOf(homeScreen.root, islandScreen.root, statusBarScreen.root, themesScreen.root, settingsScreen.root)
        for ((i, view) in screens.withIndex()) {
            view.visibility = if (i == tab) View.VISIBLE else View.GONE
        }
        for ((i, b) in navButtons.withIndex()) {
            b.tag = if (i == tab) "navsel" else "nav"
        }
        applyThemeEverywhere()
    }

    override fun switchTabAndScrollSettingsToPermissions() {
        switchTab(4)
        settingsScreen.scrollHintToPermissions()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTab != 0) switchTab(0) else super.onBackPressed()
    }

    private fun bindAll() {
        val f = frontendState
        if (::homeScreen.isInitialized) homeScreen.bind(appState, f)
        if (::islandScreen.isInitialized) islandScreen.bind(appState, f)
        if (::statusBarScreen.isInitialized) statusBarScreen.bind(appState, f)
        if (::themesScreen.isInitialized) themesScreen.bind(appState, f)
        if (::settingsScreen.isInitialized) settingsScreen.bind(appState, f)
    }

    private fun applyThemeEverywhere() {
        if (!::rootLayout.isInitialized) return
        val dynamic = if (currentPrefs.useSystemDynamicColor) BARUiKit.systemDynamicAccent(this) else null
        val eff = BARUiKit.effective(currentTheme, currentPrefs.performanceMode, currentPrefs)
        rootLayout.background = BARUiKit.surfaceDrawable(this, currentTheme, eff, "rootbg", dynamic)
        navRow.background = BARUiKit.surfaceDrawable(this, currentTheme, eff, "elevated", dynamic)
        navRow.elevation = BARUiKit.dp(this, BARUiKit.elevationFor(currentTheme, eff, "elevated")).toFloat()
        BARUiKit.applyTheme(rootLayout, currentTheme, currentPrefs.performanceMode, currentPrefs, dynamic)
        // restore nav backgrounds after generic walk (navsel pill / plain nav)
        navRow.background = BARUiKit.surfaceDrawable(this, currentTheme, eff, "elevated", dynamic)
        for ((i, b) in navButtons.withIndex()) {
            if (i == currentTab) {
                b.background = BARUiKit.surfaceDrawable(this, currentTheme, eff, "elevated", dynamic)
                b.elevation = BARUiKit.dp(this, 3f).toFloat()
                b.setTextColor(dynamic ?: currentTheme.accent)
                b.setTypeface(b.typeface, android.graphics.Typeface.BOLD)
            } else {
                b.background = null
                b.elevation = 0f
                b.setTextColor(currentTheme.secondaryText)
                b.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
            }
        }
        if (::homeScreen.isInitialized) homeScreen.refreshTheme(currentTheme, currentPrefs)
        if (::islandScreen.isInitialized) islandScreen.refreshTheme(currentTheme, currentPrefs)
        if (::statusBarScreen.isInitialized) statusBarScreen.refreshTheme(currentTheme, currentPrefs)
        if (::themesScreen.isInitialized) themesScreen.refreshTheme(currentTheme, currentPrefs)
        if (::settingsScreen.isInitialized) settingsScreen.refreshTheme(currentTheme, currentPrefs)
    }

    override fun savePrefs(prefs: BARFrontendPrefs) {
        currentPrefs = prefs
        scope.launch { app.themeStore.savePrefs(prefs) }
    }

    override fun applyTheme(theme: BARVisualTheme, saveCustom: Boolean) {
        currentTheme = theme
        scope.launch {
            if (saveCustom && !theme.isPreset) app.themeStore.upsertTheme(theme, activate = true)
            else app.themeStore.setActiveThemeId(theme.id)
        }
        applyThemeEverywhere()
    }

    override fun showMessage(msg: String) {
        Toast.makeText(this, msg.take(220), Toast.LENGTH_LONG).show()
    }

    override fun coreEnabledNow(): Boolean {
        var result = false
        scope.launch { result = engine.repository.preferences.coreServiceEnabled.first() }
        return result
    }

    override fun startBar() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_POST_NOTIFICATIONS)
            showMessage("Allow notifications so Android shows the BAR core notification, then BAR will start.")
            return
        }
        startCoreNow()
    }

    override fun requestPostNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_POST_NOTIFICATIONS)
        } else {
            showMessage("Notifications are already allowed for BAR.")
        }
    }

    private fun startCoreNow() {
        try {
            BARCoreService.start(this)
            showMessage("BAR core service starting…")
        } catch (t: Throwable) {
            BARLog.e("Starting BARCoreService failed", t)
            showMessage("Could not start BAR core service: ${t.javaClass.simpleName}.")
        }
        engine.refreshDerived()
    }

    override fun stopBar() {
        try {
            BARCoreService.stop(this)
            showMessage("BAR core service stopped. Providers and media monitoring stop with it.")
        } catch (t: Throwable) {
            BARLog.e("Stopping BARCoreService failed", t)
            showMessage("Could not stop BAR core service: ${t.javaClass.simpleName}.")
        }
        engine.refreshDerived()
    }

    @android.annotation.SuppressLint("BatteryLife")
    override fun openBatteryOptimizationSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (t: Throwable) {
                showMessage("Could not open battery optimisation settings: ${t.javaClass.simpleName}. Open Android Settings → Battery → Battery optimisation → BAR and choose unrestricted if available.")
            }
        }
    }

    override fun openNotificationAccessSettings() {
        try { startActivity(engine.permissionManager.notificationAccessIntent()) }
        catch (t: Throwable) { showMessage("Could not open Notification access settings: ${t.javaClass.simpleName}") }
    }

    override fun openOverlaySettings() {
        try { startActivity(engine.permissionManager.overlaySettingsIntent()) }
        catch (t: Throwable) { showMessage("Could not open Overlay permission settings: ${t.javaClass.simpleName}") }
    }

    override fun openLocaleSettings() {
        try { startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (t: Throwable) { showMessage("Could not open language settings: ${t.javaClass.simpleName}") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_POST_NOTIFICATIONS) return
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startCoreNow()
        } else {
            showMessage("Notifications not allowed, so Android may hide the BAR core notification. BAR core was not started by this tap — use Enable BAR again after allowing.")
        }
    }

    override fun onResume() {
        super.onResume()
        scope.launch { facade()?.getPermissionStates() }
    }

    override fun onDestroy() {
        if (::statusBarScreen.isInitialized) statusBarScreen.onDetached()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val REQUEST_POST_NOTIFICATIONS = 2001
    }
}
