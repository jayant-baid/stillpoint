package com.stillpoint.app.core

/** One of Android's usage events, cut down to what counting time needs. */
data class AppEvent(
    val time: Long,
    val kind: Kind,
    val pkg: String = "",
    val activity: String = "",
) {
    enum class Kind {
        /** A screen of the app came to the front. */
        Resumed,

        /** A screen of the app left the front. It can still be seen, such as a video in a small player. */
        Paused,

        /** A screen of the app can't be seen any more. */
        Stopped,

        /** The screen went off or locked, or the phone shut down or started: nothing is in front. */
        AllClosed,
    }
}

object UsageReplay {
    /**
     * Time each app spent in front between [from] and [to], worked out from Android's own usage
     * events, the same record Digital Wellbeing reads. So it covers time from before Stillpoint was
     * running. [events] must be in time order; those before [from] only say what was open at [from].
     * An app counts as open while any of its screens is, so split screen doesn't count it twice.
     */
    fun foregroundMs(events: List<AppEvent>, from: Long, to: Long): Map<String, Long> {
        val openScreens = mutableMapOf<String, MutableSet<String>>()
        val openSince = mutableMapOf<String, Long>()
        val total = mutableMapOf<String, Long>()

        fun close(pkg: String, at: Long) {
            val start = maxOf(openSince.remove(pkg) ?: return, from)
            val end = minOf(at, to)
            if (end > start) total[pkg] = (total[pkg] ?: 0L) + (end - start)
        }

        for (event in events) {
            if (event.time > to) break
            when (event.kind) {
                AppEvent.Kind.Resumed -> {
                    val screens = openScreens.getOrPut(event.pkg) { mutableSetOf() }
                    if (screens.isEmpty()) openSince[event.pkg] = event.time
                    screens += event.activity
                }
                AppEvent.Kind.Paused, AppEvent.Kind.Stopped -> {
                    val screens = openScreens[event.pkg] ?: continue
                    screens -= event.activity
                    if (screens.isEmpty()) {
                        openScreens.remove(event.pkg)
                        close(event.pkg, event.time)
                    }
                }
                AppEvent.Kind.AllClosed -> {
                    openSince.keys.toList().forEach { close(it, event.time) }
                    openScreens.clear()
                }
            }
        }
        // Still open now.
        openSince.keys.toList().forEach { close(it, to) }
        return total
    }
}
