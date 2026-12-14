package com.nezyops.bar.integration.state

import com.nezyops.bar.integration.model.BARBatteryModel
import com.nezyops.bar.integration.model.BARFeature
import com.nezyops.bar.integration.model.BARPermissionKindModel
import com.nezyops.bar.integration.model.BARPermissionModel
import com.nezyops.bar.integration.model.BARPermissionStateModel
import com.nezyops.bar.integration.model.BARSettingsModel
import com.nezyops.bar.integration.model.FeatureAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Central state manager: snapshots + derived features (spec section 2). */
class StateManagerTest {

    @Test
    fun setters_updateSnapshot_andDeriveFeatures() {
        val manager = BARApplicationStateManager(clockMs = { 42L })
        manager.setBattery(BARBatteryModel(levelPercent = 73, charging = true))
        manager.setSettings(BARSettingsModel(islandEnabled = false))

        val state = manager.current
        assertEquals(73, state.battery.levelPercent)
        assertFalse(state.settings.islandEnabled)
        assertEquals(42L, state.updatedAtMs)
        assertEquals(BARFeature.values().size, state.features.size)
        assertEquals(
            FeatureAvailability.DISABLED_BY_USER,
            state.feature(BARFeature.DYNAMIC_ISLAND_EVENTS)?.availability
        )
    }

    @Test
    fun permissionState_drivesNotificationFeature() {
        val manager = BARApplicationStateManager(clockMs = { 1L })
        manager.setPermissions(
            listOf(
                BARPermissionModel(
                    BARPermissionKindModel.NOTIFICATION_ACCESS,
                    BARPermissionStateModel.GRANTED
                )
            )
        )
        assertEquals(
            FeatureAvailability.AVAILABLE,
            manager.current.feature(BARFeature.NOTIFICATION_MONITORING)?.availability
        )

        manager.setPermissions(
            listOf(
                BARPermissionModel(
                    BARPermissionKindModel.NOTIFICATION_ACCESS,
                    BARPermissionStateModel.DENIED
                )
            )
        )
        assertEquals(
            FeatureAvailability.PERMISSION_REQUIRED,
            manager.current.feature(BARFeature.NOTIFICATION_MONITORING)?.availability
        )
    }

    @Test
    fun error_isSanitizedAndClearable() {
        val manager = BARApplicationStateManager(clockMs = { 1L })
        manager.setError("line one\nline two " + "x".repeat(300))
        val error = manager.current.lastError!!
        assertFalse(error.contains("\n"))
        assertTrue(error.length <= 201)

        manager.clearError()
        assertNull(manager.current.lastError)
    }

    @Test
    fun initializedFlag_updates() {
        val manager = BARApplicationStateManager(clockMs = { 7L })
        assertFalse(manager.current.isInitialized)
        manager.setInitialized(true)
        assertTrue(manager.current.isInitialized)
    }
}
