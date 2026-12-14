package com.nezyops.bar.island

import com.nezyops.bar.media.MediaMath
import com.nezyops.bar.media.MediaState
import com.nezyops.bar.notifications.IslandPriority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandAndNotificationsTest {

    private fun item(
        key: String,
        priority: Int,
        createdMs: Long,
        expiresAfterMs: Long? = null
    ) = IslandItem(
        kind = IslandItemKind.CUSTOM,
        heading = key,
        detail = key,
        sourceKey = key,
        priority = priority,
        createdMs = createdMs,
        expiresAfterMs = expiresAfterMs
    )

    @Test
    fun queue_highestPriorityWins_tiesKeepEarliest() {
        val items = listOf(item("low", 10, 100), item("high-late", 90, 300), item("high-early", 90, 200))
        val (current, queued) = IslandQueue.recompute(items, nowMs = 1_000)
        assertEquals("high-early", current?.sourceKey)
        assertEquals(listOf("high-late", "low"), queued.map { it.sourceKey })
    }

    @Test
    fun queue_expiredItemsAreDropped() {
        val items = listOf(item("temp", 99, 0, expiresAfterMs = 500), item("stay", 1, 0))
        val (current, _) = IslandQueue.recompute(items, nowMs = 1_000)
        assertEquals("stay", current?.sourceKey)
    }

    @Test
    fun queue_upsertReplacesSameSource_removeDropsIt() {
        var items = IslandQueue.upsert(emptyList(), item("media", 10, 100))
        items = IslandQueue.upsert(items, item("media", 20, 200))
        assertEquals(1, items.size)
        assertEquals(20, items[0].priority)
        items = IslandQueue.removeBySourceKey(items, "media")
        assertTrue(items.isEmpty())
        assertNull(IslandQueue.recompute(items, nowMs = 0).first)
    }

    @Test
    fun notificationPriority_callBeatsMessageBeatsStatus_groupSummaryDemoted() {
        val call = IslandPriority.scoreForNotification("call", 2, ongoing = false, groupSummary = false)
        val message = IslandPriority.scoreForNotification("msg", 0, ongoing = false, groupSummary = false)
        val status = IslandPriority.scoreForNotification("status", -1, ongoing = false, groupSummary = false)
        val summary = IslandPriority.scoreForNotification("msg", 0, ongoing = false, groupSummary = true)
        assertTrue(call > message)
        assertTrue(message > status)
        assertTrue(message > summary)
    }

    @Test
    fun mediaPrimary_prefersPlayingThenMostRecent() {
        val pausedNew = MediaState(packageName = "a", isPlaying = false, updatedAtMs = 999)
        val playingOld = MediaState(packageName = "b", isPlaying = true, updatedAtMs = 1)
        assertEquals("b", MediaMath.primaryOf(listOf(pausedNew, playingOld))?.packageName)
        assertEquals("a", MediaMath.primaryOf(listOf(pausedNew))?.packageName)
        assertNull(MediaMath.primaryOf(emptyList()))
    }
}
