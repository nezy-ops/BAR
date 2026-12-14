package com.nezyops.bar.core.event

import java.util.UUID

/** Every kind of system/app occurrence BAR coordinates through the central event system. */
enum class BAREventType {
    BATTERY_CHANGED,
    CHARGER_CONNECTED,
    CHARGER_DISCONNECTED,
    NOTIFICATION_POSTED,
    NOTIFICATION_REMOVED,
    MEDIA_CHANGED,
    TIME_CHANGED,
    CONNECTIVITY_CHANGED,
    WIFI_CHANGED,
    MOBILE_CHANGED,
    AIRPLANE_MODE_CHANGED,
    BLUETOOTH_CHANGED,
    DND_CHANGED,
    LOCATION_STATE_CHANGED,
    SHIZUKU_STATE_CHANGED,
    PERMISSION_CHANGED,
    CAPABILITY_CHANGED,
    SERVICE_STATE_CHANGED,
    ISLAND_STATE_CHANGED,
    ERROR,
    CUSTOM
}

/** Lifecycle of one event inside the bus. Mutable on purpose: handlers mark progress. */
enum class ProcessingState {
    PENDING,
    PROCESSING,
    DONE,
    FAILED,
    SKIPPED_DUPLICATE
}

/**
 * One BAR system event.
 *
 * Payload values are always simple strings so events can be logged/recorded safely.
 * Callers must never put notification bodies, passwords or other secrets in a payload;
 * [BARRepository] additionally stores only an allow-list of safe fields.
 */
class BAREvent(
    val type: BAREventType,
    val source: String,
    val payload: Map<String, String> = emptyMap(),
    val timestampMs: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString()
) {
    @Volatile
    var processingState: ProcessingState = ProcessingState.PENDING
        private set

    internal fun mark(state: ProcessingState) {
        processingState = state
    }

    /** Stable key used by the bus to drop exact repeats inside the dedup window. */
    internal fun dedupKey(): String {
        val body = payload.entries
            .sortedBy { it.key }
            .joinToString("&") { "${it.key}=${it.value}" }
        return "$type|$source|$body"
    }

    override fun toString(): String =
        "BAREvent(type=$type, source=$source, state=$processingState, payloadKeys=${payload.keys})"
}
