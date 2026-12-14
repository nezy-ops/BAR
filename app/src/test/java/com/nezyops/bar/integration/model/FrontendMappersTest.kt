package com.nezyops.bar.integration.model

import com.nezyops.bar.core.permissions.BARPermissionKind
import com.nezyops.bar.core.permissions.BARPermissionState
import com.nezyops.bar.core.permissions.BARPermissionStatus
import com.nezyops.bar.data.db.SystemCapabilityEntity
import com.nezyops.bar.island.IslandUiState
import com.nezyops.bar.media.MediaState
import com.nezyops.bar.notifications.ActiveNotification
import com.nezyops.bar.shizuku.ShizukuPermissionState
import com.nezyops.bar.shizuku.ShizukuState
import com.nezyops.bar.shizuku.StockBarState
import com.nezyops.bar.statusbar.providers.BatteryState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stage 1 data -> frontend model mappings. Pure JVM, Android-free inputs. */
class FrontendMappersTest {

    @Test
    fun battery_mapsAllFields() {
        val model = FrontendMappers.battery(
            BatteryState(
                levelPercent = 81, status = "charging", plugged = "usb", charging = true,
                health = "good", voltageMv = 4100, temperatureTenthsCelsius = 280, present = true
            ),
            updatedAtMs = 99L
        )
        assertEquals(81, model.levelPercent)
        assertEquals("charging", model.status)
        assertTrue(model.charging)
        assertEquals(4100, model.voltageMv)
        assertEquals(99L, model.updatedAtMs)
        assertEquals("81%", model.levelText)
    }

    @Test
    fun battery_missingLevel_isNullAndQuestionMark() {
        val model = FrontendMappers.battery(BatteryState(), updatedAtMs = 1L)
        assertNull(model.levelPercent)
        assertEquals("?", model.levelText)
    }

    @Test
    fun media_mapsSession_andKeepsHasArtworkBooleanOnly() {
        val model = FrontendMappers.media(
            MediaState(
                packageName = "com.music", title = "Song", artist = "Artist", album = "Album",
                hasArtwork = true, isPlaying = true, playbackState = 3, updatedAtMs = 5L
            )
        )
        assertTrue(model.hasSession)
        assertTrue(model.hasArtwork)
        assertEquals("Song", model.title)
    }

    @Test
    fun secretNotification_mapsNullTitleAndText() {
        val model = FrontendMappers.notification(
            ActiveNotification(
                key = "k", packageName = "com.bank", id = 3, title = null, text = null,
                secret = true, postTimeMs = 10L
            )
        )
        assertNull(model.title)
        assertNull(model.text)
        assertTrue(model.secret)
    }

    @Test
    fun permission_mapsKindStateAndGuidance() {
        val model = FrontendMappers.permission(
            BARPermissionStatus(
                kind = BARPermissionKind.NOTIFICATION_ACCESS,
                state = BARPermissionState.DENIED,
                required = false,
                purpose = "p",
                instructions = "open settings"
            )
        )
        assertEquals(BARPermissionKindModel.NOTIFICATION_ACCESS, model.kind)
        assertEquals(BARPermissionStateModel.DENIED, model.state)
        assertEquals("open settings", model.instructions)
    }

    @Test
    fun shizuku_connectedOnlyWhenBinderAndPermission() {
        val dead = FrontendMappers.shizuku(
            ShizukuState(binderAlive = false, permissionState = ShizukuPermissionState.BINDER_DEAD)
        )
        assertEquals(false, dead.connected)

        val granted = FrontendMappers.shizuku(
            ShizukuState(
                binderAlive = true, permissionState = ShizukuPermissionState.GRANTED,
                serverVersion = 13, checkedAtMs = 5L
            )
        )
        assertTrue(granted.connected)
    }

    @Test
    fun capability_supportedNull_staysNull() {
        val model = FrontendMappers.capability(
            SystemCapabilityEntity("stock_status_bar_hiding", null, false, "awaiting verification", 1L)
        )
        assertNull(model.supported)
        assertEquals(false, model.available)
    }

    @Test
    fun stockBarState_mapsVerbatim() {
        assertEquals(BARStockBarStateModel.HIDDEN_VERIFIED, FrontendMappers.stockBarState(StockBarState.HIDDEN_VERIFIED))
        assertEquals(BARStockBarStateModel.RESTORED_VERIFIED, FrontendMappers.stockBarState(StockBarState.RESTORED_VERIFIED))
        assertEquals(BARStockBarStateModel.HIDING_UNVERIFIED, FrontendMappers.stockBarState(StockBarState.HIDING_UNVERIFIED))
    }

    @Test
    fun island_mapsCurrentAndQueue() {
        val model = FrontendMappers.island(IslandUiState(batteryPercent = 55, charging = true), true, false)
        assertEquals(55, model.batteryPercent)
        assertTrue(model.charging)
        assertEquals(false, model.mediaItemsEnabled)
    }
}
