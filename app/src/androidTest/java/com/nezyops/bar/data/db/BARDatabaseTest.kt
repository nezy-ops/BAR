package com.nezyops.bar.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BARDatabaseTest {

    @Test
    fun inMemoryDatabase_roundTripsSettingsHistoryCapabilitiesAndPresets() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, BARDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val now = System.currentTimeMillis()

            db.appSettingsDao().put(AppSettingsEntity("k", "v", now))
            assertEquals("v", db.appSettingsDao().get("k")?.value)

            db.themeConfigDao().put(ThemeConfigEntity(id = 1, mode = "dark", islandCornerRadiusDp = 28f))
            assertEquals(28f, db.themeConfigDao().get()?.islandCornerRadiusDp)

            db.appExclusionDao().put(AppExclusionEntity("com.example.chat", "muted by user", now))
            assertEquals(listOf("com.example.chat"), db.appExclusionDao().observePackageNames().first())

            db.eventHistoryDao().insert(
                EventHistoryEntity(
                    eventType = "BATTERY_CHANGED",
                    source = "BatteryProvider",
                    timestampMs = now,
                    payloadSummary = "level=50",
                    processingState = "DONE"
                )
            )
            assertEquals(1, db.eventHistoryDao().count())
            db.eventHistoryDao().clearAll()
            assertEquals(0, db.eventHistoryDao().count())

            db.systemCapabilityDao().putAll(
                listOf(
                    SystemCapabilityEntity("shizuku", true, false, "server not running", now),
                    SystemCapabilityEntity("stock_status_bar_hiding", null, false, "unknown until verified", now)
                )
            )
            assertEquals(2, db.systemCapabilityDao().observeAll().first().size)

            val presetId = db.customPresetDao().insert(
                CustomPresetEntity(name = "test", configJson = "{}", createdAtMs = now, updatedAtMs = now)
            )
            assertTrue(presetId > 0)
            assertEquals(1, db.customPresetDao().observeAll().first().size)
            db.customPresetDao().delete(presetId)
            assertEquals(0, db.customPresetDao().observeAll().first().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun migration1to2_declaresThemeRadiusColumnChange() {
        assertEquals(1, BARDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, BARDatabase.MIGRATION_1_2.endVersion)
    }
}
