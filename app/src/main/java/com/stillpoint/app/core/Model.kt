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
    /** Whether adult sites are closed in browsers. */
    val blockAdultSites: Boolean = false,
    /** Whether the block has worked since it was switched on. From then on, losing access closes browsers. */
    val adultBlockReady: Boolean = false,
    /** When the adult site block switches itself off, in epoch milliseconds. 0 while none is asked for. */
    val adultOffAt: Long = 0L,
    /** Apps that don't open during a focus session. */
    val focusApps: Set<String> = emptySet(),
    /** When a session started by hand ends, in epoch milliseconds. */
    val focusUntil: Long = 0L,
    /** Whether that session can't be ended early. */
    val focusStrict: Boolean = false,
    val focusSchedules: List<FocusSchedule> = emptyList(),
    /** Apps that ask for a moment, and for how long, each time they open. */
    val pauseApps: Set<String> = emptySet(),
    /** Most time to spend in apps a day, or 0 for no goal. */
    val dailyGoalMinutes: Int = 0,
    /** The day the goal was first set, or empty. */
    val goalSince: String = "",
    /** Whether to say so shortly before a limit runs out. */
    val warnBeforeLimit: Boolean = true,
    /** Whether Today may suggest a first limit. */
    val suggestLimit: Boolean = true,
)

/** Why an app is blocked. */
sealed interface BlockReason {
    data class AppLimit(val minutes: Int) : BlockReason
    data class GroupLimit(val groupName: String, val minutes: Int) : BlockReason

    /** A focus session is running. */
    data class InFocus(val focus: Focus) : BlockReason

    /** Not blocked, but asks first. [opens] is how many times it was opened today, [refusals] how often not. */
    data class Pause(val opens: Int, val refusals: Int = 0) : BlockReason

    /** An adult site was open. The page is already closed. */
    data object AdultSite : BlockReason

    /** A browser whose address bar can't be read, while adult sites are blocked. */
    data object UnreadableBrowser : BlockReason

    /** Any browser, while the access that checks sites is switched off. */
    data object SiteAccessOff : BlockReason
}

data class Decision(
    val block: BlockReason?,
    val grayscale: Boolean,
)
