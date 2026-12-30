package com.stillpoint.app.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.stillpoint.app.MainActivity
import com.stillpoint.app.R
import com.stillpoint.app.core.BlockReason
import com.stillpoint.app.core.FocusEngine
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.OpenScreens
import com.stillpoint.app.core.Warnings
import com.stillpoint.app.core.browserBlock
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.core.wantsSiteAccess
import com.stillpoint.app.data.Apps
import com.stillpoint.app.data.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Finds the apps on screen from Usage Access, counts their time, and applies the block and grayscale
 * rules to each, floating windows, split screens and small video players included. It deliberately doesn't use an
 * accessibility service: banking and UPI apps treat that permission as a fraud risk and refuse to run
 * alongside it.
 */
class StillpointService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var grayscale: GrayscaleController
    private val overlay by lazy { StopOverlay(this) }
    private val warning by lazy { WarningOverlay(this) }
    private var exempt: Set<String> = emptySet()
    private var browsers: Set<String> = emptySet()
    /** Apps opened since those two were read. One that wasn't could be a browser installed just now. */
    private val seen = mutableSetOf<String>()
    /** Since when the site checker has been asked for without having started, or 0. */
    private var startingSince = 0L

    private val screens = OpenScreens(reportsStops = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
    private var front: String? = null
    private var previous: String? = null
    private var lastEventQuery = 0L
    private var lastAccrual = 0L
    private var lastSave = 0L
    private var lastScreenRequest = 0L
    private var lastRefresh = Long.MIN_VALUE / 2

    private val tick = object : Runnable {
        override fun run() {
            detectApps()
            accrue()
            Store.endPauses()
            Store.endAdultBlockIfDue()
            Store.holdFocusRuns()
            apply()
            warn()
            val now = SystemClock.elapsedRealtime()
            if (now - lastRefresh >= REFRESH_INTERVAL_MS) {
                lastRefresh = now
                // Off the main thread. The time it adds is picked up by the next tick.
                scope.launch(Dispatchers.Default) { SystemUsage.refresh(this@StillpointService) }
            }
            if (now - lastSave >= SAVE_INTERVAL_MS) {
                Store.saveUsage()
                lastSave = now
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                accrue()
                Store.saveUsage()
                handler.removeCallbacks(tick)
                apply()
            } else {
                seen.clear()
                readApps()
                lastAccrual = SystemClock.elapsedRealtime()
                startTicking()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        grayscale = GrayscaleController(this)
        readApps()
        OldDeviceOwner.release(this)
        PrivateDnsCleanup.run(this)
        SystemUsage.expire()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            },
        )

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        scope.launch { Store.config.collect { apply() } }
        scope.launch {
            BlockGate.closedSite.collect { site ->
                if (site == null) return@collect
                accrue()
                apply()
            }
        }
        scope.launch { BlockGate.current.collect { if (it == null) overlay.hide() } }
        lastEventQuery = System.currentTimeMillis() - STARTUP_LOOKBACK_MS
        lastAccrual = SystemClock.elapsedRealtime()
        lastSave = lastAccrual
        startTicking()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        scope.cancel()
        unregisterReceiver(screenReceiver)
        accrue()
        Store.saveUsage()
        BlockGate.closedSite.value = null
        BlockGate.current.value = null
        overlay.hide()
        warning.hide()
        grayscale.set(false)
        super.onDestroy()
    }

    private fun readApps() {
        exempt = Apps.exemptPackages(this)
        browsers = Browsers.installed(this)
    }

    private fun startTicking() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel),
                NotificationManager.IMPORTANCE_MIN,
            ),
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentIntent(open)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    private fun isUnlockedAndOn(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** Reads usage events since the last check, to know which apps are on screen. */
    private fun detectApps() {
        if (!hasUsageAccess(this)) {
            screens.clear()
            front = null
            return
        }
        val now = System.currentTimeMillis()
        // If the clock was set back, the last check is in the future and the range would be invalid.
        val from = minOf(lastEventQuery, now) - QUERY_OVERLAP_MS
        // Null until the phone is first unlocked after a restart. Asks again for the same range later.
        val events: UsageEvents = getSystemService(UsageStatsManager::class.java).queryEvents(from, now) ?: return
        lastEventQuery = now
        accrue()

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // The apps say for themselves when they close. If the screen comes straight back on, they don't.
            if (event.eventType == SystemUsage.SCREEN_NON_INTERACTIVE) continue
            // Our stop screen isn't a move to another app: the blocked app is still the current one.
            if (event.className == BlockActivity::class.java.name) continue
            if (event.packageName == SYSTEM_UI) continue
            SystemUsage.appEvent(event)?.let(screens::read)
        }
        if (screens.front != front) {
            previous = front
            front = screens.front
        }
        if (seen.addAll(screens.apps)) readApps()
    }

    /** Adds the time since the last call to every app on screen. Blocked time doesn't count. */
    private fun accrue() {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastAccrual
        lastAccrual = now
        val apps = (screens.apps + screens.small.keys).filter { it !in exempt }
        if (apps.isEmpty() || BlockGate.current.value != null || !isUnlockedAndOn()) return
        apps.forEach { Store.addUsage(it, elapsed.coerceAtMost(MAX_ACCRUAL_MS)) }
    }

    private fun apply() {
        if (!isUnlockedAndOn()) {
            BlockGate.closedSite.value = null
            BlockGate.current.value = null
            grayscale.set(false)
            if (Store.config.value.wantsSiteAccess(emptyList()) != null) setSiteAccess(this, false)
            return
        }
        val config = Store.config.value
        val now = Store.now()
        // The stop page pauses the app under it, which is still the one it's about.
        val stopped = BlockGate.current.value?.pkg?.takeIf { BlockGate.screenShowing }
        val apps = (screens.apps + listOfNotNull(stopped)).distinct()
        val small = screens.small
        // A closing app is one of these for a moment too, so only one that stays gets a stop page.
        val phoneNow = System.currentTimeMillis()
        val settled = small.filterValues { phoneNow - it !in 0 until SMALL_SETTLE_MS }.keys
        val decisions = (apps + small.keys).associateWith {
            LimitEngine.decide(
                it,
                config,
                Store.usageToday(),
                now,
                exempt,
                FocusEngine.blocking(it, config, now),
                Store.openUntil,
                Store.opensToday(),
                Store.refusalsToday(),
            )
        }
        // The whole screen turns gray. Android can't do it to one window.
        grayscale.set(decisions.values.any { it.grayscale })
        config.wantsSiteAccess(apps, fromStillpoint = previous == packageName)?.let {
            setSiteAccess(this, it)
            if (!it) startingSince = 0L
        }
        val site = BlockGate.closedSite.value
        // Going back from a browser's only page closes the browser. The stop page stays even so.
        if (site != null && site.pkg !in apps && !BlockGate.screenShowing && !overlay.isShowing &&
            SystemClock.elapsedRealtime() - site.at > SITE_SETTLE_MS
        ) {
            BlockGate.closedSite.value = null
        }
        val blocked = (apps + settled).firstNotNullOfOrNull { app ->
            val reason = decisions.getValue(app).block
                ?: BlockReason.AdultSite.takeIf { BlockGate.closedSite.value?.pkg == app }
                ?: app.takeIf { it in browsers && it !in exempt && it in apps }?.let { config.browserBlock(it, canCheckSites()) }
            reason?.takeUnless { mayStay(app, phoneNow) }?.let { app to it }
        } ?: BlockGate.closedSite.value?.let { it.pkg to BlockReason.AdultSite }
        if (blocked != null && Settings.canDrawOverlays(this)) {
            val (pkg, block) = blocked
            // The same stop page keeps its start, so its countdown isn't set back every second.
            val shown = BlockGate.current.value?.takeIf { it.pkg == pkg && it.reason == block }
            BlockGate.current.value = BlockGate.Info(
                pkg,
                labelOf(pkg),
                block,
                formatResetTime(config.resetMinute),
                shown?.since ?: SystemClock.elapsedRealtime(),
                usedMinutes = ((Store.usageToday()[pkg] ?: 0L) / 60_000L).toInt(),
                floating = BlockGate.screenShowing && (screens.openedAt(pkg) != null || pkg in settled),
            )
            warning.hide()
            showStopScreen()
        } else {
            BlockGate.current.value = null
        }
    }

    /** Tells of limits about to run out, once a day each. With several at once, of the closest. */
    private fun warn() {
        val config = Store.config.value
        if (!config.warnBeforeLimit || BlockGate.current.value != null || !isUnlockedAndOn()) return
        val apps = (screens.apps + screens.small.keys).filter { it !in exempt }
        val due = Warnings.due(apps, config, Store.usageToday(), Store.warnedToday())
        val closest = due.values.minByOrNull { it.leftMs } ?: return
        // Not counted as given if it can't be shown, so it still comes once it can.
        if (!Settings.canDrawOverlays(this)) return
        if (warning.show(closest, labelOf(closest.pkg), formatResetTime(config.resetMinute))) Store.addWarned(due.keys)
    }

    /**
     * Whether a blocked [app] is left alone for now, at [now] by the phone's own clock. Only the person can
     * close a floating window, so they get a moment to after leaving the stop page, unless they open the
     * app again. And a stop page for one must never cover a phone call.
     */
    private fun mayStay(app: String, now: Long): Boolean {
        val left = BlockGate.left
        if (left?.pkg == app && now - left.at in 0 until CLOSE_WINDOW_MS && (screens.openedAt(app) ?: 0L) <= left.at) {
            return true
        }
        return app != screens.front &&
            getSystemService(AudioManager::class.java).mode in listOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL)
    }

    /** Whether sites are being checked, allowing Android a moment to start the service that does it. */
    private fun canCheckSites(): Boolean {
        val access = hasSiteAccess(this)
        if (!access || SiteBlockService.isRunning) {
            startingSince = 0L
            return access
        }
        val now = SystemClock.elapsedRealtime()
        if (startingSince == 0L) startingSince = now
        return now - startingSince < ACCESS_START_MS
    }

    /**
     * The overlay covers the app at once, then the activity takes over from it. Keeps asking, in case
     * the phone's background rules quietly dropped the last request. An app still open with the activity
     * showing is in a floating window above it, which only the overlay covers.
     */
    private fun showStopScreen() {
        if (BlockGate.screenShowing) {
            if (BlockGate.current.value?.floating == true) overlay.show() else overlay.hide()
            return
        }
        if (!overlay.isShowing) {
            // It has to be drawn before it allows the activity to open, so that waits for the next tick.
            overlay.show()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastScreenRequest < SCREEN_RETRY_MS) return
        lastScreenRequest = now
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
    }

    private fun labelOf(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }

    companion object {
        private const val TAG = "StillpointService"
        private const val SYSTEM_UI = "com.android.systemui"
        private const val CHANNEL_ID = "running"
        private const val NOTIFICATION_ID = 1
        private const val TICK_MS = 1_000L
        private const val SAVE_INTERVAL_MS = 15_000L
        // How often to ask whether Android's own usage record needs reading again.
        private const val REFRESH_INTERVAL_MS = 60_000L
        // Long enough to find an app that was opened hours ago and has been in front ever since.
        private const val STARTUP_LOOKBACK_MS = 12 * 60 * 60 * 1_000L
        private const val QUERY_OVERLAP_MS = 2_000L
        private const val ACCESS_START_MS = 4_000L
        private const val SITE_SETTLE_MS = 2_000L
        private const val SCREEN_RETRY_MS = 2_000L
        private const val CLOSE_WINDOW_MS = 8_000L
        private const val SMALL_SETTLE_MS = 5_000L
        // A tick can run late, but a long gap means the device was asleep rather than in use.
        private const val MAX_ACCRUAL_MS = 5_000L

        fun start(context: Context) {
            Store.init(context)
            if (!hasUsageAccess(context)) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, StillpointService::class.java),
                )
            } catch (e: IllegalStateException) {
                // Android can refuse from the background. It starts next time the app opens.
                Log.w(TAG, "Could not start the service", e)
            }
        }
    }
}
