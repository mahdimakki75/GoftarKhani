package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AppThemeMode

private val LightColors = lightColorScheme(
    primary = JadePrimary,
    onPrimary = Color.White,
    primaryContainer = JadeContainerLight,
    onPrimaryContainer = OnJadeContainerLight,
    secondary = MatteGold,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3EBDC),
    onSecondaryContainer = Color(0xFF473617),
    background = IvoryBackground,
    onBackground = InkPrimary,
    surface = IvorySurface,
    onSurface = InkPrimary,
    surfaceVariant = IvorySurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = IvoryBorder,
    outlineVariant = Color(0xFFE5E1D5),
    error = ErrorRedLight,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = NightPrimary,
    onPrimary = OnNightPrimary,
    primaryContainer = NightPrimaryContainer,
    onPrimaryContainer = OnNightPrimaryContainer,
    secondary = MatteGold,
    onSecondary = NightBackground,
    secondaryContainer = Color(0xFF2D2719),
    onSecondaryContainer = Color(0xFFEED9B0),
    background = NightBackground,
    onBackground = NightInkPrimary,
    surface = NightSurface,
    onSurface = NightInkPrimary,
    surfaceVariant = NightSurfaceVariant,
    onSurfaceVariant = NightInkSecondary,
    outline = NightBorder,
    outlineVariant = Color(0xFF203730),
    error = ErrorRedDark,
    onError = Color(0xFF601410)
)

private val PaperColors = lightColorScheme(
    primary = PaperPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E5DE),
    onPrimaryContainer = Color(0xFF0E3028),
    secondary = MatteGold,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9DEC7),
    onSecondaryContainer = Color(0xFF463519),
    background = PaperBackground,
    onBackground = PaperInkPrimary,
    surface = PaperSurface,
    onSurface = PaperInkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = PaperInkSecondary,
    outline = PaperBorder,
    outlineVariant = Color(0xFFDDD0B6),
    error = ErrorRedLight,
    onError = Color.White
)

val GoftarkhaniShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class GlassTokens(
    val isDark: Boolean,
    val isPaper: Boolean,
    val reduceTransparency: Boolean,
    val reduceMotion: Boolean,
    val glassSurface: Color,
    val glassBorder: Color,
    val glassShadow: Color,
    val accentGold: Color,
    val subtleDivider: Color
)

val LocalGlassTokens = staticCompositionLocalOf {
    GlassTokens(
        isDark = false,
        isPaper = false,
        reduceTransparency = false,
        reduceMotion = false,
        glassSurface = Color(0xE6FDFCF9),
        glassBorder = Color(0x99FFFFFF),
        glassShadow = Color(0x1812564B),
        accentGold = MatteGold,
        subtleDivider = IvoryBorder
    )
}

@Composable
fun GoftarkhaniTheme(
    themeMode: AppThemeMode = AppThemeMode.LIGHT,
    uiFontScale: Float = 1.0f,
    reduceTransparency: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT, AppThemeMode.PAPER -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    val isPaper = themeMode == AppThemeMode.PAPER

    val colorScheme = when {
        effectiveDark -> DarkColors
        isPaper -> PaperColors
        else -> LightColors
    }

    val glassSurface = when {
        reduceTransparency -> colorScheme.surface
        effectiveDark -> Color(0xD9152923)
        isPaper -> Color(0xE6F6EFE0)
        else -> Color(0xE0FDFCF9)
    }
    val glassBorder = when {
        effectiveDark -> Color(0x476CC4B2)
        isPaper -> Color(0x88FFFFFF)
        else -> Color(0xB3FFFFFF)
    }
    val glassShadow = if (effectiveDark) Color(0x55000000) else Color(0x1C12564B)

    val tokens = GlassTokens(
        isDark = effectiveDark,
        isPaper = isPaper,
        reduceTransparency = reduceTransparency,
        reduceMotion = reduceMotion,
        glassSurface = glassSurface,
        glassBorder = glassBorder,
        glassShadow = glassShadow,
        accentGold = MatteGold,
        subtleDivider = colorScheme.outlineVariant
    )

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalGlassTokens provides tokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = scaledGoftarkhaniTypography(uiFontScale),
            shapes = GoftarkhaniShapes,
            content = content
        )
    }
}
