package com.nezyops.bar.integration.repo

import com.nezyops.bar.integration.error.BARResult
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
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.BARSettingsUpdate
import com.nezyops.bar.integration.model.BARShizukuModel
import com.nezyops.bar.integration.model.BARStatusBarModel
import com.nezyops.bar.integration.model.BARStockBarOperationModel
import com.nezyops.bar.integration.model.BARSystemModel
import com.nezyops.bar.integration.model.BARThemeModel
import com.nezyops.bar.integration.model.MediaCommand
import kotlinx.coroutines.flow.Flow

/**
 * Stage 2 repository layer (spec section 3).
 *
 * Android-free interfaces: signatures use only frontend models and [BARResult].
 * Android implementations live in `integration.impl` and read the existing
 * Stage 1 engine as the single source of truth — there are no parallel stores
 * and no fake repositories. Failures are returned, never swallowed.
 */

interface PermissionStateProvider {
    /** Current permission snapshot, straight from the Stage 1 PermissionManager. */
    fun snapshot(): List<BARPermissionModel>

    /**
     * Routes a request to what BAR can genuinely do itself (Shizuku prompt) or
     * returns the outcome the frontend must act on (open Settings, request a
     * runtime permission from an Activity, or NOT_SUPPORTED). Never pretends a
     * permission was granted.
     */
    suspend fun request(kind: BARPermissionKindModel): BARResult<BARPermissionRequestModel>
}

interface SystemRepository {
    suspend fun getSystemModel(): BARResult<BARSystemModel>
    fun observeSystemModel(): Flow<BARSystemModel>
    suspend fun getShizukuState(): BARResult<BARShizukuModel>
    fun observeShizukuState(): Flow<BARShizukuModel>
    suspend fun getCapabilities(): BARResult<List<BARCapabilityModel>>
    fun observeCapabilities(): Flow<List<BARCapabilityModel>>
    /** Re-runs the Stage 1 capability scan and persists it (existing engine path). */
    suspend fun refreshCapabilities(): BARResult<List<BARCapabilityModel>>
}

interface NotificationRepository {
    suspend fun getActiveNotifications(): BARResult<List<BARNotificationModel>>
    fun observeNotifications(): Flow<List<BARNotificationModel>>
    suspend fun getPreferences(): BARResult<List<BARNotificationPreferenceModel>>
    fun observePreferences(): Flow<List<BARNotificationPreferenceModel>>
    suspend fun updatePreference(preference: BARNotificationPreferenceModel): BARResult<BARNotificationPreferenceModel>
    /** Exclusions are enforced by the registry gate in the Stage 1 listener path. */
    suspend fun setExcluded(packageName: String, excluded: Boolean): BARResult<Unit>
    fun observeExclusions(): Flow<Set<String>>
}

interface MediaRepository {
    suspend fun getCurrentMediaSession(): BARResult<BARMediaModel>
    fun observeMediaState(): Flow<BARMediaModel>

    /**
     * Sends a transport command to the primary session via the real
     * MediaController. Fails honestly (MEDIA_ERROR) when no session exists —
     * never reports fake success. Artwork bitmaps are not exposed in Stage 2.
     */
    suspend fun sendMediaCommand(command: MediaCommand): BARResult<BARMediaModel>
}

interface BatteryRepository {
    suspend fun getBatteryState(): BARResult<BARBatteryModel>
    fun observeBatteryState(): Flow<BARBatteryModel>
}

interface IslandRepository {
    suspend fun getIslandState(): BARResult<BARIslandModel>
    fun observeIslandState(): Flow<BARIslandModel>
    suspend fun updateIslandConfiguration(settings: BARIslandSettingsModel): BARResult<BARIslandModel>
}

interface StatusBarRepository {
    suspend fun getStatusBarState(): BARResult<BARStatusBarModel>
    fun observeStatusBarState(): Flow<BARStatusBarModel>
    suspend fun hideStockStatusBar(): BARResult<BARStockBarOperationModel>
    suspend fun restoreStockStatusBar(): BARResult<BARStockBarOperationModel>
}

interface SettingsRepository {
    suspend fun getSettings(): BARResult<BARSettingsModel>
    fun observeSettings(): Flow<BARSettingsModel>
    suspend fun updateSettings(update: BARSettingsUpdate): BARResult<BARSettingsModel>
    suspend fun resetSettings(): BARResult<BARSettingsModel>
    suspend fun getTheme(): BARResult<BARThemeModel>
    fun observeTheme(): Flow<BARThemeModel>
}

/**
 * Local data management (spec section 10): everything stays on-device.
 * Export/import is a local JSON file content; reset never touches Android
 * system settings and never deletes the saved stock-bar restore point
 * (see BARIntegration documentation).
 */
interface LocalDataManager {
    suspend fun exportConfiguration(): BARResult<String>
    suspend fun importConfiguration(json: String): BARResult<BARSettingsModel>
    suspend fun clearEventHistory(): BARResult<Unit>
    suspend fun resetApplicationData(): BARResult<Unit>
    val databaseVersion: Int
}
