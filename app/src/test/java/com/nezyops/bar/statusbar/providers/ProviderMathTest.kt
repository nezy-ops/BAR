package com.nezyops.bar.statusbar.providers

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ProviderMathTest {

    @Test
    fun batteryPercent_computesAndGuardsBadInput() {
        assertEquals(50, BatteryMath.percent(50, 100))
        assertEquals(33, BatteryMath.percent(1, 3))
        assertEquals(100, BatteryMath.percent(100, 100))
        assertEquals(100, BatteryMath.percent(120, 100)) // coerced, level can overshoot on some OEMs
        assertNull(BatteryMath.percent(-1, 100))
        assertNull(BatteryMath.percent(50, 0))
    }

    @Test
    fun batteryNames_mapFrameworkConstants() {
        assertEquals("charging", BatteryMath.statusName(BatteryManager.BATTERY_STATUS_CHARGING))
        assertEquals("full", BatteryMath.statusName(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals("ac", BatteryMath.pluggedName(BatteryManager.BATTERY_PLUGGED_AC))
        assertEquals("none", BatteryMath.pluggedName(0))
        assertEquals("good", BatteryMath.healthName(BatteryManager.BATTERY_HEALTH_GOOD))
    }

    @Test
    fun batteryCharging_requiresPluggedAndChargingOrFull() {
        assertTrue(BatteryMath.isCharging(BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_PLUGGED_USB))
        assertTrue(BatteryMath.isCharging(BatteryManager.BATTERY_STATUS_FULL, BatteryManager.BATTERY_PLUGGED_AC))
        assertFalse(BatteryMath.isCharging(BatteryManager.BATTERY_STATUS_CHARGING, 0))
        assertFalse(BatteryMath.isCharging(BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_PLUGGED_USB))
    }

    @Test
    fun transportNames_preferVpnThenWifiThenCellular() {
        assertEquals("vpn", TransportNames.name(wifi = true, cellular = false, ethernet = false, vpn = true, bluetooth = false))
        assertEquals("wifi", TransportNames.name(wifi = true, cellular = true, ethernet = false, vpn = false, bluetooth = false))
        assertEquals("cellular", TransportNames.name(wifi = false, cellular = true, ethernet = false, vpn = false, bluetooth = false))
        assertEquals("none", TransportNames.name(wifi = false, cellular = false, ethernet = false, vpn = false, bluetooth = false))
    }

    @Test
    fun dndNames_mapZenModes() {
        assertEquals("off", DndMath.name(0))
        assertEquals("total_silence", DndMath.name(1))
        assertEquals("priority", DndMath.name(2))
        assertEquals("alarms_only", DndMath.name(3))
        assertEquals("unknown", DndMath.name(-1))
    }
}
