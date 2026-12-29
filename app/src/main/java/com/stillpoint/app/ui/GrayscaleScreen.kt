package com.stillpoint.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.formatCountdown
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.isGrayApp
import com.stillpoint.app.core.isPauseFree
import com.stillpoint.app.core.pausedUntil
import com.stillpoint.app.core.withGrayscale
import com.stillpoint.app.core.withoutGrayscale
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import kotlinx.coroutines.delay

@Composable
fun GrayscaleScreen(
    apps: List<InstalledApp>?,
    config: Config,
    needsAccess: Boolean,
    onOpenAccess: () -> Unit,
    onBack: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var solving by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf<InstalledApp?>(null) }
    // A pause that is long, or not among the day's first few, and for how many minutes.
    var earning by remember { mutableStateOf<Pair<InstalledApp, Int>?>(null) }
    // Taking an app off the list for good costs the same puzzle as switching grayscale off.
    var removing by remember { mutableStateOf<InstalledApp?>(null) }
    // Keeps the countdowns on paused apps moving.
    val now by produceState(Store.now(), config.grayscalePauses) {
        value = Store.now()
        while (config.grayscalePauses.isNotEmpty()) {
            delay(1_000)
            value = Store.now()
        }
    }
    val loaded = apps.orEmpty()
    val ordered = remember(loaded) { loaded.sortedBy { it.pkg !in config.grayscaleApps } }
    val shown = ordered.matching(query)

    LazyColumn(Modifier.fillMaxSize()) {
        item { PageHeader("Grayscale", onBack = onBack) }
        if (needsAccess) {
            item { LinkCard("Allow grayscale", "Apps stay in colour until you do. $GRAYSCALE_ACCESS", onOpenAccess) }
        }
        item {
            val count = config.grayscaleApps.count { config.isGrayApp(it, now) }
            SwitchCard(
                title = "Use grayscale",
                body = if (config.grayscaleEnabled) {
                    "$count ${if (count == 1) "app opens" else "apps open"} without colour"
                } else {
                    "Paused. Every app shows normal colours"
                },
                checked = config.grayscaleEnabled,
                onToggle = {
                    // Switching on is free. Switching off takes a puzzle.
                    if (config.grayscaleEnabled) {
                        solving = true
                    } else {
                        Store.updateConfig { it.copy(grayscaleEnabled = true) }
                    }
                },
            )
        }
        item {
            LineField(
                query,
                { query = it },
                "Search apps",
                Modifier.padding(horizontal = PageMargin, vertical = 8.dp),
            )
        }
        if (apps == null) {
            item { Muted("Loading your apps", Modifier.padding(PageGutter)) }
        } else if (shown.isEmpty()) {
            item { Muted("No app has that name.", Modifier.padding(PageGutter)) }
        }
        itemsIndexed(shown, key = { _, app -> app.pkg }) { index, app ->
            val gray = config.isGrayApp(app.pkg, now)
            val pausedUntil = config.pausedUntil(app.pkg, now)
            // The icon previews the effect: it loses its colour when the app is switched on.
            AppRow(
                app = app,
                subtitle = pausedUntil?.let { "Paused. Gray again in ${formatCountdown(it - now)}" },
                grayIcon = gray && config.grayscaleEnabled,
                modifier = Modifier.listRow(index, shown.size) {
                    if (gray) pausing = app else Store.updateConfig { it.withGrayscale(app.pkg) }
                },
            ) {
                Switch(checked = gray, onCheckedChange = null)
            }
        }
    }

    if (solving) {
        PuzzleDialog(
            title = "Turn off grayscale?",
            keepLabel = "Keep grayscale on",
            onSolved = {
                Store.updateConfig { it.copy(grayscaleEnabled = false) }
                solving = false
            },
            onDismiss = { solving = false },
        )
    }
    pausing?.let { app ->
        PauseDialog(
            appLabel = app.label,
            pausesToday = Store.pausesToday(app.pkg),
            onPause = { minutes ->
                if (isPauseFree(minutes, Store.pausesToday(app.pkg))) {
                    Store.pauseGrayscale(app.pkg, minutes)
                } else {
                    earning = app to minutes
                }
                pausing = null
            },
            onRemove = {
                removing = app
                pausing = null
            },
            onDismiss = { pausing = null },
        )
    }
    earning?.let { (app, minutes) ->
        PuzzleDialog(
            title = "Show ${app.label} in colour for ${formatMinutes(minutes)}?",
            keepLabel = "Keep it gray",
            onSolved = {
                Store.pauseGrayscale(app.pkg, minutes)
                earning = null
            },
            onDismiss = { earning = null },
        )
    }
    removing?.let { app ->
        PuzzleDialog(
            title = "Show ${app.label} in colour for good?",
            keepLabel = "Keep it gray",
            onSolved = {
                Store.updateConfig { it.withoutGrayscale(app.pkg) }
                removing = null
            },
            onDismiss = { removing = null },
        )
    }
}
