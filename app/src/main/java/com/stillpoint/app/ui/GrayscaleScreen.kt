package com.stillpoint.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Config
import com.stillpoint.app.core.formatCountdown
import com.stillpoint.app.core.isGrayApp
import com.stillpoint.app.core.pausedUntil
import com.stillpoint.app.core.withGrayscale
import com.stillpoint.app.core.withGrayscalePaused
import com.stillpoint.app.core.withoutGrayscale
import com.stillpoint.app.data.InstalledApp
import com.stillpoint.app.data.Store
import kotlinx.coroutines.delay

@Composable
fun GrayscaleScreen(apps: List<InstalledApp>?, config: Config) {
    var query by remember { mutableStateOf("") }
    var solving by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf<InstalledApp?>(null) }
    // Keeps the countdowns on paused apps moving.
    val now by produceState(System.currentTimeMillis(), config.grayscalePauses) {
        value = System.currentTimeMillis()
        while (config.grayscalePauses.isNotEmpty()) {
            delay(1_000)
            value = System.currentTimeMillis()
        }
    }
    val loaded = apps.orEmpty()
    val ordered = remember(loaded) { loaded.sortedBy { it.pkg !in config.grayscaleApps } }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenTitle("Grayscale") }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        // Switching on is free. Switching off takes a puzzle.
                        if (config.grayscaleEnabled) {
                            solving = true
                        } else {
                            Store.updateConfig { it.copy(grayscaleEnabled = true) }
                        }
                    }
                    .padding(horizontal = PageGutter, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Use grayscale", style = MaterialTheme.typography.bodyLarge)
                    Muted(
                        if (config.grayscaleEnabled) {
                            val count = config.grayscaleApps.count { config.isGrayApp(it, now) }
                            "$count ${if (count == 1) "app opens" else "apps open"} without colour"
                        } else {
                            "Paused. Every app shows normal colours"
                        },
                    )
                }
                Switch(checked = config.grayscaleEnabled, onCheckedChange = null)
            }
        }
        item {
            LineField(
                query,
                { query = it },
                "Search apps",
                Modifier.padding(start = PageGutter, end = PageGutter, top = 8.dp),
            )
        }
        if (apps == null) {
            item { Muted("Loading your apps", Modifier.padding(PageGutter)) }
        }
        items(ordered.matching(query), key = { it.pkg }) { app ->
            val gray = config.isGrayApp(app.pkg, now)
            val pausedUntil = config.pausedUntil(app.pkg, now)
            // The icon previews the effect: it loses its colour when the app is switched on.
            AppRow(
                app = app,
                subtitle = pausedUntil?.let { "Paused. Gray again in ${formatCountdown(it - now)}" },
                colorfulIcon = !gray,
                modifier = Modifier.clickable {
                    if (gray) pausing = app else Store.updateConfig { it.withGrayscale(app.pkg) }
                },
            ) {
                Switch(checked = gray, onCheckedChange = null)
            }
            Hairline()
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
            onPause = { minutes ->
                Store.updateConfig { it.withGrayscalePaused(app.pkg, minutes, System.currentTimeMillis()) }
                pausing = null
            },
            onRemove = {
                Store.updateConfig { it.withoutGrayscale(app.pkg) }
                pausing = null
            },
            onDismiss = { pausing = null },
        )
    }
}
