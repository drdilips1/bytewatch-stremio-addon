package com.cinemora.app.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinemora.app.core.data.settings.ThemeMode

// ---------- colour tokens ----------

/** Accent colours the user can pick. Each has a tone for dark and for light backgrounds. */
enum class Accent(val label: String, val dark: Color, val light: Color) {
    Gold("Gold", Color(0xFFE8B65A), Color(0xFF9A6B12)),
    Violet("Violet", Color(0xFF9D8CFF), Color(0xFF5B47D6)),
    Teal("Teal", Color(0xFF5ED6C8), Color(0xFF0F7F73)),
    Rose("Rose", Color(0xFFF58FB5), Color(0xFFB4336A)),
}

private object Palette {
    val Ink = Color(0xFF0B0B0F)          // background, dark
    val Charcoal = Color(0xFF15151C)     // surface
    val Graphite = Color(0xFF1E1E27)     // raised surface
    val Slate = Color(0xFF2A2A36)        // outline / dividers
    val Snow = Color(0xFFF5F5F7)
    val Mist = Color(0xFFA6A6B3)
    val Paper = Color(0xFFF6F4EF)        // background, light
    val White = Color(0xFFFFFFFF)
    val Bone = Color(0xFFECE9E2)
    val Stone = Color(0xFFD9D5CC)
    val Night = Color(0xFF121216)
    val Dusk = Color(0xFF5C5C68)
    val Danger = Color(0xFFFF6B6B)
}

private fun darkScheme(accent: Accent) = darkColorScheme(
    primary = accent.dark, onPrimary = Palette.Ink,
    secondary = accent.dark, onSecondary = Palette.Ink,
    background = Palette.Ink, onBackground = Palette.Snow,
    surface = Palette.Charcoal, onSurface = Palette.Snow,
    surfaceVariant = Palette.Graphite, onSurfaceVariant = Palette.Mist,
    surfaceContainer = Palette.Charcoal, surfaceContainerHigh = Palette.Graphite,
    outline = Palette.Slate, outlineVariant = Palette.Slate,
    error = Palette.Danger,
)

private fun lightScheme(accent: Accent) = lightColorScheme(
    primary = accent.light, onPrimary = Palette.White,
    secondary = accent.light, onSecondary = Palette.White,
    background = Palette.Paper, onBackground = Palette.Night,
    surface = Palette.White, onSurface = Palette.Night,
    surfaceVariant = Palette.Bone, onSurfaceVariant = Palette.Dusk,
    surfaceContainer = Palette.White, surfaceContainerHigh = Palette.Bone,
    outline = Palette.Stone, outlineVariant = Palette.Stone,
    error = Color(0xFFC62828),
)

// ---------- typography ----------

private val Sans = FontFamily.SansSerif
val CinemoraTypography = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.2.sp),
)

// ---------- spacing & shape ----------

@Immutable
data class Spacing(
    val xs: Dp = 4.dp, val sm: Dp = 8.dp, val md: Dp = 12.dp, val lg: Dp = 16.dp,
    val xl: Dp = 24.dp, val xxl: Dp = 32.dp,
    val screen: Dp = 20.dp,      // horizontal screen margin
    val section: Dp = 28.dp,     // gap between home sections
    val poster: Dp = 124.dp,     // poster card width
)

val CinemoraShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }

/** Shorthand: `Cinemora.spacing.lg` */
object Cinemora {
    val spacing: Spacing @Composable get() = LocalSpacing.current
    val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
}

@Composable
fun CinemoraTheme(
    themeMode: ThemeMode = ThemeMode.Dark,
    accent: Accent = Accent.Gold,
    wide: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
    }
    val spacing = if (wide) Spacing(screen = 32.dp, poster = 156.dp, section = 36.dp) else Spacing()
    CompositionLocalProvider(LocalSpacing provides spacing) {
        MaterialTheme(
            colorScheme = if (dark) darkScheme(accent) else lightScheme(accent),
            typography = CinemoraTypography,
            shapes = CinemoraShapes,
            content = content,
        )
    }
}

val ColorScheme.isDark: Boolean get() = background.luminanceApprox() < 0.5f
private fun Color.luminanceApprox() = 0.2126f * red + 0.7152f * green + 0.0722f * blue
