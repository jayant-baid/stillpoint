package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        assertNull(LimitEngine.decide("maps", config, emptyMap(), 1_000, focus = focus).block)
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
            focusUntil = 5, focusStrict = true, focusSchedules = listOf(work, night.copy(endedAt = 3)),
            pauseApps = setOf("x"), dailyGoalMinutes = 180, goalSince = "2026-12-22",
        )
        assertEquals(config, Codec.decodeConfig(Codec.encodeConfig(config)))
    }
}
