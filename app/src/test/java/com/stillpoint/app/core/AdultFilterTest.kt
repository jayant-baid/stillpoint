package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AdultFilterTest {
    private fun blocks(vararg addresses: String) = addresses.forEach { assertTrue(it, AdultFilter.isBlocked(it)) }

    private fun allows(vararg addresses: String) = addresses.forEach { assertFalse(it, AdultFilter.isBlocked(it)) }

    @Test
    fun `closes listed sites however the address is written`() {
        blocks(
            "pornhub.com", "https://www.pornhub.com/view?id=1", "m.xvideos.com/new", "XNXX.COM", "http://user@xhamster.com:8080/a",
            "onlyfans.com/someone", "anything.xxx", "chaturbate.com.", "e621.net#top",
        )
    }

    @Test
    fun `closes unlisted sites by their name`() = blocks("best-porn-tube.net", "xvideos99.example", "freehentai.io")

    @Test
    fun `closes searches for adult content`() {
        blocks(
            "https://www.google.com/search?q=free+porn&hl=en", "search.brave.com/search?q=sexy%20videos",
            "duckduckgo.com/?q=xxx", "youtube.com/results?search_query=blue+film", "google.com/search?q=porn%2",
        )
    }

    @Test
    fun `leaves ordinary pages alone`() {
        allows(
            "", "example.com", "Search or type web address", "google.com/search?q=sex+education", "essex.ac.uk", "sussex.gov.uk",
            "google.com/search?q=middlesex+weather", "adultlearning.org", "babes.example", "youtube.com", "news.example/porn-law",
            "notpornhub", "google.com/search?q=popcorn", "google.com/search?q=100%",
        )
    }

    @Test
    fun `leaves help with stopping open`() {
        allows("yourbrainonporn.com/start", "google.com/search?q=how+to+quit+porn", "google.com/search?q=porn+addiction+help")
        blocks("pornhub.com/?q=quit")
    }

    @Test
    fun `every entry is a plain host, so none can block more than it says`() {
        AdultFilter.blocked.forEach { assertTrue(it, Regex("[a-z0-9-]+(\\.[a-z0-9-]+)*").matches(it)) }
        listOf("com", "org", "net", "google.com", "reddit.com", "youtube.com").forEach { assertFalse(it, it in AdultFilter.blocked) }
    }

    @Test
    fun `Android is asked about exactly the browsers that can be read`() {
        val xml = File("src/main/res/xml/site_block_service.xml").readText()
        val names = Regex("packageNames=\"([^\"]+)\"").find(xml)!!.groupValues[1].split(',')
        assertEquals(AdultFilter.readableBrowsers, names.toSet())
    }

    @Test
    fun `switching off waits 48 hours, then happens by itself`() {
        val asked = Config(blockAdultSites = true).withAdultOffRequested(now = 1_000L)
        assertEquals(1_000L + 48 * 60 * 60 * 1_000L, asked.adultOffAt)
        assertEquals(asked, Codec.decodeConfig(Codec.encodeConfig(asked)))
        assertTrue(asked.withAdultOffDue(asked.adultOffAt - 1).blockAdultSites)
        assertEquals(Config(), asked.withAdultOffDue(asked.adultOffAt))
    }

    @Test
    fun `browsers close whenever sites can't be checked`() {
        val on = Config(blockAdultSites = true, adultBlockReady = true)
        assertNull(on.browserBlock("com.brave.browser", canCheck = true))
        assertEquals(BlockReason.SiteAccessOff, on.browserBlock("com.brave.browser", canCheck = false))
        assertEquals(BlockReason.UnreadableBrowser, on.browserBlock("org.mozilla.firefox", canCheck = true))
        assertEquals(on, Codec.decodeConfig(Codec.encodeConfig(on)))
    }

    @Test
    fun `access follows browsers, once it was switched on by hand`() {
        val on = Config(blockAdultSites = true, adultBlockReady = true)
        assertEquals(true, on.wantsSiteAccess(listOf("com.brave.browser")))
        assertEquals(false, on.wantsSiteAccess(listOf("com.csam.icici.bank.imobile")))
        assertEquals(false, on.wantsSiteAccess(emptyList()))
        assertNull("left alone where it's switched on", on.wantsSiteAccess(listOf("com.android.settings"), fromStillpoint = true))
        assertEquals("a payment app's fingerprint check", false, on.wantsSiteAccess(listOf("com.android.settings")))
        val floating = listOf("com.android.launcher", "com.brave.browser")
        assertEquals("a browser in a floating window", true, on.wantsSiteAccess(floating))
        assertNull(on.copy(adultBlockReady = false).wantsSiteAccess(listOf("com.brave.browser")))
        assertNull(on.withoutAdultBlock().wantsSiteAccess(listOf("com.brave.browser")))
    }

    @Test
    fun `nothing closes before the block has ever worked, or once it's off`() {
        val waiting = Config(blockAdultSites = true)
        assertNull(waiting.browserBlock("com.brave.browser", canCheck = false))
        assertEquals(waiting.copy(adultBlockReady = true), waiting.withAdultBlockReady())
        assertEquals(Config(), Config().withAdultBlockReady())
        assertNull(Config().browserBlock("org.mozilla.firefox", canCheck = false))
        val asked = waiting.withAdultBlockReady().withAdultOffRequested(now = 1_000L)
        assertEquals(Config(), asked.withAdultOffDue(asked.adultOffAt))
    }

    @Test
    fun `asking again doesn't restart or shorten the wait, and keeping it is free`() {
        val asked = Config(blockAdultSites = true).withAdultOffRequested(now = 1_000L)
        assertEquals(asked, asked.withAdultOffRequested(now = 5_000L))
        assertEquals(Config(blockAdultSites = true), asked.withAdultOffCancelled())
        assertEquals(Config(), Config().withAdultOffRequested(now = 1_000L))
    }

    @Test
    fun `understands searches in Hindi`() {
        blocks(
            "google.com/search?q=%E0%A4%B8%E0%A5%87%E0%A4%95%E0%A5%8D%E0%A4%B8%E0%A5%80+%E0%A4%B5%E0%A5%80%E0%A4%A1%E0%A4%BF%E0%A4%AF%E0%A5%8B",
            "google.com/search?q=पोर्न", "google.com/search?q=desi+chudai", "google.com/search?q=सेक्स",
        )
        allows("google.com/search?q=पोर्न की लत", "google.com/search?q=सेक्स एजुकेशन", "google.com/search?q=मौसम", "google.com/search?q=हिंदी वीडियो")
    }

    @Test
    fun `a bare search for sex is closed, and questions about it aren't`() {
        blocks("google.com/search?q=sex", "duckduckgo.com/?q=Sexy+", "google.com/search?q=desi+sex")
        allows("google.com/search?q=sex+ratio+in+india", "google.com/search?q=safe+sex", "google.com/search?q=opposite+sex+friendship")
    }

    @Test
    fun `closes Reddit's adult communities, and leaves the rest and those for quitting`() {
        blocks("reddit.com/r/nsfw", "www.reddit.com/r/gonewild/top?t=day", "old.reddit.com/r/bestporn/", "reddit.com/r/NSFW_GIF/")
        allows("reddit.com/r/pornfree", "reddit.com/r/quittingporn", "reddit.com/r/NoFap", "reddit.com/r/india", "reddit.com/", "example.com/r/nsfw")
    }
}
