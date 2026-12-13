package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserLockTest {
    private val browsers = setOf("chrome", "brave", "firefox")
    private val lockable = setOf("chrome", "brave")
    private val locked = Config(blockAdultSites = true, browserLock = true)
    private val tab = "org.chromium.chrome.browser.ChromeTabbedActivity"
    private val settings = "org.chromium.chrome.browser.settings.SettingsActivity"

    private fun block(pkg: String, activity: String? = tab, config: Config = locked) =
        LimitEngine.decide(pkg, config, emptyMap(), nowMs = 0, activity = activity, browsers = browsers, lockable = lockable).block

    @Test
    fun `finds the settings screens of real browsers`() {
        listOf(
            settings,
            "org.chromium.chrome.browser.edge_settings.EdgeSettingsActivity",
            "org.chromium.chrome.browser.settings.BraveSettingsActivity",
            "org.chromium.jio_jds.settings.SettingsComposeActivity",
            "com.android.browser.preferences.BrowserPreferenceActivity",
        ).forEach { assertTrue(it, BrowserLock.isSettingsScreen(it)) }
        listOf(
            tab,
            "org.chromium.chrome.browser.customtabs.CustomTabActivity",
            "org.chromium.chrome.browser.site_settings.ManageSpaceActivity",
            "org.mozilla.fenix.HomeActivity",
        ).forEach { assertFalse(it, BrowserLock.isSettingsScreen(it)) }
    }

    @Test
    fun `browsers open, but not their settings`() {
        assertNull(block("chrome"))
        assertNull(block("brave"))
        assertEquals(BlockReason.BrowserSettings, block("chrome", settings))
        assertEquals(BlockReason.BrowserSettings, block("brave", "org.chromium.chrome.browser.settings.BraveSettingsActivity"))
    }

    @Test
    fun `a browser whose settings can't be closed doesn't open`() {
        assertEquals(BlockReason.Browser, block("firefox", "org.mozilla.fenix.HomeActivity"))
    }

    @Test
    fun `apps that aren't browsers are left alone`() {
        assertNull(block("insta", "com.instagram.SettingsActivity"))
    }

    @Test
    fun `does nothing while adult sites aren't blocked or the lock is off`() {
        assertNull(block("firefox", config = locked.copy(blockAdultSites = false)))
        assertNull(block("chrome", settings, locked.copy(browserLock = false)))
    }

    @Test
    fun `a limit still applies to a browser`() {
        val config = locked.copy(appLimits = mapOf("chrome" to 10))
        val decision = LimitEngine.decide(
            "chrome", config, mapOf("chrome" to 10 * 60_000L), nowMs = 0, activity = tab, browsers = browsers, lockable = lockable,
        )
        assertEquals(BlockReason.AppLimit(10), decision.block)
    }

    @Test
    fun `switching the lock off waits for the adult block to end`() {
        assertTrue(locked.withBrowserLockOff().browserLock)
        assertFalse("the puzzle switches it off", locked.withBrowserLockOff(solvedPuzzle = true).browserLock)
        assertFalse(locked.copy(blockAdultSites = false).withBrowserLockOff().browserLock)
        assertTrue(Config().withBrowserLockOn().browserLock)
    }

    @Test
    fun `round-trips through storage`() {
        assertEquals(locked, Codec.decodeConfig(Codec.encodeConfig(locked)))
    }

    @Test
    fun `the lock of 0_10_0 loads switched off, so secure DNS can be checked first`() {
        val old = org.json.JSONObject(Codec.encodeConfig(Config(blockAdultSites = true))).apply {
            remove("browserSettingsLock")
            put("browserLock", true)
            put("allowedBrowsers", org.json.JSONArray())
        }.toString()
        assertFalse(Codec.decodeConfig(old).browserLock)
    }

    @Test
    fun `the fix window opens settings for two minutes only`() {
        val open = locked.withBrowserSettingsOpen(nowMs = 1_000)
        fun at(ms: Long) = LimitEngine.decide("chrome", open, emptyMap(), nowMs = ms, activity = settings, browsers = browsers, lockable = lockable).block
        assertNull(at(1_000))
        assertNull(at(1_000 + 119_999))
        assertEquals(BlockReason.BrowserSettings, at(1_000 + 120_000))
        val firefox = LimitEngine.decide("firefox", open, emptyMap(), nowMs = 2_000, activity = "x", browsers = browsers, lockable = lockable).block
        assertEquals("Firefox stays closed", BlockReason.Browser, firefox)
        assertEquals(open, Codec.decodeConfig(Codec.encodeConfig(open)))
    }
}
