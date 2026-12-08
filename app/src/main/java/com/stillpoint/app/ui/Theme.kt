package com.stillpoint.app.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Pine and leaf greens, quiet enough that people's own app icons are the brightest thing on the page.
// A gray icon therefore stands out. `error` only ever means that time is running out or has run out,
// or that something went wrong.
private val Light = lightColorScheme(
    primary = Color(0xFF25633F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDE6C4),
    onPrimaryContainer = Color(0xFF123A22),
    background = Color(0xFFEFF3EC),
    onBackground = Color(0xFF17231B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17231B),
    surfaceVariant = Color(0xFFDFE7DB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFDFE7DB),
    onSurfaceVariant = Color(0xFF566459),
    outlineVariant = Color(0xFFDFE7DB),
    outline = Color(0xFF7C8A7E),
    error = Color(0xFFC2371B),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9BD3A4),
    onPrimary = Color(0xFF0E2E19),
    primaryContainer = Color(0xFF2A4C35),
    onPrimaryContainer = Color(0xFFD2EFCF),
    background = Color(0xFF101712),
    onBackground = Color(0xFFE6EEE5),
    surface = Color(0xFF1B251E),
    onSurface = Color(0xFFE6EEE5),
    surfaceVariant = Color(0xFF304035),
    surfaceContainer = Color(0xFF1B251E),
    surfaceContainerHigh = Color(0xFF1B251E),
    surfaceContainerHighest = Color(0xFF304035),
    onSurfaceVariant = Color(0xFFA1B0A4),
    outlineVariant = Color(0xFF304035),
    outline = Color(0xFF7C8A7E),
    error = Color(0xFFFF8A6B),
)

/** The one solid block of colour, behind today's total. */
class PanelColors(
    val background: Color,
    val content: Color,
    val muted: Color,
    val track: Color,
    val signal: Color,
)

private val PanelSignal = Color(0xFFFFA58A)
private val LightPanel = PanelColors(
    background = Color(0xFF25633F),
    content = Color(0xFFF3FAEF),
    muted = Color(0xFFCDE6C4),
    track = Color(0xFF397752),
    signal = PanelSignal,
)
private val DarkPanel = PanelColors(
    background = Color(0xFF234431),
    content = Color(0xFFD2EFCF),
    muted = Color(0xFFB4CDB5),
    track = Color(0xFF355A43),
    signal = PanelSignal,
)

@Composable
fun panelColors(): PanelColors = if (isSystemInDarkTheme()) DarkPanel else LightPanel

private fun appTypography(context: Context): Typography {
    fun family(typeface: android.graphics.Typeface) = FontFamily(Typeface(typeface))
    val display = family(Fonts.display(context))
    val title = family(Fonts.title(context))
    val text = family(Fonts.text(context))
    val label = family(Fonts.label(context))
    val base = TextStyle(fontSynthesis = FontSynthesis.None)
    return Typography(
        displayLarge = base.copy(fontFamily = display, fontSize = 48.sp, lineHeight = 52.sp),
        headlineLarge = base.copy(fontFamily = display, fontSize = 34.sp, lineHeight = 40.sp),
        titleMedium = base.copy(fontFamily = title, fontSize = 20.sp, lineHeight = 26.sp),
        bodyLarge = base.copy(fontFamily = text, fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = base.copy(
            fontFamily = text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontFeatureSettings = "tnum",
        ),
        labelLarge = base.copy(fontFamily = label, fontSize = 14.sp, lineHeight = 20.sp),
        labelSmall = base.copy(
            fontFamily = label,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
    )
}

@Composable
fun StillpointTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val typography = remember { appTypography(context) }
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = typography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
    ) {
        // Without a Surface, text falls back to black, which is unreadable in dark mode.
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}
