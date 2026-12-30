package com.stillpoint.app.core

/** Today's foreground time per app. Starting a new day clears it, which resets every limit. */
data class UsageLedger(
    val day: String,
    val usageMs: Map<String, Long> = emptyMap(),
    /** How many times each app that asks first was opened. */
    val opens: Map<String, Int> = emptyMap(),
    /** How many times each of those was left alone after all. */
    val refusals: Map<String, Int> = emptyMap(),
    /** How many times each grayscale app was shown in colour for a while. */
    val pauses: Map<String, Int> = emptyMap(),
    /** Limits whose warning was already given, as [Warnings] names them. */
    val warned: Set<String> = emptySet(),
) {
    fun forDay(today: String): UsageLedger = if (today == day) this else UsageLedger(today)

    /**
     * Keeps today's time when the reset time changes and the day's label changes with it.
     * Changing the setting must never hand back time that has already been used.
     */
    fun relabelled(oldToday: String, newToday: String): UsageLedger = forDay(oldToday).copy(day = newToday)

    fun add(pkg: String, ms: Long, today: String): UsageLedger {
        val current = forDay(today)
        if (ms <= 0) return current
        return current.copy(usageMs = current.usageMs + (pkg to (current.usageMs[pkg] ?: 0L) + ms))
    }

    fun opened(pkg: String, today: String): UsageLedger {
        val current = forDay(today)
        return current.copy(opens = current.opens + (pkg to (current.opens[pkg] ?: 0) + 1))
    }

    fun refused(pkg: String, today: String): UsageLedger {
        val current = forDay(today)
        return current.copy(refusals = current.refusals + (pkg to (current.refusals[pkg] ?: 0) + 1))
    }

    fun paused(pkg: String, today: String): UsageLedger {
        val current = forDay(today)
        return current.copy(pauses = current.pauses + (pkg to (current.pauses[pkg] ?: 0) + 1))
    }

    /**
     * Raises each app's time to at least what Android's own record says. Never lowers it, so time
     * already counted is never handed back, and adding the same record twice changes nothing.
     */
    fun withAtLeast(usage: Map<String, Long>, today: String): UsageLedger {
        val current = forDay(today)
        val higher = usage.filter { (pkg, ms) -> ms > (current.usageMs[pkg] ?: 0L) }
        return if (higher.isEmpty()) current else current.copy(usageMs = current.usageMs + higher)
    }
}
