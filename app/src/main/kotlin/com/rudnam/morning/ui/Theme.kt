package com.rudnam.morning.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Pre-dawn: a dark, blue-black ground, one warm accent taken from the sunrise in the icon.
 * Dark only: it's used at 5:00.
 */
object Palette {
    val Ground = Color(0xFF0B1013)
    val Card = Color(0xFF172126)
    val CardHigh = Color(0xFF1F2B31)
    val Line = Color(0xFF24323A)
    val Ink = Color(0xFFE8EEF0)
    val Dim = Color(0xFF8FA2AB)
    val Faint = Color(0xFF5E717A)
    val Accent = Color(0xFFFF9473)
    val OnAccent = Color(0xFF1B0D08)
    val Done = Color(0xFF9CC9B4)
    val Sky = Color(0xFF142C66)
    val Sun = Color(0xFFFFE48A)
}

/** One motion vocabulary: quick, eased, never in the way. */
object Motion {
    /** Material's emphasized-decelerate curve: things arrive fast and settle. */
    val Settle = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    fun <T> enter(ms: Int = 320): FiniteAnimationSpec<T> = tween(ms, easing = Settle)
    fun <T> exit(ms: Int = 160): FiniteAnimationSpec<T> = tween(ms)
    val slide: FiniteAnimationSpec<IntOffset> = tween(320, easing = Settle)
    fun <T> soft(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 380f)
}

private val Scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    secondary = Palette.Ink,
    background = Palette.Ground,
    onBackground = Palette.Ink,
    surface = Palette.Ground,
    onSurface = Palette.Ink,
    surfaceContainerLowest = Palette.Ground,
    surfaceContainerLow = Palette.Card,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.CardHigh,
    surfaceContainerHighest = Palette.CardHigh,
    surfaceVariant = Palette.CardHigh,
    onSurfaceVariant = Palette.Dim,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    secondaryContainer = Palette.CardHigh,
    onSecondaryContainer = Palette.Ink,
)

private val Type = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = (-1.5).sp, fontFeatureSettings = "tnum"),
        displayMedium = displayMedium.copy(fontWeight = FontWeight.Medium, letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyMedium = bodyMedium.copy(fontFeatureSettings = "tnum"),
        bodySmall = bodySmall.copy(fontFeatureSettings = "tnum"),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val Shape = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun MorningTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, shapes = Shape, content = content)
}
