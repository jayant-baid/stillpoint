package com.stillpoint.app.core

object LimitEngine {
    private const val MS_PER_MINUTE = 60_000L

    /** Total time used today across all the group's apps. */
    fun groupUsageMs(group: LimitGroup, usageMs: Map<String, Long>): Long =
        group.packages.sumOf { usageMs[it] ?: 0L }

    /**
     * What should happen while [pkg] is in the foreground. A null [pkg] means no app is known to
     * be open. [exempt] apps (this app, the home screen) can never be blocked or turned gray.
     * [focus] is the session keeping it closed now, [openUntil] how long each app that asks first was opened
     * for, [opens] how often it was opened today, and [refusals] how often it wasn't, after being asked.
     */
    fun decide(
        pkg: String?,
        config: Config,
        usageMs: Map<String, Long>,
        nowMs: Long,
        exempt: Set<String> = emptySet(),
        focus: Focus? = null,
        openUntil: Map<String, Long> = emptyMap(),
        opens: Map<String, Int> = emptyMap(),
        refusals: Map<String, Int> = emptyMap(),
    ): Decision {
        if (pkg == null || pkg in exempt) return Decision(block = null, grayscale = false)
        // A limit lasts longest, so it's the one to tell about. Asking first comes last.
        val block = blockReason(pkg, config, usageMs)
            ?: focus?.let { BlockReason.InFocus(it) }
            ?: BlockReason.Pause(opens[pkg] ?: 0, refusals[pkg] ?: 0)
                .takeIf { pkg in config.pauseApps && nowMs >= (openUntil[pkg] ?: 0L) }
        return Decision(
            block = block,
            grayscale = config.grayscaleEnabled && config.isGrayApp(pkg, nowMs),
        )
    }

    fun isAppLocked(pkg: String, config: Config, usageMs: Map<String, Long>): Boolean {
        val minutes = config.appLimits[pkg] ?: return false
        return config.lockExhausted && (usageMs[pkg] ?: 0L) >= minutes * MS_PER_MINUTE
    }

    fun isGroupLocked(group: LimitGroup, config: Config, usageMs: Map<String, Long>): Boolean =
        config.lockExhausted && groupUsageMs(group, usageMs) >= group.minutes * MS_PER_MINUTE

    /** While the lock is on, a limit can be added or made shorter, but not raised. */
    fun canSetAppLimit(pkg: String, minutes: Int, config: Config, usageMs: Map<String, Long>): Boolean {
        val current = config.appLimits[pkg] ?: return true
        return !config.lockExhausted || (minutes <= current && !isAppLocked(pkg, config, usageMs))
    }

    /** While the lock is on, a group can be made stricter, but not get more time or lose an app. */
    fun canSaveGroup(group: LimitGroup, config: Config, usageMs: Map<String, Long>): Boolean {
        val current = config.groups.firstOrNull { it.id == group.id } ?: return true
        return !config.lockExhausted ||
            (group.minutes <= current.minutes &&
                group.packages.containsAll(current.packages) &&
                !isGroupLocked(current, config, usageMs))
    }

    /**
     * Whether giving [pkg] a limit of [minutes], or none for null, would loosen one that has run out or
     * is about to. That takes a puzzle even without the lock, since it's the moment a limit is there for.
     */
    fun loosensSpent(pkg: String, minutes: Int?, config: Config, usageMs: Map<String, Long>): Boolean {
        val current = config.appLimits[pkg] ?: return false
        return isSpent(current, usageMs[pkg] ?: 0L) && (minutes == null || minutes > current)
    }

    /** The same for the group [id], which would become [saved], or be deleted for null. */
    fun loosensSpentGroup(id: String, saved: LimitGroup?, config: Config, usageMs: Map<String, Long>): Boolean {
        val current = config.groups.firstOrNull { it.id == id } ?: return false
        return isSpent(current.minutes, groupUsageMs(current, usageMs)) &&
            (saved == null || saved.minutes > current.minutes || !saved.packages.containsAll(current.packages))
    }

    /** Whether any limit has run out today or is about to, locked or not. */
    fun anySpent(config: Config, usageMs: Map<String, Long>): Boolean =
        config.appLimits.any { (pkg, minutes) -> isSpent(minutes, usageMs[pkg] ?: 0L) } ||
            config.groups.any { isSpent(it.minutes, groupUsageMs(it, usageMs)) }

    /** From when the bar turns to the signal colour, or the warning comes if that's sooner. */
    private fun isSpent(minutes: Int, usedMs: Long): Boolean {
        val left = minutes * MS_PER_MINUTE - usedMs
        return left <= maxOf(minutes * MS_PER_MINUTE / 5, Warnings.leadMinutes(minutes) * MS_PER_MINUTE)
    }

    /** While true, the lock setting itself stays on, or switching it off would undo every lock. */
    fun anyLocked(config: Config, usageMs: Map<String, Long>): Boolean =
        config.appLimits.keys.any { isAppLocked(it, config, usageMs) } ||
            config.groups.any { isGroupLocked(it, config, usageMs) }

    /** Whether [pkg] has no time left today, from its own limit or a group's. */
    fun isUsedUp(pkg: String, config: Config, usageMs: Map<String, Long>): Boolean =
        blockReason(pkg, config, usageMs) != null

    private fun blockReason(pkg: String, config: Config, usageMs: Map<String, Long>): BlockReason? {
        config.appLimits[pkg]?.let { minutes ->
            if ((usageMs[pkg] ?: 0L) >= minutes * MS_PER_MINUTE) return BlockReason.AppLimit(minutes)
        }
        return config.groups
            .firstOrNull { pkg in it.packages && groupUsageMs(it, usageMs) >= it.minutes * MS_PER_MINUTE }
            ?.let { BlockReason.GroupLimit(it.name, it.minutes) }
    }
}
