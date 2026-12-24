package com.stillpoint.app.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A focus session that starts by itself. One that ends before it starts runs past midnight. */
data class FocusSchedule(
    val id: String,
    val name: String,
    val startMinute: Int,
    val endMinute: Int,
    /** Days it starts on, 1 for Monday to 7 for Sunday. */
    val days: Set<Int>,
    /** When a run of it was last ended early. That run stays ended, and later ones start as usual. */
    val endedAt: Long = 0L,
) {
    val isValid: Boolean get() = name.isNotBlank() && days.isNotEmpty() && startMinute != endMinute
}

/** The focus session running now. A [strict] one can't be ended early. */
data class Focus(val name: String, val until: Long, val strict: Boolean)

object FocusEngine {
    const val MAX_MINUTES = 240

    /** When [schedule]'s current run ends, or null if it isn't running or was ended early. */
    fun runningUntil(schedule: FocusSchedule, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!schedule.isValid) return null
        fun at(date: LocalDate, minute: Int): Long =
            date.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli()

        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        // Yesterday's can still be running, past midnight.
        return listOf(today, today.minusDays(1)).firstNotNullOfOrNull { date ->
            val overnight = schedule.endMinute < schedule.startMinute
            val start = at(date, schedule.startMinute)
            val end = at(if (overnight) date.plusDays(1) else date, schedule.endMinute)
            val running = date.dayOfWeek.value in schedule.days && nowMs in start until end
            end.takeIf { running && start > schedule.endedAt }
        }
    }

    /** The session running now, or null. With several at once, the one that ends last. */
    fun current(config: Config, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Focus? {
        if (config.focusApps.isEmpty()) return null
        val manual = config.focusUntil.takeIf { it > nowMs }
        val scheduled = config.focusSchedules
            .mapNotNull { schedule -> runningUntil(schedule, nowMs, zone)?.let { schedule.name to it } }
            .maxByOrNull { it.second }
        val strict = manual != null && config.focusStrict
        return when {
            manual == null && scheduled == null -> null
            scheduled == null || (manual != null && manual >= scheduled.second) -> Focus("Focus", manual!!, strict)
            else -> Focus(scheduled.first, scheduled.second, strict)
        }
    }
}

/** Starts a session. One that's already running from the button can't be replaced. */
fun Config.withFocusStarted(minutes: Int, strict: Boolean, nowMs: Long): Config =
    if (focusApps.isEmpty() || focusUntil > nowMs || minutes !in 1..FocusEngine.MAX_MINUTES) {
        this
    } else {
        copy(focusUntil = nowMs + minutes * 60_000L, focusStrict = strict)
    }

/** Ends every session running now, after the puzzle. Does nothing to a strict one. */
fun Config.withFocusEnded(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    val running = FocusEngine.current(this, nowMs, zone) ?: return this
    if (running.strict) return this
    return copy(
        focusUntil = 0L,
        focusStrict = false,
        focusSchedules = focusSchedules.map {
            if (FocusEngine.runningUntil(it, nowMs, zone) != null) it.copy(endedAt = nowMs) else it
        },
    )
}

/** Adds or takes away an app. While a session runs, apps can only be added. */
fun Config.withFocusAppToggled(pkg: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config = when {
    pkg !in focusApps -> copy(focusApps = focusApps + pkg)
    FocusEngine.current(this, nowMs, zone) != null -> this
    else -> copy(focusApps = focusApps - pkg)
}

/** Adds or replaces a schedule. One that is running can't change until it ends. */
fun Config.withSchedule(schedule: FocusSchedule, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    if (!schedule.isValid) return this
    val old = focusSchedules.firstOrNull { it.id == schedule.id }
        ?: return copy(focusSchedules = focusSchedules + schedule)
    if (FocusEngine.runningUntil(old, nowMs, zone) != null) return this
    return copy(focusSchedules = focusSchedules.map { if (it.id == schedule.id) schedule else it })
}

fun Config.withoutSchedule(id: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    val old = focusSchedules.firstOrNull { it.id == id } ?: return this
    if (FocusEngine.runningUntil(old, nowMs, zone) != null) return this
    return copy(focusSchedules = focusSchedules - old)
}
