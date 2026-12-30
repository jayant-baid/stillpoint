package com.stillpoint.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.stillpoint.app.core.formatUsage
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val BarHeight = 48.dp

/** A bar for each of an app's last days, against the longest of them. */
@Composable
internal fun AppWeekChart(week: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val longest = week.maxOf { it.second }.coerceAtLeast(1L)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        week.forEach { (day, ms) ->
            val date = LocalDate.parse(day)
            Column(
                Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = "${date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, ${formatUsage(ms)}"
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        // Never quite nothing, so that an unused day is still a day.
                        .height(BarHeight * (ms.toFloat() / longest).coerceAtLeast(0.04f))
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(if (ms > 0) colors.primary.copy(alpha = 0.7f) else colors.surfaceVariant),
                )
                Text(
                    date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.ENGLISH),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
