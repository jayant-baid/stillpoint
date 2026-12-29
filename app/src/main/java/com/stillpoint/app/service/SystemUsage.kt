package com.stillpoint.app.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.stillpoint.app.core.AppEvent
import com.stillpoint.app.core.UsageReplay
import com.stillpoint.app.data.Apps
import com.stillpoint.app.data.Store
import java.time.LocalDate

/**
 * Today's time per app from Android's usage record, which Digital Wellbeing reads too. Stillpoint's
 * own counting only runs while it does, so this fills in time from before it started, such as after
 * the phone restarts. Slow enough that it must not run on the main thread.
 */
object SystemUsage {
    private const val TAG = "SystemUsage"

    /** Long enough to find an app that was opened hours before the day began and is still open. */
    private const val LOOKBACK_MS = 12 * 60 * 60 * 1_000L

    // Android's event numbers. Some have no named constant on older versions this app supports.
    private const val ACTIVITY_RESUMED = 1
    private const val ACTIVITY_PAUSED = 2
    const val SCREEN_NON_INTERACTIVE = 16
    private const val KEYGUARD_SHOWN = 17
    private const val ACTIVITY_STOPPED = 23
    private const val DEVICE_SHUTDOWN = 26
    private const val DEVICE_STARTUP = 27

    /** Android keeps its record for about a week. */
    private const val PAST_DAYS = 6L

    /** The day the past was last filled in for. Finished days don't change, so once a day is enough. */
    @Volatile private var filledFor: String? = null

    /**
     * Reading a day and a half of events costs close to a second of processor time. Stillpoint counts
     * for itself while it runs, so the record only has to be read now and then.
     */
    private const val FRESH_MS = 10 * 60 * 1_000L

    private var readAt = 0L

    /** The start of the day last read for. It moves when a day ends or the reset time changes. */
    private var readFrom: Long? = null

    /** Makes the next [refresh] read the record, after a time when nothing was being counted. */
    @Synchronized
    fun expire() {
        readFrom = null
    }

    /** Reads the record and adds what Stillpoint missed to today's usage, unless that was just done. */
    @Synchronized
    fun refresh(context: Context) {
        // With the clock set wrong, the record would put other days' time into today.
        if (!hasUsageAccess(context) || Store.isPhoneClockWrong()) return
        val day = Store.today()
        val from = Store.dayStartMs()
        val now = System.currentTimeMillis()
        if (now <= from) return
        val elapsed = SystemClock.elapsedRealtime()
        if (readFrom == from && elapsed - readAt < FRESH_MS) return
        try {
            Store.mergeUsage(read(context, from, now, Apps.exemptPackages(context)), day)
            if (filledFor != day) {
                fillPastDays(context, day)
                filledFor = day
            }
            readFrom = from
            readAt = elapsed
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not read Android's usage record", e)
        }
    }

    /** Finished days Stillpoint missed, or saw only part of. */
    private fun fillPastDays(context: Context, today: String) {
        val exempt = Apps.exemptPackages(context)
        for (back in PAST_DAYS downTo 1) {
            val day = LocalDate.parse(today).minusDays(back)
            val from = Store.dayStartMs(day.toString())
            val to = Store.dayStartMs(day.plusDays(1).toString())
            val total = read(context, from, to, exempt).values.sum()
            if (total > 0) Store.recordDay(day.toString(), total)
        }
    }

    /** What [event] says about the apps on screen, or null if nothing. */
    fun appEvent(event: UsageEvents.Event): AppEvent? {
        val kind = when (event.eventType) {
            ACTIVITY_RESUMED -> AppEvent.Kind.Resumed
            ACTIVITY_PAUSED -> AppEvent.Kind.Paused
            ACTIVITY_STOPPED -> AppEvent.Kind.Stopped
            SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN, DEVICE_STARTUP -> AppEvent.Kind.AllClosed
            else -> return null
        }
        return AppEvent(event.timeStamp, kind, event.packageName.orEmpty(), event.className.orEmpty())
    }

    private fun read(context: Context, from: Long, to: Long, exempt: Set<String>): Map<String, Long> {
        // Null until the phone is first unlocked after a restart.
        val events = context.getSystemService(UsageStatsManager::class.java)
            .queryEvents(from - LOOKBACK_MS, to) ?: return emptyMap()
        val list = ArrayList<AppEvent>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val read = appEvent(event) ?: continue
            // The home screen, the system UI and Stillpoint itself are never counted.
            if (read.kind != AppEvent.Kind.AllClosed && read.pkg in exempt) continue
            list += read
        }
        return UsageReplay.foregroundMs(list, from, to)
    }
}
