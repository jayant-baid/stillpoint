package com.stillpoint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stillpoint.app.core.AppWeek
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.core.formatUsage
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store

enum class LimitsView(val title: String) { Apps("Apps"), Groups("Groups") }

/** Every limit there is to set: one app at a time, or shared by a group. */
@Composable
fun LimitsScreen(
    view: LimitsView,
    onViewChange: (LimitsView) -> Unit,
    apps: List<InstalledApp>?,
    config: Config,
    usage: Map<String, Long>,
    editingGroup: Boolean,
    onEditingGroupChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (!editingGroup) {
            PageHeader("Limits", onSettings = onOpenSettings)
            ViewSwitch(view, onViewChange)
        }
        Box(Modifier.weight(1f)) {
            when (view) {
                LimitsView.Apps -> AppLimits(apps, config, usage)
                LimitsView.Groups -> GroupsScreen(apps, config, usage, onEditingGroupChange)
            }
        }
    }
}

@Composable
private fun ViewSwitch(selected: LimitsView, onSelect: (LimitsView) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(start = PageMargin, end = PageMargin, bottom = 12.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceVariant)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        LimitsView.entries.forEach { view ->
            val active = view == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (active) colors.surfaceContainer else Color.Transparent)
                    .selectable(active, role = Role.Tab, onClick = { onSelect(view) })
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    view.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onBackground else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AppLimits(apps: List<InstalledApp>?, config: Config, usage: Map<String, Long>) {
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<InstalledApp?>(null) }
    val shown = apps.orEmpty().matching(query)
    val (limited, unlimited) = shown.partition { it.pkg in config.appLimits }
    // Most used first. The sort is stable, so apps not used today stay in order of name.
    val others = unlimited.sortedByDescending { usage[it.pkg] ?: 0L }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            LineField(query, { query = it }, "Search apps", Modifier.padding(horizontal = PageMargin))
        }
        if (apps == null) {
            item { Muted("Loading your apps", Modifier.padding(PageGutter)) }
        } else if (shown.isEmpty()) {
            item { Muted("No app has that name.", Modifier.padding(PageGutter)) }
        }
        if (limited.isNotEmpty()) {
            item { SectionLabel("With a limit") }
            itemsIndexed(limited, key = { _, app -> app.pkg }) { index, app ->
                val limit = config.appLimits.getValue(app.pkg)
                val used = usage[app.pkg] ?: 0L
                Column(Modifier.listRow(index, limited.size) { editing = app }) {
                    AppRow(app, subtitle = null, grayIcon = LimitEngine.isUsedUp(app.pkg, config, usage)) {
                        LimitText(used, limit)
                    }
                    UsageBar(used, limit, Modifier.padding(start = 72.dp, end = 16.dp, bottom = 14.dp))
                }
            }
        }
        if (others.isNotEmpty()) {
            item { SectionLabel(if (limited.isEmpty()) "Tap an app to set a limit" else "No limit") }
            itemsIndexed(others, key = { _, app -> app.pkg }) { index, app ->
                val used = usage[app.pkg] ?: 0L
                AppRow(
                    app,
                    subtitle = if (LimitEngine.isUsedUp(app.pkg, config, usage)) "Its group is out of time" else null,
                    Modifier.listRow(index, others.size) { editing = app },
                    // Its group can be out of time even when the app has no limit of its own.
                    grayIcon = LimitEngine.isUsedUp(app.pkg, config, usage),
                ) {
                    if (used > 0) Muted(formatUsage(used))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    editing?.let { app -> EditLimit(app, config, usage, onDone = { editing = null }) }
}

/** The sheet for one app's limit, saving whatever is chosen. */
@Composable
fun EditLimit(app: InstalledApp, config: Config, usage: Map<String, Long>, onDone: () -> Unit) {
    // Waits for a puzzle when the limit has run out or is about to.
    var solving by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Checked again against the latest state: the limit can run out while the sheet is open.
    val save = { minutes: Int ->
        Store.updateConfig {
            if (LimitEngine.canSetAppLimit(app.pkg, minutes, it, Store.usageToday())) {
                it.copy(appLimits = it.appLimits + (app.pkg to minutes))
            } else {
                it
            }
        }
        onDone()
    }
    val remove = {
        Store.updateConfig { if (it.lockExhausted) it else it.copy(appLimits = it.appLimits - app.pkg) }
        onDone()
    }
    fun change(minutes: Int?) {
        val apply = { if (minutes == null) remove() else save(minutes) }
        if (LimitEngine.loosensSpent(app.pkg, minutes, config, Store.usageToday())) solving = apply else apply()
    }
    solving?.let {
        PuzzleDialog(
            title = "Give ${app.label} more time?",
            keepLabel = "Keep the limit",
            onSolved = it,
            onDismiss = onDone,
        )
        return
    }
    val history by Store.history.collectAsStateWithLifecycle()
    LimitSheet(
        app = app,
        week = AppWeek.of(history, app.pkg),
        averageMs = AppWeek.averageMs(history, app.pkg),
        current = config.appLimits[app.pkg],
        strict = config.lockExhausted && app.pkg in config.appLimits,
        canSave = { LimitEngine.canSetAppLimit(app.pkg, it, config, usage) },
        locked = LimitEngine.isAppLocked(app.pkg, config, usage),
        resetLabel = formatResetTime(config.resetMinute),
        onDismiss = onDone,
        onSave = { change(it) },
        onRemove = { change(null) },
    )
}

@Composable
private fun LimitSheet(
    app: InstalledApp,
    week: List<Pair<String, Long>>,
    averageMs: Long?,
    current: Int?,
    strict: Boolean,
    canSave: (Int) -> Boolean,
    locked: Boolean,
    resetLabel: String,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val suggested = averageMs?.let(AppWeek::suggestedLimit)
    var minutes by remember { mutableIntStateOf(current ?: suggested ?: 30) }
    BottomSheet(onDismiss) {
        Column {
            Text(app.label, style = MaterialTheme.typography.titleMedium)
            if (locked) {
                Text(
                    "Locked until $resetLabel",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Muted(
                    "This limit has run out, and the lock in Protect keeps it in place until limits reset.",
                    Modifier.padding(top = 4.dp, bottom = 20.dp),
                )
                InkButton("Close", onDismiss)
            } else {
                if (averageMs != null && averageMs > 0) {
                    Muted(
                        if (averageMs < 60_000L) "Under a minute a day lately" else "About ${formatUsage(averageMs)} a day lately",
                        Modifier.padding(top = 2.dp),
                    )
                    AppWeekChart(week, Modifier.padding(top = 12.dp, bottom = 16.dp))
                }
                Muted(
                    if (current == null && suggested != null) "Daily limit. ${formatMinutes(suggested)} would be less than usual." else "Daily limit",
                    Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
                LimitPicker(minutes, { minutes = it })
                if (strict) {
                    Muted(
                        "The lock is on, so this limit can only be made shorter. To raise or remove it, switch off the lock in Protect.",
                        Modifier.padding(top = 16.dp),
                    )
                }
                val allowed = canSave(minutes)
                InkButton(
                    if (allowed) "Save" else "Locked, can't be raised",
                    { onSave(minutes) },
                    Modifier.padding(top = 20.dp),
                    enabled = allowed,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (current != null && !strict) {
                        TextAction("Remove limit", onRemove)
                    } else {
                        TextAction("Cancel", onDismiss)
                    }
                }
            }
        }
    }
}
