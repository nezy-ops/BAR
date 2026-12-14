package com.nezyops.bar.notifications

/**
 * One active notification, as seen by BAR's listener.
 *
 * [title]/[text] live ONLY in this in-memory registry (for the future Stage 3 surface).
 * They are never written to Room, never put in a [com.nezyops.bar.core.event.BAREvent]
 * payload detail beyond present/absent booleans, and never logged.
 * Secret-visibility notifications always have null title/text here.
 */
data class ActiveNotification(
    val key: String,
    val packageName: String,
    val id: Int,
    val title: String? = null,
    val text: String? = null,
    val category: String? = null,
    val priority: Int = 0,
    val postTimeMs: Long = 0L,
    val ongoing: Boolean = false,
    val grouped: Boolean = false,
    val groupSummary: Boolean = false,
    val secret: Boolean = false
)

/** Pure island prioritisation for notifications, unit-tested without Android. */
object IslandPriority {

    fun scoreForNotification(
        category: String?,
        priority: Int,
        ongoing: Boolean,
        groupSummary: Boolean
    ): Int {
        var score = 50 + priority * 4
        score += when (category) {
            "call" -> 40
            "alarm" -> 35
            "msg", "message" -> 20
            "email" -> 12
            "event" -> 10
            "transport", "navigation" -> 8
            "status" -> 0
            else -> 0
        }
        if (ongoing) score += 10
        if (groupSummary) score -= 15 // summaries yield to their children
        return score.coerceIn(0, 100)
    }

    /** Higher score first; ties keep first-posted first (stable queue behaviour). */
    fun <T> sortedByPriority(
        items: List<T>,
        score: (T) -> Int,
        createdMs: (T) -> Long
    ): List<T> = items.sortedWith(
        compareByDescending<T> { score(it) }.thenBy { createdMs(it) }
    )
}

/**
 * In-memory active-notification registry fed by BARNotificationService.
 * Thread-safe: listener callbacks arrive on binder threads.
 */
class NotificationRegistry {

    private val lock = Any()
    private val byKey = LinkedHashMap<String, ActiveNotification>()

    /**
     * Stage 2 gates pushed by the integration layer: packages excluded in Room
     * are never tracked, and disabling notifications purges everything tracked.
     * In-memory mirrors only — Room `app_exclusions` stays the source of truth.
     */
    @Volatile
    var excludedPackages: Set<String> = emptySet()
        private set

    @Volatile
    var notificationsEnabled: Boolean = true
        private set

    fun setExcludedPackages(packages: Set<String>) {
        excludedPackages = packages.toSet()
        if (packages.isEmpty()) return
        synchronized(lock) {
            byKey.entries.removeIf { it.value.packageName in packages }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        notificationsEnabled = enabled
        if (!enabled) synchronized(lock) { byKey.clear() }
    }

    fun isExcluded(packageName: String): Boolean = packageName in excludedPackages

    /** True when a notification from [packageName] may be tracked right now. */
    fun accepts(packageName: String): Boolean =
        notificationsEnabled && packageName !in excludedPackages

    /** Drops every tracked entry for [packageName] (used when it becomes excluded). */
    fun removePackage(packageName: String) = synchronized(lock) {
        byKey.entries.removeIf { it.value.packageName == packageName }
    }

    fun onPosted(entry: ActiveNotification): Boolean = synchronized(lock) {
        val previous = byKey[entry.key]
        byKey[entry.key] = entry
        previous != entry
    }

    fun onRemoved(key: String): ActiveNotification? = synchronized(lock) {
        byKey.remove(key)
    }

    fun find(packageName: String, id: Int): ActiveNotification? = synchronized(lock) {
        byKey.values.firstOrNull { it.packageName == packageName && it.id == id }
    }

    fun active(): List<ActiveNotification> = synchronized(lock) {
        byKey.values.toList()
    }

    fun activeSorted(): List<ActiveNotification> = synchronized(lock) {
        IslandPriority.sortedByPriority(
            items = byKey.values.toList(),
            score = { it.score }, // computed in the extension below to keep data class plain
            createdMs = { it.postTimeMs }
        )
    }

    fun clear() = synchronized(lock) { byKey.clear() }

    val size: Int get() = synchronized(lock) { byKey.size }
}

val ActiveNotification.score: Int
    get() = IslandPriority.scoreForNotification(category, priority, ongoing, groupSummary)
