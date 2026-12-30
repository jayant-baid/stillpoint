package com.stillpoint.app.core

import java.net.URLDecoder
import java.text.Normalizer

/**
 * Decides whether what a browser's address bar says is an adult site, or a search for one. All of it
 * happens on the phone, from the lists below.
 */
object AdultFilter {
    /** How long switching the block off takes. Long enough for any urge to pass. */
    const val OFF_DELAY_MS = 48 * 60 * 60 * 1_000L

    /** Browsers whose address bar can be read. The accessibility service's own list has to match. */
    val readableBrowsers = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
        "com.brave.browser",
        "com.jio.web",
    )

    /** Address endings kept for adult sites. */
    private val endings = listOf("xxx", "porn", "sex", "adult")

    /** Each also covers its subdomains, such as m.example.com. */
    private val sites = """
        pornhub.com pornhub.org pornhubpremium.com xvideos.com xvideos2.com xvideos3.com xvideos.es
        xnxx.com xnxx.tv xnxx2.com xhamster.com xhamster2.com xhamster3.com xhamster.desi xhamsterlive.com
        redtube.com youporn.com tube8.com spankbang.com spankbang.party eporner.com beeg.com tnaflix.com
        empflix.com drtuber.com nuvid.com sunporno.com txxx.com hclips.com hdzog.com upornia.com
        hotmovs.com vjav.com porntrex.com porn.com porndig.com pornone.com porngo.com pornhat.com
        porndoe.com pornzog.com pornoxo.com pornmd.com pornpics.com pornpics.de porn300.com
        4tube.com fux.com pornerbros.com slutload.com keezmovies.com extremetube.com thumbzilla.com
        motherless.com heavy-r.com efukt.com fapello.com fapster.xxx thothub.to thothub.lol
        ashemaletube.com tranny.one sexvid.xxx sex.com sexu.com perfectgirls.net perfectgirls.xxx
        anysex.com alphaporno.com zbporn.com ok.xxx fuq.com ixxx.com nudevista.com tubegalore.com
        theporndude.com iceporn.com vporn.com yourporn.sexy sxyprn.com hqporner.com daftsex.com
        noodlemagazine.com whoreshub.com missav.com missav.ws missav.ai jable.tv javhd.com javlibrary.com
        chaturbate.com stripchat.com bongacams.com cam4.com camsoda.com myfreecams.com livejasmin.com
        streamate.com flirt4free.com imlive.com jerkmate.com camster.com onlyfans.com fansly.com
        manyvids.com clips4sale.com brazzers.com bangbros.com realitykings.com naughtyamerica.com
        mofos.com digitalplayground.com twistys.com babes.com blacked.com vixen.com tushy.com
        teamskeet.com kink.com evilangel.com adulttime.com nubilefilms.com metart.com playboy.com
        penthouse.com hustler.com rule34.xxx rule34video.com rule34.paheal.net gelbooru.com
        danbooru.donmai.us e621.net e-hentai.org exhentai.org nhentai.net hentaihaven.xxx hanime.tv
        hentai-foundry.com hitomi.la hentai2read.com simply-hentai.com fakku.net 8muses.com
        multporn.net literotica.com asstr.org imagefap.com erome.com redgifs.com scrolller.com
        coomer.su coomer.st kemono.su simpcity.su f95zone.to nutaku.net adultfriendfinder.com
        ashleymadison.com fetlife.com indiansexstories2.net desiporn.tube masalaseen.com
        fsiblog.com antarvasna3.com desixnxx.net hotpornfile.org
    """.trim().split(Regex("\\s+"))

    val blocked: Set<String> = (endings + sites).toSet()

    /** Sites that help people stop, whose names would otherwise match. */
    private val helpful = setOf("yourbrainonporn.com", "quitporn.com", "pornhelp.org", "antipornography.org")

    /** Found in the names of adult sites that aren't on the list, and hardly anywhere else. */
    private val stems = listOf("porn", "xvideo", "xnxx", "xhamster", "hentai", "redtube", "chaturbate", "sexvideo", "desisex")

    private val searchWords = setOf(
        "xxx", "nsfw", "nude", "nudes", "milf", "onlyfans", "brazzers", "camgirl", "camgirls", "gonewild",
        "chudai", "चुदाई", "पोर्न", "पॉर्न",
    ).map(::composed).toSet()
    private val searchPhrases = listOf(
        "sex video", "sexy video", "sex clip", "sex movie", "sex tape", "sex story", "sex stories", "blue film",
        "adult video", "naked girl", "naked women", "desi sex", "hot sex",
        "सेक्स वीडियो", "सेक्सी वीडियो", "सेक्स कहानी", "ब्लू फिल्म",
    ).map(::composed)

    /** Too common to stop within a longer search, such as one about sex education. */
    private val wholeSearches = setOf("sex", "sexy", "boobs", "सेक्स", "सेक्सी").map(::composed).toSet()

    /** Someone looking for a way out should find it. */
    private val helpWords = setOf(
        "quit", "quitting", "stop", "stopping", "addiction", "addicted", "recovery", "relapse", "overcome",
        "block", "blocker", "blocking", "avoid", "therapy", "harmful", "effects",
        "लत", "छोड़ना", "छोड़ने", "छोड़ें", "छुटकारा", "नुकसान",
    ).map(::composed).toSet()

    /** Parts of the names of communities that help people stop. */
    private val helpfulNames = setOf("nofap", "pornfree", "antiporn")

    /** What search engines call the text that was searched for. */
    private val searchParams = setOf("q", "p", "query", "search_query", "text", "wd", "k", "search")

    /** Whether the [address] shown for the open page should be closed. */
    fun isBlocked(address: String): Boolean {
        val text = address.trim().lowercase()
        if (text.isEmpty()) return false
        if (' ' in text.substringBefore('/')) return isBlockedSearch(text)
        val rest = text.substringAfter("://")
        val host = rest.takeWhile { it !in "/?#" }.substringAfterLast('@').substringBefore(':').trim('.')
        if (isBlockedHost(host) || isBlockedCommunity(host, rest.substringAfter('/', ""))) return true
        val query = rest.substringAfter('?', "").substringBefore('#')
        return query.split('&').any { part ->
            part.substringBefore('=') in searchParams && isBlockedSearch(decode(part.substringAfter('=', "")))
        }
    }

    private fun isBlockedHost(host: String): Boolean {
        // The host itself and everything it sits under: a.b.com, b.com, com.
        val parents = generateSequence(host) { it.substringAfter('.', "").ifEmpty { null } }.toList()
        if (parents.any { it in helpful }) return false
        return parents.any { it in blocked } || ('.' in host && stems.any { it in host })
    }

    /** One of Reddit's communities, whose names are as telling as a site's. */
    private fun isBlockedCommunity(host: String, path: String): Boolean {
        if (host != "reddit.com" && !host.endsWith(".reddit.com")) return false
        val name = path.substringAfter("r/", "").takeWhile { it !in "/?#" }
        if (!path.startsWith("r/") || (helpWords + helpfulNames).any { it in name }) return false
        return (stems + listOf("nsfw", "gonewild")).any { it in name } || name in searchWords
    }

    /** Some letters can be written as one sign or as two that look the same. */
    private fun composed(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC)

    private fun isBlockedSearch(search: String): Boolean {
        // Marks belong to the letter before them. Without them Hindi words would fall apart.
        val words = composed(search).split(Regex("[^\\p{L}\\p{N}\\p{M}]+")).filter { it.isNotEmpty() }
        if (words.any { it in helpWords }) return false
        if (words.joinToString(" ") in wholeSearches) return true
        val joined = words.joinToString(" ", " ", " ")
        return words.any { word -> word in searchWords || stems.any { it in word } } ||
            // Plurals too, such as "sex videos".
            searchPhrases.any { " $it " in joined || " ${it}s " in joined }
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: IllegalArgumentException) {
        // Cut off in the middle of a code. The rest still reads well enough.
        value.replace('+', ' ')
    }
}

/** Asks for the block to switch off once the delay has passed. */
fun Config.withAdultOffRequested(now: Long): Config =
    if (blockAdultSites && adultOffAt == 0L) copy(adultOffAt = now + AdultFilter.OFF_DELAY_MS) else this

/** Keeps the block on. Free at any time. */
fun Config.withAdultOffCancelled(): Config = if (adultOffAt == 0L) this else copy(adultOffAt = 0L)

/** Switches the block off once its time has come, or returns the same config. */
fun Config.withAdultOffDue(now: Long): Config =
    if (blockAdultSites && adultOffAt != 0L && now >= adultOffAt) {
        withoutAdultBlock()
    } else {
        this
    }

/** Remembers that the block works, now that sites can be checked. */
fun Config.withAdultBlockReady(): Config =
    if (blockAdultSites && !adultBlockReady) copy(adultBlockReady = true) else this

fun Config.withoutAdultBlock(): Config = copy(blockAdultSites = false, adultOffAt = 0L, adultBlockReady = false)

/**
 * Where access is switched on by hand. Undoing that in front of the person would look broken. It also
 * shows the fingerprint check of some payment apps, which is why it matters where they came from.
 */
private const val ANDROID_SETTINGS = "com.android.settings"

/**
 * Whether accessibility access should be on while [apps] are on screen, or null to leave it as it is. It's
 * needed only in browsers, and some banking apps close themselves beside it. A browser in a floating
 * window needs it too, whatever is behind. Starts only once the person has switched it on themselves, for
 * which Stillpoint sends them to Android's settings: [fromStillpoint] is whether they have just come from
 * there.
 */
fun Config.wantsSiteAccess(apps: List<String>, fromStillpoint: Boolean = false): Boolean? = when {
    !blockAdultSites || !adultBlockReady -> null
    apps.any { it in AdultFilter.readableBrowsers } -> true
    ANDROID_SETTINGS in apps && fromStillpoint -> null
    else -> false
}

/**
 * Why a [browser] stays closed while adult sites are blocked, or null if it can open. [canCheck] is
 * whether Stillpoint has accessibility access. Without it every browser closes, so switching the
 * access off, for a banking app or otherwise, is never a way around the block.
 */
fun Config.browserBlock(browser: String, canCheck: Boolean): BlockReason? = when {
    !blockAdultSites || !adultBlockReady -> null
    !canCheck -> BlockReason.SiteAccessOff
    browser !in AdultFilter.readableBrowsers -> BlockReason.UnreadableBrowser
    else -> null
}
