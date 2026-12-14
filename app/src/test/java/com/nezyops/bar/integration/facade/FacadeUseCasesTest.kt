package com.nezyops.bar.integration.facade

import com.nezyops.bar.integration.bridge.BAREventBridge
import com.nezyops.bar.integration.error.BARFailureCode
import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.error.ErrorTranslator
import com.nezyops.bar.integration.error.barFailure
import com.nezyops.bar.integration.error.barSuccess
import com.nezyops.bar.integration.model.BARApplicationModel
import com.nezyops.bar.integration.model.BARBatteryModel
import com.nezyops.bar.integration.model.BARCapabilityModel
import com.nezyops.bar.integration.model.BARIslandModel
import com.nezyops.bar.integration.model.BARIslandSettingsModel
import com.nezyops.bar.integration.model.BARMediaModel
import com.nezyops.bar.integration.model.BARNotificationModel
import com.nezyops.bar.integration.model.BARNotificationPreferenceModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionModel
import com.nezyops.bar.integration.model.BARPermissionRequestModel
import com.nezyops.bar.integration.model.BARPermissionStateModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.BARShizukuModel
import com.nezyops.bar.integration.model.BARStatusBarModel
import com.nezyops.bar.integration.model.BARStockBarOperationModel
import com.nezyops.bar.integration.model.BARStockBarStateModel
import com.nezyops.bar.integration.model.BARSystemModel
import com.nezyops.bar.integration.model.BARThemeModel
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
import com.nezyops.bar.integration.usecase.BARServiceRestarter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Facade + use-case tests against FAKE repositories.
 *
 * These are simulated-backend tests: they prove the Stage 2 contract logic
 * (delegation, failure propagation, restart ordering, no fake success).
 * They are NOT on-device tests of Shizuku/Android behaviour.
 */
class FacadeUseCasesTest {

    private class FakeSystem : SystemRepository {
        var throwOnCapabilities = false
        override suspend fun getSystemModel() = barSuccess(BARSystemModel())
        override fun observeSystemModel(): Flow<BARSystemModel> = MutableStateFlow(BARSystemModel())
        override suspend fun getShizukuState(): BARResult<BARShizukuModel> =
            barSuccess(BARShizukuModel(binderAlive = true, permissionGranted = true, connected = true))
        override fun observeShizukuState(): Flow<BARShizukuModel> = MutableStateFlow(BARShizukuModel())
        override suspend fun getCapabilities(): BARResult<List<BARCapabilityModel>> {
            if (throwOnCapabilities) throw RuntimeException("backend exploded")
            return barSuccess(listOf(BARCapabilityModel("battery_events", true, true)))
        }
        override fun observeCapabilities(): Flow<List<BARCapabilityModel>> = MutableStateFlow(emptyList())
        override suspend fun refreshCapabilities() = getCapabilities()
    }

    private class FakeNotifications : NotificationRepository {
        var saved: BARNotificationPreferenceModel? = null
        override suspend fun getActiveNotifications() =
            barSuccess(listOf(BARNotificationModel(key = "k1", packageName = "com.a", id = 1)))
        override fun observeNotifications(): Flow<List<BARNotificationModel>> = MutableStateFlow(emptyList())
        override suspend fun getPreferences(): BARResult<List<BARNotificationPreferenceModel>> =
            barSuccess(emptyList())
        override fun observePreferences(): Flow<List<BARNotificationPreferenceModel>> = MutableStateFlow(emptyList())
        override suspend fun updatePreference(preference: BARNotificationPreferenceModel): BARResult<BARNotificationPreferenceModel> {
            saved = preference
            return barSuccess(preference)
        }
        override suspend fun setExcluded(packageName: String, excluded: Boolean): BARResult<Unit> = barSuccess(Unit)
        override fun observeExclusions(): Flow<Set<String>> = MutableStateFlow(emptySet())
    }

    private class FakeMedia(var hasSession: Boolean = true) : MediaRepository {
        override suspend fun getCurrentMediaSession() =
            barSuccess(if (hasSession) BARMediaModel(packageName = "com.music", title = "T") else BARMediaModel(detail = "no session"))
        override fun observeMediaState(): Flow<BARMediaModel> = MutableStateFlow(BARMediaModel())
        override suspend fun sendMediaCommand(command: MediaCommand): BARResult<BARMediaModel> =
            if (hasSession) {
                barSuccess(BARMediaModel(packageName = "com.music", isPlaying = command == MediaCommand.PLAY))
            } else {
                barFailure(ErrorTranslator.mediaError("No active media session can be controlled right now."))
            }
    }

    private class FakeBattery : BatteryRepository {
        override suspend fun getBatteryState() = barSuccess(BARBatteryModel(levelPercent = 64))
        override fun observeBatteryState(): Flow<BARBatteryModel> = MutableStateFlow(BARBatteryModel())
    }

    private class FakeIsland : IslandRepository {
        var lastSettings: BARIslandSettingsModel? = null
        override suspend fun getIslandState() = barSuccess(BARIslandModel(batteryPercent = 64))
        override fun observeIslandState(): Flow<BARIslandModel> = MutableStateFlow(BARIslandModel())
        override suspend fun updateIslandConfiguration(settings: BARIslandSettingsModel): BARResult<BARIslandModel> {
            lastSettings = settings
            return barSuccess(BARIslandModel(islandEnabled = settings.islandEnabled))
        }
    }

    private class FakeStatusBar(var hideResult: BARResult<BARStockBarOperationModel>) : StatusBarRepository {
        override suspend fun getStatusBarState() = barSuccess(BARStatusBarModel())
        override fun observeStatusBarState(): Flow<BARStatusBarModel> = MutableStateFlow(BARStatusBarModel())
        override suspend fun hideStockStatusBar() = hideResult
        override suspend fun restoreStockStatusBar() = hideResult
    }

    private class FakeSettings : SettingsRepository {
        var current = BARSettingsModel()
        var updatedWith: BARSettingsUpdate? = null
        override suspend fun getSettings() = barSuccess(current)
        override fun observeSettings(): Flow<BARSettingsModel> = MutableStateFlow(current)
        override suspend fun updateSettings(update: BARSettingsUpdate): BARResult<BARSettingsModel> {
            updatedWith = update
            current = current.copy(
                islandEnabled = update.islandEnabled ?: current.islandEnabled,
                animationDurationMs = update.animationDurationMs ?: current.animationDurationMs
            )
            return barSuccess(current)
        }
        override suspend fun resetSettings() = barSuccess(BARSettingsModel())
        override suspend fun getTheme() = barSuccess(BARThemeModel())
        override fun observeTheme(): Flow<BARThemeModel> = MutableStateFlow(BARThemeModel())
    }

    private class FakeLocalData : LocalDataManager {
        override val databaseVersion = 2
        override suspend fun exportConfiguration() = barSuccess("{}")
        override suspend fun importConfiguration(json: String): BARResult<BARSettingsModel> =
            if (json.startsWith("{")) barSuccess(BARSettingsModel()) else barFailure(
                ErrorTranslator.configurationError("bad file")
            )
        override suspend fun clearEventHistory(): BARResult<Unit> = barSuccess(Unit)
        override suspend fun resetApplicationData(): BARResult<Unit> = barSuccess(Unit)
    }

    private class FakePermissions : PermissionStateProvider {
        override fun snapshot() = listOf(
            BARPermissionModel(BARPermissionKindModel.SHIZUKU, BARPermissionStateModel.GRANTED)
        )
        override suspend fun request(kind: BARPermissionKindModel): BARResult<BARPermissionRequestModel> =
            barSuccess(BARPermissionRequestModel(kind, PermissionRequestOutcome.PROMPT_SHOWN, "prompt"))
    }

    private class FakeRestarter : BARServiceRestarter {
        val calls = mutableListOf<String>()
        override suspend fun stopAll() { calls.add("stop") }
        override suspend fun startAll() { calls.add("start") }
    }

    private class Fixture(
        val system: FakeSystem = FakeSystem(),
        val notifications: FakeNotifications = FakeNotifications(),
        val media: FakeMedia = FakeMedia(),
        val island: FakeIsland = FakeIsland(),
        val statusBar: FakeStatusBar = FakeStatusBar(
            barSuccess(
                BARStockBarOperationModel("hide", true, BARStockBarStateModel.HIDDEN_VERIFIED, "verified")
            )
        ),
        val settings: FakeSettings = FakeSettings(),
        val restarter: FakeRestarter = FakeRestarter()
    ) {
        val stateManager = BARApplicationStateManager()
        val facade: BARFacade = BARFacadeImpl(
            stateManager = stateManager,
            system = system,
            notifications = notifications,
            media = media,
            battery = FakeBattery(),
            island = island,
            statusBar = statusBar,
            settings = settings,
            localData = FakeLocalData(),
            permissions = FakePermissions(),
            bridge = BAREventBridge(),
            initialise = { barSuccess(stateManager.current) },
            serviceRestarter = restarter
        )
    }

    @Test
    fun facade_readsDelegateToRepositories() = runBlocking {
        val f = Fixture()
        assertEquals(64, (f.facade.getBatteryState() as BARResult.Success).value.levelPercent)
        assertEquals(1, (f.facade.getActiveNotifications() as BARResult.Success).value.size)
        assertTrue(f.facade.checkShizukuConnection().isSuccess)
        assertEquals(
            BARPermissionKindModel.SHIZUKU,
            (f.facade.getPermissionStates() as BARResult.Success).value.single().kind
        )
    }

    @Test
    fun facade_settingsUpdateDelegatesAndFailurePropagates() = runBlocking {
        val f = Fixture()
        val result = f.facade.updateSettings(BARSettingsUpdate(animationDurationMs = 150))
        assertTrue(result.isSuccess)
        assertEquals(150, f.settings.updatedWith?.animationDurationMs)
        assertEquals(150, (result as BARResult.Success).value.animationDurationMs)
    }

    @Test
    fun facade_mediaCommand_noSession_isFailure_notFakeSuccess() = runBlocking {
        val f = Fixture(media = FakeMedia(hasSession = false))
        val result = f.facade.sendMediaCommand(MediaCommand.PLAY)
        assertTrue(result.isFailure)
        assertEquals(BARFailureCode.MEDIA_ERROR, result.errorOrNull()!!.code)
    }

    @Test
    fun facade_stockBarFailure_isFailureWithControllerMessage() = runBlocking {
        val f = Fixture(
            statusBar = FakeStatusBar(
                barFailure(ErrorTranslator.statusBarError("read-back did not confirm hiding"))
            )
        )
        val result = f.facade.hideStockStatusBar()
        assertTrue(result.isFailure)
        assertEquals(BARFailureCode.STATUS_BAR_ERROR, result.errorOrNull()!!.code)
        assertTrue(result.errorOrNull()!!.userMessage.contains("read-back"))
    }

    @Test
    fun facade_restartServices_stopThenStartOrdering() = runBlocking {
        val f = Fixture()
        val result = f.facade.restartServices()
        assertTrue(result.isSuccess)
        assertEquals(listOf("stop", "start"), f.restarter.calls)
    }

    @Test
    fun facade_restartFailure_isStructuredFailure() = runBlocking {
        val failing = object : BARServiceRestarter {
            override suspend fun stopAll() { throw RuntimeException("stop failed") }
            override suspend fun startAll() {}
        }
        val f = Fixture()
        val facade = BARFacadeImpl(
            stateManager = f.stateManager, system = f.system, notifications = f.notifications,
            media = f.media, battery = FakeBattery(), island = f.island, statusBar = f.statusBar,
            settings = f.settings, localData = FakeLocalData(), permissions = FakePermissions(),
            bridge = BAREventBridge(), initialise = { barSuccess(BARApplicationModel()) },
            serviceRestarter = failing
        )
        val result = facade.restartServices()
        assertTrue(result.isFailure)
        assertFalse(result.errorOrNull()!!.userMessage.isBlank())
    }

    @Test
    fun facade_islandUpdateDelegates() = runBlocking {
        val f = Fixture()
        val result = f.facade.updateIslandConfiguration(BARIslandSettingsModel(islandEnabled = false))
        assertTrue(result.isSuccess)
        assertEquals(false, f.island.lastSettings?.islandEnabled)
    }

    @Test
    fun facade_permissionRequest_returnsOutcome() = runBlocking {
        val f = Fixture()
        val result = f.facade.requestPermission(BARPermissionKindModel.SHIZUKU)
        assertTrue(result.isSuccess)
        assertEquals(
            PermissionRequestOutcome.PROMPT_SHOWN,
            (result as BARResult.Success).value.outcome
        )
    }

    @Test
    fun facade_getApplicationState_returnsCentralSnapshot() = runBlocking {
        val f = Fixture()
        f.stateManager.setBattery(BARBatteryModel(levelPercent = 12))
        val result = f.facade.getApplicationState()
        assertEquals(12, (result as BARResult.Success).value.battery.levelPercent)
    }
}
