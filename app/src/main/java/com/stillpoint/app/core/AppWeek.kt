package com.stillpoint.app.core

/** An app's last few finished days, from the history. */
object AppWeek {
    const val DAYS = 7
    private const val MIN_AVERAGE_MINUTES = 20
    private const val MIN_SUGGESTION = 15
    private const val MAX_SUGGESTION = 240

    /** The last days whose time per app is known, oldest first. Days before version 0.16 aren't. */
    private fun known(days: List<DayRecord>): List<DayRecord> = days.takeLast(DAYS).filter { it.apps.isNotEmpty() }

    /** Each of those days with [pkg]'s time on it. */
    fun of(days: List<DayRecord>, pkg: String): List<Pair<String, Long>> = known(days).map { it.day to (it.apps[pkg] ?: 0L) }

    /** Time a day in [pkg], or null if no day is known. */
    fun averageMs(days: List<DayRecord>, pkg: String): Long? =
        known(days).takeIf { it.isNotEmpty() }?.let { week -> week.sumOf { it.apps[pkg] ?: 0L } / week.size }

    /** A limit in minutes a quarter below the average, as far as limits go, or null for an app that is hardly used. */
    fun suggestedLimit(averageMs: Long): Int? {
        val minutes = averageMs / 60_000L
        if (minutes < MIN_AVERAGE_MINUTES) return null
        return (minutes * 3 / 4 / 5 * 5).toInt().coerceIn(MIN_SUGGESTION, MAX_SUGGESTION)
    }
}
