package com.stillpoint.app.core

/**
 * Which apps are on screen, kept up to date from Android's usage events. There can be several: an app in
 * a floating window or half of a split screen stays open while the home screen or another app comes to
 * the front, and Android says nothing more about it. So an app is on screen until it's known to have left,
 * not until another one opens.
 *
 * A video shrunk to a small player is paused but never stopped, which is how it's told from one that has
 * closed. That needs [reportsStops], which Android does from version 10.
 *
 * Reading the latest events a second time changes nothing.
 */
class OpenScreens(private val reportsStops: Boolean = true) {
    private data class Screen(val pkg: String, val activity: String)

    /** When each open screen came to the front, the newest last. */
    private val screens = LinkedHashMap<Screen, Long>()

    /** When each screen was paused, for those that haven't stopped since. */
    private val paused = LinkedHashMap<Screen, Long>()
    private var last: String? = null

    /** The app that came to the front last, of those still open. While one opens, the one before it. */
    val front: String? get() = screens.keys.lastOrNull()?.pkg ?: last

    /** Every open app, [front] first. */
    val apps: List<String>
        get() = screens.keys.reversed().map { it.pkg }.distinct().ifEmpty { listOfNotNull(last) }

    /** Apps that can be seen without being open, such as a small video player, and since when. */
    val small: Map<String, Long>
        get() {
            val open = apps
            return paused.entries.filter { it.key.pkg !in open }.associate { it.key.pkg to it.value }
        }

    /** When [pkg] last came to the front, or null if it isn't open now. */
    fun openedAt(pkg: String): Long? = screens.filterKeys { it.pkg == pkg }.values.maxOrNull()

    fun read(event: AppEvent) {
        val screen = Screen(event.pkg, event.activity)
        when (event.kind) {
            AppEvent.Kind.Resumed -> {
                paused.remove(screen)
                // Taken out first, so that it goes to the end.
                screens.remove(screen)
                screens[screen] = event.time
            }
            AppEvent.Kind.Paused -> {
                screens.remove(screen)
                if (reportsStops) paused[screen] = event.time
            }
            AppEvent.Kind.Stopped -> {
                screens.remove(screen)
                paused.remove(screen)
            }
            AppEvent.Kind.AllClosed -> {
                screens.clear()
                paused.clear()
            }
        }
        screens.keys.lastOrNull()?.let { last = it.pkg }
    }

    fun clear() {
        screens.clear()
        paused.clear()
        last = null
    }
}
