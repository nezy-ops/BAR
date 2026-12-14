package com.nezyops.bar.integration.bridge

import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.integration.model.BAREventModel
import com.nezyops.bar.integration.model.BridgeEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bridge tests with synthetic backend events — simulated backend, JVM only. */
class EventBridgeTest {

    private fun event(
        type: BAREventType,
        payload: Map<String, String> = emptyMap(),
        id: String = java.util.UUID.randomUUID().toString()
    ) = BAREvent(type = type, source = "TestSource", payload = payload, timestampMs = 1_000L, id = id)

    private class Collector(private val bridge: BAREventBridge) {
        val received = mutableListOf<BAREventModel>()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val job: Job = scope.launch {
            bridge.events.collect { received.add(it) }
        }
        suspend fun settle() { delay(80) }

        /** Waits until [predicate] holds for the received events (up to 5s). */
        suspend fun awaitReceived(predicate: (List<BAREventModel>) -> Boolean) {
            var waitedMs = 0
            while (!predicate(received) && waitedMs < 5_000) {
                delay(10)
                waitedMs += 10
            }
        }

        /** Waits until the collector is actually subscribed (SharedFlow has no replay). */
        suspend fun awaitSubscriber() {
            var waitedMs = 0
            while (bridge.subscriberCount.value == 0 && waitedMs < 5_000) {
                delay(10)
                waitedMs += 10
            }
        }
        fun close() { scope.cancel() }
    }

    private fun runCollect(block: suspend (BAREventBridge, Collector) -> Unit) = runBlocking {
        val bridge = BAREventBridge(clockMs = { 5_000L })
        val collector = Collector(bridge)
        try {
            collector.awaitSubscriber()
            block(bridge, collector)
            collector.settle()
        } finally {
            collector.close()
        }
    }

    @Test
    fun notificationLifecycle_receivedUpdatedRemoved() = runCollect { bridge, collector ->
        val keys = mutableSetOf<String>()
        val first = BridgeMapper.map(
            event(BAREventType.NOTIFICATION_POSTED, mapOf("package" to "com.a", "notification_id" to "7")), keys
        )
        val second = BridgeMapper.map(
            event(BAREventType.NOTIFICATION_POSTED, mapOf("package" to "com.a", "notification_id" to "7")), keys
        )
        val removed = BridgeMapper.map(
            event(BAREventType.NOTIFICATION_REMOVED, mapOf("package" to "com.a", "notification_id" to "7")), keys
        )
        assertEquals(BridgeEventType.NOTIFICATION_RECEIVED, first.single().type)
        assertEquals(BridgeEventType.NOTIFICATION_UPDATED, second.single().type)
        assertEquals(BridgeEventType.NOTIFICATION_REMOVED, removed.single().type)

        bridge.onBackendEvent(event(BAREventType.NOTIFICATION_POSTED, mapOf("package" to "com.a", "notification_id" to "7")))
        collector.awaitReceived { it.any { e -> e.type == BridgeEventType.NOTIFICATION_RECEIVED } }
        assertTrue(collector.received.any { it.type == BridgeEventType.NOTIFICATION_RECEIVED })
    }

    @Test
    fun chargingAndBattery_map() {
        val keys = mutableSetOf<String>()
        assertEquals(
            BridgeEventType.CHARGING_STARTED,
            BridgeMapper.map(event(BAREventType.CHARGER_CONNECTED), keys).single().type
        )
        assertEquals(
            BridgeEventType.CHARGING_STOPPED,
            BridgeMapper.map(event(BAREventType.CHARGER_DISCONNECTED), keys).single().type
        )
        assertEquals(
            BridgeEventType.BATTERY_LEVEL_CHANGED,
            BridgeMapper.map(event(BAREventType.BATTERY_CHANGED, mapOf("level" to "55")), keys).single().type
        )
    }

    @Test
    fun shizukuAndPermission_map() {
        val keys = mutableSetOf<String>()
        assertEquals(
            BridgeEventType.SHIZUKU_CONNECTED,
            BridgeMapper.map(event(BAREventType.SHIZUKU_STATE_CHANGED, mapOf("binder_alive" to "true")), keys).single().type
        )
        assertEquals(
            BridgeEventType.SHIZUKU_DISCONNECTED,
            BridgeMapper.map(event(BAREventType.SHIZUKU_STATE_CHANGED, mapOf("binder_alive" to "false")), keys).single().type
        )
        assertEquals(
            BridgeEventType.PERMISSION_GRANTED,
            BridgeMapper.map(event(BAREventType.PERMISSION_CHANGED, mapOf("state" to "granted")), keys).single().type
        )
        assertEquals(
            BridgeEventType.PERMISSION_REVOKED,
            BridgeMapper.map(event(BAREventType.PERMISSION_CHANGED, mapOf("state" to "denied")), keys).single().type
        )
    }

    @Test
    fun stockBarCustomPayload_mapsHiddenAndRestored() {
        val keys = mutableSetOf<String>()
        assertEquals(
            BridgeEventType.STATUS_BAR_HIDDEN,
            BridgeMapper.map(event(BAREventType.CUSTOM, mapOf("state" to "hidden_verified")), keys).single().type
        )
        assertEquals(
            BridgeEventType.STATUS_BAR_RESTORED,
            BridgeMapper.map(event(BAREventType.CUSTOM, mapOf("state" to "restored_verified")), keys).single().type
        )
        assertTrue(BridgeMapper.map(event(BAREventType.CUSTOM, mapOf("state" to "something_else")), keys).isEmpty())
    }

    @Test
    fun capabilityAndError_map() {
        val keys = mutableSetOf<String>()
        assertEquals(
            BridgeEventType.SYSTEM_CAPABILITY_CHANGED,
            BridgeMapper.map(event(BAREventType.CAPABILITY_CHANGED), keys).single().type
        )
        assertEquals(
            BridgeEventType.SYSTEM_ERROR,
            BridgeMapper.map(event(BAREventType.ERROR, mapOf("detail" to "component_failed")), keys).single().type
        )
    }

    @Test
    fun duplicateBackendId_isDropped() = runCollect { bridge, collector ->
        val dupId = java.util.UUID.randomUUID().toString()
        bridge.onBackendEvent(event(BAREventType.BATTERY_CHANGED, mapOf("level" to "10"), id = dupId))
        bridge.onBackendEvent(event(BAREventType.BATTERY_CHANGED, mapOf("level" to "10"), id = dupId))
        collector.settle()
        assertEquals(1, collector.received.count { it.type == BridgeEventType.BATTERY_LEVEL_CHANGED })
    }

    @Test
    fun sensitiveKeys_areStrippedFromBridgeData() {
        val keys = mutableSetOf<String>()
        val mapped = BridgeMapper.map(
            event(
                BAREventType.NOTIFICATION_POSTED,
                mapOf(
                    "package" to "com.a", "notification_id" to "1",
                    "title" to "Secret hello", "text" to "body text", "ssid" to "HomeWiFi",
                    "artist" to "Someone"
                )
            ),
            keys
        ).single()
        assertFalse(mapped.data.containsKey("title"))
        assertFalse(mapped.data.containsKey("text"))
        assertFalse(mapped.data.containsKey("ssid"))
        assertFalse(mapped.data.containsKey("artist"))
        assertEquals("com.a", mapped.data["package"])
    }

    @Test
    fun mediaSnapshotTransitions_classified() = runCollect { bridge, collector ->
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = null))
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = "com.music", title = "T", isPlaying = true))
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = "com.music", title = "T", isPlaying = false))
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = "com.music", title = "T2", isPlaying = false))
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = "com.music", title = "T2", isPlaying = true))
        bridge.onMediaSnapshot(BridgeMediaSnapshot(packageName = null))
        collector.settle()
        val types = collector.received.map { it.type }
        assertEquals(
            listOf(
                BridgeEventType.MEDIA_STARTED,
                BridgeEventType.MEDIA_PAUSED,
                BridgeEventType.TRACK_CHANGED,
                BridgeEventType.MEDIA_RESUMED,
                BridgeEventType.MEDIA_STOPPED
            ),
            types
        )
        // Track title itself must never cross the bridge.
        assertTrue(collector.received.none { it.data.containsKey("title") })
    }

    @Test
    fun serviceState_emitsStartedStopped() = runCollect { bridge, collector ->
        bridge.onServiceState("BARCoreService", true)
        bridge.onServiceState("BARCoreService", false)
        collector.settle()
        assertEquals(
            listOf(BridgeEventType.SERVICE_STARTED, BridgeEventType.SERVICE_STOPPED),
            collector.received.map { it.type }
        )
    }

    @Test
    fun filteredSubscription_onlyReceivesMatchingTypes() = runBlocking {
        val bridge = BAREventBridge(clockMs = { 1L })
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val got = mutableListOf<BridgeEventType>()
        val subscription = bridge.subscribe(scope, setOf(BridgeEventType.CHARGING_STARTED)) { got.add(it.type) }
        var waitedMs = 0
        while (bridge.subscriberCount.value == 0 && waitedMs < 5_000) {
            delay(10)
            waitedMs += 10
        }
        bridge.onBackendEvent(event(BAREventType.BATTERY_CHANGED, mapOf("level" to "9")))
        bridge.onBackendEvent(event(BAREventType.CHARGER_CONNECTED))
        var waitedForEventMs = 0
        while (got.isEmpty() && waitedForEventMs < 5_000) {
            delay(10)
            waitedForEventMs += 10
        }
        delay(50)
        subscription.close()
        scope.cancel()
        assertEquals(listOf(BridgeEventType.CHARGING_STARTED), got)
    }
}
