package com.stillpoint.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.DayRecord
import com.stillpoint.app.core.History
import com.stillpoint.app.core.canSetGoal
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatUsage
import com.stillpoint.app.core.withGoal
import com.stillpoint.app.data.Store
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DEFAULT_GOAL = 180
private const val MAX_GOAL = 600
private const val GOAL_STEP = 15
private val GoalPresets = listOf(120, 180, 240, 300)
private val DayLine = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.ENGLISH)

/** Today against the goal, and how many days in a row it has been met. */
@Composable
internal fun GoalCard(config: Config, history: List<DayRecord>, totalMs: Long, onClick: () -> Unit) {
    val goal = config.dailyGoalMinutes
    if (goal == 0) {
        LinkCard("Set a daily goal", "The most time you want to spend in apps each day. Days that meet it build a streak.", onClick)
        return
    }
    val streak = History.streak(history, Store.today())
    val over = totalMs > goal * 60_000L
    Column(Modifier.card(onClick).fillMaxWidth().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Daily goal", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            LimitText(totalMs, goal)
        }
        UsageBar(totalMs, goal, Modifier.padding(vertical = 12.dp))
        Muted(
            when {
                over && streak > 0 -> "Over today's goal, so your streak of $streak ends tonight."
                over -> "Over today's goal. Tomorrow is a new start."
                streak > 0 -> "$streak ${if (streak == 1) "day" else "days"} in a row. Stay under today to make it ${streak + 1}."
                else -> "Stay under today to start a streak."
            },
        )
    }
}

/** One finished day. */
@Composable
internal fun DayRow(record: DayRecord, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                LocalDate.parse(record.day).format(DayLine),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Muted(formatUsage(record.totalMs))
        }
        if (record.goalMinutes > 0) {
            Muted(if (record.metGoal) "Met the ${formatMinutes(record.goalMinutes)} goal" else "Over the ${formatMinutes(record.goalMinutes)} goal")
        }
    }
}

@Composable
internal fun GoalSheet(config: Config, onDone: () -> Unit) {
    val current = config.dailyGoalMinutes
    var minutes by remember { mutableIntStateOf(if (current == 0) DEFAULT_GOAL else current) }
    val allowed = config.canSetGoal(minutes)
    val save = { goal: Int ->
        Store.updateConfig { it.withGoal(goal, Store.today()) }
        onDone()
    }
    BottomSheet(onDone) {
        Text("Daily goal", style = MaterialTheme.typography.titleMedium)
        Muted("Time in all apps together. Going over doesn't block anything, but it ends your streak.", Modifier.padding(top = 2.dp, bottom = 8.dp))
        LimitPicker(minutes, { minutes = it }, max = MAX_GOAL, min = GOAL_STEP, step = GOAL_STEP, presets = GoalPresets)
        InkButton(
            if (allowed) "Save" else "Locked, can't be raised",
            { save(minutes) },
            Modifier.padding(top = 20.dp),
            enabled = allowed,
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            if (current != 0 && config.canSetGoal(0)) {
                TextAction("Remove goal", { save(0) })
            } else {
                TextAction("Cancel", onDone)
            }
        }
    }
}
