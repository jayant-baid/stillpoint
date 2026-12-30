package com.stillpoint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.Config
import com.stillpoint.app.data.Store

/** Switches the warning before a limit runs out. */
@Composable
internal fun WarningSwitch(config: Config) {
    SwitchCard(
        title = "Warn before time runs out",
        body = "A short note at the top of the screen 5 minutes before a limit runs out, without a sound. " +
            "For limits of 10 minutes or less, 1 minute before.",
        checked = config.warnBeforeLimit,
        onToggle = { Store.updateConfig { it.copy(warnBeforeLimit = !it.warnBeforeLimit) } },
    )
}

/** The warning itself, over whatever is open. A tap puts it away. */
@Composable
internal fun WarningNote(title: String, body: String, onDismiss: () -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClickLabel = "Dismiss", onClick = onDismiss)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .widthIn(max = 420.dp)
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}
