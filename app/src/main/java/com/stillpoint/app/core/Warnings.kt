package com.stillpoint.app.core

/** A limit that is about to run out. [name] is the group's, or null for the app's own limit. */
data class LimitWarning(val pkg: String, val name: String?, val leftMs: Long) {
    /** Rounded up, so it never says there are no minutes left. */
    val minutesLeft: Int get() = ((leftMs + MINUTE_MS - 1) / MINUTE_MS).toInt()
}

object Warnings {
    /** How long before it runs out a limit of [minutes] warns. */
    fun leadMinutes(minutes: Int): Int = if (minutes <= SHORT_LIMIT) SHORT_LEAD_MINUTES else LEAD_MINUTES

    /** Limits this short get their warning a minute before, or it would come as soon as the app opens. */
    private const val SHORT_LIMIT = 10
    private const val LEAD_MINUTES = 5
    private const val SHORT_LEAD_MINUTES = 1

    /**
     * Limits of the [apps] on screen that are about to run out, by the key each is remembered under once
     * the person was told. Those already in [warned] are left out. A limit that is changed can warn again.
     */
    fun due(
        apps: Collection<String>,
        config: Config,
        usageMs: Map<String, Long>,
        warned: Set<String>,
    ): Map<String, LimitWarning> {
        val found = LinkedHashMap<String, LimitWarning>()
        fun check(key: String, pkg: String, name: String?, minutes: Int, usedMs: Long) {
            val left = minutes * MINUTE_MS - usedMs
            if (key !in warned && left in 1..leadMinutes(minutes) * MINUTE_MS) found.putIfAbsent(key, LimitWarning(pkg, name, left))
        }
        for (pkg in apps) {
            config.appLimits[pkg]?.let { check("app:$pkg:$it", pkg, null, it, usageMs[pkg] ?: 0L) }
            config.groups.filter { pkg in it.packages }.forEach {
                check("group:${it.id}:${it.minutes}", pkg, it.name, it.minutes, LimitEngine.groupUsageMs(it, usageMs))
            }
        }
        return found
    }
}

private const val MINUTE_MS = 60_000L
