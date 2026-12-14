package com.nezyops.bar.integration.feature

import com.nezyops.bar.integration.model.BARFeature
import com.nezyops.bar.integration.model.FeatureAvailability
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure feature-availability rules (spec section 8). */
class FeatureManagerTest {

    private fun availability(feature: BARFeature, inputs: FeatureInputs): FeatureAvailability =
        BARFeatureManager.featuresFor(inputs).first { it.feature == feature }.availability

    private val ready = FeatureInputs(
        shizukuBinderAlive = true,
        shizukuPermissionGranted = true,
        notificationAccessGranted = true,
        overlayGranted = true,
        coreServiceEnabled = true,
        stockBarHidingSupported = true,
        overlaySupported = true
    )

    @Test
    fun readyState_coreFeaturesAvailable() {
        assertEquals(FeatureAvailability.AVAILABLE, availability(BARFeature.NOTIFICATION_MONITORING, ready))
        assertEquals(FeatureAvailability.AVAILABLE, availability(BARFeature.STOCK_BAR_HIDE, ready))
        assertEquals(FeatureAvailability.AVAILABLE, availability(BARFeature.STOCK_BAR_RESTORE, ready))
        assertEquals(FeatureAvailability.AVAILABLE, availability(BARFeature.BATTERY_AND_CHARGING_EVENTS, ready))
    }

    @Test
    fun renderingFeatures_areTemporarilyUnavailable_notAvailable() {
        assertEquals(FeatureAvailability.TEMPORARILY_UNAVAILABLE, availability(BARFeature.DYNAMIC_ISLAND_RENDERING, ready))
        assertEquals(FeatureAvailability.TEMPORARILY_UNAVAILABLE, availability(BARFeature.CUSTOM_STATUS_BAR_RENDERING, ready))
        assertEquals(FeatureAvailability.TEMPORARILY_UNAVAILABLE, availability(BARFeature.THEMES_AND_ANIMATION, ready))
    }

    @Test
    fun shizukuMissing_stockBarNeedsShizuku() {
        val inputs = ready.copy(shizukuBinderAlive = false, shizukuPermissionGranted = null)
        assertEquals(FeatureAvailability.SHIZUKU_REQUIRED, availability(BARFeature.STOCK_BAR_HIDE, inputs))
        assertEquals(FeatureAvailability.SHIZUKU_REQUIRED, availability(BARFeature.STOCK_BAR_RESTORE, inputs))
    }

    @Test
    fun shizukuPermissionDenied_stockBarNeedsShizuku() {
        val inputs = ready.copy(shizukuPermissionGranted = false)
        assertEquals(FeatureAvailability.SHIZUKU_REQUIRED, availability(BARFeature.STOCK_BAR_HIDE, inputs))
    }

    @Test
    fun notificationAccessDenied_needsPermission() {
        val inputs = ready.copy(notificationAccessGranted = false)
        assertEquals(FeatureAvailability.PERMISSION_REQUIRED, availability(BARFeature.NOTIFICATION_MONITORING, inputs))
        assertEquals(FeatureAvailability.PERMISSION_REQUIRED, availability(BARFeature.MEDIA_MONITORING, inputs))
    }

    @Test
    fun islandDisabledByUser() {
        val inputs = ready.copy(islandEnabled = false)
        assertEquals(FeatureAvailability.DISABLED_BY_USER, availability(BARFeature.DYNAMIC_ISLAND_EVENTS, inputs))
    }

    @Test
    fun notificationsDisabledByUser() {
        val inputs = ready.copy(notificationsEnabled = false)
        assertEquals(FeatureAvailability.DISABLED_BY_USER, availability(BARFeature.NOTIFICATION_MONITORING, inputs))
    }

    @Test
    fun stockBarHidingUnsupported_isUnsupportedDevice() {
        val inputs = ready.copy(stockBarHidingSupported = false)
        assertEquals(FeatureAvailability.UNSUPPORTED_DEVICE, availability(BARFeature.STOCK_BAR_HIDE, inputs))
    }

    @Test
    fun everyFeatureIsReported() {
        val features = BARFeatureManager.featuresFor(FeatureInputs())
        assertEquals(BARFeature.values().toSet(), features.map { it.feature }.toSet())
    }

    @Test
    fun batteryAvailableEvenWithNothingElse() {
        assertEquals(
            FeatureAvailability.AVAILABLE,
            availability(BARFeature.BATTERY_AND_CHARGING_EVENTS, FeatureInputs())
        )
    }
}
