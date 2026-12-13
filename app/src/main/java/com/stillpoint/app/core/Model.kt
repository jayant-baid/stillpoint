package com.stillpoint.app.core

/** One limit shared by every app in the group: time in any of them counts against the same total. */
data class LimitGroup(
    val id: String,
    val name: String,
    val minutes: Int,
    val packages: Set<String>,
)

data class Config(
    /** Package name to daily limit in minutes. */
    val appLimits: Map<String, Int> = emptyMap(),
    val groups: List<LimitGroup> = emptyList(),
    /** Apps that show in grayscale while they are in the foreground. */
    val grayscaleApps: Set<String> = emptySet(),
    /** Grayscale apps showing in colour for now: package name to when that ends, in epoch milliseconds. */
    val grayscalePauses: Map<String, Long> = emptyMap(),
    /** Master switch, so grayscale can be paused without losing the list. */
    val grayscaleEnabled: Boolean = true,
    /**
     * When on, limits can only get stricter, and one that has run out can't change at all until
     * limits reset.
     */
    val lockExhausted: Boolean = false,
    /** When all limits reset, in minutes after midnight. 360 means 6:00 AM. */
    val resetMinute: Int = 0,
    /** Whether adult websites are blocked across the phone. */
    val blockAdultSites: Boolean = false,
    /** When the adult site block switches itself off, in epoch milliseconds. 0 while none is asked for. */
    val adultOffAt: Long = 0L,
    /** While adult sites are blocked, browser settings don't open, so secure DNS stays off. */
    val browserLock: Boolean = false,
    /** Blocks with [AdultFilter.STRICT_HOST], which also stops a browser's own secure DNS. */
    val strictFilter: Boolean = false,
    /** Until when browser settings open anyway, so secure DNS can be switched off. */
    val browserSettingsOpenUntil: Long = 0L,
)

/** Why an app is blocked. */
sealed interface BlockReason {
    data class AppLimit(val minutes: Int) : BlockReason
    data class GroupLimit(val groupName: String, val minutes: Int) : BlockReason

    /** A browser whose settings can't be kept closed, so it could switch on its own DNS. */
    data object Browser : BlockReason

    /** A browser's settings, where its own secure DNS could be switched on. */
    data object BrowserSettings : BlockReason
}

data class Decision(
    val block: BlockReason?,
    val grayscale: Boolean,
)
