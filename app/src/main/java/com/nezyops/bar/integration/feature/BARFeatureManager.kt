package com.nezyops.bar.integration.feature

import com.nezyops.bar.integration.model.BARFeature
import com.nezyops.bar.integration.model.BARFeatureModel
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionStateModel
import com.nezyops.bar.integration.model.FeatureAvailability

/**
 * Stage 2 feature availability (spec section 8).
 *
 * Pure rules over a small inputs snapshot, so every availability state is
 * unit-tested without Android. The frontend must never present a feature as
 * functional when this says otherwise — Stage 3/4/5 rendering features honestly
 * report TEMPORARILY_UNAVAILABLE until their stage lands.
 */
data class FeatureInputs(
    val shizukuBinderAlive: Boolean = false,
    val shizukuPermissionGranted: Boolean? = null,
    val notificationAccessGranted: Boolean = false,
    val overlayGranted: Boolean = false,
    val coreServiceEnabled: Boolean = false,
    val islandEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val stockBarIntegrationEnabled: Boolean = true,
    val stockBarHidingSupported: Boolean? = null,
    val overlaySupported: Boolean? = null,
    val hasError: Boolean = false
)

object BARFeatureManager {

    fun featuresFor(inputs: FeatureInputs): List<BARFeatureModel> = BARFeature.values().map { feature ->
        when (feature) {
            BARFeature.NOTIFICATION_MONITORING -> when {
                !inputs.notificationsEnabled -> model(
                    feature, FeatureAvailability.DISABLED_BY_USER,
                    "Notification monitoring is turned off in BAR settings."
                )
                inputs.notificationAccessGranted -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "BAR can see notifications. Nothing is uploaded."
                )
                else -> model(
                    feature, FeatureAvailability.PERMISSION_REQUIRED,
                    "Enable BAR in Settings → Notification access."
                )
            }

            BARFeature.MEDIA_MONITORING -> when {
                !inputs.notificationAccessGranted -> model(
                    feature, FeatureAvailability.PERMISSION_REQUIRED,
                    "Seeing other apps' media needs notification access."
                )
                else -> model(feature, FeatureAvailability.AVAILABLE, "Media sessions are visible.")
            }

            BARFeature.DYNAMIC_ISLAND_EVENTS -> when {
                !inputs.islandEnabled -> model(
                    feature, FeatureAvailability.DISABLED_BY_USER,
                    "Dynamic Island is turned off in BAR settings."
                )
                inputs.coreServiceEnabled -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "Island events are being processed. Rendering arrives in Stage 3."
                )
                else -> model(
                    feature, FeatureAvailability.TEMPORARILY_UNAVAILABLE,
                    "Start the BAR core service to process island events."
                )
            }

            BARFeature.DYNAMIC_ISLAND_RENDERING -> if (inputs.hasError) {
                model(feature, FeatureAvailability.ERROR, "Rendering is Stage 3 work.")
            } else {
                model(
                    feature, FeatureAvailability.TEMPORARILY_UNAVAILABLE,
                    "Island rendering, gestures and animation are Stage 3. Stage 2 prepares the data only."
                )
            }

            BARFeature.CUSTOM_STATUS_BAR_DATA -> when {
                inputs.coreServiceEnabled -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "Status bar data providers are live. Rendering arrives in Stage 4."
                )
                else -> model(
                    feature, FeatureAvailability.TEMPORARILY_UNAVAILABLE,
                    "Start the BAR core service so providers can run."
                )
            }

            BARFeature.CUSTOM_STATUS_BAR_RENDERING -> model(
                feature, FeatureAvailability.TEMPORARILY_UNAVAILABLE,
                "Custom status bar rendering is Stage 4. Stage 2 prepares the data only."
            )

            BARFeature.STOCK_BAR_HIDE -> when {
                !inputs.stockBarIntegrationEnabled -> model(
                    feature, FeatureAvailability.DISABLED_BY_USER,
                    "Stock-bar integration is turned off in BAR settings."
                )
                inputs.stockBarHidingSupported == false -> model(
                    feature, FeatureAvailability.UNSUPPORTED_DEVICE,
                    "This firmware cannot be verified to honour stock-bar hiding."
                )
                !inputs.shizukuBinderAlive -> model(
                    feature, FeatureAvailability.SHIZUKU_REQUIRED,
                    "Start the Shizuku server first. BAR works without hiding the stock bar."
                )
                inputs.shizukuPermissionGranted != true -> model(
                    feature, FeatureAvailability.SHIZUKU_REQUIRED,
                    "Grant BAR the Shizuku permission, then try."
                )
                else -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "BAR can attempt hiding; success is only claimed after verified read-back."
                )
            }

            BARFeature.STOCK_BAR_RESTORE -> when {
                !inputs.stockBarIntegrationEnabled -> model(
                    feature, FeatureAvailability.DISABLED_BY_USER,
                    "Stock-bar integration is turned off in BAR settings."
                )
                !inputs.shizukuBinderAlive -> model(
                    feature, FeatureAvailability.SHIZUKU_REQUIRED,
                    "Restore needs a running Shizuku server. Your saved original setting is kept."
                )
                inputs.shizukuPermissionGranted != true -> model(
                    feature, FeatureAvailability.SHIZUKU_REQUIRED,
                    "Restore needs the Shizuku permission. Your saved original setting is kept."
                )
                else -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "BAR can restore the saved original stock-bar setting, verified by read-back."
                )
            }

            BARFeature.BATTERY_AND_CHARGING_EVENTS -> model(
                feature, FeatureAvailability.AVAILABLE,
                "Battery and charging events need no permission."
            )

            BARFeature.OVERLAY_SURFACE -> when {
                inputs.overlaySupported == false -> model(
                    feature, FeatureAvailability.UNSUPPORTED_DEVICE,
                    "Overlay windows are not supported on this Android version."
                )
                !inputs.overlayGranted -> model(
                    feature, FeatureAvailability.PERMISSION_REQUIRED,
                    "Enable Display over other apps for BAR. The Stage 1 diagnostic overlay is not the Stage 3 UI."
                )
                else -> model(
                    feature, FeatureAvailability.AVAILABLE,
                    "Overlay permission is granted. Final island/status-bar surfaces arrive in Stage 3/4."
                )
            }

            BARFeature.THEMES_AND_ANIMATION -> model(
                feature, FeatureAvailability.TEMPORARILY_UNAVAILABLE,
                "Theme and animation preferences are stored now; application arrives with Stage 3/5 rendering."
            )
        }
    }

    /**
     * Builds inputs from the current central state, so state updates and feature
     * availability can never disagree.
     */
    fun inputsFrom(
        shizukuBinderAlive: Boolean,
        shizukuPermissionGranted: Boolean?,
        notificationAccessGranted: Boolean,
        overlayGranted: Boolean,
        coreServiceEnabled: Boolean,
        islandEnabled: Boolean,
        notificationsEnabled: Boolean,
        stockBarIntegrationEnabled: Boolean,
        stockBarHidingSupported: Boolean?,
        overlaySupported: Boolean?,
        hasError: Boolean
    ): FeatureInputs = FeatureInputs(
        shizukuBinderAlive = shizukuBinderAlive,
        shizukuPermissionGranted = shizukuPermissionGranted,
        notificationAccessGranted = notificationAccessGranted,
        overlayGranted = overlayGranted,
        coreServiceEnabled = coreServiceEnabled,
        islandEnabled = islandEnabled,
        notificationsEnabled = notificationsEnabled,
        stockBarIntegrationEnabled = stockBarIntegrationEnabled,
        stockBarHidingSupported = stockBarHidingSupported,
        overlaySupported = overlaySupported,
        hasError = hasError
    )

    /** Convenience permission lookup used by the state manager. */
    fun permissionGranted(
        permissions: List<com.nezyops.bar.integration.model.BARPermissionModel>,
        kind: BARPermissionKindModel
    ): Boolean =
        permissions.firstOrNull { it.kind == kind }?.state == BARPermissionStateModel.GRANTED

    private fun model(
        feature: BARFeature,
        availability: FeatureAvailability,
        detail: String
    ): BARFeatureModel = BARFeatureModel(feature, availability, detail)
}
