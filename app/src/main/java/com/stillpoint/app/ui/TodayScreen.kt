package com.stillpoint.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.AppWeek
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.DayRecord
import com.stillpoint.app.core.LimitEngine
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatResetTime
import com.stillpoint.app.core.formatUsage
import com.stillpoint.app.data.Apps
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val DateLine = DateTimeFormatter.ofPattern("EEE d MMMM")
private const val MAX_RINGS = 3
private const val DAYS_SHOWN = 7
private const val SHORT_USE_MS = 60_000L

/** An app or a group with a limit. A group has no app of its own to edit. */
private data class LimitLine(
    val key: String,
    val label: String,
    val usedMs: Long,
    val minutes: Int,
    val app: InstalledApp?,
    val members: List<InstalledApp>,
) {
    val fraction: Float get() = usedMs / (minutes * 60_000f)
}

@Composable
fun TodayScreen(
    apps: List<InstalledApp>?,
    /** Used today but not in the app drawer, so they have no limit to set. */
    unlisted: List<InstalledApp>,
    config: Config,
    usage: Map<String, Long>,
    history: List<DayRecord>,
    onOpenSettings: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenGroups: () -> Unit,
) {
    var editing by remember { mutableStateOf<InstalledApp?>(null) }
    var settingGoal by remember { mutableStateOf(false) }
    var showShortUses by rememberSaveable { mutableStateOf(false) }
    val lastDays = history.takeLast(DAYS_SHOWN).reversed()
    val loaded = apps.orEmpty()
    val byPackage = remember(loaded) { loaded.associateBy { it.pkg } }
    val appLines = config.appLimits.mapNotNull { (pkg, minutes) ->
        byPackage[pkg]?.let { LimitLine("app:$pkg", it.label, usage[pkg] ?: 0L, minutes, it, emptyList()) }
    }
    val groupLines = config.groups.map { group ->
        LimitLine(
            "group:${group.id}",
            group.name,
            LimitEngine.groupUsageMs(group, usage),
            group.minutes,
            null,
            group.packages.mapNotNull { byPackage[it] }.sortedBy { it.label.lowercase() },
        )
    }
    // Closest to running out first, which is also the order of the rings.
    val lines = (appLines + groupLines).sortedWith(compareBy({ -it.fraction }, { it.label.lowercase() }))
    val named = byPackage.keys + unlisted.map { it.pkg }
    val shownUsage = usage + (Apps.OTHER to usage.filterKeys { it !in named }.values.sum())
    val otherUses = (loaded + unlisted.filter { it.pkg !in byPackage })
        .filter { it.pkg !in config.appLimits && (shownUsage[it.pkg] ?: 0L) > 0L }
        .sortedByDescending { shownUsage[it.pkg] ?: 0L }
    // Dozens of apps opened for a moment would bury the ones that took the day.
    val shortUses = otherUses.count { (shownUsage[it.pkg] ?: 0L) < SHORT_USE_MS }
    val folded = shortUses > 1 && shortUses < otherUses.size
    val others = if (folded && !showShortUses) otherUses.dropLast(shortUses) else otherUses
    // The app for fun that takes the most time, for someone without any limit yet.
    val suggested = remember(loaded, history, config) {
        if (!config.suggestLimit || config.appLimits.isNotEmpty() || config.groups.isNotEmpty()) return@remember null
        loaded.filter { it.leisure }
            .mapNotNull { app -> AppWeek.averageMs(history, app.pkg)?.let { app to it } }
            .maxByOrNull { it.second }
            ?.takeIf { AppWeek.suggestedLimit(it.second) != null }
    }
    val longestUse = otherUses.firstOrNull()?.let { shownUsage[it.pkg] } ?: 0L

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Today", onSettings = onOpenSettings) }
        item { DayPanel(usage.values.sum(), lines.take(MAX_RINGS), formatResetTime(config.resetMinute)) }
        item { GoalCard(config, history, usage.values.sum(), onClick = { settingGoal = true }) }
        if (suggested != null) item { FirstLimitCard(suggested.first, suggested.second, onClick = { editing = suggested.first }) }
        if (apps == null) {
            item { Muted("Loading your apps", Modifier.padding(PageGutter)) }
        }
        if (lines.isNotEmpty()) {
            item { SectionLabel("Your limits") }
            itemsIndexed(lines, key = { _, line -> line.key }) { index, line ->
                LimitRow(
                    line,
                    config,
                    usage,
                    Modifier.listRow(index, lines.size) {
                        if (line.app != null) editing = line.app else onOpenGroups()
                    },
                )
            }
        }
        if (others.isNotEmpty()) {
            item { SectionLabel(if (lines.isEmpty()) "Used today" else "Also used today") }
            itemsIndexed(others, key = { _, app -> "other:${app.pkg}" }) { index, app ->
                AppRow(
                    app,
                    subtitle = if (LimitEngine.isUsedUp(app.pkg, config, usage)) "Its group is out of time" else null,
                    Modifier.listRow(index, others.size, if (app.pkg in byPackage) ({ editing = app }) else null),
                    grayIcon = LimitEngine.isUsedUp(app.pkg, config, usage),
                    share = (shownUsage[app.pkg] ?: 0L).toFloat() / longestUse,
                ) { Muted(formatUsage(shownUsage[app.pkg] ?: 0L)) }
            }
            if (folded) {
                item {
                    TextAction(
                        if (showShortUses) "Hide apps under a minute" else "Show $shortUses more, each under a minute",
                        { showShortUses = !showShortUses },
                        Modifier.padding(horizontal = PageGutter),
                    )
                }
            }
        }
        if (apps != null) {
            item {
                TextAction(
                    if (lines.isEmpty()) "Choose apps to limit" else "See all apps",
                    onOpenApps,
                    Modifier.padding(horizontal = PageGutter, vertical = 8.dp),
                )
            }
        }
        if (lastDays.isNotEmpty()) {
            item { SectionLabel("Earlier days") }
            itemsIndexed(lastDays, key = { _, it -> "day:${it.day}" }) { index, record ->
                DayRow(record, Modifier.listRow(index, lastDays.size))
            }
        }
    }

    if (settingGoal) GoalSheet(config, onDone = { settingGoal = false })
    editing?.let { app -> EditLimit(app, config, usage, onDone = { editing = null }) }
}

/** Offers a first limit. Goes away for good once told to, or once there is one. */
@Composable
private fun FirstLimitCard(app: InstalledApp, averageMs: Long, onClick: () -> Unit) {
    val limit = AppWeek.suggestedLimit(averageMs) ?: return
    LinkCard(
        "${app.label} takes ${formatUsage(averageMs)} a day",
        "Set a daily limit? ${formatMinutes(limit)} would be a good start.",
        onClick,
    )
    TextAction(
        "Don't suggest limits",
        { Store.updateConfig { it.copy(suggestLimit = false) } },
        Modifier.padding(horizontal = PageGutter),
    )
}

/**
 * Today's total, next to a ring for each of the limits closest to running out. The rings spread from
 * a still point in the middle, and each fills as its time is used.
 */
@Composable
private fun DayPanel(totalMs: Long, lines: List<LimitLine>, resetLabel: String) {
    val panel = panelColors()
    // The rings fill once when the page opens. Android's own animation setting can switch this off.
    val filled = remember { Animatable(0f) }
    LaunchedEffect(Unit) { filled.animateTo(1f, tween(durationMillis = 700, easing = FastOutSlowInEasing)) }
    Row(
        Modifier
            .padding(horizontal = PageMargin)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(panel.background)
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(LocalDate.now().format(DateLine), style = MaterialTheme.typography.bodyMedium, color = panel.muted)
            FittingText(
                formatUsage(totalMs),
                style = MaterialTheme.typography.displayLarge,
                color = panel.content,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            val closest = lines.firstOrNull()
            Text(
                when {
                    closest == null -> "in apps. No limits set yet"
                    closest.fraction >= 1f -> "in apps. ${closest.label} is done until $resetLabel"
                    else -> {
                        val left = closest.minutes * 60_000L - closest.usedMs
                        "in apps. ${closest.label} has ${formatUsage(left)} left"
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = panel.muted,
            )
        }
        Canvas(Modifier.size(108.dp)) {
            val stroke = 9.dp.toPx()
            val step = 15.dp.toPx()
            drawCircle(panel.content, radius = 6.dp.toPx())
            repeat(MAX_RINGS) { ring ->
                val radius = (size.minDimension - stroke) / 2 - ring * step
                drawCircle(panel.track, radius, style = Stroke(stroke))
                val line = lines.getOrNull(ring) ?: return@repeat
                if (line.usedMs > 0) {
                    drawArc(
                        color = if (isRunningOut(line.usedMs, line.minutes)) panel.signal else panel.content,
                        startAngle = -90f,
                        sweepAngle = 360f * line.fraction.coerceIn(0f, 1f) * filled.value,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

@Composable
private fun LimitRow(line: LimitLine, config: Config, usage: Map<String, Long>, modifier: Modifier) {
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (line.app != null) {
            AppIcon(line.app.icon, gray = LimitEngine.isUsedUp(line.app.pkg, config, usage))
        } else {
            GroupIcon(line.members) { LimitEngine.isUsedUp(it.pkg, config, usage) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    line.label,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LimitText(line.usedMs, line.minutes)
            }
            UsageBar(line.usedMs, line.minutes)
        }
    }
}
