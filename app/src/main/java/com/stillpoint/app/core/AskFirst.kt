package com.stillpoint.app.core

private const val WAIT_STEP_MS = 10_000L
private const val OPENS_PER_STEP = 3
private const val MAX_WAIT_STEPS = 6

/** How long an app that asks first makes you wait, after being opened [opens] times today: ever longer. */
fun askWaitMs(opens: Int): Long = WAIT_STEP_MS * (opens / OPENS_PER_STEP + 1).coerceIn(1, MAX_WAIT_STEPS)

/** How often an app that asks first was opened today, and for how long. Its time may be from before it asked. */
fun formatOpened(opens: Int, usedMinutes: Int): String = when {
    opens == 0 && usedMinutes == 0 -> "You haven't opened it today."
    opens == 0 -> "You've used it for ${formatMinutes(usedMinutes)} today."
    usedMinutes == 0 -> "You've opened it ${formatTimes(opens)} today."
    else -> "You've opened it ${formatTimes(opens)} today, for ${formatMinutes(usedMinutes)}."
}

/** "once", "twice", "3 times". */
fun formatTimes(count: Int): String = when (count) {
    1 -> "once"
    2 -> "twice"
    else -> "$count times"
}
