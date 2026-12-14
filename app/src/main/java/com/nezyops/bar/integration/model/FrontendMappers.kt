package com.nezyops.bar.integration.model

import com.nezyops.bar.core.permissions.BARPermissionKind
import com.nezyops.bar.core.permissions.BARPermissionState
import com.nezyops.bar.core.permissions.BARPermissionStatus
import com.nezyops.bar.data.db.SystemCapabilityEntity
import com.nezyops.bar.data.db.ThemeConfigEntity
import com.nezyops.bar.integration.config.BARConfiguration
import com.nezyops.bar.island.IslandItem
import com.nezyops.bar.island.IslandItemKind
import com.nezyops.bar.island.IslandUiState
import com.nezyops.bar.media.MediaState
import com.nezyops.bar.notifications.ActiveNotification
import com.nezyops.bar.notifications.score
import com.nezyops.bar.shizuku.ShizukuState
import com.nezyops.bar.shizuku.StockBarState
import com.nezyops.bar.statusbar.providers.BatteryState

/**
 * Stage 1 state -> Stage 2 frontend models.
 *
 * Pure mappings over Android-free Stage 1 data classes (unit-tested on the JVM).
 * Nothing here invents values: missing Android data stays null/unknown.
 */
object FrontendMappers {

    fun permissionKind(kind: BARPermissionKind): BARPermissionKindModel = when (kind) {
        BARPermissionKind.SHIZUKU -> BARPermissionKindModel.SHIZUKU
        BARPermissionKind.NOTIFICATION_ACCESS -> BARPermissionKindModel.NOTIFICATION_ACCESS
        BARPermissionKind.OVERLAY -> BARPermissionKindModel.OVERLAY
        BARPermissionKind.POST_NOTIFICATIONS -> BARPermissionKindModel.POST_NOTIFICATIONS
        BARPermissionKind.ACCESSIBILITY_FUTURE -> BARPermissionKindModel.ACCESSIBILITY_FUTURE
    }

    fun permissionState(state: BARPermissionState): BARPermissionStateModel = when (state) {
        BARPermissionState.GRANTED -> BARPermissionStateModel.GRANTED
        BARPermissionState.DENIED -> BARPermissionStateModel.DENIED
        BARPermissionState.NOT_REQUIRED -> BARPermissionStateModel.NOT_REQUIRED
        BARPermissionState.UNKNOWN -> BARPermissionStateModel.UNKNOWN
        BARPermissionState.UNAVAILABLE -> BARPermissionStateModel.UNAVAILABLE
    }

    fun permission(status: BARPermissionStatus): BARPermissionModel = BARPermissionModel(
        kind = permissionKind(status.kind),
        state = permissionState(status.state),
        required = status.required,
        purpose = status.purpose,
        instructions = status.instructions
    )

    fun shizuku(state: ShizukuState): BARShizukuModel = BARShizukuModel(
        binderAlive = state.binderAlive,
        permissionState = state.permissionState.name,
        permissionGranted = state.permissionGranted,
        serverVersion = state.serverVersion,
        connected = state.binderAlive && state.permissionGranted == true,
        updatedAtMs = state.checkedAtMs
    )

    fun capability(entity: SystemCapabilityEntity): BARCapabilityModel = BARCapabilityModel(
        key = entity.capabilityKey,
        supported = entity.supported,
        available = entity.available,
        detail = entity.detail,
        checkedAtMs = entity.checkedAtMs
    )

    fun capabilities(entities: List<SystemCapabilityEntity>): List<BARCapabilityModel> =
        entities.map { capability(it) }

    fun battery(state: BatteryState, updatedAtMs: Long = System.currentTimeMillis()): BARBatteryModel =
        BARBatteryModel(
            levelPercent = state.levelPercent,
            status = state.status,
            plugged = state.plugged,
            charging = state.charging,
            health = state.health,
            voltageMv = state.voltageMv,
            temperatureTenthsCelsius = state.temperatureTenthsCelsius,
            present = state.present,
            updatedAtMs = updatedAtMs
        )

    fun media(state: MediaState): BARMediaModel = BARMediaModel(
        packageName = state.packageName,
        title = state.title,
        artist = state.artist,
        album = state.album,
        hasArtwork = state.hasArtwork,
        isPlaying = state.isPlaying,
        playbackState = state.playbackState,
        updatedAtMs = state.updatedAtMs,
        detail = state.detail
    )

    fun notification(entry: ActiveNotification): BARNotificationModel = BARNotificationModel(
        key = entry.key,
        packageName = entry.packageName,
        id = entry.id,
        // Secret notifications already have null title/text in the registry.
        title = entry.title,
        text = entry.text,
        category = entry.category,
        priority = entry.priority,
        score = entry.score,
        postTimeMs = entry.postTimeMs,
        ongoing = entry.ongoing,
        grouped = entry.grouped,
        groupSummary = entry.groupSummary,
        secret = entry.secret
    )

    fun notifications(entries: List<ActiveNotification>): List<BARNotificationModel> =
        entries.map { notification(it) }

    fun islandKind(kind: IslandItemKind): BARIslandKindModel = when (kind) {
        IslandItemKind.NOTIFICATION -> BARIslandKindModel.NOTIFICATION
        IslandItemKind.MUSIC -> BARIslandKindModel.MUSIC
        IslandItemKind.CHARGING -> BARIslandKindModel.CHARGING
        IslandItemKind.CUSTOM -> BARIslandKindModel.CUSTOM
    }

    fun islandItem(item: IslandItem): BARIslandItemModel = BARIslandItemModel(
        kind = islandKind(item.kind),
        heading = item.heading,
        detail = item.detail,
        sourceKey = item.sourceKey,
        priority = item.priority,
        createdMs = item.createdMs,
        packageName = item.packageName,
        notificationId = item.notificationId,
        expiresAfterMs = item.expiresAfterMs
    )

    fun island(
        state: IslandUiState,
        islandEnabled: Boolean = true,
        mediaItemsEnabled: Boolean = true
    ): BARIslandModel = BARIslandModel(
        current = state.current?.let { islandItem(it) },
        queued = state.queued.map { islandItem(it) },
        batteryPercent = state.batteryPercent,
        charging = state.charging,
        islandEnabled = islandEnabled,
        mediaItemsEnabled = mediaItemsEnabled,
        updatedAtMs = state.updatedAtMs
    )

    fun stockBarState(state: StockBarState): BARStockBarStateModel = when (state) {
        StockBarState.UNKNOWN -> BARStockBarStateModel.UNKNOWN
        StockBarState.SHOWN -> BARStockBarStateModel.SHOWN
        StockBarState.HIDDEN_VERIFIED -> BARStockBarStateModel.HIDDEN_VERIFIED
        StockBarState.HIDING_UNVERIFIED -> BARStockBarStateModel.HIDING_UNVERIFIED
        StockBarState.RESTORED_VERIFIED -> BARStockBarStateModel.RESTORED_VERIFIED
        StockBarState.UNSUPPORTED -> BARStockBarStateModel.UNSUPPORTED
        StockBarState.FAILED -> BARStockBarStateModel.FAILED
    }

    fun theme(entity: ThemeConfigEntity?): BARThemeModel = entity?.let {
        BARThemeModel(
            mode = it.mode,
            accentColorArgb = it.accentColor,
            islandCornerRadiusDp = it.islandCornerRadiusDp
        )
    } ?: BARThemeModel()

    fun settings(configuration: BARConfiguration): BARSettingsModel =
        configuration.toSettingsModel()

    fun statusBar(
        state: StockBarState,
        hiddenByBAR: Boolean,
        savedOriginalPresent: Boolean,
        configuration: BARConfiguration,
        updatedAtMs: Long = System.currentTimeMillis()
    ): BARStatusBarModel = BARStatusBarModel(
        state = stockBarState(state),
        hiddenByBAR = hiddenByBAR,
        savedOriginalPresent = savedOriginalPresent,
        stockIntegrationEnabled = configuration.stockBarIntegrationEnabled,
        showBatteryPercentage = configuration.showBatteryPercentage,
        showConnectivity = configuration.showConnectivity,
        showBluetoothState = configuration.showBluetoothState,
        showDndState = configuration.showDndState,
        showLocationState = configuration.showLocationState,
        showChargingState = configuration.showChargingState,
        showBatteryHealth = configuration.showBatteryHealth,
        updatedAtMs = updatedAtMs
    )

    fun services(
        coreServiceEnabled: Boolean,
        overlayServiceEnabled: Boolean,
        updatedAtMs: Long = System.currentTimeMillis()
    ): BARServiceStateModel {
        val active = buildList {
            if (coreServiceEnabled) {
                add("BARCoreService")
                // Children always started by BARCoreService (Stage 1 startChildServices).
                add("BARSystemEventService")
                add("BARMediaService")
            }
            if (overlayServiceEnabled) add("BAROverlayService")
        }
        return BARServiceStateModel(
            coreServiceEnabled = coreServiceEnabled,
            overlayServiceEnabled = overlayServiceEnabled,
            systemEventServiceRunning = coreServiceEnabled,
            mediaServiceRunning = coreServiceEnabled,
            overlayServiceRunning = overlayServiceEnabled,
            activeServices = active,
            updatedAtMs = updatedAtMs
        )
    }
}
