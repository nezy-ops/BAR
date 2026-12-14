package com.nezyops.bar.island

import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.media.MediaState
import com.nezyops.bar.notifications.ActiveNotification
import com.nezyops.bar.notifications.NotificationRegistry
import com.nezyops.bar.notifications.score
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.nezyops.bar.core.event.BAREventBus.Subscription

enum class IslandItemKind {
    NOTIFICATION,
    MUSIC,
    CHARGING,
    CUSTOM
}

/**
 * One displayable island item. [heading]/[detail] are built for on-device display only.
 * Engine state is never persisted to Room (notification text stays in the registry).
 */
data class IslandItem(
    val kind: IslandItemKind,
    val heading: String,
    val detail: String,
    val sourceKey: String,
    val priority: Int,
    val createdMs: Long,
    val packageName: String? = null,
    val notificationId: Int? = null,
    /** Null = stays until removed/replaced. Non-null = auto-expires after this many ms. */
    val expiresAfterMs: Long? = null
) {
    fun isExpired(nowMs: Long): Boolean =
        expiresAfterMs != null && nowMs - createdMs >= expiresAfterMs
}

data class IslandUiState(
    val current: IslandItem? = null,
    val queued: List<IslandItem> = emptyList(),
    val batteryPercent: Int? = null,
    val charging: Boolean = false,
    val updatedAtMs: Long = 0L
)

/** Pure queue logic for the island engine, unit-tested without Android. */
object IslandQueue {
    fun recompute(
        items: List<IslandItem>,
        nowMs: Long
    ): Pair<IslandItem?, List<IslandItem>> {
        val alive = items.filter { !it.isExpired(nowMs) }
        val sorted = alive.sortedWith(
            compareByDescending<IslandItem> { it.priority }.thenBy { it.createdMs }
        )
        return sorted.firstOrNull() to sorted.drop(1)
    }

    /** Replace any existing item with the same sourceKey (updates don't duplicate). */
    fun upsert(items: List<IslandItem>, next: IslandItem): List<IslandItem> =
        items.filter { it.sourceKey != next.sourceKey } + next

    fun removeBySourceKey(items: List<IslandItem>, sourceKey: String): List<IslandItem> =
        items.filter { it.sourceKey != sourceKey }
}

/**
 * Standalone Dynamic Island *event* engine (Stage 1).
 *
 * Stage 1 owns the event side only: prioritised queue of notification / music / charging /
 * custom items, expiry, replacement and removal. Rendering, gestures and animations are
 * Stage 3, driven by [state] from BAROverlayService.
 *
 * Honesty rules:
 * - Notification items are built from BAR's in-memory registry (secret notifications show
 *   only "Notification" + app package — no title/text is ever read for them).
 * - Music items come from MediaMonitor state read directly, never from event payloads,
 *   so track titles never enter Room event history.
 * - Nothing here fakes a source Android didn't expose: no session → no music item.
 */
class DynamicIslandEngine(
    private val bus: BAREventBus,
    private val notificationRegistry: () -> NotificationRegistry,
    private val mediaState: () -> MediaState
) {

    private val _state = MutableStateFlow(IslandUiState())
    val state: StateFlow<IslandUiState> = _state.asStateFlow()

    /**
     * Stage 2 user toggles pushed by the configuration sink. Turning the island
     * off clears all items (battery state still updates); turning media items
     * off removes the music item. Runtime-only: settings persistence is owned
     * by BARConfigurationManager.
     */
    @Volatile
    var islandEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) {
                synchronized(lock) { items = emptyList() }
                recompute()
            }
        }

    @Volatile
    var mediaItemsEnabled: Boolean = true
        set(value) {
            field = value
            if (!value) removeItem(MEDIA_SOURCE_KEY)
        }

    private val lock = Any()
    private var items: List<IslandItem> = emptyList()
    private var subscription: Subscription? = null

    fun start(scope: CoroutineScope) {
        if (subscription != null) return
        subscription = bus.subscribe(scope) { event -> onEvent(event) }
    }

    fun stop() {
        subscription?.close()
        subscription = null
    }

    /** Manual entry point used by the Stage 1 diagnostic screen's test button. */
    fun submitCustom(heading: String, detail: String, priority: Int = 60) {
        bus.publish(
            BAREvent(
                type = BAREventType.CUSTOM,
                source = "DynamicIslandEngine.test",
                payload = mapOf(
                    "detail" to heading,
                    "result" to "submitted"
                )
            )
        )
        upsertItem(
            IslandItem(
                kind = IslandItemKind.CUSTOM,
                heading = heading,
                detail = detail,
                sourceKey = "custom:test",
                priority = priority,
                createdMs = System.currentTimeMillis(),
                expiresAfterMs = 15_000L
            )
        )
    }

    private fun onEvent(event: BAREvent) {
        when (event.type) {
            BAREventType.NOTIFICATION_POSTED -> onNotificationPosted(event)
            BAREventType.NOTIFICATION_REMOVED -> onNotificationRemoved(event)
            BAREventType.CHARGER_CONNECTED -> onCharging(event, connected = true)
            BAREventType.CHARGER_DISCONNECTED -> onCharging(event, connected = false)
            BAREventType.BATTERY_CHANGED -> onBattery(event)
            BAREventType.MEDIA_CHANGED -> onMedia()
            else -> Unit // other subsystems don't drive the island in Stage 1
        }
    }

    private fun onNotificationPosted(event: BAREvent) {
        val packageName = event.payload["package"] ?: return
        val notificationId = event.payload["notification_id"]?.toIntOrNull()
        val entry: ActiveNotification? = notificationId?.let {
            notificationRegistry().find(packageName, it)
        }
        val sourceKey = notificationSourceKey(packageName, notificationId)
        if (entry != null && entry.groupSummary && hasChildOf(entry)) {
            // A summary with live children shouldn't take the island slot.
            synchronized(lock) { items = IslandQueue.removeBySourceKey(items, sourceKey) }
            recompute()
            return
        }
        val heading = when {
            entry?.secret == true -> "Notification"
            !entry?.title.isNullOrBlank() -> entry!!.title!!
            else -> packageName
        }
        val detail = when {
            entry?.secret == true -> packageName
            !entry?.text.isNullOrBlank() -> entry!!.text!!
            entry != null -> packageName
            else -> "New notification"
        }
        upsertItem(
            IslandItem(
                kind = IslandItemKind.NOTIFICATION,
                heading = heading,
                detail = detail,
                sourceKey = sourceKey,
                priority = entry?.score ?: event.payload["priority"]?.toIntOrNull() ?: 50,
                createdMs = entry?.postTimeMs?.takeIf { it > 0 } ?: System.currentTimeMillis(),
                packageName = packageName,
                notificationId = notificationId
            )
        )
    }

    private fun hasChildOf(summary: ActiveNotification): Boolean =
        notificationRegistry().active().any {
            it.key != summary.key && it.packageName == summary.packageName && !it.groupSummary
        }

    private fun onNotificationRemoved(event: BAREvent) {
        val packageName = event.payload["package"] ?: return
        val notificationId = event.payload["notification_id"]?.toIntOrNull()
        removeItem(notificationSourceKey(packageName, notificationId))
    }

    private fun onCharging(event: BAREvent, connected: Boolean) {
        val level = event.payload["level"]
        setBattery(level?.toIntOrNull(), charging = connected)
        upsertItem(
            IslandItem(
                kind = IslandItemKind.CHARGING,
                heading = if (connected) "Charging" else "Charger disconnected",
                detail = buildString {
                    if (connected) append(event.payload["plugged"] ?: "plugged")
                    level?.let { append(if (isEmpty()) "" else " · ").append("$it%") }
                },
                sourceKey = "charging",
                priority = 80,
                createdMs = System.currentTimeMillis(),
                expiresAfterMs = 15_000L
            )
        )
    }

    private fun onBattery(event: BAREvent) {
        val level = event.payload["level"]?.toIntOrNull()
        val charging = event.payload["charging"]?.toBooleanStrictOrNull() ?: _state.value.charging
        setBattery(level, charging)
        // Refresh the charging item's percentage if it's currently showing (without resetting expiry).
        synchronized(lock) {
            items = items.map { item ->
                if (item.kind == IslandItemKind.CHARGING && level != null) {
                    item.copy(detail = item.detail.substringBefore(" · ") + " · $level%")
                } else {
                    item
                }
            }
        }
        recompute()
    }

    private fun onMedia() {
        val media = mediaState()
        val pkg = media.packageName
        if (pkg == null || (media.title.isNullOrBlank() && !media.isPlaying)) {
            removeItem(MEDIA_SOURCE_KEY)
            return
        }
        if (!mediaItemsEnabled) {
            removeItem(MEDIA_SOURCE_KEY)
            return
        }
        upsertItem(
            IslandItem(
                kind = IslandItemKind.MUSIC,
                heading = media.title?.takeIf { it.isNotBlank() } ?: "Now playing",
                detail = listOfNotNull(media.artist, if (media.isPlaying) "Playing" else "Paused")
                    .joinToString(" · "),
                sourceKey = MEDIA_SOURCE_KEY,
                priority = if (media.isPlaying) 45 else 30,
                createdMs = media.updatedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
                packageName = pkg
            )
        )
    }

    private fun setBattery(level: Int?, charging: Boolean) {
        _state.value = _state.value.copy(
            batteryPercent = level ?: _state.value.batteryPercent,
            charging = charging
        )
    }

    private fun upsertItem(item: IslandItem) {
        if (!islandEnabled) {
            recompute()
            return
        }
        synchronized(lock) { items = IslandQueue.upsert(items, item) }
        recompute()
    }

    private fun removeItem(sourceKey: String) {
        synchronized(lock) { items = IslandQueue.removeBySourceKey(items, sourceKey) }
        recompute()
    }

    private fun recompute() {
        val now = System.currentTimeMillis()
        val snapshot = synchronized(lock) { items }
        val (current, queued) = IslandQueue.recompute(snapshot, now)
        _state.value = _state.value.copy(
            current = current,
            queued = queued,
            updatedAtMs = now
        )
    }

    companion object {
        const val MEDIA_SOURCE_KEY = "media"

        fun notificationSourceKey(packageName: String, notificationId: Int?): String =
            "notification:$packageName:${notificationId ?: "unknown"}"
    }
}
