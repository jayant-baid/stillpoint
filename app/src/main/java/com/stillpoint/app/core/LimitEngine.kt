package com.stillpoint.app.core

object LimitEngine {
    private const val MS_PER_MINUTE = 60_000L

    /** Total time used today across all the group's apps. */
    fun groupUsageMs(group: LimitGroup, usageMs: Map<String, Long>): Long =
        group.packages.sumOf { usageMs[it] ?: 0L }

    /**
     * What should happen while [pkg] is in the foreground. A null [pkg] means no app is known to
     * be open. [exempt] apps (this app, the home screen) can never be blocked or turned gray.
     * [activity] is the screen of [pkg] that is showing, [browsers] the installed browsers, and
     * [lockable] those whose settings are a screen of their own.
     */
    fun decide(
        pkg: String?,
        config: Config,
        usageMs: Map<String, Long>,
        nowMs: Long,
        exempt: Set<String> = emptySet(),
        activity: String? = null,
        browsers: Set<String> = emptySet(),
        lockable: Set<String> = emptySet(),
    ): Decision {
        if (pkg == null || pkg in exempt) return Decision(block = null, grayscale = false)
        return Decision(
            block = BrowserLock.blockReason(pkg, activity, config, browsers, lockable, nowMs) ?: blockReason(pkg, config, usageMs),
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
