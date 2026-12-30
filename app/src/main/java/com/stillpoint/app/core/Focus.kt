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
    /** When the run going on now ends, fixed as it starts, so that another time zone can't end it. */
    val heldUntil: Long = 0L,
    /** Apps it blocks instead of the usual ones, or empty for those. */
    val apps: Set<String> = emptySet(),
) {
    val isValid: Boolean get() = name.isNotBlank() && days.isNotEmpty() && startMinute != endMinute
}

/** The focus session running now. A [strict] one can't be ended early. */
data class Focus(val name: String, val until: Long, val strict: Boolean)

object FocusEngine {
    const val MAX_MINUTES = 240
    private const val DAY_MS = 24 * 60 * 60 * 1_000L

    /** When [schedule]'s current run ends, or null if it isn't running or was ended early. */
    fun runningUntil(schedule: FocusSchedule, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!schedule.isValid) return null
        // No run lasts a day. One further off means the clock was wrong when it was fixed.
        if (schedule.heldUntil - nowMs in 1..DAY_MS) return schedule.heldUntil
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
    fun current(config: Config, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Focus? =
        session(config, nowMs, zone) { it.isNotEmpty() }

    /** The same, of the sessions that keep [pkg] closed. */
    fun blocking(pkg: String, config: Config, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Focus? =
        session(config, nowMs, zone) { pkg in it }

    /** The session that ends last, of those whose apps are [wanted]. */
    private fun session(config: Config, nowMs: Long, zone: ZoneId, wanted: (Set<String>) -> Boolean): Focus? {
        val manual = config.focusUntil.takeIf { it > nowMs && wanted(config.focusApps) }
        val scheduled = config.focusSchedules
            .filter { wanted(config.appsOf(it)) }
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

/** Fixes the end of every scheduled run going on now. Returns this same object when there's nothing to fix. */
fun Config.withRunsHeld(nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    val held = focusSchedules.map { schedule ->
        val until = FocusEngine.runningUntil(schedule, nowMs, zone)
        if (until == null || until == schedule.heldUntil) schedule else schedule.copy(heldUntil = until)
    }
    return if (held == focusSchedules) this else copy(focusSchedules = held)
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
            if (FocusEngine.runningUntil(it, nowMs, zone) != null) it.copy(endedAt = nowMs, heldUntil = 0L) else it
        },
    )
}

/** Adds or takes away an app. While a session runs, apps can only be added. */
fun Config.withFocusAppToggled(pkg: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config = when {
    pkg !in focusApps -> copy(focusApps = focusApps + pkg)
    FocusEngine.current(this, nowMs, zone) != null -> this
    else -> copy(focusApps = focusApps - pkg)
}

/** The apps [schedule] keeps closed. */
fun Config.appsOf(schedule: FocusSchedule): Set<String> = schedule.apps.ifEmpty { focusApps }

/**
 * Adds an app to the schedule [id] or takes it away, starting from the usual ones. While it runs, apps can
 * only be added. The last one stays, as a schedule with none would go back to the usual ones.
 */
fun Config.withScheduleAppToggled(id: String, pkg: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    val schedule = focusSchedules.firstOrNull { it.id == id } ?: return this
    val apps = appsOf(schedule)
    val changed = if (pkg in apps) apps - pkg else apps + pkg
    val running = FocusEngine.runningUntil(schedule, nowMs, zone) != null
    if (changed.isEmpty() || (running && pkg in apps)) return this
    return copy(focusSchedules = focusSchedules.map { if (it.id == id) it.copy(apps = changed) else it })
}

/** Has the schedule [id] block the usual apps again, unless it's running. */
fun Config.withUsualScheduleApps(id: String, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Config {
    val schedule = focusSchedules.firstOrNull { it.id == id } ?: return this
    if (schedule.apps.isEmpty() || FocusEngine.runningUntil(schedule, nowMs, zone) != null) return this
    return copy(focusSchedules = focusSchedules.map { if (it.id == id) it.copy(apps = emptySet()) else it })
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
