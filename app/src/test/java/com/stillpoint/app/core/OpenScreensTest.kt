package com.stillpoint.app.core

import com.stillpoint.app.core.AppEvent.Kind.AllClosed
import com.stillpoint.app.core.AppEvent.Kind.Paused
import com.stillpoint.app.core.AppEvent.Kind.Resumed
import com.stillpoint.app.core.AppEvent.Kind.Stopped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenScreensTest {
    private fun on(time: Long, pkg: String, activity: String = "main") = AppEvent(time, Resumed, pkg, activity)
    private fun off(time: Long, pkg: String, activity: String = "main") = AppEvent(time, Paused, pkg, activity)
    private fun after(vararg events: AppEvent) = OpenScreens().apply { events.forEach(::read) }

    @Test
    fun `a floating window stays on screen when the home screen comes to the front`() {
        val screens = after(on(1, "yt"), on(2, "home"))
        assertEquals("home", screens.front)
        assertEquals(listOf("home", "yt"), screens.apps)
    }

    @Test
    fun `an app is in front again after a look at the recent apps`() {
        // Android sends nothing more about the app, since it never closed.
        val screens = after(on(1, "yt"), on(2, "home"), off(3, "home"))
        assertEquals("yt", screens.front)
        assertEquals(listOf("yt"), screens.apps)
    }

    @Test
    fun `a closed window is gone`() {
        assertEquals(listOf("home"), after(on(1, "yt"), on(2, "home"), off(3, "yt")).apps)
    }

    @Test
    fun `an app leaves only when its last screen does`() {
        val screens = after(on(1, "yt", "list"), on(2, "yt", "video"), off(3, "yt", "list"), on(4, "home"))
        assertEquals(listOf("home", "yt"), screens.apps)
        screens.read(off(5, "yt", "video"))
        assertEquals(listOf("home"), screens.apps)
    }

    @Test
    fun `the last app counts while nothing else has opened yet`() {
        val screens = after(on(1, "yt"), off(2, "yt"))
        assertEquals("yt", screens.front)
        assertEquals(listOf("yt"), screens.apps)
        assertNull("but it isn't open", screens.openedAt("yt"))
    }

    @Test
    fun `locking closes floating windows too`() {
        val screens = after(on(1, "yt"), on(2, "home"), AppEvent(3, AllClosed), on(4, "home"))
        assertEquals(listOf("home"), screens.apps)
    }

    @Test
    fun `reading the latest events again changes nothing`() {
        val events = arrayOf(on(1, "yt"), on(2, "chat"), off(3, "chat"), on(4, "home"), on(5, "chat"), off(6, "home"))
        for (from in events.indices) {
            val screens = after(*events)
            events.drop(from).forEach(screens::read)
            assertEquals(listOf("chat", "yt"), screens.apps)
            assertEquals(5L, screens.openedAt("chat"))
        }
    }

    @Test
    fun `nothing is on screen to begin with, or once access is gone`() {
        assertEquals(emptyList<String>(), OpenScreens().apps)
        val screens = after(on(1, "yt"))
        screens.clear()
        assertNull(screens.front)
        assertEquals(emptyList<String>(), screens.apps)
    }

    @Test
    fun `a video in a small player can still be seen until it stops`() {
        val screens = after(on(1, "yt"), off(2, "yt"), on(3, "home"))
        assertEquals(listOf("home"), screens.apps)
        assertEquals(mapOf("yt" to 2L), screens.small)
        screens.read(AppEvent(4, Stopped, "yt", "main"))
        assertTrue(screens.small.isEmpty())
    }

    @Test
    fun `a small player made big again is just open`() {
        val screens = after(on(1, "yt"), off(2, "yt"), on(3, "home"), off(4, "home"), on(5, "yt"))
        assertEquals("yt", screens.front)
        assertEquals(listOf("home"), screens.small.keys.toList())
    }

    @Test
    fun `an old Android that never says stopped has no small players`() {
        val screens = OpenScreens(reportsStops = false)
        listOf(on(1, "yt"), off(2, "yt"), on(3, "home")).forEach(screens::read)
        assertTrue(screens.small.isEmpty())
    }
}
