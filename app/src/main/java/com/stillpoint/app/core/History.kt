package com.stillpoint.app.core

import java.time.LocalDate

/** A finished day. [goalMinutes] is the goal it had, or 0 for none. [apps] is kept only for a few weeks. */
data class DayRecord(val day: String, val totalMs: Long, val goalMinutes: Int, val apps: Map<String, Long> = emptyMap()) {
    val metGoal: Boolean get() = goalMinutes > 0 && totalMs <= goalMinutes * 60_000L
}

object History {
    private const val KEEP_DAYS = 400
    private const val KEEP_APPS_DAYS = 28

    /**
     * Adds a day, or raises what's already known about it. Time is never lowered, and a day keeps the
     * goal it was first recorded with, so changing the goal later can't rescue or break it.
     */
    fun record(days: List<DayRecord>, new: DayRecord): List<DayRecord> {
        val old = days.firstOrNull { it.day == new.day }
        val merged = if (old == null) {
            new
        } else {
            old.copy(
                totalMs = maxOf(old.totalMs, new.totalMs),
                goalMinutes = if (old.goalMinutes > 0) old.goalMinutes else new.goalMinutes,
                apps = (old.apps.keys + new.apps.keys).associateWith { maxOf(old.apps[it] ?: 0L, new.apps[it] ?: 0L) },
            )
        }
        if (merged == old) return days
        val kept = (days.filterNot { it.day == new.day } + merged).sortedBy { it.day }.takeLast(KEEP_DAYS)
        return kept.mapIndexed { index, day ->
            if (index < kept.size - KEEP_APPS_DAYS && day.apps.isNotEmpty()) day.copy(apps = emptyMap()) else day
        }
    }

    /** Days in a row that met their goal, up to yesterday. Today isn't over, so it doesn't count. */
    fun streak(days: List<DayRecord>, today: String): Int {
        val met = days.filter { it.metGoal }.map { it.day }.toSet()
        return generateSequence(LocalDate.parse(today).minusDays(1)) { it.minusDays(1) }
            .takeWhile { it.toString() in met }
            .count()
    }
}

/** While limits are locked, the goal can be set or lowered, but not raised or removed. */
fun Config.canSetGoal(minutes: Int): Boolean =
    !lockExhausted || dailyGoalMinutes == 0 || minutes in 1..dailyGoalMinutes

/** Sets the goal, or removes it with 0. [today] is remembered, as earlier days had no goal. */
fun Config.withGoal(minutes: Int, today: String): Config = when {
    !canSetGoal(minutes) -> this
    minutes == 0 -> copy(dailyGoalMinutes = 0, goalSince = "")
    else -> copy(dailyGoalMinutes = minutes, goalSince = goalSince.ifEmpty { today })
}

/** The goal that applied on [day]. */
fun Config.goalOn(day: String): Int =
    if (goalSince.isNotEmpty() && day >= goalSince) dailyGoalMinutes else 0
