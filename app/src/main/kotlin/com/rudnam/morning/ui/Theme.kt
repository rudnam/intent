package com.rudnam.morning.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rudnam.morning.R

/*
 * The spec's look (https://claude.ai/artifact/TvDMpFUrV5uryg44qwNa5W): a blue-black
 * pre-dawn ground, flat cards, hairlines, and one warm accent from the sunrise in the
 * icon, kept for the one thing to do next. Dark only: it's used at 5:00.
 */
object Palette {
    val Ground = Color(0xFF0B1013)
    val Card = Color(0xFF1A2429)
    /** Dialogs, which sit over cards. */
    val CardHigh = Color(0xFF212D33)
    /** Subtle hairline around cards on OLED. */
    val CardBorder = Color(0xFF25333A)
    /** Hairlines and tracks inside cards. */
    val CardLine = Color(0xFF25333A)
    /** Hairlines between rows and above the tabs. */
    val Line = Color(0xFF1D282D)
    /** Outlined buttons and tags. */
    val Edge = Color(0xFF33434B)
    val Ink = Color(0xFFE8EEF0)
    val Dim = Color(0xFF8FA2AB)
    val Faint = Color(0xFF62747C)
    val Accent = Color(0xFFFF9473)
    val OnAccent = Color(0xFF1B0D08)
    val Done = Color(0xFF9CC9B4)
}

/**
 * One motion vocabulary: Spatial vs. Effects springs.
 * Spatial springs (underdamped) move bounds, scale, and position with natural momentum.
 * Effects springs (critically damped) animate opacity and color so they never overshoot.
 */
object Motion {
    /** Material's emphasized-decelerate curve: things arrive fast and settle. */
    val Settle = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    fun <T> enter(ms: Int = 320): FiniteAnimationSpec<T> = tween(ms, easing = Settle)
    fun <T> exit(ms: Int = 160): FiniteAnimationSpec<T> = tween(ms)

    fun <T> spatial(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.86f, stiffness = 420f)
    fun <T> spatialSnappy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.78f, stiffness = 600f)
    fun <T> spatialSlow(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.90f, stiffness = 280f)
    fun <T> effects(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 500f)
    fun <T> effectsFast(): FiniteAnimationSpec<T> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f)

    val slide: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.88f, stiffness = 440f)
    val size: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 0.86f, stiffness = 400f)
    fun <T> soft(): FiniteAnimationSpec<T> = spatial()
}

/**
 * Inter, the spec's text face, from RudWallet (Latin only; licence in fonts/Inter-OFL.txt).
 * The spec sets big figures in Inter Tight; Inter Medium with tight tracking is near enough.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

// Tabular, lining figures everywhere: times line up down the log and don't shimmy as they count.
private val base = TextStyle(fontFamily = Inter, letterSpacing = (-0.005).em, fontFeatureSettings = "tnum, lnum")

private val Type = Typography(
    // The timer.
    displayLarge = base.copy(fontSize = 64.sp, lineHeight = 68.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.035).em),
    // Screen titles: the date, "Settings", the month in the log.
    headlineSmall = base.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.025).em),
    titleMedium = base.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = base.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = base.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    // Material's own components (dialogs, the time picker) read these.
    titleLarge = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
    titleSmall = base.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    headlineLarge = base.copy(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em),
    headlineMedium = base.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.025).em),
    displayMedium = base.copy(fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.035).em),
    displaySmall = base.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em),
)

private val Scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    secondary = Palette.Ink,
    background = Palette.Ground,
    onBackground = Palette.Ink,
    surface = Palette.Ground,
    onSurface = Palette.Ink,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Palette.Ground,
    surfaceContainerLow = Palette.Card,
    surfaceContainer = Palette.Card,
    surfaceContainerHigh = Palette.CardHigh,
    surfaceContainerHighest = Palette.CardHigh,
    surfaceVariant = Palette.CardHigh,
    onSurfaceVariant = Palette.Dim,
    outline = Palette.Edge,
    outlineVariant = Palette.Line,
    secondaryContainer = Palette.CardHigh,
    onSecondaryContainer = Palette.Ink,
)

/** Unified radii: 24 for cards (matching widgets), 14/10 concentric for segments, 28 for sheets. */
private val Shape = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MorningTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, shapes = Shape) {
        // Text is black until a Surface or Scaffold says otherwise, and the full-screen pages have neither.
        CompositionLocalProvider(LocalContentColor provides Palette.Ink, content = content)
    }
}
