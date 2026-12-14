package com.nezyops.bar.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.nezyops.bar.BARApplication
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventType

/**
 * BAR's NotificationListenerService (manifest name BARNotificationService).
 *
 * - System-bound only after the user enables BAR in Settings → Notification access.
 * - Keeps an in-memory registry; persists nothing about notification content (see
 *   [NotificationRegistry] and BARRepository's allow-list).
 * - SECRET-visibility notifications never have their title/text read.
 * - Grouped notifications: summaries are flagged and down-prioritised in the island
 *   queue; children keep their own entries.
 */
class BARNotificationService : NotificationListenerService() {

    private val engine get() = (application as BARApplication).engine

    override fun onListenerConnected() {
        super.onListenerConnected()
        BARLog.i("BAR notification listener connected")
        // Resync: the system snapshot is the truth after (re)connection.
        try {
            activeNotifications?.forEach { sbn -> register(sbn, publish = true) }
        } catch (t: Throwable) {
            BARLog.e("Notification listener resync failed", t)
        }
        engine.mediaMonitor.refreshSessions()
    }

    override fun onListenerDisconnected() {
        BARLog.w("BAR notification listener disconnected")
        engine.notificationRegistry.clear()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: NotificationListenerService.RankingMap?) {
        super.onNotificationPosted(sbn, rankingMap)
        register(sbn, publish = true)
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: NotificationListenerService.RankingMap?,
        reason: Int
    ) {
        super.onNotificationRemoved(sbn, rankingMap, reason)
        engine.notificationRegistry.onRemoved(sbn.key)
        engine.bus.publish(
            BAREvent(
                type = BAREventType.NOTIFICATION_REMOVED,
                source = "BARNotificationService",
                payload = mapOf(
                    "package" to sbn.packageName,
                    "notification_id" to sbn.id.toString(),
                    "detail" to "removed"
                )
            )
        )
    }

    private fun register(sbn: StatusBarNotification, publish: Boolean) {
        // Stage 2 gate: excluded packages / disabled notifications are not
        // tracked and produce no island/bridge events.
        if (!engine.notificationRegistry.accepts(sbn.packageName)) return
        val entry = entryFrom(sbn)
        val changed = engine.notificationRegistry.onPosted(entry)
        if (publish && changed) {
            engine.bus.publish(
                BAREvent(
                    type = BAREventType.NOTIFICATION_POSTED,
                    source = "BARNotificationService",
                    payload = mapOf(
                        "package" to entry.packageName,
                        "notification_id" to entry.id.toString(),
                        "category" to (entry.category ?: "none"),
                        "priority" to entry.score.toString(),
                        "ongoing" to entry.ongoing.toString(),
                        "grouped" to entry.grouped.toString(),
                        "title_present" to (!entry.title.isNullOrBlank()).toString(),
                        "text_present" to (!entry.text.isNullOrBlank()).toString()
                    )
                )
            )
        }
    }

    companion object {
        fun entryFrom(sbn: StatusBarNotification): ActiveNotification {
            val notification: Notification = sbn.notification
            val secret = notification.visibility == NotificationCompat.VISIBILITY_SECRET
            val extras = notification.extras
            val flags = notification.flags
            val groupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
            return ActiveNotification(
                key = sbn.key,
                packageName = sbn.packageName,
                id = sbn.id,
                title = if (secret) null else extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = if (secret) null else extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                category = notification.category,
                priority = notification.priority,
                postTimeMs = sbn.postTime,
                ongoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0,
                grouped = !notification.group.isNullOrBlank(),
                groupSummary = groupSummary,
                secret = secret
            )
        }
    }
}
