package com.nezyops.bar.ui.screens

import android.app.Activity
import com.nezyops.bar.core.engine.BAREngine
import com.nezyops.bar.integration.facade.BARFacade
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.theme.BARFrontendState
import com.nezyops.bar.ui.theme.BARVisualTheme
import kotlinx.coroutines.CoroutineScope

/** Glue the five Stage 3 screens share. All backend access goes through [facade]. */
interface ScreenHost {
    val activity: Activity
    val scope: CoroutineScope
    val engine: BAREngine
    fun facade(): BARFacade?
    fun switchTab(index: Int)
    fun switchTabAndScrollSettingsToPermissions()
    fun savePrefs(prefs: BARFrontendPrefs)
    fun applyTheme(theme: BARVisualTheme, saveCustom: Boolean)
    fun currentFrontend(): BARFrontendState
    fun currentApp(): BARApplicationModel?
    fun showMessage(msg: String)
    fun startBar()
    fun stopBar()
    fun requestPostNotifications()
    fun openNotificationAccessSettings()
    fun openOverlaySettings()
    fun openLocaleSettings()
    fun openBatteryOptimizationSettings()
    fun coreEnabledNow(): Boolean
}
