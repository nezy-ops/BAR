package com.nezyops.bar.integration.state

import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.integration.feature.BARFeatureManager
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARBatteryModel
import com.nezyops.bar.integration.model.BARCapabilityModel
import com.nezyops.bar.integration.model.BARIslandModel
import com.nezyops.bar.integration.model.BARMediaModel
import com.nezyops.bar.integration.model.BARNotificationModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionModel
import com.nezyops.bar.integration.model.BARServiceStateModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.BARShizukuModel
import com.nezyops.bar.integration.model.BARStatusBarModel
import com.nezyops.bar.integration.model.BARSystemModel
import com.nezyops.bar.integration.model.BARThemeModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Central application state (spec section 2).
 *
 * Holds ONE immutable [BARApplicationModel] snapshot and updates it from Stage 1
 * flows/events via the Android wiring in BARIntegration. Feature availability is
 * recomputed from the snapshot on every update (pure [BARFeatureManager]), so the
 * frontend can never see features that disagree with the underlying state.
 *
 * Pure core: unit-tested without Android. All setters are synchronized because
 * collectors run on IO dispatcher threads.
 */
class BARApplicationStateManager(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    private val _state = MutableStateFlow(BARApplicationModel())
    val state: StateFlow<BARApplicationModel> = _state.asStateFlow()

    val current: BARApplicationModel get() = _state.value

    @Synchronized
    fun setInitialized(initialized: Boolean) {
        mutate { it.copy(isInitialized = initialized) }
    }

    @Synchronized
    fun setShizuku(shizuku: BARShizukuModel) {
        mutate { it.copy(shizuku = shizuku) }
    }

    @Synchronized
    fun setSystem(system: BARSystemModel) {
        mutate { it.copy(system = system) }
    }

    @Synchronized
    fun setCapabilities(capabilities: List<BARCapabilityModel>) {
        mutate { it.copy(system = it.system.copy(capabilities = capabilities, updatedAtMs = clockMs())) }
    }

    @Synchronized
    fun setPermissions(permissions: List<BARPermissionModel>) {
        mutate { it.copy(permissions = permissions) }
    }

    @Synchronized
    fun setStatusBar(statusBar: BARStatusBarModel) {
        mutate { it.copy(statusBar = statusBar) }
    }

    @Synchronized
    fun setIsland(island: BARIslandModel) {
        mutate { it.copy(island = island) }
    }

    @Synchronized
    fun setNotifications(notifications: List<BARNotificationModel>) {
        mutate { it.copy(notifications = notifications) }
    }

    @Synchronized
    fun setMedia(media: BARMediaModel) {
        mutate { it.copy(media = media) }
    }

    @Synchronized
    fun setBattery(battery: BARBatteryModel) {
        mutate { it.copy(battery = battery) }
    }

    @Synchronized
    fun setServices(services: BARServiceStateModel) {
        mutate { it.copy(services = services) }
    }

    @Synchronized
    fun setTheme(theme: BARThemeModel) {
        mutate { it.copy(theme = theme) }
    }

    @Synchronized
    fun setSettings(settings: BARSettingsModel) {
        mutate { it.copy(settings = settings) }
    }

    /** Records a sanitized, frontend-ready error line. Never stores raw payloads. */
    @Synchronized
    fun setError(message: String?) {
        val cleaned = message?.let { BARLog.sanitize(it, 200) }?.takeIf { it.isNotBlank() }
        mutate { it.copy(lastError = cleaned) }
    }

    @Synchronized
    fun clearError() {
        mutate { it.copy(lastError = null) }
    }

    private fun mutate(transform: (BARApplicationModel) -> BARApplicationModel) {
        val next = transform(_state.value).copy(updatedAtMs = clockMs())
        _state.value = next.copy(features = computeFeatures(next))
    }

    private fun computeFeatures(model: BARApplicationModel): List<com.nezyops.bar.integration.model.BARFeatureModel> {
        val inputs = BARFeatureManager.inputsFrom(
            shizukuBinderAlive = model.shizuku.binderAlive,
            shizukuPermissionGranted = model.shizuku.permissionGranted,
            notificationAccessGranted = BARFeatureManager.permissionGranted(
                model.permissions, BARPermissionKindModel.NOTIFICATION_ACCESS
            ),
            overlayGranted = BARFeatureManager.permissionGranted(
                model.permissions, BARPermissionKindModel.OVERLAY
            ),
            coreServiceEnabled = model.services.coreServiceEnabled,
            islandEnabled = model.settings.islandEnabled && model.island.islandEnabled,
            notificationsEnabled = model.settings.notificationsEnabled,
            stockBarIntegrationEnabled = model.settings.stockBarIntegrationEnabled,
            stockBarHidingSupported = model.system.capabilities
                .firstOrNull { it.key == CAPABILITY_STOCK_BAR_HIDING }?.supported,
            overlaySupported = model.system.capabilities
                .firstOrNull { it.key == CAPABILITY_OVERLAY }?.supported,
            hasError = model.lastError != null
        )
        return BARFeatureManager.featuresFor(inputs)
    }

    companion object {
        // Keys must match SystemCapabilityManager (Stage 1).
        const val CAPABILITY_STOCK_BAR_HIDING = "stock_status_bar_hiding"
        const val CAPABILITY_OVERLAY = "overlay_display"
    }
}
