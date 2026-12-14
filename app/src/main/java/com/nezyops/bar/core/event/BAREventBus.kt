package com.nezyops.bar.core.event

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Central, leak-safe event distribution for BAR.
 *
 * - Subscription handles own one coroutine [Job]; [Subscription.close] cancels it.
 * - Exact repeats (same type+source+payload) inside [dedupWindowMs] are marked
 *   [ProcessingState.SKIPPED_DUPLICATE] and dropped, so a sticky broadcast
 *   re-delivery cannot flood the island/status-bar engines.
 * - The flow has no replay: events published before a component subscribes are not
 *   re-sent to it. Providers publish a fresh snapshot when they start.
 */
class BAREventBus(
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS
) {

    private val _events = MutableSharedFlow<BAREvent>(
        replay = 0,
        extraBufferCapacity = 128
    )
    val events: SharedFlow<BAREvent> = _events.asSharedFlow()

    private val lastSeenByKey = ConcurrentHashMap<String, Long>()

    /** Handle returned by [subscribe]. Always close it when the owner goes away. */
    inner class Subscription internal constructor(
        private val job: Job
    ) {
        val isActive: Boolean get() = job.isActive
        fun close() = job.cancel()
        /** Alias so call sites read naturally next to Android receiver unregistration. */
        fun cancel() = close()
    }

    fun subscribe(
        scope: CoroutineScope,
        onEvent: suspend (BAREvent) -> Unit
    ): Subscription {
        val job = scope.launch {
            events.collect { event ->
                try {
                    onEvent(event)
                } catch (t: Throwable) {
                    // One bad handler must not kill the bus or other subscribers.
                    event.mark(ProcessingState.FAILED)
                }
            }
        }
        return Subscription(job)
    }

    /**
     * Publish [event].
     * @return true if the event was accepted for distribution.
     */
    fun publish(event: BAREvent): Boolean {
        val now = System.currentTimeMillis()
        val key = event.dedupKey()
        val last = lastSeenByKey[key]
        if (last != null && now - last < dedupWindowMs) {
            event.mark(ProcessingState.SKIPPED_DUPLICATE)
            return false
        }
        lastSeenByKey[key] = now
        // Keep the map bounded on a long-running device process.
        if (lastSeenByKey.size > 512) {
            val cutoff = now - maxOf(dedupWindowMs, 60_000L)
            lastSeenByKey.entries.removeIf { it.value < cutoff }
        }

        event.mark(ProcessingState.PROCESSING)
        val accepted = _events.tryEmit(event)
        event.mark(if (accepted) ProcessingState.DONE else ProcessingState.FAILED)
        return accepted
    }

    fun clearDedupCache() = lastSeenByKey.clear()

    companion object {
        const val DEFAULT_DEDUP_WINDOW_MS = 1_500L
    }
}
