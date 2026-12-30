package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FocusTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val minute = 60_000L
    private val apps = Config(focusApps = setOf("insta"))
    private val work = FocusSchedule("w", "Work", 9 * 60, 17 * 60, (1..5).toSet())
    private val night = FocusSchedule("n", "Before bed", 22 * 60, 6 * 60, setOf(2)) // Tuesday

    // 22 December 2026 is a Tuesday.
    private fun at(day: Int, hour: Int, min: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, min).atZone(zone).toInstant().toEpochMilli()

    private fun Config.focus(now: Long) = FocusEngine.current(this, now, zone)

    @Test
    fun `a session runs for its length and blocks only chosen apps`() {
        val config = apps.withFocusStarted(30, strict = false, nowMs = 1_000)
        assertEquals(Focus("Focus", 1_000 + 30 * minute, false), config.focus(1_000))
        assertNull(config.focus(1_000 + 30 * minute))
        val focus = config.focus(1_000)
        assertEquals(BlockReason.InFocus(focus!!), LimitEngine.decide("insta", config, emptyMap(), 1_000, focus = focus).block)
        assertEquals(focus, FocusEngine.blocking("insta", config, 1_000, zone))
        assertNull(FocusEngine.blocking("maps", config, 1_000, zone))
    }

    @Test
    fun `needs apps to block, and can't be replaced while running`() {
        assertEquals(Config(), Config().withFocusStarted(30, false, 0))
        val strict = apps.withFocusStarted(60, strict = true, nowMs = 0)
        assertEquals(strict, strict.withFocusStarted(1, strict = false, nowMs = minute))
    }

    @Test
    fun `a strict session can't be ended, even during a schedule`() {
        val strict = apps.copy(focusSchedules = listOf(work)).withFocusStarted(60, true, at(22, 10))
        assertEquals(strict, strict.withFocusEnded(at(22, 10, 5), zone))
        assertTrue(strict.focus(at(22, 10, 5))!!.strict)
        assertFalse("strict ends with the session", strict.focus(at(22, 11, 1))!!.strict)
    }

    @Test
    fun `schedules run on their days`() {
        val config = apps.copy(focusSchedules = listOf(work))
        assertNull(config.focus(at(22, 8, 59)))
        assertEquals(Focus("Work", at(22, 17), false), config.focus(at(22, 9)))
        assertNull(config.focus(at(22, 17)))
        assertNull("Saturday", config.focus(at(26, 10)))
    }

    @Test
    fun `a schedule past midnight belongs to the day it starts`() {
        val config = apps.copy(focusSchedules = listOf(night))
        assertEquals(at(23, 6), config.focus(at(22, 23))!!.until)
        assertEquals(at(23, 6), config.focus(at(23, 5))!!.until)
        assertNull(config.focus(at(22, 5)))
        assertNull(config.focus(at(23, 23)))
    }

    @Test
    fun `ending a schedule early skips only that run`() {
        val config = apps.copy(focusSchedules = listOf(work)).withFocusEnded(at(22, 10), zone)
        assertNull(config.focus(at(22, 11)))
        assertEquals("Work", config.focus(at(23, 9))!!.name)
    }

    @Test
    fun `ending a session doesn't stop a schedule made afterwards`() {
        val ended = apps.withFocusStarted(15, false, at(22, 9, 30)).withFocusEnded(at(22, 9, 40), zone)
        assertEquals("Work", ended.withSchedule(work, at(22, 10), zone).focus(at(22, 10))?.name)
    }

    @Test
    fun `an ended schedule from an older version stays ended`() {
        val old = Codec.encodeConfig(apps.copy(focusSchedules = listOf(work)))
            .replace("\"endedAt\":0", "\"unused\":0")
            .replaceFirst("{", "{\"focusEndedAt\":${at(22, 10)},")
        val config = Codec.decodeConfig(old)
        assertNull(config.focus(at(22, 11)))
        assertEquals("Work", config.focus(at(23, 11))?.name)
    }

    @Test
    fun `nothing can be loosened while focus is on`() {
        val config = apps.copy(focusSchedules = listOf(work))
        val on = at(22, 10)
        assertEquals(config, config.withFocusAppToggled("insta", on, zone))
        assertEquals(setOf("insta", "x"), config.withFocusAppToggled("x", on, zone).focusApps)
        assertEquals(config, config.withoutSchedule("w", on, zone))
        assertEquals(config, config.withSchedule(work.copy(endMinute = 601), on, zone))
        assertTrue(config.withoutSchedule("w", at(22, 18), zone).focusSchedules.isEmpty())
    }

    @Test
    fun `a limit that ran out is told first, and asking comes last`() {
        val config = apps.copy(appLimits = mapOf("insta" to 1), pauseApps = setOf("insta"))
        val focus = Focus("Focus", 5_000, false)
        fun block(used: Long, focus: Focus?) = LimitEngine.decide("insta", config, mapOf("insta" to used), 0, focus = focus).block
        assertEquals(BlockReason.AppLimit(1), block(minute, focus))
        assertEquals(BlockReason.InFocus(focus), block(0, focus))
        assertEquals(BlockReason.Pause(0), block(0, null))
    }

    @Test
    fun `an app that asks opens for the time chosen, then asks again`() {
        val config = Config(pauseApps = setOf("insta"))
        fun block(now: Long) = LimitEngine.decide(
            "insta", config, emptyMap(), now, openUntil = mapOf("insta" to 100L), opens = mapOf("insta" to 2),
        ).block
        assertNull(block(99))
        assertEquals(BlockReason.Pause(2), block(100))
    }

    @Test
    fun `everything survives a round trip`() {
        val config = apps.copy(
            focusUntil = 5, focusStrict = true, focusSchedules = listOf(work.copy(apps = setOf("x")), night.copy(endedAt = 3)),
            pauseApps = setOf("x"), dailyGoalMinutes = 180, goalSince = "2026-12-22",
        )
        assertEquals(config, Codec.decodeConfig(Codec.encodeConfig(config)))
    }

    @Test
    fun `changing the time zone doesn't end a scheduled run`() {
        val auckland = ZoneId.of("Pacific/Auckland") // Past 5 PM there while it's 10 AM in India.
        val now = at(22, 10)
        val config = apps.copy(focusSchedules = listOf(work))
        assertNull("what went wrong before", FocusEngine.current(config, now, auckland))

        val held = config.withRunsHeld(now, zone)
        assertEquals(Focus("Work", at(22, 17), false), FocusEngine.current(held, now, auckland))
        assertSame("nothing more to fix", held, held.withRunsHeld(now + minute, auckland))
        assertNull("ends when it would have", held.focus(at(22, 17)))
        assertEquals("the next day is as usual", Focus("Work", at(23, 17), false), held.focus(at(23, 9)))
        assertEquals(held, Codec.decodeConfig(Codec.encodeConfig(held)))
    }

    @Test
    fun `a held run can still be ended with the puzzle, but not edited or deleted`() {
        val now = at(22, 10)
        val held = apps.copy(focusSchedules = listOf(work)).withRunsHeld(now, zone)
        assertNull(held.withFocusEnded(now, zone).focus(now + minute))
        assertEquals(held, held.withoutSchedule("w", now, ZoneId.of("Pacific/Auckland")))
        assertEquals(held, held.withSchedule(work.copy(endMinute = 10 * 60), now, zone))
    }

    @Test
    fun `nothing is held outside a schedule`() {
        val config = apps.copy(focusSchedules = listOf(work))
        assertSame(config, config.withRunsHeld(at(22, 8), zone))
    }

    @Test
    fun `asking takes longer the more an app is opened, up to a minute`() {
        assertEquals(listOf(10, 10, 10, 20, 30), listOf(0, 1, 2, 3, 6).map { (askWaitMs(it) / 1_000).toInt() })
        assertEquals(60_000L, askWaitMs(500))
        assertEquals(listOf("once", "twice", "3 times"), (1..3).map(::formatTimes))
    }

    @Test
    fun `saying no is counted for the day`() {
        val ledger = UsageLedger("2026-12-22").refused("insta", "2026-12-22").refused("insta", "2026-12-22")
        assertEquals(ledger, Codec.decodeLedger(Codec.encodeLedger(ledger)))
        val config = Config(pauseApps = setOf("insta"))
        assertEquals(BlockReason.Pause(0, 2), LimitEngine.decide("insta", config, emptyMap(), 0, refusals = ledger.refusals).block)
        assertTrue(ledger.forDay("2026-12-23").refusals.isEmpty())
    }

    @Test
    fun `a schedule can block its own apps`() {
        val own = apps.copy(focusSchedules = listOf(work.copy(apps = setOf("slack", "insta")), night))
        val during = at(22, 10)
        assertEquals("Work", FocusEngine.blocking("slack", own, during, zone)?.name)
        assertNull("only at work", FocusEngine.blocking("slack", own, at(22, 23), zone))
        assertEquals("Before bed", FocusEngine.blocking("insta", own, at(22, 23), zone)?.name)
        assertEquals("needs no usual apps", "Work", FocusEngine.current(own.copy(focusApps = emptySet()), during, zone)?.name)
        assertNull(FocusEngine.current(own.copy(focusApps = emptySet()), at(22, 23), zone))
    }

    @Test
    fun `an app is told about the session that blocks it, not one that doesn't`() {
        val both = apps.copy(focusSchedules = listOf(work.copy(apps = setOf("slack")))).withFocusStarted(30, true, at(22, 10))
        assertEquals(Focus("Focus", at(22, 10, 30), true), FocusEngine.blocking("insta", both, at(22, 10, 5), zone))
        assertEquals(Focus("Work", at(22, 17), false), FocusEngine.blocking("slack", both, at(22, 10, 5), zone))
    }

    @Test
    fun `a schedule's apps start from the usual ones, and only grow while it runs`() {
        val config = apps.copy(focusSchedules = listOf(work))
        val before = at(22, 8)
        val during = at(22, 10)
        fun Config.own() = focusSchedules.single().apps
        assertEquals(setOf("insta", "x"), config.withScheduleAppToggled("w", "x", before, zone).own())
        assertSame("the last one stays", config, config.withScheduleAppToggled("w", "insta", before, zone))
        val own = config.withScheduleAppToggled("w", "x", during, zone)
        assertEquals(setOf("insta", "x"), own.own())
        assertSame(own, own.withScheduleAppToggled("w", "x", during, zone))
        assertSame(own, own.withUsualScheduleApps("w", during, zone))
        assertEquals(config, own.withUsualScheduleApps("w", before, zone))
        assertEquals("its usual apps are left alone", setOf("insta"), own.focusApps)
    }

    @Test
    fun `asking first says how much an app was used, even before it asked`() {
        assertEquals("You haven't opened it today.", formatOpened(0, 0))
        assertEquals("You've used it for 5m today.", formatOpened(0, 5))
        assertEquals("You've opened it once today.", formatOpened(1, 0))
        assertEquals("You've opened it 3 times today, for 1h 5m.", formatOpened(3, 65))
    }
}
