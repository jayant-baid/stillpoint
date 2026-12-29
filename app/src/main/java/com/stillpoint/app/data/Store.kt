package com.stillpoint.app.data

import android.content.Context
import android.content.SharedPreferences
import com.stillpoint.app.core.Codec
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.DayRecord
import com.stillpoint.app.core.History
import com.stillpoint.app.core.ResetClock
import com.stillpoint.app.core.UsageLedger
import com.stillpoint.app.core.goalOn
import com.stillpoint.app.core.withAdultOffDue
import com.stillpoint.app.core.withGrayscalePaused
import com.stillpoint.app.core.withoutEndedPauses
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Shared state for the screens and the service, which run in the same process. */
object Store {
    private const val KEY_CONFIG = "config"
    private const val KEY_LEDGER = "ledger"
    private const val KEY_HISTORY = "history"
    private const val KEY_CLOCK = "clock"

    private lateinit var prefs: SharedPreferences
    private val configFlow = MutableStateFlow(Config())
    private val ledgerFlow = MutableStateFlow(UsageLedger(clockDay()))

    private val historyFlow = MutableStateFlow<List<DayRecord>>(emptyList())

    /** Apps opened after being asked, and until when. In memory: after a restart they ask again. */
    @Volatile
    var openUntil: Map<String, Long> = emptyMap()
        private set

    val config: StateFlow<Config> = configFlow.asStateFlow()
    val ledger: StateFlow<UsageLedger> = ledgerFlow.asStateFlow()

    /** Finished days, oldest first. */
    val history: StateFlow<List<DayRecord>> = historyFlow.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("stillpoint", Context.MODE_PRIVATE)
        SteadyTime.init(context, prefs.getString(KEY_CLOCK, null)?.let(Codec::decodeClock))
        prefs.getString(KEY_CONFIG, null)?.let { configFlow.value = Codec.decodeConfig(it) }
        prefs.getString(KEY_LEDGER, null)?.let { ledgerFlow.value = Codec.decodeLedger(it) }
        prefs.getString(KEY_HISTORY, null)?.let { historyFlow.value = Codec.decodeHistory(it) }
    }

    /** The time, whatever the phone's clock was set to. */
    fun now(): Long = SteadyTime.now()

    fun isPhoneClockWrong(): Boolean = SteadyTime.isPhoneClockWrong()

    /** The day the clock says it is. */
    private fun clockDay(): String = ResetClock.dayKey(
        LocalDateTime.ofInstant(Instant.ofEpochMilli(now()), ZoneId.systemDefault()),
        configFlow.value.resetMinute,
    )

    fun today(): String = ResetClock.notBefore(clockDay(), ledgerFlow.value.day)

    fun setResetMinute(minute: Int) {
        finishDay()
        val oldToday = today()
        updateConfig { it.copy(resetMinute = minute) }
        ledgerFlow.update { it.relabelled(oldToday, clockDay()) }
        saveUsage()
    }

    fun usageToday(): Map<String, Long> = ledgerFlow.value.forDay(today()).usageMs

    fun updateConfig(transform: (Config) -> Config) {
        configFlow.update(transform)
        prefs.edit().putString(KEY_CONFIG, Codec.encodeConfig(configFlow.value)).apply()
    }

    /** Forgets grayscale pauses that are over. Cheap enough to call every second. */
    fun endPauses() {
        val now = SteadyTime.now()
        if (configFlow.value.withoutEndedPauses(now) !== configFlow.value) {
            updateConfig { it.withoutEndedPauses(now) }
        }
    }

    /** Switches the adult site block off once its 48 hours are up. Cheap enough to call every second. */
    fun endAdultBlockIfDue() {
        val now = SteadyTime.now()
        if (configFlow.value.withAdultOffDue(now) !== configFlow.value) {
            updateConfig { it.withAdultOffDue(now) }
        }
    }

    /** Held in memory; the service calls [saveUsage] regularly so a restart loses seconds at most. */
    fun addUsage(pkg: String, ms: Long) {
        finishDay()
        ledgerFlow.update { it.add(pkg, ms, today()) }
    }

    /** Opens an app that asks first, for as long as was chosen. */
    fun openFor(pkg: String, minutes: Int) {
        finishDay()
        openUntil = openUntil + (pkg to now() + minutes * 60_000L)
        ledgerFlow.update { it.opened(pkg, today()) }
        saveUsage()
    }

    /** Shows a grayscale app in colour for a while, and remembers that it was. */
    fun pauseGrayscale(pkg: String, minutes: Int) {
        finishDay()
        ledgerFlow.update { it.paused(pkg, today()) }
        updateConfig { it.withGrayscalePaused(pkg, minutes, now()) }
        saveUsage()
    }

    fun pausesToday(pkg: String): Int = ledgerFlow.value.forDay(today()).pauses[pkg] ?: 0

    fun opensToday(): Map<String, Int> = ledgerFlow.value.forDay(today()).opens

    /** Moves the last day into the history once a new one has begun. Has to come before any new time. */
    @Synchronized
    private fun finishDay() {
        val today = today()
        val last = ledgerFlow.value
        if (last.day >= today) return
        if (last.usageMs.isNotEmpty()) recordDay(last.day, last.usageMs.values.sum())
        ledgerFlow.update { it.forDay(today) }
        saveUsage()
    }

    /** Records a finished [day], or raises its total to what Android's own record says. */
    @Synchronized
    fun recordDay(day: String, totalMs: Long) {
        if (day >= today()) return
        val updated = History.record(historyFlow.value, DayRecord(day, totalMs, configFlow.value.goalOn(day)))
        if (updated === historyFlow.value) return
        historyFlow.value = updated
        prefs.edit().putString(KEY_HISTORY, Codec.encodeHistory(updated)).apply()
    }

    /** When today's usage began, in epoch milliseconds. */
    fun dayStartMs(day: String = today()): Long = ResetClock.dayStart(day, configFlow.value.resetMinute)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Brings today's time up to Android's own record of it, for [day] only. Safe from any thread. */
    fun mergeUsage(usage: Map<String, Long>, day: String) {
        if (day != today()) return
        finishDay()
        ledgerFlow.update { it.withAtLeast(usage, day) }
    }

    fun saveUsage() {
        val edit = prefs.edit().putString(KEY_LEDGER, Codec.encodeLedger(ledgerFlow.value))
        SteadyTime.state?.let { edit.putString(KEY_CLOCK, Codec.encodeClock(it)) }
        edit.apply()
    }
}
