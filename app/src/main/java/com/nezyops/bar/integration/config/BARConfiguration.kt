package com.nezyops.bar.integration.config

import com.nezyops.bar.integration.model.BARSettingsModel

/**
 * Stage 2 configuration (spec section 7).
 *
 * One validated, persisted configuration object. Flat fields (no nested section
 * objects) so persistence is a boring key-value map in Room app_settings and
 * import/export is a flat JSON object — no new dependency, no parser surprises
 * on a low-end phone. Field groups below mirror the spec list.
 */
data class BARConfiguration(
    // Dynamic Island
    val islandEnabled: Boolean = true,
    // Media behaviour (island media items)
    val mediaItemsEnabled: Boolean = true,
    // Notification behaviour
    val notificationsEnabled: Boolean = true,
    // System integration preferences
    val stockBarIntegrationEnabled: Boolean = true,
    // Status bar indicators (rendered by Stage 4; validated/persisted now)
    val showBatteryPercentage: Boolean = true,
    val showConnectivity: Boolean = true,
    val showBluetoothState: Boolean = true,
    val showDndState: Boolean = true,
    val showLocationState: Boolean = true,
    // Battery indicators
    val showChargingState: Boolean = true,
    val showBatteryHealth: Boolean = true,
    // Animation preferences (consumed by Stage 3 rendering)
    val animationEnabled: Boolean = true,
    val animationDurationMs: Int = 300,
    // Theme preferences (mirrored to the Stage 1 theme_configs row by the sink)
    val themeMode: String = "system",
    val accentColorArgb: Int? = null,
    val islandCornerRadiusDp: Float = 24f,
    // Accessibility preferences: deliberately locked off. BAR must never use
    // Accessibility as a NotificationListenerService replacement (Stage 1 rule).
    val accessibilityFeaturesEnabled: Boolean = false,
    /**
     * Excluded packages are sourced from the Stage 1 Room app_exclusions table,
     * not from the flat config store. The integration layer pushes the current
     * set into this object via [BARConfigurationManager.onExclusionsChanged] so
     * settings snapshots stay complete without duplicating the table.
     */
    val excludedPackages: Set<String> = emptySet(),
    val updatedAtMs: Long = 0L
) {
    fun toSettingsModel(): BARSettingsModel = BARSettingsModel(
        islandEnabled = islandEnabled,
        mediaItemsEnabled = mediaItemsEnabled,
        notificationsEnabled = notificationsEnabled,
        stockBarIntegrationEnabled = stockBarIntegrationEnabled,
        showBatteryPercentage = showBatteryPercentage,
        showConnectivity = showConnectivity,
        showBluetoothState = showBluetoothState,
        showDndState = showDndState,
        showLocationState = showLocationState,
        showChargingState = showChargingState,
        showBatteryHealth = showBatteryHealth,
        animationEnabled = animationEnabled,
        animationDurationMs = animationDurationMs,
        themeMode = themeMode,
        accentColorArgb = accentColorArgb,
        islandCornerRadiusDp = islandCornerRadiusDp,
        excludedPackages = excludedPackages,
        accessibilityFeaturesEnabled = accessibilityFeaturesEnabled,
        updatedAtMs = updatedAtMs
    )
}

/**
 * Pure validation for [BARConfiguration]. Returns a human-readable problem, or
 * null when the candidate is acceptable. Updates that fail validation are
 * rejected whole (nothing persisted, no backend module touched).
 */
object BARConfigurationValidator {

    const val MIN_ANIMATION_DURATION_MS = 0
    const val MAX_ANIMATION_DURATION_MS = 2_000
    const val MIN_CORNER_RADIUS_DP = 0f
    const val MAX_CORNER_RADIUS_DP = 48f
    val VALID_THEME_MODES: Set<String> = setOf("system", "light", "dark")

    fun validate(candidate: BARConfiguration): String? = when {
        candidate.animationDurationMs !in MIN_ANIMATION_DURATION_MS..MAX_ANIMATION_DURATION_MS ->
            "Animation duration must be between $MIN_ANIMATION_DURATION_MS and $MAX_ANIMATION_DURATION_MS ms."
        candidate.islandCornerRadiusDp.isNaN() ||
            candidate.islandCornerRadiusDp !in MIN_CORNER_RADIUS_DP..MAX_CORNER_RADIUS_DP ->
            "Island corner radius must be between ${MIN_CORNER_RADIUS_DP.toInt()} and ${MAX_CORNER_RADIUS_DP.toInt()}dp."
        candidate.themeMode !in VALID_THEME_MODES ->
            "Theme mode must be one of: ${VALID_THEME_MODES.joinToString(", ")}."
        candidate.accessibilityFeaturesEnabled ->
            "BAR does not use Accessibility services. Nothing was changed."
        else -> null
    }
}
