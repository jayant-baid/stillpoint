package com.stillpoint.app.core

import org.json.JSONArray
import org.json.JSONObject

object Codec {
    fun encodeConfig(config: Config): String = JSONObject().apply {
        put("appLimits", JSONObject().apply { config.appLimits.forEach { (k, v) -> put(k, v) } })
        put("groups", JSONArray().apply {
            config.groups.forEach { group ->
                put(JSONObject().apply {
                    put("id", group.id)
                    put("name", group.name)
                    put("minutes", group.minutes)
                    put("packages", JSONArray(group.packages.toList()))
                })
            }
        })
        put("grayscaleApps", JSONArray(config.grayscaleApps.toList()))
        put("grayscalePauses", JSONObject().apply { config.grayscalePauses.forEach { (k, v) -> put(k, v) } })
        put("grayscaleEnabled", config.grayscaleEnabled)
        put("lockExhausted", config.lockExhausted)
        put("resetMinute", config.resetMinute)
        put("blockAdultSites", config.blockAdultSites)
        put("adultOffAt", config.adultOffAt)
        put("adultBlockReady", config.adultBlockReady)
        put("focusApps", JSONArray(config.focusApps.toList()))
        put("focusUntil", config.focusUntil)
        put("focusStrict", config.focusStrict)
        put("focusSchedules", JSONArray().apply {
            config.focusSchedules.forEach { schedule ->
                put(JSONObject().apply {
                    put("id", schedule.id)
                    put("name", schedule.name)
                    put("start", schedule.startMinute)
                    put("end", schedule.endMinute)
                    put("days", JSONArray(schedule.days.toList()))
                    put("endedAt", schedule.endedAt)
                })
            }
        })
        put("pauseApps", JSONArray(config.pauseApps.toList()))
        put("dailyGoalMinutes", config.dailyGoalMinutes)
        put("goalSince", config.goalSince)
    }.toString()

    fun decodeConfig(text: String): Config {
        val json = JSONObject(text)
        val limits = json.getJSONObject("appLimits")
        val groups = json.getJSONArray("groups")
        // Absent in settings saved before version 0.4.
        val pauses = json.optJSONObject("grayscalePauses") ?: JSONObject()
        // Focus, pauses and the goal are absent in settings saved before version 0.12.
        val schedules = json.optJSONArray("focusSchedules") ?: JSONArray()
        return Config(
            appLimits = limits.keys().asSequence().associateWith { limits.getInt(it) },
            groups = List(groups.length()) { i ->
                val group = groups.getJSONObject(i)
                LimitGroup(
                    id = group.getString("id"),
                    name = group.getString("name"),
                    minutes = group.getInt("minutes"),
                    packages = group.getJSONArray("packages").toStringSet(),
                )
            },
            grayscaleApps = json.getJSONArray("grayscaleApps").toStringSet(),
            grayscalePauses = pauses.keys().asSequence().associateWith { pauses.getLong(it) },
            grayscaleEnabled = json.getBoolean("grayscaleEnabled"),
            // Absent in settings saved by version 0.1.
            lockExhausted = json.optBoolean("lockExhausted", false),
            resetMinute = json.optInt("resetMinute", 0),
            blockAdultSites = json.optBoolean("blockAdultSites", false),
            adultOffAt = json.optLong("adultOffAt", 0L),
            adultBlockReady = json.optBoolean("adultBlockReady", false),
            focusApps = json.optJSONArray("focusApps")?.toStringSet().orEmpty(),
            focusUntil = json.optLong("focusUntil", 0L),
            focusStrict = json.optBoolean("focusStrict", false),
            focusSchedules = List(schedules.length()) { i ->
                val schedule = schedules.getJSONObject(i)
                val days = schedule.getJSONArray("days")
                FocusSchedule(
                    id = schedule.getString("id"),
                    name = schedule.getString("name"),
                    startMinute = schedule.getInt("start"),
                    endMinute = schedule.getInt("end"),
                    // Versions before 0.13 kept one time for every schedule.
                    endedAt = schedule.optLong("endedAt", json.optLong("focusEndedAt", 0L)),
                    days = List(days.length()) { days.getInt(it) }.toSet(),
                )
            },
            pauseApps = json.optJSONArray("pauseApps")?.toStringSet().orEmpty(),
            dailyGoalMinutes = json.optInt("dailyGoalMinutes", 0),
            goalSince = json.optString("goalSince", ""),
        )
    }

    fun encodeLedger(ledger: UsageLedger): String = JSONObject().apply {
        put("day", ledger.day)
        put("usageMs", JSONObject().apply { ledger.usageMs.forEach { (k, v) -> put(k, v) } })
        put("opens", JSONObject().apply { ledger.opens.forEach { (k, v) -> put(k, v) } })
        put("pauses", JSONObject().apply { ledger.pauses.forEach { (k, v) -> put(k, v) } })
    }.toString()

    fun decodeLedger(text: String): UsageLedger {
        val json = JSONObject(text)
        val usage = json.getJSONObject("usageMs")
        val opens = json.optJSONObject("opens") ?: JSONObject()
        val pauses = json.optJSONObject("pauses") ?: JSONObject()
        return UsageLedger(
            day = json.getString("day"),
            usageMs = usage.keys().asSequence().associateWith { usage.getLong(it) },
            opens = opens.keys().asSequence().associateWith { opens.getInt(it) },
            pauses = pauses.keys().asSequence().associateWith { pauses.getInt(it) },
        )
    }

    fun encodeClock(clock: ClockState): String = JSONObject()
        .put("time", clock.time)
        .put("elapsed", clock.elapsed)
        .put("boot", clock.boot)
        .put("network", clock.hasNetworkTime)
        .toString()

    fun decodeClock(text: String): ClockState {
        val json = JSONObject(text)
        return ClockState(json.getLong("time"), json.getLong("elapsed"), json.getInt("boot"), json.getBoolean("network"))
    }

    fun encodeHistory(days: List<DayRecord>): String = JSONArray().apply {
        days.forEach { put(JSONObject().put("day", it.day).put("totalMs", it.totalMs).put("goal", it.goalMinutes)) }
    }.toString()

    fun decodeHistory(text: String): List<DayRecord> {
        val json = JSONArray(text)
        return List(json.length()) { i ->
            val day = json.getJSONObject(i)
            DayRecord(day.getString("day"), day.getLong("totalMs"), day.getInt("goal"))
        }
    }

    private fun JSONArray.toStringSet(): Set<String> = List(length()) { getString(it) }.toSet()
}
