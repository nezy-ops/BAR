package com.nezyops.bar.integration.facade

import com.nezyops.bar.integration.bridge.BAREventBridge
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARBatteryModel
import com.nezyops.bar.integration.model.BARCapabilityModel
import com.nezyops.bar.integration.model.BAREventModel
import com.nezyops.bar.integration.model.BARIslandModel
import com.nezyops.bar.integration.model.BARIslandSettingsModel
import com.nezyops.bar.integration.model.BARMediaModel
import com.nezyops.bar.integration.model.BARNotificationModel
import com.nezyops.bar.integration.model.BARNotificationPreferenceModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionModel
import com.nezyops.bar.integration.model.BARPermissionRequestModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.BARStatusBarModel
import com.nezyops.bar.integration.model.BARStockBarOperationModel
import com.nezyops.bar.integration.model.BridgeEventType
import com.nezyops.bar.integration.model.MediaCommand
import com.nezyops.bar.integration.repo.BatteryRepository
import com.nezyops.bar.integration.repo.IslandRepository
import com.nezyops.bar.integration.repo.LocalDataManager
import com.nezyops.bar.integration.repo.MediaRepository
import com.nezyops.bar.integration.repo.NotificationRepository
import com.nezyops.bar.integration.repo.PermissionStateProvider
import com.nezyops.bar.integration.repo.SettingsRepository
import com.nezyops.bar.integration.repo.StatusBarRepository
import com.nezyops.bar.integration.repo.SystemRepository
import com.nezyops.bar.integration.state.BARApplicationStateManager
import com.nezyops.bar.integration.usecase.BARServiceRestarter
import com.nezyops.bar.integration.usecase.CheckRequiredPermissionsUseCase
import com.nezyops.bar.integration.usecase.CheckShizukuConnectionUseCase
import com.nezyops.bar.integration.usecase.CheckSystemCapabilitiesUseCase
import com.nezyops.bar.integration.usecase.HideStockStatusBarUseCase
import com.nezyops.bar.integration.usecase.InitialiseBARUseCase
import com.nezyops.bar.integration.usecase.ObserveBatteryStateUseCase
import com.nezyops.bar.integration.usecase.ObserveMediaSessionsUseCase
import com.nezyops.bar.integration.usecase.ObserveNotificationsUseCase
import com.nezyops.bar.integration.usecase.ObserveSystemEventsUseCase
import com.nezyops.bar.integration.usecase.ResetApplicationConfigurationUseCase
import com.nezyops.bar.integration.usecase.RestartBARServicesUseCase
import com.nezyops.bar.integration.usecase.RestoreApplicationSettingsUseCase
import com.nezyops.bar.integration.usecase.RestoreStockStatusBarUseCase
import com.nezyops.bar.integration.usecase.SaveApplicationSettingsUseCase
import com.nezyops.bar.integration.usecase.UpdateIslandConfigurationUseCase
import com.nezyops.bar.integration.usecase.UpdateStatusBarConfigurationUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/**
 * Stage 2 frontend contract (spec section 6): the ONE entry point the future
 * Stage 3 frontend uses. It never exposes Shizuku, Android services, Room,
 * NotificationListenerService, MediaSessionManager or service implementations.
 *
 * Every operation returns [BARResult] (or a Flow for observe*). Operations that
 * Stage 2 cannot really perform (e.g. granting notification access itself)
 * return an explicit outcome/failure — never a fake success.
 */
interface BARFacade {

    // Application information
    suspend fun getApplicationState(): BARResult<BARApplicationModel>
    fun observeApplicationState(): StateFlow<BARApplicationModel>

    /** Loads configuration and refreshes all snapshots. Safe to call again. */
    suspend fun initialise(): BARResult<BARApplicationModel>

    // System information
    suspend fun getSystemCapabilities(): BARResult<List<BARCapabilityModel>>
    suspend fun refreshSystemCapabilities(): BARResult<List<BARCapabilityModel>>
    fun observeSystemCapabilities(): Flow<List<BARCapabilityModel>>
    suspend fun checkShizukuConnection(): BARResult<com.nezyops.bar.integration.model.BARShizukuModel>

    // Permissions
    suspend fun getPermissionStates(): BARResult<List<BARPermissionModel>>
    fun observePermissionStates(): Flow<List<BARPermissionModel>>
    suspend fun requestPermission(kind: BARPermissionKindModel): BARResult<BARPermissionRequestModel>

    // Status bar
    suspend fun getStatusBarState(): BARResult<BARStatusBarModel>
    fun observeStatusBarState(): Flow<BARStatusBarModel>
    suspend fun hideStockStatusBar(): BARResult<BARStockBarOperationModel>
    suspend fun restoreStockStatusBar(): BARResult<BARStockBarOperationModel>
    suspend fun updateStatusBarConfiguration(update: BARSettingsUpdate): BARResult<BARSettingsModel>

    // Dynamic Island
    suspend fun getIslandState(): BARResult<BARIslandModel>
    fun observeIslandState(): Flow<BARIslandModel>
    fun observeIslandEvents(): Flow<BAREventModel>
    suspend fun updateIslandConfiguration(settings: BARIslandSettingsModel): BARResult<BARIslandModel>

    // Notifications
    suspend fun getActiveNotifications(): BARResult<List<BARNotificationModel>>
    fun observeNotifications(): Flow<List<BARNotificationModel>>
    suspend fun updateNotificationPreferences(preference: BARNotificationPreferenceModel): BARResult<BARNotificationPreferenceModel>

    // Media
    suspend fun getCurrentMediaSession(): BARResult<BARMediaModel>
    fun observeMediaState(): Flow<BARMediaModel>
    suspend fun sendMediaCommand(command: MediaCommand): BARResult<BARMediaModel>

    // Battery
    suspend fun getBatteryState(): BARResult<BARBatteryModel>
    fun observeBatteryState(): Flow<BARBatteryModel>

    // Settings + local data (spec sections 7/10)
    suspend fun getSettings(): BARResult<BARSettingsModel>
    fun observeSettings(): Flow<BARSettingsModel>
    suspend fun updateSettings(update: BARSettingsUpdate): BARResult<BARSettingsModel>
    suspend fun resetSettings(): BARResult<BARSettingsModel>
    suspend fun exportConfiguration(): BARResult<String>
    suspend fun importConfiguration(json: String): BARResult<BARSettingsModel>
    suspend fun resetApplicationData(): BARResult<Unit>
    suspend fun clearEventHistory(): BARResult<Unit>

    // Services & system events
    suspend fun restartServices(): BARResult<Unit>
    fun observeSystemEvents(): Flow<BAREventModel>
    fun observeEvents(types: Set<BridgeEventType>? = null): Flow<BAREventModel>
}

/**
 * Android-free facade implementation over repositories, the central state
 * manager, the bridge and the permission provider. Unit-tested with fakes.
 */
class BARFacadeImpl(
    private val stateManager: BARApplicationStateManager,
    private val system: SystemRepository,
    private val notifications: NotificationRepository,
    private val media: MediaRepository,
    private val battery: BatteryRepository,
    private val island: IslandRepository,
    private val statusBar: StatusBarRepository,
    private val settings: SettingsRepository,
    private val localData: LocalDataManager,
    private val permissions: PermissionStateProvider,
    private val bridge: BAREventBridge,
    initialise: suspend () -> BARResult<BARApplicationModel>,
    serviceRestarter: BARServiceRestarter
) : BARFacade {

    private val initialiseUseCase = InitialiseBARUseCase(initialise)
    private val checkShizuku = CheckShizukuConnectionUseCase(system)
    private val checkCapabilities = CheckSystemCapabilitiesUseCase(system)
    private val checkPermissions = CheckRequiredPermissionsUseCase(permissions)
    private val hideStockBar = HideStockStatusBarUseCase(statusBar)
    private val restoreStockBar = RestoreStockStatusBarUseCase(statusBar)
    private val observeNotificationsUseCase = ObserveNotificationsUseCase(notifications)
    private val observeMedia = ObserveMediaSessionsUseCase(media)
    private val observeBattery = ObserveBatteryStateUseCase(battery)
    private val observeSystemEventsUseCase = ObserveSystemEventsUseCase(bridge)
    private val updateIsland = UpdateIslandConfigurationUseCase(island)
    private val updateStatusBarConfig = UpdateStatusBarConfigurationUseCase(settings)
    private val saveSettings = SaveApplicationSettingsUseCase(settings)
    private val restoreSettings = RestoreApplicationSettingsUseCase(localData)
    private val restartServicesUseCase = RestartBARServicesUseCase(serviceRestarter)
    private val resetConfiguration = ResetApplicationConfigurationUseCase(settings)

    override suspend fun getApplicationState(): BARResult<BARApplicationModel> =
        BARResult.Success(stateManager.current)

    override fun observeApplicationState(): StateFlow<BARApplicationModel> = stateManager.state

    override suspend fun initialise(): BARResult<BARApplicationModel> = initialiseUseCase()

    override suspend fun getSystemCapabilities(): BARResult<List<BARCapabilityModel>> =
        system.getCapabilities()

    override suspend fun refreshSystemCapabilities(): BARResult<List<BARCapabilityModel>> =
        checkCapabilities(refresh = true)

    override fun observeSystemCapabilities(): Flow<List<BARCapabilityModel>> =
        system.observeCapabilities()

    override suspend fun checkShizukuConnection(): BARResult<com.nezyops.bar.integration.model.BARShizukuModel> =
        checkShizuku()

    override suspend fun getPermissionStates(): BARResult<List<BARPermissionModel>> =
        checkPermissions()

    override fun observePermissionStates(): Flow<List<BARPermissionModel>> =
        stateManager.state.map { it.permissions }

    override suspend fun requestPermission(kind: BARPermissionKindModel): BARResult<BARPermissionRequestModel> =
        permissions.request(kind)

    override suspend fun getStatusBarState(): BARResult<BARStatusBarModel> =
        statusBar.getStatusBarState()

    override fun observeStatusBarState(): Flow<BARStatusBarModel> = statusBar.observeStatusBarState()

    override suspend fun hideStockStatusBar(): BARResult<BARStockBarOperationModel> = hideStockBar()

    override suspend fun restoreStockStatusBar(): BARResult<BARStockBarOperationModel> = restoreStockBar()

    override suspend fun updateStatusBarConfiguration(update: BARSettingsUpdate): BARResult<BARSettingsModel> =
        updateStatusBarConfig(update)

    override suspend fun getIslandState(): BARResult<BARIslandModel> = island.getIslandState()

    override fun observeIslandState(): Flow<BARIslandModel> = island.observeIslandState()

    override fun observeIslandEvents(): Flow<BAREventModel> =
        bridge.events.filter { it.type in ISLAND_EVENT_TYPES }

    override suspend fun updateIslandConfiguration(settings: BARIslandSettingsModel): BARResult<BARIslandModel> =
        updateIsland(settings)

    override suspend fun getActiveNotifications(): BARResult<List<BARNotificationModel>> =
        notifications.getActiveNotifications()

    override fun observeNotifications(): Flow<List<BARNotificationModel>> = observeNotificationsUseCase()

    override suspend fun updateNotificationPreferences(
        preference: BARNotificationPreferenceModel
    ): BARResult<BARNotificationPreferenceModel> = notifications.updatePreference(preference)

    override suspend fun getCurrentMediaSession(): BARResult<BARMediaModel> =
        media.getCurrentMediaSession()

    override fun observeMediaState(): Flow<BARMediaModel> = observeMedia()

    override suspend fun sendMediaCommand(command: MediaCommand): BARResult<BARMediaModel> =
        media.sendMediaCommand(command)

    override suspend fun getBatteryState(): BARResult<BARBatteryModel> = battery.getBatteryState()

    override fun observeBatteryState(): Flow<BARBatteryModel> = observeBattery()

    override suspend fun getSettings(): BARResult<BARSettingsModel> = settings.getSettings()

    override fun observeSettings(): Flow<BARSettingsModel> = settings.observeSettings()

    override suspend fun updateSettings(update: BARSettingsUpdate): BARResult<BARSettingsModel> =
        saveSettings(update)

    override suspend fun resetSettings(): BARResult<BARSettingsModel> = resetConfiguration()

    override suspend fun exportConfiguration(): BARResult<String> = localData.exportConfiguration()

    override suspend fun importConfiguration(json: String): BARResult<BARSettingsModel> =
        restoreSettings(json)

    override suspend fun resetApplicationData(): BARResult<Unit> = localData.resetApplicationData()

    override suspend fun clearEventHistory(): BARResult<Unit> = localData.clearEventHistory()

    override suspend fun restartServices(): BARResult<Unit> = restartServicesUseCase()

    override fun observeSystemEvents(): Flow<BAREventModel> = observeSystemEventsUseCase()

    override fun observeEvents(types: Set<BridgeEventType>?): Flow<BAREventModel> =
        if (types == null) bridge.events else bridge.events.filter { it.type in types }

    companion object {
        val ISLAND_EVENT_TYPES: Set<BridgeEventType> = setOf(
            BridgeEventType.NOTIFICATION_RECEIVED,
            BridgeEventType.NOTIFICATION_UPDATED,
            BridgeEventType.NOTIFICATION_REMOVED,
            BridgeEventType.MEDIA_STARTED,
            BridgeEventType.MEDIA_PAUSED,
            BridgeEventType.MEDIA_RESUMED,
            BridgeEventType.MEDIA_STOPPED,
            BridgeEventType.TRACK_CHANGED,
            BridgeEventType.CHARGING_STARTED,
            BridgeEventType.CHARGING_STOPPED,
            BridgeEventType.BATTERY_LEVEL_CHANGED
        )
    }
}
