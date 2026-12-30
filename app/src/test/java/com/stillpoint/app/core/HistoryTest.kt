package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private val hour = 60 * 60_000L
    private fun day(date: Int, hours: Long, goal: Int = 180) = DayRecord("2026-12-$date", hours * hour, goal)

    @Test
    fun `a streak counts back from yesterday to the first miss`() {
        val days = listOf(day(17, 1), day(18, 5), day(19, 3), day(20, 2), day(21, 1))
        assertEquals(3, History.streak(days, "2026-12-22"))
        assertEquals("a day with no record ends it", 0, History.streak(days, "2026-12-23"))
        assertEquals(0, History.streak(emptyList(), "2026-12-22"))
    }

    @Test
    fun `a day without a goal never counts`() {
        assertFalse(day(21, 0, goal = 0).metGoal)
        assertEquals(0, History.streak(listOf(day(21, 1, goal = 0)), "2026-12-22"))
    }

    @Test
    fun `a day only ever gains time, and keeps its first goal`() {
        val days = listOf(day(21, 2))
        assertSame(days, History.record(days, day(21, 1, goal = 600)))
        assertEquals(listOf(day(21, 4)), History.record(days, day(21, 4, goal = 600)))
        assertEquals(listOf(day(20, 1), day(21, 2)), History.record(days, day(20, 1)))
    }

    @Test
    fun `the lock stops the goal being raised or removed`() {
        val locked = Config(lockExhausted = true).withGoal(120, "2026-12-22")
        assertEquals(120, locked.dailyGoalMinutes)
        assertEquals(locked, locked.withGoal(180, "2026-12-23"))
        assertEquals(locked, locked.withGoal(0, "2026-12-23"))
        assertEquals(60, locked.withGoal(60, "2026-12-23").dailyGoalMinutes)
    }

    @Test
    fun `days before the goal was set have none`() {
        val config = Config().withGoal(120, "2026-12-20").withGoal(90, "2026-12-22")
        assertEquals(0, config.goalOn("2026-12-19"))
        assertEquals(90, config.goalOn("2026-12-20"))
        assertEquals(0, Config().goalOn("2026-12-20"))
    }

    @Test
    fun `history and opens survive a round trip`() {
        val days = listOf(day(20, 1), day(21, 2, goal = 0))
        assertEquals(days, Codec.decodeHistory(Codec.encodeHistory(days)))
        val ledger = UsageLedger("2026-12-22", mapOf("a" to 1L)).opened("a", "2026-12-22").opened("a", "2026-12-22")
        assertEquals(2, ledger.opens["a"])
        assertEquals(ledger, Codec.decodeLedger(Codec.encodeLedger(ledger)))
        assertTrue(ledger.forDay("2026-12-23").opens.isEmpty())
        assertEquals(UsageLedger("d"), Codec.decodeLedger("""{"day":"d","usageMs":{}}"""))
    }

    @Test
    fun `each app's time is kept for four weeks, and only ever rises`() {
        fun date(n: Long) = java.time.LocalDate.parse("2026-11-01").plusDays(n).toString()
        var days = emptyList<DayRecord>()
        for (n in 0L..29L) days = History.record(days, DayRecord(date(n), hour, 0, mapOf("yt" to hour)))
        assertEquals(30, days.size)
        assertEquals(listOf(true, true), days.take(2).map { it.apps.isEmpty() })
        assertEquals(28, days.count { it.apps.isNotEmpty() })
        assertEquals(days, Codec.decodeHistory(Codec.encodeHistory(days)))

        days = History.record(days, DayRecord(date(29), hour, 0, mapOf("yt" to hour / 2, "insta" to hour)))
        assertEquals(mapOf("yt" to hour, "insta" to hour), days.last().apps)
    }

    @Test
    fun `an app's week has only the days it's known for`() {
        val old = DayRecord("2026-12-20", 5 * hour, 0)
        val days = listOf(old, DayRecord("2026-12-21", hour, 0, mapOf("yt" to hour)), DayRecord("2026-12-22", hour, 0, mapOf("x" to hour)))
        assertEquals(listOf("2026-12-21" to hour, "2026-12-22" to 0L), AppWeek.of(days, "yt"))
        assertEquals(hour / 2, AppWeek.averageMs(days, "yt"))
        assertEquals(null, AppWeek.averageMs(listOf(old), "yt"))
        assertEquals(old, Codec.decodeHistory("""[{"day":"2026-12-20","totalMs":${5 * hour},"goal":0}]""").single())
    }

    @Test
    fun `a suggested limit is a quarter below the average, in steps of five`() {
        assertEquals(55, AppWeek.suggestedLimit(76 * 60_000L))
        assertEquals(15, AppWeek.suggestedLimit(20 * 60_000L))
        assertEquals("hardly used", null, AppWeek.suggestedLimit(19 * 60_000L))
        assertEquals(240, AppWeek.suggestedLimit(10 * hour))
    }
}
