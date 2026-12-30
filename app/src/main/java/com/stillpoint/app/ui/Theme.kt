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

// Deep and sky blues, quiet enough that people's own app icons are the brightest thing on the page.
// A gray icon therefore stands out. `error` only ever means that time is running out or has run out,
// or that something went wrong.
private val Light = lightColorScheme(
    primary = Color(0xFF245A96),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9DFF7),
    onPrimaryContainer = Color(0xFF0F3157),
    background = Color(0xFFEDF2F8),
    onBackground = Color(0xFF152130),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF152130),
    surfaceVariant = Color(0xFFDAE4EF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFDAE4EF),
    onSurfaceVariant = Color(0xFF53616F),
    outlineVariant = Color(0xFFDAE4EF),
    outline = Color(0xFF7A8896),
    error = Color(0xFFC2371B),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7DB1EC),
    onPrimary = Color(0xFF051D38),
    primaryContainer = Color(0xFF1A3C64),
    onPrimaryContainer = Color(0xFFCFE3FA),
    background = Color(0xFF080F1A),
    onBackground = Color(0xFFE1EAF5),
    surface = Color(0xFF0F1C2E),
    onSurface = Color(0xFFE1EAF5),
    surfaceVariant = Color(0xFF1C3049),
    surfaceContainer = Color(0xFF0F1C2E),
    surfaceContainerHigh = Color(0xFF0F1C2E),
    surfaceContainerHighest = Color(0xFF1C3049),
    onSurfaceVariant = Color(0xFF94A8C0),
    outlineVariant = Color(0xFF1C3049),
    outline = Color(0xFF7A8896),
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
    background = Color(0xFF245A96),
    content = Color(0xFFF0F7FF),
    muted = Color(0xFFC9DFF7),
    track = Color(0xFF3A70AC),
    signal = PanelSignal,
)
private val DarkPanel = PanelColors(
    background = Color(0xFF14335E),
    content = Color(0xFFCFE3FA),
    muted = Color(0xFFA6C3E4),
    track = Color(0xFF28507F),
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
        displayLarge = base.copy(fontFamily = display, fontSize = 42.sp, lineHeight = 46.sp),
        headlineLarge = base.copy(fontFamily = display, fontSize = 28.sp, lineHeight = 34.sp),
        titleMedium = base.copy(fontFamily = title, fontSize = 18.sp, lineHeight = 24.sp),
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

/** Colours and text styles. [seeThrough] leaves out the page behind, for a small window over another app. */
@Composable
fun StillpointTheme(seeThrough: Boolean = false, content: @Composable () -> Unit) {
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
        Surface(color = if (seeThrough) Color.Transparent else MaterialTheme.colorScheme.background, content = content)
    }
}
