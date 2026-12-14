package com.nezyops.bar.integration.config

import com.nezyops.bar.integration.error.BARResult
import com.nezyops.bar.integration.error.ErrorTranslator
import com.nezyops.bar.integration.error.barFailure
import com.nezyops.bar.integration.error.barSuccess
import com.nezyops.bar.integration.model.BARSettingsUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Flat key-value persistence for [BARConfiguration].
 * The Android implementation stores under a `cfg2.` prefix in the Stage 1 Room
 * app_settings table — the same local store Stage 1 already uses, no new backend.
 */
interface ConfigurationStore {
    suspend fun loadAll(): Map<String, String>
    suspend fun saveAll(values: Map<String, String>)
    suspend fun removeAll()
}

/**
 * Receives every accepted configuration change so backend modules update
 * immediately (spec section 7): island/media toggles, notification gates,
 * registry exclusions and the Stage 1 theme row are applied by the Android sink.
 */
interface ConfigurationChangeSink {
    fun onConfigurationChanged(configuration: BARConfiguration)
}

/**
 * Stage 2 configuration manager (spec section 7): validation, defaults,
 * persistence, schema migration, import/export, reset.
 *
 * Pure core (Android-free) so defaults/validation/migration/import-export are
 * unit-tested with an in-memory store. Invalid stored values fall back to
 * defaults instead of crashing; invalid updates are rejected whole.
 */
class BARConfigurationManager(
    private val store: ConfigurationStore,
    private val sink: ConfigurationChangeSink? = null
) {

    private val _configuration = MutableStateFlow(BARConfiguration())
    /** Current validated configuration. Emits on every accepted change. */
    val configuration: StateFlow<BARConfiguration> = _configuration.asStateFlow()

    val current: BARConfiguration get() = _configuration.value

    /** Loads + migrates + validates persisted config. Safe to call repeatedly. */
    suspend fun load(): BARResult<BARConfiguration> {
        val raw = try {
            store.loadAll()
        } catch (t: Throwable) {
            return barFailure(ErrorTranslator.databaseError(t.message))
        }
        val loaded = decode(migrate(raw)) ?: BARConfiguration()
        // Stored garbage (e.g. hand-edited or partially migrated values) must not
        // crash BAR: fall back to defaults rather than trusting it.
        val validated = if (BARConfigurationValidator.validate(loaded) == null) {
            loaded
        } else {
            BARConfiguration(updatedAtMs = System.currentTimeMillis())
        }
        _configuration.value = validated
        sink?.onConfigurationChanged(validated)
        return barSuccess(validated)
    }

    /** Applies a partial frontend update. Validation failure changes nothing. */
    suspend fun update(update: BARSettingsUpdate): BARResult<BARConfiguration> {
        val candidate = applyUpdate(_configuration.value, update)
        val problem = BARConfigurationValidator.validate(candidate)
        if (problem != null) {
            return barFailure(ErrorTranslator.configurationError(problem))
        }
        return persist(candidate)
    }

    /** Island-only shortcut used by IslandRepository/updateIslandConfiguration. */
    suspend fun updateIsland(
        islandEnabled: Boolean? = null,
        mediaItemsEnabled: Boolean? = null
    ): BARResult<BARConfiguration> = update(
        BARSettingsUpdate(islandEnabled = islandEnabled, mediaItemsEnabled = mediaItemsEnabled)
    )

    /** Reset to defaults (exclusions are Room-owned and deliberately NOT cleared here). */
    suspend fun resetToDefaults(): BARResult<BARConfiguration> {
        return try {
            store.removeAll()
            val defaults = BARConfiguration(
                excludedPackages = _configuration.value.excludedPackages,
                updatedAtMs = System.currentTimeMillis()
            )
            _configuration.value = defaults
            sink?.onConfigurationChanged(defaults)
            barSuccess(defaults)
        } catch (t: Throwable) {
            barFailure(ErrorTranslator.databaseError(t.message))
        }
    }

    /**
     * Called by the integration layer when the Room exclusions table changes.
     * Keeps the in-memory configuration (and derived settings models) complete.
     */
    fun onExclusionsChanged(packages: Set<String>) {
        if (_configuration.value.excludedPackages == packages) return
        _configuration.value = _configuration.value.copy(
            excludedPackages = packages.toSet(),
            updatedAtMs = System.currentTimeMillis()
        )
        sink?.onConfigurationChanged(_configuration.value)
    }

    /** Exports the persisted configuration as a local JSON file content. */
    fun exportToJson(): String = ConfigJson.encode(encode(_configuration.value))

    /**
     * Imports a previously exported file. Malformed JSON or invalid values are
     * rejected whole — the current configuration is left untouched.
     */
    suspend fun importFromJson(text: String): BARResult<BARConfiguration> {
        val decoded = ConfigJson.decode(text)
            ?: return barFailure(
                ErrorTranslator.configurationError("The file is not a valid BAR configuration file.")
            )
        val candidate = decode(migrate(decoded))
            ?: return barFailure(
                ErrorTranslator.configurationError("The file is not a valid BAR configuration file.")
            )
        val problem = BARConfigurationValidator.validate(candidate)
        if (problem != null) {
            return barFailure(ErrorTranslator.configurationError(problem))
        }
        return persist(candidate)
    }

    private suspend fun persist(candidate: BARConfiguration): BARResult<BARConfiguration> {
        val stamped = candidate.copy(updatedAtMs = System.currentTimeMillis())
        return try {
            store.saveAll(encode(stamped))
            _configuration.value = stamped
            sink?.onConfigurationChanged(stamped)
            barSuccess(stamped)
        } catch (t: Throwable) {
            barFailure(ErrorTranslator.databaseError(t.message))
        }
    }

    companion object {
        const val SCHEMA_VERSION = 2
        const val KEY_SCHEMA_VERSION = "schema_version"
        const val FORMAT_VERSION_KEY = "format_version"

        private val BOOLEAN_KEYS = listOf(
            "island_enabled", "media_items_enabled", "notifications_enabled",
            "stock_bar_integration_enabled", "show_battery_percentage",
            "show_connectivity", "show_bluetooth_state", "show_dnd_state",
            "show_location_state", "show_charging_state", "show_battery_health",
            "animation_enabled", "accessibility_features_enabled"
        )

        fun applyUpdate(current: BARConfiguration, update: BARSettingsUpdate): BARConfiguration =
            current.copy(
                islandEnabled = update.islandEnabled ?: current.islandEnabled,
                mediaItemsEnabled = update.mediaItemsEnabled ?: current.mediaItemsEnabled,
                notificationsEnabled = update.notificationsEnabled ?: current.notificationsEnabled,
                stockBarIntegrationEnabled =
                    update.stockBarIntegrationEnabled ?: current.stockBarIntegrationEnabled,
                showBatteryPercentage = update.showBatteryPercentage ?: current.showBatteryPercentage,
                showConnectivity = update.showConnectivity ?: current.showConnectivity,
                showBluetoothState = update.showBluetoothState ?: current.showBluetoothState,
                showDndState = update.showDndState ?: current.showDndState,
                showLocationState = update.showLocationState ?: current.showLocationState,
                showChargingState = update.showChargingState ?: current.showChargingState,
                showBatteryHealth = update.showBatteryHealth ?: current.showBatteryHealth,
                animationEnabled = update.animationEnabled ?: current.animationEnabled,
                animationDurationMs = update.animationDurationMs ?: current.animationDurationMs,
                themeMode = update.themeMode ?: current.themeMode,
                accentColorArgb = when {
                    update.clearAccentColor -> null
                    update.accentColorArgb != null -> update.accentColorArgb
                    else -> current.accentColorArgb
                },
                islandCornerRadiusDp = update.islandCornerRadiusDp ?: current.islandCornerRadiusDp,
                accessibilityFeaturesEnabled =
                    update.accessibilityFeaturesEnabled ?: current.accessibilityFeaturesEnabled
            )

        /** Flat string encoding shared by the store and export. Booleans are "true"/"false". */
        fun encode(configuration: BARConfiguration): Map<String, String> {
            val values = LinkedHashMap<String, String>()
            values[KEY_SCHEMA_VERSION] = SCHEMA_VERSION.toString()
            values[FORMAT_VERSION_KEY] = SCHEMA_VERSION.toString()
            values["island_enabled"] = configuration.islandEnabled.toString()
            values["media_items_enabled"] = configuration.mediaItemsEnabled.toString()
            values["notifications_enabled"] = configuration.notificationsEnabled.toString()
            values["stock_bar_integration_enabled"] = configuration.stockBarIntegrationEnabled.toString()
            values["show_battery_percentage"] = configuration.showBatteryPercentage.toString()
            values["show_connectivity"] = configuration.showConnectivity.toString()
            values["show_bluetooth_state"] = configuration.showBluetoothState.toString()
            values["show_dnd_state"] = configuration.showDndState.toString()
            values["show_location_state"] = configuration.showLocationState.toString()
            values["show_charging_state"] = configuration.showChargingState.toString()
            values["show_battery_health"] = configuration.showBatteryHealth.toString()
            values["animation_enabled"] = configuration.animationEnabled.toString()
            values["animation_duration_ms"] = configuration.animationDurationMs.toString()
            values["theme_mode"] = configuration.themeMode
            configuration.accentColorArgb?.let { values["accent_color_argb"] = it.toString() }
            values["island_corner_radius_dp"] = configuration.islandCornerRadiusDp.toString()
            values["accessibility_features_enabled"] = configuration.accessibilityFeaturesEnabled.toString()
            values["updated_at_ms"] = configuration.updatedAtMs.toString()
            return values
        }

        /**
         * Decodes a flat map onto defaults. Missing/invalid entries fall back to
         * defaults (safe handling of damaged local data). Returns null only when
         * the map itself carries a clearly wrong format marker.
         */
        fun decode(values: Map<String, String>): BARConfiguration? {
            val defaults = BARConfiguration()
            fun bool(key: String, fallback: Boolean): Boolean = when (values[key]) {
                "true" -> true
                "false" -> false
                else -> fallback
            }
            return BARConfiguration(
                islandEnabled = bool("island_enabled", defaults.islandEnabled),
                mediaItemsEnabled = bool("media_items_enabled", defaults.mediaItemsEnabled),
                notificationsEnabled = bool("notifications_enabled", defaults.notificationsEnabled),
                stockBarIntegrationEnabled =
                    bool("stock_bar_integration_enabled", defaults.stockBarIntegrationEnabled),
                showBatteryPercentage = bool("show_battery_percentage", defaults.showBatteryPercentage),
                showConnectivity = bool("show_connectivity", defaults.showConnectivity),
                showBluetoothState = bool("show_bluetooth_state", defaults.showBluetoothState),
                showDndState = bool("show_dnd_state", defaults.showDndState),
                showLocationState = bool("show_location_state", defaults.showLocationState),
                showChargingState = bool("show_charging_state", defaults.showChargingState),
                showBatteryHealth = bool("show_battery_health", defaults.showBatteryHealth),
                animationEnabled = bool("animation_enabled", defaults.animationEnabled),
                animationDurationMs =
                    values["animation_duration_ms"]?.toIntOrNull() ?: defaults.animationDurationMs,
                themeMode = values["theme_mode"]?.takeIf { it in BARConfigurationValidator.VALID_THEME_MODES }
                    ?: defaults.themeMode,
                accentColorArgb = values["accent_color_argb"]?.toIntOrNull(),
                islandCornerRadiusDp =
                    values["island_corner_radius_dp"]?.toFloatOrNull() ?: defaults.islandCornerRadiusDp,
                accessibilityFeaturesEnabled =
                    bool("accessibility_features_enabled", defaults.accessibilityFeaturesEnabled),
                excludedPackages = emptySet(),
                updatedAtMs = values["updated_at_ms"]?.toLongOrNull() ?: 0L
            )
        }

        /**
         * Schema migration. v1 (pre-Stage 2 / exported v1 files) had no indicator
         * or accessibility keys; recognised keys carry over, everything else
         * defaults. Unknown/future keys are dropped rather than trusted.
         */
        fun migrate(raw: Map<String, String>): Map<String, String> {
            val version = raw[KEY_SCHEMA_VERSION]?.toIntOrNull()
                ?: raw[FORMAT_VERSION_KEY]?.toIntOrNull()
                ?: 1
            if (version >= SCHEMA_VERSION) return raw
            val migrated = LinkedHashMap<String, String>()
            for (key in BOOLEAN_KEYS + listOf(
                "animation_duration_ms", "theme_mode", "accent_color_argb",
                "island_corner_radius_dp", "updated_at_ms"
            )) {
                raw[key]?.let { migrated[key] = it }
            }
            migrated[KEY_SCHEMA_VERSION] = SCHEMA_VERSION.toString()
            migrated[FORMAT_VERSION_KEY] = SCHEMA_VERSION.toString()
            return migrated
        }
    }
}
