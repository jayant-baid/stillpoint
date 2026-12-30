package com.stillpoint.app.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val work = FocusSchedule("w", "Work", 540, 1020, setOf(1, 2), apps = setOf("x"))
    private val rules = Config(
        appLimits = mapOf("yt" to 45),
        groups = listOf(LimitGroup("g", "Social", 60, setOf("insta", "x"))),
        grayscaleApps = setOf("yt"),
        lockExhausted = true,
        resetMinute = 360,
        focusApps = setOf("insta"),
        focusSchedules = listOf(work),
        pauseApps = setOf("x"),
        dailyGoalMinutes = 180,
        goalSince = "2026-12-01",
        warnBeforeLimit = false,
    )
    private val history = listOf(DayRecord("2026-12-28", 5_000_000, 180, mapOf("yt" to 5_000_000L)))

    private fun edited(change: (JSONObject) -> Unit): String =
        JSONObject(Backups.encode(rules, history)).also { change(it.getJSONObject("config")) }.toString()

    @Test
    fun `rules and history come back`() {
        assertEquals(Backup(rules, history), Backups.decode(Backups.encode(rules, history)))
    }

    @Test
    fun `what belongs to the old phone or the moment doesn't`() {
        val moment = rules.copy(
            blockAdultSites = true, adultBlockReady = true, adultOffAt = 9, focusUntil = 9, focusStrict = true,
            grayscalePauses = mapOf("yt" to 9L), focusSchedules = listOf(work.copy(endedAt = 9, heldUntil = 9)),
        )
        assertEquals(rules, Backups.decode(Backups.encode(moment, history))?.config)
    }

    @Test
    fun `it can't replace rules that are set up`() {
        assertTrue(Backups.canRestore(Config()))
        assertTrue("choices that aren't rules", Backups.canRestore(Config(resetMinute = 60, warnBeforeLimit = false, suggestLimit = false)))
        listOf(
            Config(appLimits = mapOf("yt" to 5)), Config(groups = rules.groups), Config(grayscaleApps = setOf("yt")),
            Config(pauseApps = setOf("yt")), Config(focusApps = setOf("yt")), Config(focusSchedules = listOf(work)),
            Config(dailyGoalMinutes = 60), Config(blockAdultSites = true), Config(lockExhausted = true),
        ).forEach { assertFalse(it.toString(), Backups.canRestore(it)) }
    }

    @Test
    fun `other files are refused`() {
        listOf("", "hello", "[]", "{}", "{\"kind\":\"other\"}", "{\"kind\":\"stillpoint-backup\"}", "{\"kind\":\"stillpoint-backup\",\"config\":{},\"history\":\"[]\"}")
            .forEach { assertNull(it, Backups.decode(it)) }
    }

    @Test
    fun `numbers out of bounds are put right`() {
        val wild = Backups.decode(
            edited {
                it.put("appLimits", JSONObject().put("yt", 99_999).put("x", -5))
                it.put("resetMinute", 5_000)
                it.put("dailyGoalMinutes", -1)
                it.put("goalSince", "yesterday")
                it.getJSONArray("focusSchedules").getJSONObject(0).put("start", -60)
            },
        )!!.config
        assertEquals(mapOf("yt" to 240, "x" to 5), wild.appLimits)
        assertEquals(1_439, wild.resetMinute)
        assertEquals(0, wild.dailyGoalMinutes)
        assertEquals("", wild.goalSince)
        assertTrue(wild.focusSchedules.isEmpty())
    }

    @Test
    fun `a day that isn't a date is left out`() {
        val bad = Backups.encode(rules, history + DayRecord("someday", 1, 0) + DayRecord("2026-12-27", -1, 0))
        assertEquals(history, Backups.decode(bad)?.history)
    }
}
