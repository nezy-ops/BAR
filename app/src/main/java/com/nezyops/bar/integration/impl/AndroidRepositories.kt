package com.nezyops.bar.integration.impl

import android.content.Context
import android.os.Build
import com.nezyops.bar.core.engine.BAREngine
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.data.db.NotificationPreferenceEntity
import com.nezyops.bar.data.db.ThemeConfigEntity
import com.nezyops.bar.integration.config.BARConfiguration
import com.nezyops.bar.integration.config.BARConfigurationManager
import com.nezyops.bar.integration.config.ConfigurationChangeSink
import com.nezyops.bar.integration.config.ConfigurationStore
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.error.ErrorTranslator
import com.nezyops.bar.integration.error.barFailure
import com.nezyops.bar.integration.error.barSuccess
import com.nezyops.bar.integration.error.runCatchingBAR
import com.nezyops.bar.integration.model.BARBatteryModel
import com.nezyops.bar.integration.model.BARCapabilityModel
import com.nezyops.bar.integration.model.BARDeviceInfoModel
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
import com.nezyops.bar.integration.model.BARShizukuModel
import com.nezyops.bar.integration.model.BARStatusBarModel
import com.nezyops.bar.integration.model.BARStockBarOperationModel
import com.nezyops.bar.integration.model.BARSystemModel
import com.nezyops.bar.integration.model.BARThemeModel
import com.nezyops.bar.integration.model.FrontendMappers
import com.nezyops.bar.integration.model.MediaCommand
import com.nezyops.bar.integration.model.PermissionRequestOutcome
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
import com.nezyops.bar.media.MediaTransportCommand
import com.nezyops.bar.shizuku.StockBarState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Android implementations of the Stage 2 repository interfaces.
 *
 * Every implementation reads the live Stage 1 engine (or the central state
 * manager it feeds) — no parallel stores, no cached copies that can drift.
 */

/** Room-backed configuration store under a `cfg2.` key prefix (no collisions). */
class RoomConfigurationStore(private val engine: BAREngine) : ConfigurationStore {

    private val keys: Set<String> = BARConfigurationManager.encode(BARConfiguration()).keys

    override suspend fun loadAll(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (key in keys) {
            engine.repository.appSetting(PREFIX + key)?.let { result[key] = it }
        }
        return result
    }

    override suspend fun saveAll(values: Map<String, String>) {
        for ((key, value) in values) {
            engine.repository.putAppSetting(PREFIX + key, value)
        }
    }

    override suspend fun removeAll() {
        for (key in keys) {
            engine.repository.database.appSettingsDao().delete(PREFIX + key)
        }
    }

    companion object { const val PREFIX = "cfg2." }
}

/**
 * Applies every accepted configuration change to the Stage 1 backend modules
 * (spec section 7): island/media toggles, notification gates/exclusions, and
 * the Stage 1 theme row.
 */
class BackendConfigurationSink(private val engine: BAREngine) : ConfigurationChangeSink {

    override fun onConfigurationChanged(configuration: BARConfiguration) {
        engine.islandEngine.islandEnabled = configuration.islandEnabled
        engine.islandEngine.mediaItemsEnabled = configuration.mediaItemsEnabled
        engine.notificationRegistry.setNotificationsEnabled(configuration.notificationsEnabled)
        engine.notificationRegistry.setExcludedPackages(configuration.excludedPackages)
        engine.scope.launch {
            try {
            engine.repository.putThemeConfig(
                ThemeConfigEntity(
                    id = 1,
                    mode = configuration.themeMode,
                    accentColor = configuration.accentColorArgb,
                    islandCornerRadiusDp = configuration.islandCornerRadiusDp
                )
            )
            } catch (t: Throwable) {
                BARLog.e("Theme mirror failed", t)
            }
        }
    }
}

class AndroidPermissionProvider(private val engine: BAREngine) : PermissionStateProvider {

    override fun snapshot(): List<BARPermissionModel> =
        engine.permissionManager.snapshot(engine.shizukuManager).map { FrontendMappers.permission(it) }

    override suspend fun request(kind: BARPermissionKindModel): BARResult<BARPermissionRequestModel> {
        val status = snapshot().firstOrNull { it.kind == kind }
        return when (kind) {
            BARPermissionKindModel.SHIZUKU -> {
                val requested = try {
                    engine.shizukuManager.requestPermission()
                } catch (t: Throwable) {
                    BARLog.e("Shizuku permission request failed", t)
                    false
                }
                if (requested) {
                    barSuccess(
                        BARPermissionRequestModel(
                            kind, PermissionRequestOutcome.PROMPT_SHOWN,
                            "Shizuku permission prompt shown. Approve BAR there, then the state updates automatically."
                        )
                    )
                } else {
                    barFailure(ErrorTranslator.shizukuNotRunning())
                }
            }
            BARPermissionKindModel.NOTIFICATION_ACCESS,
            BARPermissionKindModel.OVERLAY -> barSuccess(
                BARPermissionRequestModel(
                    kind, PermissionRequestOutcome.OPEN_SYSTEM_SETTINGS,
                    status?.instructions ?: "Open Android Settings to grant this permission."
                )
            )
            BARPermissionKindModel.POST_NOTIFICATIONS -> barSuccess(
                BARPermissionRequestModel(
                    kind, PermissionRequestOutcome.RUNTIME_PERMISSION_IN_ACTIVITY,
                    "Request POST_NOTIFICATIONS from an Activity with requestPermissions(). " +
                        (status?.instructions.orEmpty())
                )
            )
            BARPermissionKindModel.ACCESSIBILITY_FUTURE -> barFailure(
                ErrorTranslator.unsupportedOperation(
                    "Accessibility permission",
                    "BAR deliberately never uses accessibility services."
                )
            )
        }
    }
}

class AndroidSystemRepository(
    private val context: Context,
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager
) : SystemRepository {

    private val deviceInfo: BARDeviceInfoModel = BARDeviceInfoModel(
        manufacturer = Build.MANUFACTURER ?: "unknown",
        brand = Build.BRAND ?: "unknown",
        model = Build.MODEL ?: "unknown",
        device = Build.DEVICE ?: "unknown",
        androidRelease = Build.VERSION.RELEASE ?: "unknown",
        sdkInt = Build.VERSION.SDK_INT,
        supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    )

    override suspend fun getSystemModel(): BARResult<BARSystemModel> = runCatchingBAR("get system model") {
        stateManager.current.system.copy(device = deviceInfo)
    }

    override fun observeSystemModel(): Flow<BARSystemModel> =
        stateManager.state.map { it.system.copy(device = deviceInfo) }

    override suspend fun getShizukuState(): BARResult<BARShizukuModel> = runCatchingBAR("get Shizuku state") {
        FrontendMappers.shizuku(engine.shizukuManager.refresh())
    }

    override fun observeShizukuState(): Flow<BARShizukuModel> =
        stateManager.state.map { it.shizuku }

    override suspend fun getCapabilities(): BARResult<List<BARCapabilityModel>> =
        runCatchingBAR("get capabilities") { stateManager.current.system.capabilities }

    override fun observeCapabilities(): Flow<List<BARCapabilityModel>> =
        stateManager.state.map { it.system.capabilities }

    override suspend fun refreshCapabilities(): BARResult<List<BARCapabilityModel>> =
        runCatchingBAR("refresh capabilities") {
            engine.capabilityManager.refreshAndPersist(engine.repository, engine.bus)
            FrontendMappers.capabilities(engine.capabilityManager.snapshot())
        }
}

class AndroidNotificationRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager
) : NotificationRepository {

    override suspend fun getActiveNotifications(): BARResult<List<BARNotificationModel>> =
        runCatchingBAR("get active notifications") {
            FrontendMappers.notifications(engine.notificationRegistry.activeSorted())
        }

    override fun observeNotifications(): Flow<List<BARNotificationModel>> =
        stateManager.state.map { it.notifications }

    override suspend fun getPreferences(): BARResult<List<BARNotificationPreferenceModel>> =
        runCatchingBAR("get notification preferences") {
            engine.repository.notificationPreferences().first().map {
                BARNotificationPreferenceModel(it.packageName, it.enabled, it.priority, it.updatedAtMs)
            }
        }

    override fun observePreferences(): Flow<List<BARNotificationPreferenceModel>> =
        engine.repository.notificationPreferences().map { list ->
            list.map { BARNotificationPreferenceModel(it.packageName, it.enabled, it.priority, it.updatedAtMs) }
        }

    override suspend fun updatePreference(
        preference: BARNotificationPreferenceModel
    ): BARResult<BARNotificationPreferenceModel> = runCatchingBAR("update notification preference") {
        val entity = NotificationPreferenceEntity(
            packageName = preference.packageName,
            enabled = preference.enabled,
            priority = preference.priority,
            updatedAtMs = System.currentTimeMillis()
        )
        engine.repository.putNotificationPreference(entity)
        // Exclusions are the enforced gate; a disabled per-app preference is
        // also applied as an exclusion so the behaviour matches the setting.
        if (!preference.enabled) {
            engine.repository.setExcluded(preference.packageName, true, "notification preference disabled")
        }
        preference.copy(updatedAtMs = entity.updatedAtMs)
    }

    override suspend fun setExcluded(packageName: String, excluded: Boolean): BARResult<Unit> =
        runCatchingBAR("set exclusion") {
            engine.repository.setExcluded(packageName, excluded, if (excluded) "excluded by user" else null)
            Unit
        }

    override fun observeExclusions(): Flow<Set<String>> =
        engine.repository.exclusions().map { list -> list.map { it.packageName }.toSet() }
}

class AndroidMediaRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager
) : MediaRepository {

    override suspend fun getCurrentMediaSession(): BARResult<BARMediaModel> =
        runCatchingBAR("get media session") { FrontendMappers.media(engine.mediaMonitor.state.value) }

    override fun observeMediaState(): Flow<BARMediaModel> = stateManager.state.map { it.media }

    override suspend fun sendMediaCommand(command: MediaCommand): BARResult<BARMediaModel> {
        val stage1 = when (command) {
            MediaCommand.PLAY -> MediaTransportCommand.PLAY
            MediaCommand.PAUSE -> MediaTransportCommand.PAUSE
            MediaCommand.PLAY_PAUSE -> MediaTransportCommand.PLAY_PAUSE
            MediaCommand.NEXT -> MediaTransportCommand.NEXT
            MediaCommand.PREVIOUS -> MediaTransportCommand.PREVIOUS
            MediaCommand.STOP -> MediaTransportCommand.STOP
        }
        val sent = try {
            engine.mediaMonitor.sendCommand(stage1)
        } catch (_: Throwable) {
            false
        }
        return if (sent) {
            barSuccess(FrontendMappers.media(engine.mediaMonitor.state.value))
        } else {
            barFailure(
                ErrorTranslator.mediaError(
                    "No active media session can be controlled right now. Start playback in another app, then try again — BAR sent no command."
                )
            )
        }
    }
}

class AndroidBatteryRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager
) : BatteryRepository {
    override suspend fun getBatteryState(): BARResult<BARBatteryModel> =
        runCatchingBAR("get battery state") { FrontendMappers.battery(engine.batteryProvider.state.value) }

    override fun observeBatteryState(): Flow<BARBatteryModel> = stateManager.state.map { it.battery }
}

class AndroidIslandRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager,
    private val configurationManager: BARConfigurationManager
) : IslandRepository {

    override suspend fun getIslandState(): BARResult<BARIslandModel> =
        runCatchingBAR("get island state") { stateManager.current.island }

    override fun observeIslandState(): Flow<BARIslandModel> = stateManager.state.map { it.island }

    override suspend fun updateIslandConfiguration(
        settings: BARIslandSettingsModel
    ): BARResult<BARIslandModel> {
        val result = configurationManager.updateIsland(settings.islandEnabled, settings.mediaItemsEnabled)
        return when (result) {
            is BARResult.Success -> runCatchingBAR("get island state") { stateManager.current.island }
            is BARResult.Failure -> result
        }
    }
}

class AndroidStatusBarRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager,
    private val configurationManager: BARConfigurationManager
) : StatusBarRepository {

    override suspend fun getStatusBarState(): BARResult<BARStatusBarModel> =
        runCatchingBAR("get status bar state") { stateManager.current.statusBar }

    override fun observeStatusBarState(): Flow<BARStatusBarModel> =
        stateManager.state.map { it.statusBar }

    override suspend fun hideStockStatusBar(): BARResult<BARStockBarOperationModel> {
        if (!configurationManager.current.stockBarIntegrationEnabled) {
            return barFailure(ErrorTranslator.disabledByUser("Stock-bar integration"))
        }
        if (!engine.shizukuManager.state.value.binderAlive) {
            return barFailure(ErrorTranslator.shizukuNotRunning())
        }
        val result = engine.stockBarController.hideStatusBar()
        return if (result.success) {
            barSuccess(
                BARStockBarOperationModel(
                    operation = "hide", success = true,
                    state = FrontendMappers.stockBarState(result.state),
                    message = result.message
                )
            )
        } else {
            barFailure(mapStockBarFailure(result.state, result.message))
        }
    }

    override suspend fun restoreStockStatusBar(): BARResult<BARStockBarOperationModel> {
        if (!configurationManager.current.stockBarIntegrationEnabled) {
            return barFailure(ErrorTranslator.disabledByUser("Stock-bar integration"))
        }
        val result = engine.stockBarController.restoreStatusBar()
        return if (result.success) {
            barSuccess(
                BARStockBarOperationModel(
                    operation = "restore", success = true,
                    state = FrontendMappers.stockBarState(result.state),
                    message = result.message
                )
            )
        } else {
            barFailure(mapStockBarFailure(result.state, result.message))
        }
    }

    private fun mapStockBarFailure(
        state: StockBarState,
        message: String
    ): com.nezyops.bar.integration.error.BARFailure = when (state) {
        StockBarState.UNSUPPORTED ->
            if (engine.shizukuManager.state.value.binderAlive) {
                ErrorTranslator.shizukuRequired()
            } else {
                ErrorTranslator.shizukuNotRunning()
            }
        else -> ErrorTranslator.statusBarError(message)
    }
}

class AndroidSettingsRepository(
    private val engine: BAREngine,
    private val stateManager: BARApplicationStateManager,
    private val configurationManager: BARConfigurationManager
) : SettingsRepository {

    override suspend fun getSettings(): BARResult<BARSettingsModel> =
        barSuccess(configurationManager.current.toSettingsModel())

    override fun observeSettings(): Flow<BARSettingsModel> =
        stateManager.state.map { it.settings }

    override suspend fun updateSettings(update: BARSettingsUpdate): BARResult<BARSettingsModel> =
        configurationManager.update(update).map { it.toSettingsModel() }

    override suspend fun resetSettings(): BARResult<BARSettingsModel> =
        configurationManager.resetToDefaults().map { it.toSettingsModel() }

    override suspend fun getTheme(): BARResult<BARThemeModel> =
        barSuccess(stateManager.current.theme)

    override fun observeTheme(): Flow<BARThemeModel> = stateManager.state.map { it.theme }
}

/**
 * Local data management. Resetting application data resets the configuration,
 * clears local event history and the in-memory notification registry — and
 * deliberately preserves:
 * - the saved original `policy_control` restore point and hidden flag
 *   (most important: restore must stay possible while BAR hides the stock bar),
 * - the Room exclusions table (configuration reset never clears it either).
 * Unrelated Android settings are never modified.
 */
class AndroidLocalDataManager(
    private val engine: BAREngine,
    private val configurationManager: BARConfigurationManager
) : LocalDataManager {

    // Room @Database(version = 2) is the source of truth; kept in sync manually.
    override val databaseVersion: Int get() = 2

    override suspend fun exportConfiguration(): BARResult<String> =
        barSuccess(configurationManager.exportToJson())

    override suspend fun importConfiguration(json: String): BARResult<BARSettingsModel> =
        configurationManager.importFromJson(json).map { it.toSettingsModel() }

    override suspend fun clearEventHistory(): BARResult<Unit> =
        runCatchingBAR("clear event history") {
            engine.repository.clearEventHistory()
        }

    override suspend fun resetApplicationData(): BARResult<Unit> =
        runCatchingBAR("reset application data") {
            configurationManager.resetToDefaults()
            engine.repository.clearEventHistory()
            engine.notificationRegistry.clear()
            Unit
        }
}
