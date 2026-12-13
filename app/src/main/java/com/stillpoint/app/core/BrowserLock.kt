package com.stillpoint.app.core

/**
 * Closes the gap in the adult site block that a browser's own secure DNS opens, without a VPN or a
 * Device Owner. While the block is on, no browser's settings screen opens, so secure DNS can't be
 * switched on. A browser that keeps its settings inside its main screen, such as Firefox, can't be
 * kept out of them, so it doesn't open at all.
 */
object BrowserLock {
    // Chromium browsers open settings as a screen of its own: SettingsActivity, EdgeSettingsActivity,
    // BraveSettingsActivity, BrowserPreferenceActivity. Firefox keeps them inside its main screen.
    private val SettingsScreen = Regex("(Setting|Preference)\\w*Activity$")

    /** Whether [activity], a class name, is a browser's settings screen. */
    fun isSettingsScreen(activity: String): Boolean =
        SettingsScreen.containsMatchIn(activity.substringAfterLast('.'))

    /** Whether the lock is doing anything right now. */
    fun isActive(config: Config): Boolean = config.browserLock && config.blockAdultSites

    /** How long browser settings open after the puzzle, to switch secure DNS off. */
    const val FIX_WINDOW_MS = 2 * 60_000L

    /** Whether browser settings are open for the fix window at [nowMs]. */
    fun isSettingsOpen(config: Config, nowMs: Long): Boolean = nowMs < config.browserSettingsOpenUntil

    /**
     * Why [pkg], showing [activity], must not be used now, or null. [browsers] are those installed,
     * and [lockable] those among them whose settings are a screen of their own.
     */
    fun blockReason(
        pkg: String,
        activity: String?,
        config: Config,
        browsers: Set<String>,
        lockable: Set<String>,
        nowMs: Long,
    ): BlockReason? = when {
        !isActive(config) || pkg !in browsers -> null
        pkg !in lockable -> BlockReason.Browser
        activity != null && isSettingsScreen(activity) && !isSettingsOpen(config, nowMs) -> BlockReason.BrowserSettings
        else -> null
    }
}

/** Switches the lock on. Free at any time. */
fun Config.withBrowserLockOn(): Config = if (browserLock) this else copy(browserLock = true)

/** Opens browser settings for [BrowserLock.FIX_WINDOW_MS] from [nowMs], after the puzzle. */
fun Config.withBrowserSettingsOpen(nowMs: Long): Config =
    copy(browserSettingsOpenUntil = nowMs + BrowserLock.FIX_WINDOW_MS)

/**
 * Switches the lock off. While adult sites are blocked, only after the puzzle ([solvedPuzzle]), so
 * it takes more than a tap.
 */
fun Config.withBrowserLockOff(solvedPuzzle: Boolean = false): Config =
    if (!browserLock || (blockAdultSites && !solvedPuzzle)) this else copy(browserLock = false, browserSettingsOpenUntil = 0L)
