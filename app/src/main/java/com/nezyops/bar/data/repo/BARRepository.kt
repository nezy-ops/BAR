package com.nezyops.bar.data.repo

import android.content.Context
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.data.db.AppExclusionEntity
import com.nezyops.bar.data.db.AppSettingsEntity
import com.nezyops.bar.data.db.BARDatabase
import com.nezyops.bar.data.db.CustomPresetEntity
import com.nezyops.bar.data.db.EventHistoryEntity
import com.nezyops.bar.data.db.NotificationPreferenceEntity
import com.nezyops.bar.data.db.SystemCapabilityEntity
import com.nezyops.bar.data.db.ThemeConfigEntity
import com.nezyops.bar.data.prefs.BARPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Single door to local persistence. Everything is on-device: no network, no account.
 *
 * Event history privacy rule: only allow-listed [SAFE_PAYLOAD_KEYS] are recorded,
 * truncated and single-lined. Notification titles/bodies, SSIDs and similar content
 * are kept in memory by the engines that need them and never written here.
 */
class BARRepository(context: Context) {

    val database: BARDatabase = BARDatabase.create(context)
    val preferences: BARPreferences = BARPreferences(context)

    private val io = Dispatchers.IO

    // ---- settings (Room key/value) -------------------------------------------------

    suspend fun appSetting(key: String): String? = withContext(io) {
        database.appSettingsDao().get(key)?.value
    }

    suspend fun putAppSetting(key: String, value: String) = withContext(io) {
        database.appSettingsDao().put(AppSettingsEntity(key, value, System.currentTimeMillis()))
    }

    fun themeConfig(): Flow<ThemeConfigEntity?> = database.themeConfigDao().observe()

    suspend fun putThemeConfig(entity: ThemeConfigEntity) = withContext(io) {
        database.themeConfigDao().put(entity)
    }

    // ---- notification preferences + exclusions -------------------------------------

    fun notificationPreferences(): Flow<List<NotificationPreferenceEntity>> =
        database.notificationPreferenceDao().observeAll()

    suspend fun putNotificationPreference(entity: NotificationPreferenceEntity) = withContext(io) {
        database.notificationPreferenceDao().put(entity)
    }

    fun exclusions(): Flow<List<AppExclusionEntity>> = database.appExclusionDao().observeAll()

    suspend fun excludedPackages(): Set<String> = withContext(io) {
        database.appExclusionDao().observePackageNames().first().toSet()
    }

    suspend fun setExcluded(packageName: String, excluded: Boolean, reason: String? = null) = withContext(io) {
        if (excluded) {
            database.appExclusionDao().put(
                AppExclusionEntity(packageName, reason, System.currentTimeMillis())
            )
        } else {
            database.appExclusionDao().delete(packageName)
        }
    }

    // ---- event history --------------------------------------------------------------

    fun recentEvents(limit: Int = 100): Flow<List<EventHistoryEntity>> =
        database.eventHistoryDao().observeRecent(limit)

    suspend fun recordEvent(event: BAREvent) = withContext(io) {
        database.eventHistoryDao().insert(
            EventHistoryEntity(
                eventType = event.type.name,
                source = event.source,
                timestampMs = event.timestampMs,
                payloadSummary = safePayloadSummary(event.payload),
                processingState = event.processingState.name
            )
        )
    }

    suspend fun clearEventHistory() = withContext(io) {
        database.eventHistoryDao().clearAll()
    }

    // ---- capabilities + presets ------------------------------------------------------

    fun capabilities(): Flow<List<SystemCapabilityEntity>> =
        database.systemCapabilityDao().observeAll()

    suspend fun saveCapabilities(capabilities: List<SystemCapabilityEntity>) = withContext(io) {
        if (capabilities.isNotEmpty()) database.systemCapabilityDao().putAll(capabilities)
    }

    fun presets(): Flow<List<CustomPresetEntity>> = database.customPresetDao().observeAll()

    suspend fun savePreset(name: String, configJson: String): Long = withContext(io) {
        val now = System.currentTimeMillis()
        database.customPresetDao().insert(
            CustomPresetEntity(name = name, configJson = configJson, createdAtMs = now, updatedAtMs = now)
        )
    }

    suspend fun deletePreset(id: Long) = withContext(io) {
        database.customPresetDao().delete(id)
    }

    companion object {
        /** The only payload keys allowed into persistent history. Keep this list boring. */
        val SAFE_PAYLOAD_KEYS: Set<String> = setOf(
            "package", "category", "priority", "ongoing", "grouped", "notification_id",
            "level", "scale", "plugged", "status", "health", "charging",
            "title_present", "text_present", "has_artwork",
            "state", "enabled", "connected", "transport", "validated",
            "airplane", "interruption_filter", "network_type", "signal_level",
            "playback_state", "is_active", "binder_alive", "permission",
            "result", "detail"
        )

        /** Pure + unit-tested: allow-list, single-line, truncate. */
        fun safePayloadSummary(payload: Map<String, String>, maxLength: Int = 240): String {
            val kept = payload.entries
                .filter { it.key in SAFE_PAYLOAD_KEYS }
                .sortedBy { it.key }
                .joinToString(", ") { entry ->
                    val value = entry.value.replace('\n', ' ').replace('\r', ' ').trim()
                    "${entry.key}=${value.take(48)}"
                }
            return kept.take(maxLength)
        }
    }
}
