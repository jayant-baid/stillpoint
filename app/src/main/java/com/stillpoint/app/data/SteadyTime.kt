package com.stillpoint.app.data

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.stillpoint.app.core.ClockState
import com.stillpoint.app.core.SteadyClock
import java.time.DateTimeException
import kotlin.math.abs

/** The time every rule goes by. Changing the phone's clock doesn't change it. Reads nothing online itself. */
internal object SteadyTime {
    private const val CHECK_MS = 10_000L
    private const val MAX_DIFFERENCE_MS = 2 * 60_000L

    private var context: Context? = null

    /** To be saved, so that a restart isn't a way around it. */
    var state: ClockState? = null
        private set

    @Synchronized
    fun init(context: Context, saved: ClockState?) {
        this.context = context.applicationContext
        state = saved
        check()
    }

    @Synchronized
    fun now(): Long {
        val last = state ?: return System.currentTimeMillis()
        val since = SystemClock.elapsedRealtime() - last.elapsed
        if (since < CHECK_MS) return last.time + since
        check()
        return state!!.time
    }

    /** Whether the phone's own clock is wrong, so that times Android wrote down can't be compared. */
    fun isPhoneClockWrong(): Boolean = abs(System.currentTimeMillis() - now()) > MAX_DIFFERENCE_MS

    private fun check() {
        val resolver = context?.contentResolver ?: return
        state = SteadyClock.next(
            last = state,
            phone = System.currentTimeMillis(),
            elapsed = SystemClock.elapsedRealtime(),
            boot = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0),
            network = networkTime(),
            automatic = Settings.Global.getInt(resolver, Settings.Global.AUTO_TIME, 0) == 1,
        )
    }

    /** What Android last heard from the network, brought up to now, or null if nothing since it started. */
    private fun networkTime(): Long? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            SystemClock.currentNetworkTimeClock().millis()
        } catch (_: DateTimeException) {
            null
        }
    }
}
