package com.nezyops.bar.core.event

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BAREventBusTest {

    @Test
    fun publish_deliversToSubscriber_andMarksDone() = runBlocking {
        val bus = BAREventBus(dedupWindowMs = 10_000)
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val received = CompletableDeferred<BAREvent>()
            val subscription = bus.subscribe(scope) { event -> received.complete(event) }
            // Give the collector a moment to start.
            kotlinx.coroutines.delay(100)

            val event = BAREvent(
                type = BAREventType.BATTERY_CHANGED,
                source = "Test",
                payload = mapOf("level" to "42")
            )
            assertTrue(bus.publish(event))

            val got = withTimeout(2_000) { received.await() }
            assertEquals(event.id, got.id)
            assertEquals(ProcessingState.DONE, event.processingState)
            subscription.close()
            assertFalse(subscription.isActive)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun publish_exactRepeatInsideWindow_isSkippedDuplicate() {
        val bus = BAREventBus(dedupWindowMs = 60_000)
        val first = BAREvent(BAREventType.CHARGER_CONNECTED, "Test", mapOf("level" to "10"))
        val repeat = BAREvent(BAREventType.CHARGER_CONNECTED, "Test", mapOf("level" to "10"))
        val different = BAREvent(BAREventType.CHARGER_CONNECTED, "Test", mapOf("level" to "11"))

        assertTrue(bus.publish(first))
        assertFalse(bus.publish(repeat))
        assertEquals(ProcessingState.SKIPPED_DUPLICATE, repeat.processingState)
        assertTrue(bus.publish(different))
    }

    @Test
    fun publish_afterDedupCacheClear_repeatIsAcceptedAgain() {
        val bus = BAREventBus(dedupWindowMs = 60_000)
        val one = BAREvent(BAREventType.CUSTOM, "Test", mapOf("detail" to "x"))
        val two = BAREvent(BAREventType.CUSTOM, "Test", mapOf("detail" to "x"))
        assertTrue(bus.publish(one))
        bus.clearDedupCache()
        assertTrue(bus.publish(two))
    }

    @Test
    fun subscription_canBeLaunchedInServiceScope_andCancelled() = runBlocking {
        val bus = BAREventBus()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            // A long-running sibling job proves cancelling one subscription
            // does not take down the owner's whole scope.
            val job = scope.launch { kotlinx.coroutines.delay(Long.MAX_VALUE) }
            val subscription = bus.subscribe(scope) { }
            assertTrue(subscription.isActive)
            subscription.cancel()
            // Cancellation is cooperative; give the collector a beat.
            kotlinx.coroutines.delay(150)
            assertFalse(subscription.isActive)
            assertTrue(job.isActive)
        } finally {
            scope.cancel()
        }
    }
}
