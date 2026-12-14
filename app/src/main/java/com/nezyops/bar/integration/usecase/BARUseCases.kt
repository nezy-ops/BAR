package com.nezyops.bar.integration.usecase

import com.nezyops.bar.integration.bridge.BAREventBridge
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.error.runCatchingBAR
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BAREventModel
import com.nezyops.bar.integration.model.BARIslandModel
import com.nezyops.bar.integration.model.BARIslandSettingsModel
import com.nezyops.bar.integration.model.BARPermissionModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.BARShizukuModel
import com.nezyops.bar.integration.model.BARStockBarOperationModel
import com.nezyops.bar.integration.repo.BatteryRepository
import com.nezyops.bar.integration.repo.IslandRepository
import com.nezyops.bar.integration.repo.LocalDataManager
import com.nezyops.bar.integration.repo.MediaRepository
import com.nezyops.bar.integration.repo.NotificationRepository
import com.nezyops.bar.integration.repo.PermissionStateProvider
import com.nezyops.bar.integration.repo.SettingsRepository
import com.nezyops.bar.integration.repo.StatusBarRepository
import com.nezyops.bar.integration.repo.SystemRepository
import kotlinx.coroutines.flow.Flow

/**
 * Stage 2 use-case layer (spec section 4).
 *
 * One class, one responsibility each. Every fallible operation returns a
 * structured [BARResult]; thrown backend errors are translated, never ignored.
 * Observe* use cases expose the repository/bridge flows directly (they cannot
 * fail synchronously; values arrive through the central state manager).
 */

/** Starts/stops BAR's Android services in order. Android-free so ordering is unit-tested. */
interface BARServiceRestarter {
    suspend fun stopAll()
    suspend fun startAll()
}

class InitialiseBARUseCase(
    private val initialise: suspend () -> BARResult<BARApplicationModel>
) {
    suspend operator fun invoke(): BARResult<BARApplicationModel> = initialise()
}

class CheckShizukuConnectionUseCase(private val system: SystemRepository) {
    suspend operator fun invoke(): BARResult<BARShizukuModel> = system.getShizukuState()
}

class CheckSystemCapabilitiesUseCase(private val system: SystemRepository) {
    /** Refreshes via the Stage 1 capability scan, then returns the result. */
    suspend operator fun invoke(refresh: Boolean = true): BARResult<List<com.nezyops.bar.integration.model.BARCapabilityModel>> =
        if (refresh) system.refreshCapabilities() else system.getCapabilities()
}

class CheckRequiredPermissionsUseCase(private val permissions: PermissionStateProvider) {
    suspend operator fun invoke(): BARResult<List<BARPermissionModel>> =
        runCatchingBAR("check permissions") { permissions.snapshot() }
}

class HideStockStatusBarUseCase(private val statusBar: StatusBarRepository) {
    suspend operator fun invoke(): BARResult<BARStockBarOperationModel> =
        statusBar.hideStockStatusBar()
}

class RestoreStockStatusBarUseCase(private val statusBar: StatusBarRepository) {
    suspend operator fun invoke(): BARResult<BARStockBarOperationModel> =
        statusBar.restoreStockStatusBar()
}

class ObserveNotificationsUseCase(private val notifications: NotificationRepository) {
    operator fun invoke(): Flow<List<com.nezyops.bar.integration.model.BARNotificationModel>> =
        notifications.observeNotifications()
}

class ObserveMediaSessionsUseCase(private val media: MediaRepository) {
    operator fun invoke(): Flow<com.nezyops.bar.integration.model.BARMediaModel> =
        media.observeMediaState()
}

class ObserveBatteryStateUseCase(private val battery: BatteryRepository) {
    operator fun invoke(): Flow<com.nezyops.bar.integration.model.BARBatteryModel> =
        battery.observeBatteryState()
}

class ObserveSystemEventsUseCase(private val bridge: BAREventBridge) {
    operator fun invoke(): Flow<BAREventModel> = bridge.events
}

class UpdateIslandConfigurationUseCase(private val island: IslandRepository) {
    suspend operator fun invoke(settings: BARIslandSettingsModel): BARResult<BARIslandModel> =
        island.updateIslandConfiguration(settings)
}

/**
 * Status-bar indicator/display preferences live in the flat settings update
 * (showBatteryPercentage, showConnectivity, ...). They are validated and
 * persisted now; Stage 4 rendering consumes them — this never pretends to render.
 */
class UpdateStatusBarConfigurationUseCase(private val settings: SettingsRepository) {
    suspend operator fun invoke(update: BARSettingsUpdate): BARResult<BARSettingsModel> =
        settings.updateSettings(update)
}

class SaveApplicationSettingsUseCase(private val settings: SettingsRepository) {
    suspend operator fun invoke(update: BARSettingsUpdate): BARResult<BARSettingsModel> =
        settings.updateSettings(update)
}

class RestoreApplicationSettingsUseCase(private val localData: LocalDataManager) {
    suspend operator fun invoke(json: String): BARResult<BARSettingsModel> =
        localData.importConfiguration(json)
}

class RestartBARServicesUseCase(private val restarter: BARServiceRestarter) {
    /** Stop-then-start, in that order; a failure in either step is reported. */
    suspend operator fun invoke(): BARResult<Unit> = runCatchingBAR("restart BAR services") {
        restarter.stopAll()
        restarter.startAll()
    }
}

class ResetApplicationConfigurationUseCase(private val settings: SettingsRepository) {
    suspend operator fun invoke(): BARResult<BARSettingsModel> = settings.resetSettings()
}
