package com.stillpoint.app.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import com.stillpoint.app.R
import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.DnsGuard
import com.stillpoint.app.core.LookupPacket
import com.stillpoint.app.data.Store
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.thread

val Config.guardWanted: Boolean get() = blockAdultSites && dnsGuard

/** What the rest of the app knows about the guard. Use from the main thread, except [lookupSeen] and [adultSiteSeen]. */
object DnsGuardState {
    private const val START_RETRY_MS = 5_000L
    private const val HIT_LASTS_MS = 5_000L
    // Long enough to change the browser's setting. Its lookups stay blocked meanwhile.
    private const val GOING_BACK_MS = 15_000L
    private const val FIXING_MS = 2 * 60_000L

    var running = false
    @Volatile var browsers: Set<String> = emptySet()
        private set
    var outside: Set<String> = emptySet()
        private set

    private class AdultHit(val host: String, val at: Long)

    @Volatile private var adultHit: AdultHit? = null
    private var goingBackUntil = 0L
    @Volatile private var lastHit = Long.MIN_VALUE / 2
    private var fixingUntil = 0L
    private var lastStart = Long.MIN_VALUE / 2
    private var wantedSince = 0L

    private fun prefs(context: Context) = context.getSharedPreferences("dns_guard", Context.MODE_PRIVATE)

    /** Switched off in Android, or replaced by another VPN. It then waits to be switched on by hand. */
    fun isRevoked(context: Context) = prefs(context).getBoolean("revoked", false)

    fun setRevoked(context: Context, revoked: Boolean) {
        prefs(context).edit().putBoolean("revoked", revoked).apply()
        lastStart = Long.MIN_VALUE / 2
        wantedSince = 0L
    }

    /** Finds the browsers, and the apps to leave out. Returns true if the VPN needs to know. */
    fun refreshApps(context: Context): Boolean {
        val pm = context.packageManager
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        browsers = pm.queryIntentActivities(web, PackageManager.MATCH_ALL or PackageManager.GET_RESOLVED_FILTER)
            // An app for particular sites names them in its filter. A browser names none.
            .filter { it.filter != null && it.filter.countDataAuthorities() == 0 }
            .map { it.activityInfo.packageName }
            .toSet() - context.packageName
        // Payment apps can be wary of a VPN, and everything in one is there to be trusted anyway.
        val payment = pm.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")), PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
        val found = payment.toSet() - browsers + context.packageName
        val changed = found != outside
        outside = found
        return changed
    }

    /** Called from a lookup's thread when the family filter refuses a site. */
    fun adultSiteSeen(host: String) {
        adultHit = AdultHit(host, SystemClock.elapsedRealtime())
    }

    /** Lets the person into the browser to close the page, which stays blocked. */
    fun goBack() {
        goingBackUntil = SystemClock.elapsedRealtime() + GOING_BACK_MS
        adultHit = null
    }

    /** Called from the guard's own thread when a browser tries to use another DNS service. */
    fun lookupSeen() {
        lastHit = SystemClock.elapsedRealtime()
    }

    /** Lets the person into the browser to change its settings. */
    fun startFixing() {
        fixingUntil = SystemClock.elapsedRealtime() + FIXING_MS
        lastHit = Long.MIN_VALUE / 2
    }

    /** Starts or stops the guard to match the settings. Cheap enough to call every second. */
    fun sync(context: Context, wanted: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!wanted) {
            wantedSince = 0L
            if (running) DnsGuardService.send(context, DnsGuardService.STOP)
            return
        }
        if (wantedSince == 0L) wantedSince = now
        if (running || isRevoked(context) || now - lastStart < START_RETRY_MS) return
        lastStart = now
        if (isAllowed(context)) DnsGuardService.send(context, DnsGuardService.START)
    }

    /** Why a browser in front should be stopped, if it should. [shown] is why it's stopped now. */
    fun blockReason(pkg: String, wanted: Boolean, shown: BlockReason?): BlockReason? {
        if (!wanted || pkg !in browsers) return null
        val now = SystemClock.elapsedRealtime()
        // It gets a moment to start before counting as off.
        if (!running) return BlockReason.GuardOff.takeIf { wantedSince != 0L && now - wantedSince > START_RETRY_MS }
        if (shown is BlockReason.AdultSite || shown == BlockReason.FilterSkipped) return shown
        val adult = adultHit?.takeIf { now - it.at < HIT_LASTS_MS && now > goingBackUntil }
        return when {
            adult != null -> BlockReason.AdultSite(adult.host)
            now - lastHit < HIT_LASTS_MS && now > fixingUntil -> BlockReason.FilterSkipped
            else -> null
        }
    }

    private fun isAllowed(context: Context): Boolean = try {
        VpnService.prepare(context) == null
    } catch (e: IllegalStateException) {
        Log.w("DnsGuard", "Another VPN is locked on", e)
        false
    }
}

/**
 * A VPN that only handles lookups. The phone asks it where each site is, and [Resolver] answers unless
 * the site is adult. It also swallows anything sent to other DNS services, which would skip that check.
 * No other traffic goes through it, so it can't see what's on a page.
 */
class DnsGuardService : VpnService() {
    private var tunnel: ParcelFileDescriptor? = null
    /** Closing this end wakes the reading thread, which then closes the tunnel it was reading. */
    private var stopper: ParcelFileDescriptor? = null
    private var resolver: Resolver? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Store.init(this)
        // Android itself can also start this, if it's set as the always-on VPN.
        if (intent?.action == STOP || !Store.config.value.guardWanted) {
            close()
            stopSelf()
        } else {
            open()
        }
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        DnsGuardState.setRevoked(this, true)
        close()
        // Sites stay blocked another way meanwhile.
        AdultFilterController.sync(this, Store.config.value.blockAdultSites)
        super.onRevoke()
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    private fun open() {
        DnsGuardState.refreshApps(this)
        val builder = Builder()
            .setSession(getString(R.string.guard_name))
            .addAddress(PHONE_ADDRESS, 32)
            .addAddress("fd53:7469:6c6c::1", 128)
            .addDnsServer(DNS_ADDRESS)
            .addRoute(DNS_ADDRESS, 32)
            // Room for the largest answers in one piece.
            .setMtu(MTU)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)
        DnsGuard.blocked.forEach { builder.addRoute(it.address, it.prefix) }
        DnsGuardState.outside.forEach {
            try {
                builder.addDisallowedApplication(it)
            } catch (e: PackageManager.NameNotFoundException) {
                Log.w(TAG, "An app was just uninstalled", e)
            }
        }
        val opened = try {
            builder.establish()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Could not start the guard", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start the guard", e)
            null
        }
        // The new tunnel is up before the old one closes, so there's no gap.
        close()
        if (opened == null) return
        val (wake, stop) = ParcelFileDescriptor.createPipe()
        tunnel = opened
        stopper = stop
        DnsGuardState.running = true
        val newResolver = Resolver(DnsGuardState::adultSiteSeen)
        resolver = newResolver
        AdultFilterController.sync(this, true)
        thread(name = "dns-guard") { run(opened, wake, newResolver) }
    }

    private fun close() {
        DnsGuardState.running = false
        resolver?.close()
        resolver = null
        try {
            stopper?.close()
        } catch (e: IOException) {
            Log.w(TAG, "Could not close the guard", e)
        }
        stopper = null
        tunnel = null
    }

    /** Answers lookups and drops everything else, until the other end of [wake] closes. */
    private fun run(tunnel: ParcelFileDescriptor, wake: ParcelFileDescriptor, resolver: Resolver) {
        val buffer = ByteArray(BUFFER_BYTES)
        try {
            val incoming = StructPollfd().apply {
                fd = tunnel.fileDescriptor
                events = OsConstants.POLLIN.toShort()
            }
            val stopping = StructPollfd().apply {
                fd = wake.fileDescriptor
                events = OsConstants.POLLIN.toShort()
            }
            while (true) {
                Os.poll(arrayOf(incoming, stopping), -1)
                if (stopping.revents.toInt() != 0) break
                if (incoming.revents.toInt() and OsConstants.POLLIN == 0) break
                val length = Os.read(tunnel.fileDescriptor, buffer, 0, buffer.size)
                if (length <= 0) break
                val lookup = LookupPacket.parse(buffer, length)
                if (lookup != null && isForUs(buffer)) {
                    resolver.lookUp(lookup.query) { send(tunnel, lookup.reply(it)) }
                } else if (DnsGuard.isLookup(buffer, length) && !isForUs(buffer) && isFromBrowser(buffer)) {
                    DnsGuardState.lookupSeen()
                }
            }
        } catch (e: ErrnoException) {
            Log.w(TAG, "The guard stopped", e)
        } catch (e: IOException) {
            Log.w(TAG, "The guard stopped", e)
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "The guard is closing", e)
        } finally {
            tunnel.close()
            wake.close()
            // If it stopped by itself, say so, and it's started again.
            Handler(Looper.getMainLooper()).post { if (this.tunnel === tunnel) close() }
        }
    }

    private fun send(tunnel: ParcelFileDescriptor, packet: ByteArray) {
        if (packet.size > MTU) return
        try {
            Os.write(tunnel.fileDescriptor, packet, 0, packet.size)
        } catch (e: ErrnoException) {
            Log.w(TAG, "The answer came too late", e)
        } catch (e: IOException) {
            Log.w(TAG, "The answer came too late", e)
        }
    }

    private fun isV4(packet: ByteArray) = packet[0].toInt() and 0xF0 == 0x40

    private fun isForUs(packet: ByteArray) =
        isV4(packet) && packet.copyOfRange(16, 20).contentEquals(DnsBytes)

    /** Other apps try other DNS services too. They're dropped, but the browser isn't to blame for it. */
    private fun isFromBrowser(packet: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        val v4 = isV4(packet)
        val ports = if (v4) (packet[0].toInt() and 0x0F) * 4 else 40
        fun port(at: Int) = (packet[at].toInt() and 0xFF shl 8) or (packet[at + 1].toInt() and 0xFF)
        fun address(from: Int, size: Int) = InetAddress.getByAddress(packet.copyOfRange(from, from + size))
        val from = InetSocketAddress(if (v4) address(12, 4) else address(8, 16), port(ports))
        val to = InetSocketAddress(if (v4) address(16, 4) else address(24, 16), port(ports + 2))
        val protocol = packet[if (v4) 9 else 6].toInt() and 0xFF
        val uid = try {
            getSystemService(ConnectivityManager::class.java).getConnectionOwnerUid(protocol, from, to)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not tell which app it was", e)
            return false
        }
        return packageManager.getPackagesForUid(uid).orEmpty().any { it in DnsGuardState.browsers }
    }

    companion object {
        private const val TAG = "DnsGuard"
        private const val PHONE_ADDRESS = "10.83.80.1"
        private const val DNS_ADDRESS = "10.83.80.2"
        private val DnsBytes = byteArrayOf(10, 83, 80, 2)
        private const val MTU = 8 * 1024
        private const val BUFFER_BYTES = 32 * 1024
        const val START = "com.stillpoint.app.guard.START"
        const val STOP = "com.stillpoint.app.guard.STOP"

        fun send(context: Context, action: String) {
            try {
                context.startService(Intent(context, DnsGuardService::class.java).setAction(action))
            } catch (e: IllegalStateException) {
                // Android can refuse from the background. It's tried again soon.
                Log.w(TAG, "Could not reach the guard", e)
            }
        }
    }
}
