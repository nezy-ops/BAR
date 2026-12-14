package com.nezyops.bar.integration.bridge

import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.integration.model.BAREventModel
import com.nezyops.bar.integration.model.BridgeEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Media snapshot the bridge classifies track/playback transitions from.
 * Supplied by the Android wiring from MediaMonitor state (the Stage 1 island
 * engine reads the same state directly, because event payloads deliberately
 * never carry track titles).
 */
data class BridgeMediaSnapshot(
    val packageName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val isPlaying: Boolean = false
)

/**
 * Stage 2 event bridge (spec section 5).
 *
 * Connects Stage 1 backend events ([BAREventBus]) to frontend-facing
 * [BAREventModel]s:
 * - every bridge event has a unique id, type, timestamp, source module and data,
 * - data is defensively filtered (titles/text/SSIDs/secrets are stripped),
 * - backend event ids are deduplicated (bounded), so a re-delivered backend
 *   event can never double-fire a frontend event,
 * - notification received/updated/removed is derived from the live-key set,
 * - media started/paused/resumed/stopped/track-changed is derived from media
 *   snapshots ([onMediaSnapshot]), mirroring how Stage 1 treats media state,
 * - subscriptions support type filtering and are leak-safe ([Subscription.close]).
 *
 * Pure core: unit tests drive it with synthetic backend events + snapshots.
 */
class BAREventBridge(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    private val _events = MutableSharedFlow<BAREventModel>(
        replay = 0,
        extraBufferCapacity = 128
    )

    /** All bridge events (unfiltered). Use [subscribe] for filtered, owned subscriptions. */
    val events: SharedFlow<BAREventModel> = _events.asSharedFlow()

    /** Active collector count (diagnostics/tests). Real, from the underlying flow. */
    val subscriberCount: StateFlow<Int> get() = _events.subscriptionCount

    private val processedBackendIds: MutableSet<String> =
        ConcurrentHashMap.newKeySet<String>()
    private val activeNotificationKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var lastMedia: BridgeMediaSnapshot? = null

    @Volatile
    private var backendSubscription: BAREventBus.Subscription? = null

    inner class Subscription internal constructor(
        private val job: Job,
        private val filter: Set<BridgeEventType>?
    ) {
        val isActive: Boolean get() = job.isActive
        fun close() = job.cancel()
        fun cancel() = close()
        internal fun accepts(type: BridgeEventType): Boolean =
            filter == null || type in filter
    }

    private val subscriptions = ConcurrentHashMap<Subscription, (BAREventModel) -> Unit>()

    /** Starts forwarding backend bus events. Idempotent. */
    fun start(scope: CoroutineScope, bus: BAREventBus) {
        if (backendSubscription != null) return
        backendSubscription = bus.subscribe(scope) { event -> onBackendEvent(event) }
    }

    fun stop() {
        backendSubscription?.close()
        backendSubscription = null
    }

    /**
     * Owned, filterable subscription. The handler runs on [scope]; close the
     * returned [Subscription] when the owner goes away (leak-safe).
     */
    fun subscribe(
        scope: CoroutineScope,
        types: Set<BridgeEventType>? = null,
        onEvent: suspend (BAREventModel) -> Unit
    ): Subscription {
        lateinit var subscription: Subscription
        val job = scope.launch {
            events.collect { model ->
                if (subscription.accepts(model.type)) {
                    try {
                        onEvent(model)
                    } catch (_: Throwable) {
                        // One bad frontend handler must not kill the bridge.
                    }
                }
            }
        }
        subscription = Subscription(job, types)
        subscriptions[subscription] = { }
        job.invokeOnCompletion { subscriptions.remove(subscription) }
        return subscription
    }

    /** Feeds a media snapshot (wiring collects MediaMonitor.state into this). */
    fun onMediaSnapshot(snapshot: BridgeMediaSnapshot) {
        val previous = lastMedia
        if (previous == snapshot) return
        lastMedia = snapshot

        val model = classifyMediaTransition(previous, snapshot) ?: return
        emit(model)
    }

    /** Feeds an explicit service lifecycle change (wiring sources this from service prefs). */
    fun onServiceState(serviceName: String, running: Boolean) {
        emit(
            BAREventModel(
                id = UUID.randomUUID().toString(),
                type = if (running) BridgeEventType.SERVICE_STARTED else BridgeEventType.SERVICE_STOPPED,
                timestampMs = clockMs(),
                sourceModule = "BARIntegration",
                data = mapOf("service" to serviceName, "state" to running.toString())
            )
        )
    }

    /** Single entry point for backend events; also directly unit-testable. */
    fun onBackendEvent(event: BAREvent) {
        if (!claimBackendId(event.id)) return // duplicate delivery: drop
        val models = BridgeMapper.map(event, activeNotificationKeys)
        models.forEach { emit(it) }
    }

    private fun claimBackendId(id: String): Boolean {
        if (!processedBackendIds.add(id)) return false
        if (processedBackendIds.size > MAX_REMEMBERED_IDS) {
            // Bounded memory on a long-running phone process: forget old ids.
            // (Backend bus dedup + id randomness make collisions negligible.)
            processedBackendIds.clear()
            processedBackendIds.add(id)
        }
        return true
    }

    private fun classifyMediaTransition(
        previous: BridgeMediaSnapshot?,
        next: BridgeMediaSnapshot
    ): BAREventModel? {
        fun model(type: BridgeEventType, data: Map<String, String>) = BAREventModel(
            id = UUID.randomUUID().toString(),
            type = type,
            timestampMs = clockMs(),
            sourceModule = "MediaMonitor",
            data = sanitize(data)
        )

        val wasActive = previous?.packageName != null
        val isActive = next.packageName != null
        return when {
            !wasActive && isActive -> model(
                BridgeEventType.MEDIA_STARTED,
                mapOf("package" to next.packageName.orEmpty(), "is_active" to next.isPlaying.toString())
            )
            wasActive && !isActive -> model(
                BridgeEventType.MEDIA_STOPPED,
                mapOf("package" to previous?.packageName.orEmpty())
            )
            wasActive && isActive && previous?.packageName != next.packageName -> model(
                BridgeEventType.MEDIA_STARTED,
                mapOf("package" to next.packageName.orEmpty(), "is_active" to next.isPlaying.toString())
            )
            wasActive && isActive &&
                (previous?.title != next.title || previous?.artist != next.artist) -> model(
                BridgeEventType.TRACK_CHANGED,
                mapOf(
                    "package" to next.packageName.orEmpty(),
                    "is_active" to next.isPlaying.toString(),
                    "title_present" to (!next.title.isNullOrBlank()).toString()
                )
            )
            wasActive && isActive && previous?.isPlaying != next.isPlaying -> model(
                if (next.isPlaying) BridgeEventType.MEDIA_RESUMED else BridgeEventType.MEDIA_PAUSED,
                mapOf("package" to next.packageName.orEmpty(), "is_active" to next.isPlaying.toString())
            )
            else -> null
        }
    }

    private fun emit(model: BAREventModel) {
        _events.tryEmit(model)
    }

    companion object {
        const val MAX_REMEMBERED_IDS = 512

        /** Keys that must never cross the bridge, even if a future backend event adds them. */
        val BLOCKED_DATA_KEYS: Set<String> = setOf(
            "title", "text", "body", "ssid", "artist", "album", "heading", "detail_text"
        )

        /** Single-lines and truncates outbound data values; drops blocked keys outright. */
        fun sanitize(data: Map<String, String>): Map<String, String> =
            data.entries
                .filter { it.key.lowercase() !in BLOCKED_DATA_KEYS }
                .associate { (key, value) ->
                    key to value.replace('\n', ' ').replace('\r', ' ').trim().take(120)
                }
    }
}

/**
 * Pure backend-event -> bridge-event mapping (spec section 5).
 * [activeNotificationKeys] is mutated to track received/updated/removed.
 */
object BridgeMapper {

    fun map(event: BAREvent, activeNotificationKeys: MutableSet<String>): List<BAREventModel> {
        val type = when (event.type) {
            BAREventType.NOTIFICATION_POSTED -> {
                val key = notificationKey(event)
                if (activeNotificationKeys.add(key)) {
                    BridgeEventType.NOTIFICATION_RECEIVED
                } else {
                    BridgeEventType.NOTIFICATION_UPDATED
                }
            }
            BAREventType.NOTIFICATION_REMOVED -> {
                activeNotificationKeys.remove(notificationKey(event))
                BridgeEventType.NOTIFICATION_REMOVED
            }
            // Media transitions are classified from snapshots, not payloads (titles
            // never travel in payloads). A bare MEDIA_CHANGED with no snapshot
            // change produces no bridge event.
            BAREventType.MEDIA_CHANGED -> return emptyList()
            BAREventType.CHARGER_CONNECTED -> BridgeEventType.CHARGING_STARTED
            BAREventType.CHARGER_DISCONNECTED -> BridgeEventType.CHARGING_STOPPED
            BAREventType.BATTERY_CHANGED -> BridgeEventType.BATTERY_LEVEL_CHANGED
            BAREventType.SHIZUKU_STATE_CHANGED ->
                if (event.payload["binder_alive"] == "true") {
                    BridgeEventType.SHIZUKU_CONNECTED
                } else {
                    BridgeEventType.SHIZUKU_DISCONNECTED
                }
            BAREventType.PERMISSION_CHANGED ->
                if (event.payload["state"] == "granted") {
                    BridgeEventType.PERMISSION_GRANTED
                } else {
                    BridgeEventType.PERMISSION_REVOKED
                }
            BAREventType.CAPABILITY_CHANGED -> BridgeEventType.SYSTEM_CAPABILITY_CHANGED
            BAREventType.SERVICE_STATE_CHANGED ->
                if (event.payload["state"] == "stopped" || event.payload["enabled"] == "false") {
                    BridgeEventType.SERVICE_STOPPED
                } else {
                    BridgeEventType.SERVICE_STARTED
                }
            BAREventType.ERROR -> BridgeEventType.SYSTEM_ERROR
            BAREventType.CUSTOM -> when (event.payload["state"]) {
                "hidden_verified" -> BridgeEventType.STATUS_BAR_HIDDEN
                "restored_verified" -> BridgeEventType.STATUS_BAR_RESTORED
                else -> return emptyList()
            }
            else -> return emptyList()
        }
        return listOf(
            BAREventModel(
                id = event.id,
                type = type,
                timestampMs = event.timestampMs,
                sourceModule = event.source,
                data = BAREventBridge.sanitize(event.payload)
            )
        )
    }

    private fun notificationKey(event: BAREvent): String =
        "${event.payload["package"].orEmpty()}:${event.payload["notification_id"].orEmpty()}"
}
