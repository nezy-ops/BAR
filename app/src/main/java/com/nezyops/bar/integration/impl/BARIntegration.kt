package com.nezyops.bar.integration.impl

import android.content.Context
import android.content.Intent
import com.nezyops.bar.core.engine.BAREngine
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.integration.bridge.BAREventBridge
import com.nezyops.bar.integration.bridge.BridgeMediaSnapshot
import com.nezyops.bar.integration.config.BARConfiguration
import com.nezyops.bar.integration.config.BARConfigurationManager
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.facade.BARFacade
import com.nezyops.bar.integration.facade.BARFacadeImpl
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BAREventModel
import com.nezyops.bar.integration.model.BridgeEventType
import com.nezyops.bar.integration.model.FrontendMappers
import com.nezyops.bar.integration.state.BARApplicationStateManager
import com.nezyops.bar.integration.usecase.BARServiceRestarter
import com.nezyops.bar.services.BARCoreService
import com.nezyops.bar.services.BAROverlayService
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Stage 2 wiring: connects the Stage 1 [BAREngine] to the integration layer.
 *
 * - Constructs the configuration manager (Room `cfg2.` store + backend sink),
 *   central state manager, event bridge, repositories and [BARFacade].
 * - Collects Stage 1 StateFlows into the central state (no polling anywhere).
 * - Feeds media snapshots + service preference changes into the bridge, and
 *   reacts to bridge events by refreshing permissions/capabilities/notifications.
 * - Config changes flow back to Stage 1 modules through the sink.
 *
 * Created by BARApplication after engine init; [stop] cancels every collector
 * (called from BAREngine.shutdown).
 */
class BARIntegration(
    private val context: Context,
    private val engine: BAREngine
) {

    val stateManager = BARApplicationStateManager()
    val bridge = BAREventBridge()

    private val sink = BackendConfigurationSink(engine)
    val configurationManager = BARConfigurationManager(RoomConfigurationStore(engine), sink)

    private val permissionProvider = AndroidPermissionProvider(engine)
    private val systemRepository = AndroidSystemRepository(context, engine, stateManager)
    private val notificationRepository = AndroidNotificationRepository(engine, stateManager)
    private val mediaRepository = AndroidMediaRepository(engine, stateManager)
    private val batteryRepository = AndroidBatteryRepository(engine, stateManager)
    private val islandRepository = AndroidIslandRepository(engine, stateManager, configurationManager)
    private val statusBarRepository = AndroidStatusBarRepository(engine, stateManager, configurationManager)
    private val settingsRepository = AndroidSettingsRepository(engine, stateManager, configurationManager)
    private val localDataManager = AndroidLocalDataManager(engine, configurationManager)

    private val serviceRestarter = object : BARServiceRestarter {
        override suspend fun stopAll() {
            engine.repository.preferences.coreServiceEnabled.first().let { enabled ->
                if (enabled) BARCoreService.stop(context)
            }
            if (engine.repository.preferences.overlayEnabled.first()) {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, BAROverlayService::class.java)
                )
            }
        }

        override suspend fun startAll() {
            // Restart only what the user had enabled. Starting a foreground
            // service from background is restricted by Android; failures are
            // surfaced by RestartBARServicesUseCase as structured failures.
            if (engine.repository.preferences.coreServiceEnabled.first()) {
                BARCoreService.start(context)
            }
            if (engine.repository.preferences.overlayEnabled.first()) {
                context.applicationContext.startService(
                    Intent(context.applicationContext, BAROverlayService::class.java)
                )
            }
        }
    }

    val facade: BARFacade = BARFacadeImpl(
        stateManager = stateManager,
        system = systemRepository,
        notifications = notificationRepository,
        media = mediaRepository,
        battery = batteryRepository,
        island = islandRepository,
        statusBar = statusBarRepository,
        settings = settingsRepository,
        localData = localDataManager,
        permissions = permissionProvider,
        bridge = bridge,
        initialise = { initialise() },
        serviceRestarter = serviceRestarter
    )

    private val jobs = mutableListOf<Job>()

    @Volatile
    private var started = false

    @Volatile
    private var lastCoreEnabled: Boolean = false

    @Volatile
    private var lastOverlayEnabled: Boolean = false

    fun start() {
        if (started) return
        started = true
        bridge.start(engine.scope, engine.bus)

        engine.scope.launch {
            try {
                initialiseInternal(loadConfig = true)
            } catch (t: Throwable) {
                BARLog.e("BARIntegration initial collectors failed", t)
                stateManager.setError("BAR integration initialisation hit a problem. Stage 1 keeps running.")
            }
        }

        engine.scope.launch {
            engine.shizukuManager.state.collect { shizuku ->
                stateManager.setShizuku(FrontendMappers.shizuku(shizuku))
                refreshPermissions()
            }
        }

        engine.scope.launch {
            engine.batteryProvider.state.collect { battery ->
                stateManager.setBattery(FrontendMappers.battery(battery))
            }
        }

        engine.scope.launch {
            engine.mediaMonitor.state.collect { media ->
                stateManager.setMedia(FrontendMappers.media(media))
                bridge.onMediaSnapshot(
                    BridgeMediaSnapshot(
                        packageName = media.packageName,
                        title = media.title,
                        artist = media.artist,
                        isPlaying = media.isPlaying
                    )
                )
            }
        }

        engine.scope.launch {
            engine.islandEngine.state.collect { island ->
                val cfg = configurationManager.current
                stateManager.setIsland(
                    FrontendMappers.island(island, cfg.islandEnabled, cfg.mediaItemsEnabled)
                )
            }
        }

        engine.scope.launch {
            engine.stockBarController.state.collect { updateStatusBarSnapshot() }
        }

        engine.scope.launch {
            engine.repository.preferences.stockBarHidden.collect { updateStatusBarSnapshot() }
        }

        engine.scope.launch {
            engine.repository.preferences.savedPolicyControl.collect { updateStatusBarSnapshot() }
        }

        engine.scope.launch {
            engine.repository.preferences.coreServiceEnabled.collect { enabled ->
                lastCoreEnabled = enabled
                stateManager.setServices(
                    FrontendMappers.services(enabled, lastOverlayEnabled)
                )
                bridge.onServiceState("BARCoreService", enabled)
            }
        }

        engine.scope.launch {
            engine.repository.preferences.overlayEnabled.collect { enabled ->
                lastOverlayEnabled = enabled
                stateManager.setServices(
                    FrontendMappers.services(lastCoreEnabled, enabled)
                )
                bridge.onServiceState("BAROverlayService", enabled)
            }
        }

        engine.scope.launch {
            engine.repository.themeConfig().collect { entity ->
                stateManager.setTheme(FrontendMappers.theme(entity))
            }
        }

        engine.scope.launch {
            configurationManager.configuration.collect { cfg ->
                stateManager.setSettings(cfg.toSettingsModel())
                stateManager.setTheme(
                    com.nezyops.bar.integration.model.BARThemeModel(
                        mode = cfg.themeMode,
                        accentColorArgb = cfg.accentColorArgb,
                        islandCornerRadiusDp = cfg.islandCornerRadiusDp
                    )
                )
                updateStatusBarSnapshot()
            }
        }

        engine.scope.launch {
            engine.repository.exclusions().collect { list ->
                configurationManager.onExclusionsChanged(list.map { it.packageName }.toSet())
            }
        }

        engine.scope.launch {
            engine.repository.capabilities().collect { list ->
                stateManager.setCapabilities(FrontendMappers.capabilities(list))
            }
        }

        engine.scope.launch {
            bridge.events.collect { model -> onBridgeEvent(model) }
        }

        // Initial snapshots (flows above will keep them current afterwards).
        engine.scope.launch { refreshPermissions() }
        engine.scope.launch { refreshNotifications() }
        engine.scope.launch { refreshCapabilities() }
        engine.scope.launch { updateStatusBarSnapshot() }
    }

    fun stop() {
        started = false
        bridge.stop()
        jobs.forEach { it.cancel() }
        jobs.clear()
    }

    private suspend fun initialise(): BARResult<BARApplicationModel> {
        return try {
            initialiseInternal(loadConfig = true)
            BARResult.Success(stateManager.current)
        } catch (t: Throwable) {
            BARLog.e("BAR initialise failed", t)
            BARResult.Failure(
                com.nezyops.bar.integration.error.ErrorTranslator.fromThrowable(t, "initialise BAR")
            )
        }
    }

    private suspend fun initialiseInternal(loadConfig: Boolean) {
        if (loadConfig) {
            when (val result = configurationManager.load()) {
                is BARResult.Success -> stateManager.clearError()
                is BARResult.Failure -> stateManager.setError(result.error.userMessage)
            }
        }
        stateManager.setInitialized(engine.isInitialized)
        stateManager.setShizuku(FrontendMappers.shizuku(engine.shizukuManager.refresh()))
        refreshPermissions()
        refreshCapabilities()
        refreshNotifications()
        updateStatusBarSnapshot()
    }

    private suspend fun onBridgeEvent(model: BAREventModel) {
        when (model.type) {
            BridgeEventType.NOTIFICATION_RECEIVED,
            BridgeEventType.NOTIFICATION_UPDATED,
            BridgeEventType.NOTIFICATION_REMOVED -> refreshNotifications()

            BridgeEventType.SHIZUKU_CONNECTED,
            BridgeEventType.SHIZUKU_DISCONNECTED,
            BridgeEventType.PERMISSION_GRANTED,
            BridgeEventType.PERMISSION_REVOKED -> {
                refreshPermissions()
                refreshCapabilities()
            }

            BridgeEventType.STATUS_BAR_HIDDEN,
            BridgeEventType.STATUS_BAR_RESTORED -> updateStatusBarSnapshot()

            BridgeEventType.SYSTEM_ERROR -> {
                val detail = model.data["detail"] ?: "A BAR component reported an error."
                stateManager.setError(detail)
            }

            else -> Unit
        }
    }

    private fun refreshPermissions() {
        try {
            stateManager.setPermissions(permissionProvider.snapshot())
        } catch (t: Throwable) {
            BARLog.e("Permission refresh failed", t)
        }
    }

    private suspend fun refreshCapabilities() {
        try {
            val list = engine.repository.capabilities().first()
            if (list.isNotEmpty()) {
                stateManager.setCapabilities(FrontendMappers.capabilities(list))
            }
        } catch (t: Throwable) {
            BARLog.e("Capability refresh failed", t)
        }
    }

    private fun refreshNotifications() {
        try {
            stateManager.setNotifications(
                FrontendMappers.notifications(engine.notificationRegistry.activeSorted())
            )
        } catch (t: Throwable) {
            BARLog.e("Notification refresh failed", t)
        }
    }

    private suspend fun updateStatusBarSnapshot() {
        try {
            val cfg: BARConfiguration = configurationManager.current
            val hidden = engine.repository.preferences.stockBarHidden.first()
            val savedPresent = engine.repository.preferences.savedPolicyControl.first() != null
            stateManager.setStatusBar(
                FrontendMappers.statusBar(
                    state = engine.stockBarController.state.value,
                    hiddenByBAR = hidden,
                    savedOriginalPresent = savedPresent,
                    configuration = cfg
                )
            )
        } catch (t: Throwable) {
            BARLog.e("Status-bar snapshot update failed", t)
        }
    }
}
