package com.stillpoint.app.core

import org.json.JSONException
import org.json.JSONObject

/** Someone's rules and history in a file they keep, for a new phone or after reinstalling. */
data class Backup(val config: Config, val history: List<DayRecord>)

object Backups {
    private const val KIND = "stillpoint-backup"
    private const val MIN_LIMIT_MINUTES = 5
    private const val MAX_LIMIT_MINUTES = 240
    private const val MAX_GOAL_MINUTES = 600
    private const val DAY_MINUTES = 24 * 60

    fun encode(config: Config, history: List<DayRecord>): String = JSONObject()
        .put("kind", KIND)
        .put("config", JSONObject(Codec.encodeConfig(config)))
        .put("history", Codec.encodeHistory(history))
        .toString(2)

    /** The backup in [text], or null if it isn't one. The file comes from outside, so nothing in it is trusted. */
    fun decode(text: String): Backup? = try {
        val json = JSONObject(text)
        if (json.optString("kind") != KIND) {
            null
        } else {
            Backup(
                cleaned(Codec.decodeConfig(json.getJSONObject("config").toString())),
                // Dates are read when they're shown, so a bad one has to be found here.
                Codec.decodeHistory(json.getString("history")).filter { isDay(it.day) && it.totalMs >= 0 },
            )
        }
    } catch (_: JSONException) {
        null
    }

    /**
     * Whether a backup may replace [config]. Only while nothing is set up, since an older backup would
     * otherwise be a way around every limit, lock and wait.
     */
    fun canRestore(config: Config): Boolean = config.run {
        appLimits.isEmpty() && groups.isEmpty() && grayscaleApps.isEmpty() && pauseApps.isEmpty() &&
            focusApps.isEmpty() && focusSchedules.isEmpty() && dailyGoalMinutes == 0 && !blockAdultSites && !lockExhausted
    }

    /** Leaves out what belongs to the old phone or the moment, and puts every number within its bounds. */
    private fun cleaned(config: Config): Config = config.copy(
        appLimits = config.appLimits.mapValues { it.value.coerceIn(MIN_LIMIT_MINUTES, MAX_LIMIT_MINUTES) },
        groups = config.groups
            .filter { it.id.isNotEmpty() && it.name.isNotBlank() && it.packages.isNotEmpty() }
            .distinctBy { it.id }
            .map { it.copy(minutes = it.minutes.coerceIn(MIN_LIMIT_MINUTES, MAX_LIMIT_MINUTES)) },
        focusSchedules = config.focusSchedules
            .filter { it.id.isNotEmpty() && it.isValid && it.startMinute in 0 until DAY_MINUTES && it.endMinute in 0 until DAY_MINUTES }
            .filter { schedule -> schedule.days.all { it in 1..7 } }
            .distinctBy { it.id }
            .map { it.copy(endedAt = 0L, heldUntil = 0L) },
        resetMinute = config.resetMinute.coerceIn(0, DAY_MINUTES - 1),
        dailyGoalMinutes = config.dailyGoalMinutes.coerceIn(0, MAX_GOAL_MINUTES),
        goalSince = config.goalSince.takeIf(::isDay).orEmpty(),
        grayscalePauses = emptyMap(),
        focusUntil = 0L,
        focusStrict = false,
        // It needs Android's access on this phone, given by hand.
        blockAdultSites = false,
        adultOffAt = 0L,
        adultBlockReady = false,
    )

    private fun isDay(text: String): Boolean = try {
        java.time.LocalDate.parse(text)
        true
    } catch (_: java.time.format.DateTimeParseException) {
        false
    }
}
