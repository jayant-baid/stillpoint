package com.stillpoint.app.core

const val MIN_PAUSE_MINUTES = 1
const val MAX_PAUSE_MINUTES = 240

/** Short pauses of an app that need no puzzle, each day. */
const val FREE_PAUSES = 2
const val FREE_PAUSE_MINUTES = 30

/** Whether a pause can start right away, after [pausesToday] of the same app. Any other takes a puzzle. */
fun isPauseFree(minutes: Int, pausesToday: Int): Boolean =
    minutes <= FREE_PAUSE_MINUTES && pausesToday < FREE_PAUSES

/** When a pause for [pkg] ends, or null if its grayscale isn't paused right now. */
fun Config.pausedUntil(pkg: String, nowMs: Long): Long? =
    grayscalePauses[pkg]?.takeIf { isPauseActive(it, nowMs) }

/** Whether [pkg] should be gray while it is open, ignoring the master switch. */
fun Config.isGrayApp(pkg: String, nowMs: Long): Boolean =
    pkg in grayscaleApps && pausedUntil(pkg, nowMs) == null

/** Turns grayscale on for [pkg], ending any pause early. */
fun Config.withGrayscale(pkg: String): Config =
    copy(grayscaleApps = grayscaleApps + pkg, grayscalePauses = grayscalePauses - pkg)

/** Shows [pkg] in colour for a while. It stays on the list, so grayscale comes back by itself. */
fun Config.withGrayscalePaused(pkg: String, minutes: Int, nowMs: Long): Config {
    val length = minutes.coerceIn(MIN_PAUSE_MINUTES, MAX_PAUSE_MINUTES)
    return copy(grayscalePauses = grayscalePauses + (pkg to nowMs + length * 60_000L))
}

/** Takes [pkg] off the grayscale list for good. */
fun Config.withoutGrayscale(pkg: String): Config =
    copy(grayscaleApps = grayscaleApps - pkg, grayscalePauses = grayscalePauses - pkg)

/** Drops pauses that are over. Returns this same object when there is nothing to drop. */
fun Config.withoutEndedPauses(nowMs: Long): Config =
    if (grayscalePauses.values.all { isPauseActive(it, nowMs) }) {
        this
    } else {
        copy(grayscalePauses = grayscalePauses.filterValues { isPauseActive(it, nowMs) })
    }

// An end further away than any pause can last means the phone's clock was set back. Treating that
// as over stops a clock change from stretching a pause.
private fun isPauseActive(until: Long, nowMs: Long): Boolean =
    until > nowMs && until - nowMs <= MAX_PAUSE_MINUTES * 60_000L
