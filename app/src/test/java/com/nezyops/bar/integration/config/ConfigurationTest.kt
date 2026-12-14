package com.nezyops.bar.integration.config

import com.nezyops.bar.integration.model.BARSettingsUpdate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stage 2 configuration tests with an in-memory store (simulated persistence layer). */
class ConfigurationTest {

    private class InMemoryStore : ConfigurationStore {
        val data = LinkedHashMap<String, String>()
        override suspend fun loadAll(): Map<String, String> = data.toMap()
        override suspend fun saveAll(values: Map<String, String>) { data.putAll(values) }
        override suspend fun removeAll() { data.clear() }
    }

    private class RecordingSink : ConfigurationChangeSink {
        var last: BARConfiguration? = null
        var calls = 0
        override fun onConfigurationChanged(configuration: BARConfiguration) {
            last = configuration; calls++
        }
    }

    @Test
    fun defaults_areValid() {
        val defaults = BARConfiguration()
        assertTrue(defaults.islandEnabled)
        assertFalse(defaults.accessibilityFeaturesEnabled)
        assertEquals(null, BARConfigurationValidator.validate(defaults))
    }

    @Test
    fun invalidUpdate_isRejectedWhole_andNotPersisted() = runBlocking {
        val store = InMemoryStore()
        val manager = BARConfigurationManager(store)
        manager.load()
        val before = store.data.toMap()

        val result = manager.update(BARSettingsUpdate(animationDurationMs = 99_999))
        assertTrue(result.isFailure)
        assertEquals(300, manager.current.animationDurationMs)
        assertEquals(before, store.data)
    }

    @Test
    fun accessibilityLock_isRejected() = runBlocking {
        val manager = BARConfigurationManager(InMemoryStore())
        manager.load()
        val result = manager.update(BARSettingsUpdate(accessibilityFeaturesEnabled = true))
        assertTrue(result.isFailure)
        assertFalse(manager.current.accessibilityFeaturesEnabled)
    }

    @Test
    fun validUpdate_persists_andNotifiesSink() = runBlocking {
        val store = InMemoryStore()
        val sink = RecordingSink()
        val manager = BARConfigurationManager(store, sink)
        manager.load()

        val result = manager.update(BARSettingsUpdate(islandEnabled = false, animationDurationMs = 120))
        assertTrue(result.isSuccess)
        assertFalse(manager.current.islandEnabled)
        assertEquals(120, manager.current.animationDurationMs)
        assertEquals("false", store.data["island_enabled"])
        assertEquals(false, sink.last?.islandEnabled)
        assertTrue(sink.calls > 0)
    }

    @Test
    fun invalidStoredValues_fallBackToDefaultsOnLoad() = runBlocking {
        val store = InMemoryStore()
        store.data["schema_version"] = "2"
        store.data["animation_duration_ms"] = "99999" // out of range
        store.data["island_enabled"] = "not-a-boolean"
        val manager = BARConfigurationManager(store)
        manager.load()
        assertEquals(300, manager.current.animationDurationMs)
        assertTrue(manager.current.islandEnabled)
    }

    @Test
    fun v1Migration_carriesKnownKeys_andStampsV2() = runBlocking {
        val migrated = BARConfigurationManager.migrate(
            mapOf("island_enabled" to "false", "animation_duration_ms" to "250", "unknown_key" to "x")
        )
        assertEquals("false", migrated["island_enabled"])
        assertEquals("250", migrated["animation_duration_ms"])
        assertFalse(migrated.containsKey("unknown_key"))
        assertEquals("2", migrated["schema_version"])
    }

    @Test
    fun exportImport_roundTrip() = runBlocking {
        val manager = BARConfigurationManager(InMemoryStore())
        manager.load()
        manager.update(BARSettingsUpdate(notificationsEnabled = false, themeMode = "dark", accentColorArgb = -12345))

        val exported = manager.exportToJson()
        val other = BARConfigurationManager(InMemoryStore())
        other.load()
        val result = other.importFromJson(exported)
        assertTrue(result.isSuccess)
        assertFalse(other.current.notificationsEnabled)
        assertEquals("dark", other.current.themeMode)
        assertEquals(-12345, other.current.accentColorArgb)
    }

    @Test
    fun malformedImport_isRejected_andCurrentUnchanged() = runBlocking {
        val manager = BARConfigurationManager(InMemoryStore())
        manager.load()
        manager.update(BARSettingsUpdate(themeMode = "light"))

        val result = manager.importFromJson("{not json!!")
        assertTrue(result.isFailure)
        assertEquals("light", manager.current.themeMode)
    }

    @Test
    fun invalidImportValues_areRejectedWhole() = runBlocking {
        val manager = BARConfigurationManager(InMemoryStore())
        manager.load()
        val badJson = ConfigJson.encode(
            mapOf("schema_version" to "2", "animation_duration_ms" to "99999", "theme_mode" to "system")
        )
        assertTrue(manager.importFromJson(badJson).isFailure)
        assertEquals(300, manager.current.animationDurationMs)
    }

    @Test
    fun resetToDefaults_keepsExclusions() = runBlocking {
        val store = InMemoryStore()
        val manager = BARConfigurationManager(store)
        manager.load()
        manager.onExclusionsChanged(setOf("com.example.chat"))
        manager.update(BARSettingsUpdate(islandEnabled = false))

        val result = manager.resetToDefaults()
        assertTrue(result.isSuccess)
        assertTrue(manager.current.islandEnabled)
        assertEquals(setOf("com.example.chat"), manager.current.excludedPackages)
        assertTrue(store.data.isEmpty())
    }

    @Test
    fun exclusionsChanged_updatesSnapshot() = runBlocking {
        val manager = BARConfigurationManager(InMemoryStore())
        manager.load()
        manager.onExclusionsChanged(setOf("a.b", "c.d"))
        assertEquals(setOf("a.b", "c.d"), manager.current.excludedPackages)
    }

    @Test
    fun persistenceRoundTrip_newManagerLoadsSavedValues() = runBlocking {
        val store = InMemoryStore()
        val first = BARConfigurationManager(store)
        first.load()
        first.update(BARSettingsUpdate(showDndState = false, islandCornerRadiusDp = 12f))

        val second = BARConfigurationManager(store)
        second.load()
        assertFalse(second.current.showDndState)
        assertEquals(12f, second.current.islandCornerRadiusDp)
    }
}
