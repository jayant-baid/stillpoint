package com.stillpoint.app.core

import com.stillpoint.app.core.AppEvent.Kind.AllClosed
import com.stillpoint.app.core.AppEvent.Kind.Paused
import com.stillpoint.app.core.AppEvent.Kind.Resumed
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class UsageReplayTest {
    private fun on(time: Long, pkg: String, activity: String = "main") = AppEvent(time, Resumed, pkg, activity)
    private fun off(time: Long, pkg: String, activity: String = "main") = AppEvent(time, Paused, pkg, activity)

    @Test
    fun `adds up each time an app is in front`() {
        val events = listOf(on(100, "yt"), off(400, "yt"), on(500, "insta"), off(600, "insta"), on(700, "yt"), off(750, "yt"))
        assertEquals(mapOf("yt" to 350L, "insta" to 100L), UsageReplay.foregroundMs(events, 0, 1_000))
    }

    @Test
    fun `counts only the part inside the day`() {
        val events = listOf(on(50, "yt"), off(150, "yt"), on(900, "yt"), off(1_200, "yt"))
        assertEquals(mapOf("yt" to 150L), UsageReplay.foregroundMs(events, 100, 1_000))
    }

    @Test
    fun `an app still open counts up to now`() {
        assertEquals(mapOf("yt" to 300L), UsageReplay.foregroundMs(listOf(on(700, "yt")), 0, 1_000))
    }

    @Test
    fun `screen off ends everything, even with a missing pause`() {
        val events = listOf(on(100, "yt"), AppEvent(300, AllClosed), off(500, "yt"))
        assertEquals(mapOf("yt" to 200L), UsageReplay.foregroundMs(events, 0, 1_000))
    }

    @Test
    fun `two screens of one app don't count twice`() {
        val events = listOf(on(100, "yt", "a"), on(200, "yt", "b"), off(300, "yt", "a"), off(400, "yt", "b"))
        assertEquals(mapOf("yt" to 300L), UsageReplay.foregroundMs(events, 0, 1_000))
    }

    @Test
    fun `a pause without a resume is ignored`() {
        assertEquals(emptyMap<String, Long>(), UsageReplay.foregroundMs(listOf(off(100, "yt")), 0, 1_000))
    }

    @Test
    fun `merging keeps the higher time and never lowers it`() {
        val ledger = UsageLedger("2026-12-13", mapOf("yt" to 500L, "insta" to 100L))
            .withAtLeast(mapOf("yt" to 300L, "insta" to 900L, "maps" to 50L), "2026-12-13")
        assertEquals(mapOf("yt" to 500L, "insta" to 900L, "maps" to 50L), ledger.usageMs)
    }

    @Test
    fun `merging on a new day starts from nothing`() {
        val ledger = UsageLedger("2026-12-12", mapOf("yt" to 500L)).withAtLeast(mapOf("insta" to 10L), "2026-12-13")
        assertEquals("2026-12-13", ledger.day)
        assertEquals(mapOf("insta" to 10L), ledger.usageMs)
    }

    @Test
    fun `the day starts at the reset time`() {
        assertEquals(LocalDateTime.of(2026, 12, 13, 6, 0), ResetClock.dayStart("2026-12-13", 360))
        assertEquals(LocalDateTime.of(2026, 12, 13, 0, 0), ResetClock.dayStart("2026-12-13", 0))
    }
}
