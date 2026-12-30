package com.stillpoint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.Focus
import com.stillpoint.app.core.FocusEngine
import com.stillpoint.app.core.FocusSchedule
import com.stillpoint.app.core.appsOf
import com.stillpoint.app.core.formatClock
import com.stillpoint.app.core.formatCountdown
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.core.withFocusAppToggled
import com.stillpoint.app.core.withFocusEnded
import com.stillpoint.app.core.withFocusStarted
import com.stillpoint.app.core.withSchedule
import com.stillpoint.app.core.withScheduleAppToggled
import com.stillpoint.app.core.withUsualScheduleApps
import com.stillpoint.app.core.withoutSchedule
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.math.roundToInt

private val Lengths = listOf(15, 30, 60, 120)
private val DayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val Weekdays = (1..5).toSet()
private val EveryDay = (1..7).toSet()
private const val TIME_STEP = 15
private const val LAST_TIME = 24 * 60 - TIME_STEP

/** Starting points for a new schedule. */
private val Suggestions = listOf(
    FocusSchedule("", "Morning", 7 * 60, 9 * 60, EveryDay),
    FocusSchedule("", "Work", 9 * 60, 17 * 60, Weekdays),
    FocusSchedule("", "Before bed", 22 * 60, 6 * 60, EveryDay),
)

private fun count(apps: Set<String>) = "${apps.size} ${if (apps.size == 1) "app" else "apps"}"

private fun dayText(days: Set<Int>): String = when (days) {
    EveryDay -> "Every day"
    Weekdays -> "Weekdays"
    else -> days.sorted().joinToString(", ") { DayNames[it - 1] }
}

private fun timeText(minute: Int) = formatResetTime(minute).replaceFirstChar { it.uppercase() }

@Composable
fun FocusScreen(
    config: Config,
    onOpenSettings: () -> Unit,
    onOpenFocusApps: () -> Unit,
    onOpenPauseApps: () -> Unit,
    onOpenScheduleApps: (id: String) -> Unit,
) {
    var ending by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FocusSchedule?>(null) }
    val now by produceState(Store.now()) {
        while (true) {
            value = Store.now()
            delay(1_000)
        }
    }
    val focus = FocusEngine.current(config, now)

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Focus", onSettings = onOpenSettings) }
        item {
            if (focus != null) {
                RunningCard(focus, now, onEnd = { ending = true })
            } else {
                StartCard(config, onChooseApps = onOpenFocusApps)
            }
        }
        item {
            LinkCard(
                title = "Apps to block",
                body = if (config.focusApps.isEmpty()) {
                    "Choose which apps stay closed while you focus."
                } else {
                    "${count(config.focusApps)} ${if (config.focusApps.size == 1) "stays" else "stay"} closed while you focus."
                },
                onClick = onOpenFocusApps,
            )
        }
        item {
            LinkCard(
                title = "Ask before opening",
                body = if (config.pauseApps.isEmpty()) {
                    "Makes you wait a moment, then choose how long to open an app for."
                } else {
                    "${count(config.pauseApps)} ${if (config.pauseApps.size == 1) "makes" else "make"} you wait a moment, then choose how long."
                },
                onClick = onOpenPauseApps,
            )
        }
        item { SectionLabel("Schedules") }
        itemsIndexed(config.focusSchedules, key = { _, it -> it.id }) { index, schedule ->
            val until = FocusEngine.runningUntil(schedule, now).takeIf { config.appsOf(schedule).isNotEmpty() }
            Row(
                Modifier
                    .listRow(index, config.focusSchedules.size, if (until == null) ({ editing = schedule }) else null)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(schedule.name, style = MaterialTheme.typography.bodyLarge)
                    Muted("${timeText(schedule.startMinute)} to ${timeText(schedule.endMinute)}. ${dayText(schedule.days)}")
                    when {
                        schedule.apps.isNotEmpty() -> Muted("Blocks ${count(schedule.apps)} of its own")
                        config.focusApps.isEmpty() -> Muted("Blocks nothing until you choose apps")
                    }
                }
                if (until != null) Muted("On now")
            }
        }
        item {
            Column(Modifier.padding(horizontal = PageGutter)) {
                if (config.focusSchedules.isEmpty()) Muted("Focus can start by itself, such as at work or before bed.")
                TextAction("Add a schedule", { editing = Suggestions.first() })
            }
        }
    }

    // It can end by itself while the puzzle is open.
    if (ending && focus != null && !focus.strict) {
        PuzzleDialog(
            title = "End focus early?",
            keepLabel = "Keep going",
            onSolved = {
                Store.updateConfig { it.withFocusEnded(Store.now()) }
                ending = false
            },
            onDismiss = { ending = false },
        )
    }
    editing?.let { schedule ->
        ScheduleSheet(
            schedule,
            appsText = when {
                schedule.apps.isNotEmpty() -> "Blocks ${count(schedule.apps)} of its own."
                config.focusApps.isEmpty() -> "Blocks nothing until you choose apps."
                else -> "Blocks your usual ${count(config.focusApps)}."
            },
            onOpenApps = { onOpenScheduleApps(schedule.id) },
            onDone = { editing = null },
        )
    }
}

@Composable
private fun RunningCard(focus: Focus, now: Long, onEnd: () -> Unit) {
    val panel = panelColors()
    Column(
        Modifier
            .padding(horizontal = PageMargin, vertical = 5.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(panel.background)
            .padding(24.dp),
    ) {
        Text(focus.name, style = MaterialTheme.typography.bodyMedium, color = panel.muted)
        Text(
            formatCountdown(focus.until - now),
            style = MaterialTheme.typography.displayLarge,
            color = panel.content,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Text(
            "left, until ${formatClock(focus.until)}." + if (focus.strict) " No ending early." else "",
            style = MaterialTheme.typography.bodyMedium,
            color = panel.muted,
        )
        if (!focus.strict) {
            Text(
                "End early",
                style = MaterialTheme.typography.labelLarge,
                color = panel.content,
                modifier = Modifier.padding(top = 8.dp).clickable(onClick = onEnd).padding(vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun StartCard(config: Config, onChooseApps: () -> Unit) {
    var minutes by remember { mutableIntStateOf(30) }
    var strict by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val start = {
        Store.updateConfig { it.withFocusStarted(minutes, strict, Store.now()) }
        confirming = false
    }
    Column(Modifier.card().fillMaxWidth().padding(20.dp)) {
        Text("Start a focus session", style = MaterialTheme.typography.titleMedium)
        Muted("Your chosen apps stay closed until it ends.", Modifier.padding(top = 4.dp, bottom = 16.dp))
        ChoiceRow(Lengths, minutes, ::formatMinutes) { minutes = it }
        Row(
            Modifier
                .padding(vertical = 12.dp)
                .toggleable(strict, role = Role.Switch, onValueChange = { strict = it })
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text("No way out", style = MaterialTheme.typography.bodyLarge)
                Muted(if (strict) "Can't be ended early, even with a puzzle." else "Ending early takes a puzzle.")
            }
            Switch(checked = strict, onCheckedChange = null)
        }
        if (config.focusApps.isEmpty()) {
            InkButton("Choose apps to block", onChooseApps)
        } else {
            InkButton("Focus for ${formatMinutes(minutes)}", { if (strict) confirming = true else start() })
        }
    }
    if (confirming) {
        Popup({ confirming = false }) {
            Text("No way out for ${formatMinutes(minutes)}?", style = MaterialTheme.typography.titleMedium)
            Muted(
                "${count(config.focusApps)} will stay closed until ${formatClock(Store.now() + minutes * 60_000L)}. Restarting the phone won't end it. Calls and every other app keep working.",
                Modifier.padding(top = 12.dp, bottom = 20.dp),
            )
            InkButton("Start", start)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                TextAction("Cancel", { confirming = false })
            }
        }
    }
}

@Composable
private fun ScheduleSheet(schedule: FocusSchedule, appsText: String, onOpenApps: () -> Unit, onDone: () -> Unit) {
    var draft by remember { mutableStateOf(schedule) }
    val isNew = schedule.id.isEmpty()
    BottomSheet(onDone) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(if (isNew) "New schedule" else "Edit schedule", style = MaterialTheme.typography.titleMedium)
            if (isNew) {
                Box(Modifier.padding(top = 16.dp)) {
                    ChoiceRow(Suggestions.indices.toList(), Suggestions.indexOf(draft), { Suggestions[it].name }) {
                        draft = Suggestions[it]
                    }
                }
            }
            LineField(draft.name, { draft = draft.copy(name = it) }, "Name", Modifier.padding(vertical = 16.dp))
            TimeSlider("Starts", draft.startMinute) { draft = draft.copy(startMinute = it) }
            TimeSlider(
                if (draft.endMinute < draft.startMinute) "Ends the next day" else "Ends",
                draft.endMinute,
            ) { draft = draft.copy(endMinute = it) }
            DayRow(draft.days) { draft = draft.copy(days = it) }
            if (isNew) {
                Muted("Once saved, it can have its own apps to block.", Modifier.padding(top = 16.dp))
            } else {
                Muted(appsText, Modifier.padding(top = 16.dp))
                TextAction("Choose its apps", onOpenApps)
            }
            InkButton(
                text = when {
                    draft.name.isBlank() -> "Name this schedule"
                    draft.days.isEmpty() -> "Choose at least one day"
                    draft.startMinute == draft.endMinute -> "Choose a different end"
                    else -> "Save"
                },
                onClick = {
                    val saved = draft.copy(id = draft.id.ifEmpty { UUID.randomUUID().toString() }, name = draft.name.trim())
                    Store.updateConfig { it.withSchedule(saved, Store.now()) }
                    onDone()
                },
                modifier = Modifier.padding(top = 20.dp),
                enabled = draft.isValid,
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = if (isNew) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                TextAction("Cancel", onDone)
                if (!isNew) {
                    TextAction("Delete schedule", {
                        Store.updateConfig { it.withoutSchedule(schedule.id, Store.now()) }
                        onDone()
                    })
                }
            }
        }
    }
}

@Composable
private fun TimeSlider(label: String, minute: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Muted(label, Modifier.weight(1f))
        Text(timeText(minute), style = MaterialTheme.typography.titleMedium)
    }
    Slider(
        value = minute.toFloat(),
        onValueChange = { onChange((it / TIME_STEP).roundToInt() * TIME_STEP) },
        valueRange = 0f..LAST_TIME.toFloat(),
        steps = LAST_TIME / TIME_STEP - 1,
        colors = sliderColors(),
    )
}

@Composable
private fun DayRow(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DayNames.forEachIndexed { index, name ->
            val day = index + 1
            val on = day in days
            Box(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (on) colors.primary else colors.surfaceVariant)
                    .toggleable(on, role = Role.Checkbox, onValueChange = { onChange(if (on) days - day else days + day) })
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (on) colors.onPrimary else colors.onBackground,
                )
            }
        }
    }
}

/** Which apps stay closed during focus. */
@Composable
fun FocusAppsScreen(apps: List<InstalledApp>?, config: Config, onBack: () -> Unit) {
    val focusing = FocusEngine.current(config, Store.now()) != null
    AppPicker(
        title = "Apps to block",
        intro = if (focusing) {
            "Focus is on, so you can add apps but not take any away."
        } else {
            "These stay closed during focus sessions. Every other app keeps working."
        },
        apps = apps,
        selected = config.focusApps,
        onToggle = { app -> Store.updateConfig { it.withFocusAppToggled(app.pkg, Store.now()) } },
        onBack = onBack,
    )
}

/** Which apps the schedule [id] keeps closed, if not the usual ones. */
@Composable
fun ScheduleAppsScreen(id: String, apps: List<InstalledApp>?, config: Config, onBack: () -> Unit) {
    val schedule = config.focusSchedules.firstOrNull { it.id == id }
    if (schedule == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val running = FocusEngine.runningUntil(schedule, Store.now()) != null
    AppPicker(
        title = "Apps for ${schedule.name}",
        intro = when {
            running -> "It's on now, so you can add apps but not take any away."
            schedule.apps.isEmpty() -> "It blocks your usual focus apps. Change any to give it a list of its own."
            else -> "It has its own list, separate from your usual focus apps."
        },
        apps = apps,
        selected = config.appsOf(schedule),
        onToggle = { app -> Store.updateConfig { it.withScheduleAppToggled(id, app.pkg, Store.now()) } },
        onBack = onBack,
        action = if (schedule.apps.isEmpty() || running) {
            null
        } else {
            "Use your usual focus apps" to { Store.updateConfig { it.withUsualScheduleApps(id, Store.now()) } }
        },
    )
}

/** Which apps ask first. Taking one off the list takes a puzzle, as with grayscale. */
@Composable
fun PauseAppsScreen(apps: List<InstalledApp>?, config: Config, onBack: () -> Unit) {
    var removing by remember { mutableStateOf<InstalledApp?>(null) }
    AppPicker(
        title = "Ask before opening",
        intro = "Opening one of these takes a 10 second wait, and longer the more often you open it in a day. Then you choose for how long, and it asks again when that time is up.",
        apps = apps,
        selected = config.pauseApps,
        onToggle = { app ->
            if (app.pkg in config.pauseApps) {
                removing = app
            } else {
                Store.updateConfig { it.copy(pauseApps = it.pauseApps + app.pkg) }
            }
        },
        onBack = onBack,
    )
    removing?.let { app ->
        PuzzleDialog(
            title = "Open ${app.label} without asking?",
            keepLabel = "Keep asking",
            onSolved = {
                Store.updateConfig { it.copy(pauseApps = it.pauseApps - app.pkg) }
                removing = null
            },
            onDismiss = { removing = null },
        )
    }
}

@Composable
private fun AppPicker(
    title: String,
    intro: String,
    apps: List<InstalledApp>?,
    selected: Set<String>,
    onToggle: (InstalledApp) -> Unit,
    onBack: () -> Unit,
    /** Another way to change the whole list, and what it's called. */
    action: Pair<String, () -> Unit>? = null,
) {
    var query by remember { mutableStateOf("") }
    val loaded = apps.orEmpty()
    // Chosen apps first, in an order that doesn't jump around while tapping.
    val ordered = remember(loaded) { loaded.sortedBy { it.pkg !in selected } }
    val shown = ordered.matching(query)
    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader(title, onBack = onBack) }
        item { Muted(intro, Modifier.padding(horizontal = PageGutter)) }
        if (action != null) item { TextAction(action.first, action.second, Modifier.padding(horizontal = PageGutter)) }
        item {
            LineField(query, { query = it }, "Search apps", Modifier.padding(horizontal = PageMargin, vertical = 12.dp))
        }
        if (apps == null) {
            item { Muted("Loading your apps", Modifier.padding(PageGutter)) }
        } else if (shown.isEmpty()) {
            item { Muted("No app has that name.", Modifier.padding(PageGutter)) }
        }
        itemsIndexed(shown, key = { _, app -> app.pkg }) { index, app ->
            AppRow(app, subtitle = null, modifier = Modifier.listRow(index, shown.size) { onToggle(app) }) {
                Switch(checked = app.pkg in selected, onCheckedChange = null)
            }
        }
    }
}
