package com.cinemora.app.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cinemora.app.R
import com.cinemora.app.core.data.settings.ThemeMode

// ---------- colour tokens ----------

/** One complete palette. Champagne-style accents are used sparingly: main button, progress, selection. */
@Immutable
data class CinemaPalette(
    val dark: Boolean,
    val background: Color,
    val surface: Color,
    val elevated: Color,
    val floating: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val textSecondary: Color,
    val mutedAccent: Color,
    val divider: Color,
    val error: Color,
    val success: Color,
)

object Palettes {
    /** The signature theme: charcoal, champagne, warm ivory. */
    val Obsidian = CinemaPalette(
        dark = true, background = Color(0xFF09090D), surface = Color(0xFF15161D), elevated = Color(0xFF1F2029), floating = Color(0xFF262A37),
        accent = Color(0xFFE6C27A), onAccent = Color(0xFF16120A), text = Color(0xFFFBF9F5), textSecondary = Color(0xFFBEC0C9),
        mutedAccent = Color(0xFF94784C), divider = Color(0xFF30333F), error = Color(0xFFEF7F7A), success = Color(0xFF8CC49C),
    )

    /** Deep navy, steel blue and silver. */
    val Midnight = CinemaPalette(
        dark = true, background = Color(0xFF060A16), surface = Color(0xFF111829), elevated = Color(0xFF1A2337), floating = Color(0xFF233049),
        accent = Color(0xFFA6C8F0), onAccent = Color(0xFF07101F), text = Color(0xFFF7F9FD), textSecondary = Color(0xFFB4BED0),
        mutedAccent = Color(0xFF6582A6), divider = Color(0xFF29354D), error = Color(0xFFF08E8A), success = Color(0xFF90C8A6),
    )

    /** Warm ivory, cream, espresso and muted burgundy. */
    val Lumiere = CinemaPalette(
        dark = false, background = Color(0xFFF6F3ED), surface = Color(0xFFFFFEFA), elevated = Color(0xFFEAE4D9), floating = Color(0xFFE2DACB),
        accent = Color(0xFFA67A3A), onAccent = Color(0xFF241C17), text = Color(0xFF231C18), textSecondary = Color(0xFF574840),
        mutedAccent = Color(0xFF825B61), divider = Color(0xFFDCD3C5), error = Color(0xFFB3403A), success = Color(0xFF4F7A5C),
    )
}

/** Curated accents that sit well on every theme. "Signature" keeps each theme's own accent. */
enum class Accent(val label: String, val dark: Color?, val light: Color?) {
    Signature("Signature", null, null),
    Rose("Rose", Color(0xFFD9A5A0), Color(0xFF9C5F5A)),
    Sage("Sage", Color(0xFFA9C1A4), Color(0xFF5E7A5A)),
    Steel("Steel", Color(0xFF9DB4CF), Color(0xFF4E6B8C)),
    Burgundy("Burgundy", Color(0xFFC98B94), Color(0xFF825B61)),
    Ivory("Ivory", Color(0xFFE9E3D6), Color(0xFF6B5B50));

    fun on(p: CinemaPalette): Color = (if (p.dark) dark else light) ?: p.accent

    companion object {
        /** Older versions stored Gold/Violet/Teal; anything unknown falls back to the theme's own accent. */
        fun parse(name: String?): Accent = entries.firstOrNull { it.name == name } ?: Signature
    }
}

fun paletteFor(mode: ThemeMode, systemDark: Boolean): CinemaPalette = when (mode) {
    ThemeMode.System -> if (systemDark) Palettes.Obsidian else Palettes.Lumiere
    ThemeMode.Obsidian -> Palettes.Obsidian
    ThemeMode.Midnight -> Palettes.Midnight
    ThemeMode.Lumiere -> Palettes.Lumiere
}

private fun scheme(p: CinemaPalette, accent: Color): ColorScheme {
    val onAccent = if (p.dark) p.background else p.onAccent
    // Selected chips and toggles: a quiet wash of the accent, never Material's default lavender.
    val tint = androidx.compose.ui.graphics.lerp(p.elevated, accent, if (p.dark) 0.28f else 0.22f)
    return if (p.dark) darkColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accent, onSecondary = onAccent, tertiary = p.mutedAccent,
        primaryContainer = tint, onPrimaryContainer = p.text, secondaryContainer = tint, onSecondaryContainer = p.text,
        tertiaryContainer = tint, onTertiaryContainer = p.text, inversePrimary = accent,
        background = p.background, onBackground = p.text, surface = p.surface, onSurface = p.text,
        surfaceVariant = p.elevated, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.background, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.floating,
        outline = p.divider, outlineVariant = p.divider, error = p.error, onError = p.background,
    ) else lightColorScheme(
        primary = accent, onPrimary = onAccent, secondary = accent, onSecondary = onAccent, tertiary = p.mutedAccent,
        primaryContainer = tint, onPrimaryContainer = p.text, secondaryContainer = tint, onSecondaryContainer = p.text,
        tertiaryContainer = tint, onTertiaryContainer = p.text, inversePrimary = accent,
        background = p.background, onBackground = p.text, surface = p.surface, onSurface = p.text,
        surfaceVariant = p.elevated, onSurfaceVariant = p.textSecondary,
        surfaceContainerLowest = p.surface, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = p.elevated, surfaceContainerHighest = p.floating,
        outline = p.divider, outlineVariant = p.divider, error = p.error, onError = p.surface,
    )
}

// ---------- typography ----------

/** Manrope for the interface (variable font, one file for every weight). */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Manrope = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(R.font.manrope, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    }
)

/** DM Serif Display: hero titles and editorial moments only. */
val SerifDisplay = FontFamily(Font(R.font.dm_serif_display, FontWeight.Normal))

val CinemoraTypography = Typography(
    displayMedium = TextStyle(fontFamily = SerifDisplay, fontSize = 42.sp, lineHeight = 46.sp, letterSpacing = (-0.5).sp),
    displaySmall = TextStyle(fontFamily = SerifDisplay, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.3).sp),
    headlineLarge = TextStyle(fontFamily = SerifDisplay, fontSize = 30.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = Manrope, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 0.8.sp),
)

// ---------- spacing & shape ----------

/** 4 dp grid. */
@Immutable
data class Spacing(
    val xs: Dp = 4.dp, val sm: Dp = 8.dp, val md: Dp = 12.dp, val lg: Dp = 16.dp,
    val xl: Dp = 24.dp, val xxl: Dp = 32.dp,
    val screen: Dp = 20.dp,      // horizontal screen margin
    val section: Dp = 36.dp,     // gap between home sections
    val poster: Dp = 120.dp,     // poster card width
)

/** small = posters (12), medium = cards (16), large = panels (22); buttons are pills. */
val CinemoraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalSpacing = staticCompositionLocalOf { Spacing() }
val LocalPalette = staticCompositionLocalOf { Palettes.Obsidian }

/** Shorthand: `Cinemora.spacing.lg` */
object Cinemora {
    val spacing: Spacing @Composable get() = LocalSpacing.current
    val colors: ColorScheme @Composable get() = MaterialTheme.colorScheme
    val palette: CinemaPalette @Composable get() = LocalPalette.current
}

@Composable
fun CinemoraTheme(
    themeMode: ThemeMode = ThemeMode.Obsidian,
    accent: Accent = Accent.Signature,
    wide: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(themeMode, isSystemInDarkTheme())
    val target = scheme(palette, accent.on(palette))
    // Theme changes fade rather than snap.
    val bg by animateColorAsState(target.background, tween(350), label = "bg")
    val surface by animateColorAsState(target.surface, tween(350), label = "surface")
    val primary by animateColorAsState(target.primary, tween(350), label = "primary")
    val colors = target.copy(background = bg, surface = surface, primary = primary, secondary = primary)
    val spacing = if (wide) Spacing(screen = 32.dp, poster = 150.dp, section = 40.dp) else Spacing()
    CompositionLocalProvider(LocalSpacing provides spacing, LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, typography = CinemoraTypography, shapes = CinemoraShapes, content = content)
    }
}

val ColorScheme.isDark: Boolean get() = background.luminanceApprox() < 0.5f
private fun Color.luminanceApprox() = 0.2126f * red + 0.7152f * green + 0.0722f * blue
