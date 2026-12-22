package com.stillpoint.app.core

import org.json.JSONArray

/** Android's Private DNS setting. Either part can be missing on a phone where it was never changed. */
data class PrivateDns(val mode: String?, val host: String?)

/**
 * Versions before 0.12 blocked adult sites by pointing Private DNS at a family filter, which slowed
 * every lookup on the phone. This is only what's needed to put the person's own setting back.
 */
object OldDnsFilter {
    private val hosts = setOf("family.cloudflare-dns.com", "family-filter-dns.cleanbrowsing.org")

    /** Whether [current] is a filter Stillpoint set. Anything else is the person's own choice. */
    fun isOurs(current: PrivateDns): Boolean =
        current.mode == "hostname" && current.host?.lowercase() in hosts

    /** What Private DNS should go back to. A missing mode means Android's own default, automatic. */
    fun restored(saved: PrivateDns) = saved.copy(mode = saved.mode ?: "opportunistic")
}

/**
 * Blocks adult sites inside the browser, with Chrome's own enterprise policies. The browser checks its
 * list on the phone, so nothing is looked up elsewhere and nothing slows down. Only a Device Owner
 * can give a browser policies.
 */
object AdultFilter {
    /** How long switching the block off takes. Long enough for any urge to pass. */
    const val OFF_DELAY_MS = 48 * 60 * 60 * 1_000L

    /** Browsers that read Chrome's enterprise policies. */
    val policyBrowsers = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.microsoft.emmx",
        "com.brave.browser",
    )

    /** Chrome ignores entries past this many. */
    const val MAX_BLOCKED = 1_000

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

    val blocked: List<String> = (endings + sites).distinct()

    /** The names and values are Chrome's own. On Android it takes a list as JSON text. */
    val browserPolicies: Map<String, Any> by lazy {
        mapOf(
            "URLBlocklist" to JSONArray(blocked).toString(),
            "ForceGoogleSafeSearch" to true,
        )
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
        copy(blockAdultSites = false, adultOffAt = 0L)
    } else {
        this
    }
