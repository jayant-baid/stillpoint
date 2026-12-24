package com.stillpoint.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.stillpoint.app.R
import com.stillpoint.app.core.formatMinutes
import com.stillpoint.app.core.formatUsage
import com.stillpoint.app.data.InstalledApp
import kotlin.math.roundToInt

const val MIN_LIMIT = 5
const val MAX_LIMIT = 240
private const val LIMIT_STEP = 5
private const val WARNING_FRACTION = 0.8f
private const val MIN_TEXT_SCALE = 0.4f
private val Presets = listOf(15, 30, 60, 120)

/** Where text starts on a page. */
val PageGutter = 20.dp

/** Where cards and lists start, a little outside the text. */
val PageMargin = 12.dp

private val GrayIcon = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** One line that shrinks until it fits, so a large font size never breaks a number in two. */
@Composable
fun FittingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    Text(
        text,
        modifier = modifier,
        style = style.copy(fontSize = style.fontSize * scale),
        color = color,
        maxLines = 1,
        softWrap = false,
        onTextLayout = { if (it.didOverflowWidth && scale > MIN_TEXT_SCALE) scale *= 0.92f },
    )
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The top of a page: settings on a main page, or Back on a page opened from one. */
@Composable
fun PageHeader(title: String, onSettings: (() -> Unit)? = null, onBack: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(start = if (onBack == null) PageGutter else 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Back") }
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
        if (onSettings != null) {
            IconButton(onSettings) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = PageGutter, end = PageGutter, top = 24.dp, bottom = 8.dp),
    )
}

/** Joins rows into one block: big corners at its ends, small ones between, and a thin gap. */
@Composable
fun Modifier.listRow(index: Int, count: Int, onClick: (() -> Unit)? = null): Modifier {
    val top = if (index == 0) 20.dp else 4.dp
    val bottom = if (index == count - 1) 20.dp else 4.dp
    return padding(horizontal = PageMargin, vertical = 1.dp)
        .clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
}

/** A card that stands alone. */
@Composable
fun Modifier.card(onClick: (() -> Unit)? = null): Modifier =
    padding(horizontal = PageMargin, vertical = 5.dp)
        .clip(MaterialTheme.shapes.large)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

/** A setting with a switch. Tapping anywhere on it asks to change it. */
@Composable
fun SwitchCard(
    title: String,
    body: String,
    checked: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .card()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = { onToggle() })
            .fillMaxWidth()
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(body, Modifier.padding(top = 4.dp))
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A setting that opens something else. */
@Composable
internal fun LinkCard(title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier
            .card(onClick)
            .fillMaxWidth()
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(body, Modifier.padding(top = 4.dp))
        }
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** How far through a fixed number of steps someone is. */
@Composable
fun StepBar(done: Int, total: Int, label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { step ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(if (step < done) colors.primary else colors.surfaceVariant),
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Whether this much of a limit is enough to bring out the signal colour. */
fun isRunningOut(usedMs: Long, limitMinutes: Int): Boolean =
    usedMs >= limitMinutes * 60_000f * WARNING_FRACTION

/** How much of a limit is used. The signal colour appears only when time is nearly gone. */
@Composable
fun UsageBar(usedMs: Long, limitMinutes: Int, modifier: Modifier = Modifier) {
    val fraction = (usedMs.toFloat() / (limitMinutes * 60_000f)).coerceIn(0f, 1f)
    val colors = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.surfaceVariant)) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(CircleShape)
                .background(if (isRunningOut(usedMs, limitMinutes)) colors.error else colors.primary),
        )
    }
}

/** Time used out of a limit, such as "12m / 30m". */
@Composable
fun LimitText(usedMs: Long, limitMinutes: Int) {
    val colors = MaterialTheme.colorScheme
    Text(
        "${formatUsage(usedMs)} / ${formatMinutes(limitMinutes)}",
        style = MaterialTheme.typography.bodyMedium,
        color = if (isRunningOut(usedMs, limitMinutes)) colors.error else colors.onSurfaceVariant,
    )
}

/** An app's icon in its own colours, or [gray] when the app is out of time or opens in grayscale. */
@Composable
fun AppIcon(icon: ImageBitmap, modifier: Modifier = Modifier, gray: Boolean = false) {
    Image(
        icon,
        contentDescription = null,
        modifier = modifier.size(40.dp),
        colorFilter = if (gray) GrayIcon else null,
        alpha = if (gray) 0.6f else 1f,
    )
}

/** Up to four of a group's apps, in the space of one icon. */
@Composable
fun GroupIcon(apps: List<InstalledApp>, isGray: (InstalledApp) -> Boolean) {
    Column(
        Modifier.size(40.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        apps.take(4).chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach { AppIcon(it.icon, Modifier.size(18.dp), gray = isGray(it)) }
            }
        }
    }
}

@Composable
fun AppRow(
    app: InstalledApp,
    subtitle: String?,
    modifier: Modifier = Modifier,
    grayIcon: Boolean = false,
    /** How much of the longest-used app's time this one had, drawn as a bar under its name. */
    share: Float? = null,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(app.icon, gray = grayIcon)
        Column(Modifier.weight(1f)) {
            Text(
                app.label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) Muted(subtitle)
            if (share != null) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth(share.coerceIn(0.02f, 1f))
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                )
            }
        }
        trailing()
    }
}

/** A soft, filled text field. */
@Composable
fun LineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        cursorBrush = SolidColor(colors.primary),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .background(colors.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Muted(placeholder)
                inner()
            }
        },
    )
}

/** The main action on a page: solid colour, full width. */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(if (enabled) colors.primary else colors.surfaceVariant)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.onPrimary else colors.onSurfaceVariant,
        )
    }
}

/** A plain text action, for everything that isn't the main action on the page. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 14.dp),
    )
}

/** A row of equal-width choices, with the selected one in solid colour. */
@Composable
fun ChoiceRow(choices: List<Int>, selected: Int?, label: (Int) -> String, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { choice ->
            val active = choice == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.small)
                    .background(if (active) colors.primary else colors.surfaceVariant)
                    .clickable { onSelect(choice) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(choice),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onPrimary else colors.onBackground,
                )
            }
        }
    }
}

/** A pop-up. It never closes from a stray tap outside, only from Back or its own buttons. */
@Composable
fun Popup(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                content = content,
            )
        }
    }
}

@Composable
fun sliderColors() = SliderDefaults.colors(
    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
)

/** A panel that slides up from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp), content = content)
    }
}

@Composable
fun LimitPicker(
    minutes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = MIN_LIMIT,
    max: Int = MAX_LIMIT,
    step: Int = LIMIT_STEP,
    presets: List<Int> = Presets,
) {
    Column(modifier) {
        Text(formatMinutes(minutes), style = MaterialTheme.typography.displayLarge)
        Slider(
            value = minutes.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min) / step - 1,
            colors = sliderColors(),
        )
        ChoiceRow(presets, minutes, ::formatMinutes, onChange)
    }
}

fun List<InstalledApp>.matching(query: String): List<InstalledApp> =
    if (query.isBlank()) this else filter { it.label.contains(query.trim(), ignoreCase = true) }
