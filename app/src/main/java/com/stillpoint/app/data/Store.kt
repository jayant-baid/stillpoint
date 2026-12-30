package com.stillpoint.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.stillpoint.app.core.Backup
import com.stillpoint.app.core.Backups
import com.stillpoint.app.core.Codec
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.DayRecord
import com.stillpoint.app.core.History
import com.stillpoint.app.core.ResetClock
import com.stillpoint.app.core.UsageLedger
import com.stillpoint.app.core.goalOn
import com.stillpoint.app.core.withAdultOffDue
import com.stillpoint.app.core.withGrayscalePaused
import com.stillpoint.app.core.withRunsHeld
import com.stillpoint.app.core.withoutEndedPauses
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Shared state for the screens and the service, which run in the same process. */
object Store {
    private const val KEY_CONFIG = "config"
    private const val KEY_LEDGER = "ledger"
    private const val KEY_HISTORY = "history"
    private const val KEY_CLOCK = "clock"
    private const val MIN_KEPT_MS = 60_000L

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
        SteadyTime.init(context, load(KEY_CLOCK, Codec::decodeClock))
        load(KEY_CONFIG, Codec::decodeConfig)?.let { configFlow.value = it }
        load(KEY_LEDGER, Codec::decodeLedger)?.let { ledgerFlow.value = it }
        load(KEY_HISTORY, Codec::decodeHistory)?.let { historyFlow.value = it }
    }

    /**
     * What was saved under [key], or null. If it can't be read it's put aside and started afresh, since
     * crashing here would mean crashing at every start, with nothing counted or blocked.
     */
    private fun <T> load(key: String, decode: (String) -> T): T? {
        val text = prefs.getString(key, null) ?: return null
        return try {
            decode(text)
        } catch (e: JSONException) {
            Log.e("Store", "Could not read $key", e)
            prefs.edit().putString("${key}_unreadable", text).remove(key).apply()
            null
        }
    }

    /** Puts a backup in place if nothing is set up yet, and says whether it did. */
    fun restore(backup: Backup): Boolean {
        if (!Backups.canRestore(configFlow.value)) return false
        setResetMinute(backup.config.resetMinute)
        updateConfig { if (Backups.canRestore(it)) backup.config else it }
        synchronized(this) {
            val today = today()
            historyFlow.value = backup.history.filter { it.day < today }.fold(historyFlow.value, History::record)
            prefs.edit().putString(KEY_HISTORY, Codec.encodeHistory(historyFlow.value)).apply()
        }
        return true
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

    /** Fixes when the scheduled focus going on now ends. Cheap enough to call every second. */
    fun holdFocusRuns() {
        val now = SteadyTime.now()
        if (configFlow.value.withRunsHeld(now) !== configFlow.value) updateConfig { it.withRunsHeld(now) }
    }

    fun warnedToday(): Set<String> = ledgerFlow.value.forDay(today()).warned

    fun addWarned(keys: Set<String>) {
        finishDay()
        ledgerFlow.update { ledger -> ledger.forDay(today()).let { it.copy(warned = it.warned + keys) } }
        saveUsage()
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

    /** Remembers that an app that asks first was left alone. */
    fun refuse(pkg: String) {
        finishDay()
        ledgerFlow.update { it.refused(pkg, today()) }
        saveUsage()
    }

    fun refusalsToday(): Map<String, Int> = ledgerFlow.value.forDay(today()).refusals

    fun opensToday(): Map<String, Int> = ledgerFlow.value.forDay(today()).opens

    /** Moves the last day into the history once a new one has begun. Has to come before any new time. */
    @Synchronized
    private fun finishDay() {
        val today = today()
        val last = ledgerFlow.value
        if (last.day >= today) return
        if (last.usageMs.isNotEmpty()) recordDay(last.day, last.usageMs)
        ledgerFlow.update { it.forDay(today) }
        saveUsage()
    }

    /** Records a finished [day], or raises its time to what Android's own record says. */
    @Synchronized
    fun recordDay(day: String, usageMs: Map<String, Long>) {
        if (day >= today()) return
        val record = DayRecord(
            day,
            usageMs.values.sum(),
            configFlow.value.goalOn(day),
            // Apps opened only for a moment would take up most of the room.
            usageMs.filterValues { it >= MIN_KEPT_MS },
        )
        val updated = History.record(historyFlow.value, record)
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
