package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.StudioThemeStyle
import com.example.model.ThemeBrightnessMode

@Immutable
data class StudioUiConfig(
    val themeStyle: StudioThemeStyle = StudioThemeStyle.DARKROOM_STUDIO,
    val isDark: Boolean = true,
    val accentGold: Color = AmberGold,
    val accentGoldContainer: Color = AmberGoldContainer,
    val successColor: Color = EmeraldSuccess,
    val cardBorderWidth: Dp = 1.dp,
    val cardElevation: Dp = 0.dp
)

val LocalStudioUiConfig = staticCompositionLocalOf { StudioUiConfig() }

private val DarkroomDarkScheme = darkColorScheme(
    primary = StudioCyan,
    onPrimary = ObsidianBg,
    primaryContainer = StudioCyanContainer,
    onPrimaryContainer = TextPrimary,
    secondary = AmberGold,
    onSecondary = ObsidianBg,
    secondaryContainer = AmberGoldContainer,
    onSecondaryContainer = TextPrimary,
    tertiary = EmeraldSuccess,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedPanel,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = StudioCanvasBg,
    surfaceContainer = GraphiteSurface,
    surfaceContainerHigh = ElevatedPanel,
    surfaceContainerHighest = HighSurface,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder.copy(alpha = 0.65f),
    error = CrimsonError,
    onError = TextPrimary
)

private val DarkroomLightScheme = lightColorScheme(
    primary = StudioCyanDim,
    onPrimary = Color.White,
    primaryContainer = StudioCyanLightContainer,
    onPrimaryContainer = DarkroomLightTextPrimary,
    secondary = AmberGoldDark,
    onSecondary = Color.White,
    secondaryContainer = AmberGoldLightContainer,
    onSecondaryContainer = DarkroomLightTextPrimary,
    tertiary = EmeraldSuccessDark,
    onTertiary = Color.White,
    background = DarkroomLightBg,
    onBackground = DarkroomLightTextPrimary,
    surface = DarkroomLightSurface,
    onSurface = DarkroomLightTextPrimary,
    surfaceVariant = DarkroomLightSurfaceVar,
    onSurfaceVariant = DarkroomLightTextSecondary,
    surfaceContainerLowest = DarkroomLightSurface,
    surfaceContainerLow = DarkroomLightCanvas,
    surfaceContainer = DarkroomLightBg,
    surfaceContainerHigh = DarkroomLightSurfaceVar,
    surfaceContainerHighest = Color(0xFFD5DCE6),
    outline = DarkroomLightBorder,
    outlineVariant = DarkroomLightBorder.copy(alpha = 0.6f),
    error = CrimsonError,
    onError = Color.White
)

private val M3FallbackDarkScheme = darkColorScheme(
    primary = Color(0xFF9ECAFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBBC7DB),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = Color(0xFFD7E3F7),
    tertiary = Color(0xFFD6BEE4),
    onTertiary = Color(0xFF3B2948),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF191C20),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF282B31),
    onSurfaceVariant = Color(0xFFC3C7CF),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF43474E),
    outlineVariant = Color(0xFF33373E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

private val M3FallbackLightScheme = lightColorScheme(
    primary = Color(0xFF0061A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1E4FF),
    onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF535F70),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD7E3F7),
    onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF6B5778),
    onTertiary = Color.White,
    background = Color(0xFFF8F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F3FA),
    surfaceContainer = Color(0xFFECEEF4),
    surfaceContainerHigh = Color(0xFFE6E8EE),
    surfaceContainerHighest = Color(0xFFE0E2E8),
    outline = Color(0xFF73777F),
    outlineVariant = Color(0xFFC3C7CF),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val MinimalDarkScheme = darkColorScheme(
    primary = Color(0xFFF4F4F5),
    onPrimary = Color(0xFF09090B),
    primaryContainer = Color(0xFF27272A),
    onPrimaryContainer = Color(0xFFF4F4F5),
    secondary = Color(0xFFA1A1AA),
    onSecondary = Color(0xFF09090B),
    secondaryContainer = Color(0xFF1F1F23),
    onSecondaryContainer = Color(0xFFE4E4E7),
    tertiary = EmeraldSuccess,
    onTertiary = Color(0xFF09090B),
    background = Color(0xFF09090B),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF121215),
    onSurface = Color(0xFFFAFAFA),
    surfaceVariant = Color(0xFF1C1C20),
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainerLowest = Color(0xFF050507),
    surfaceContainerLow = Color(0xFF0E0E11),
    surfaceContainer = Color(0xFF141418),
    surfaceContainerHigh = Color(0xFF1F1F24),
    surfaceContainerHighest = Color(0xFF27272D),
    outline = Color(0xFF2E2E35),
    outlineVariant = Color(0xFF232329),
    error = CrimsonError,
    onError = Color.White
)

private val MinimalLightScheme = lightColorScheme(
    primary = Color(0xFF18181B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E4E7),
    onPrimaryContainer = Color(0xFF18181B),
    secondary = Color(0xFF52525B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF4F4F5),
    onSecondaryContainer = Color(0xFF18181B),
    tertiary = EmeraldSuccessDark,
    onTertiary = Color.White,
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF09090B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF09090B),
    surfaceVariant = Color(0xFFF4F4F5),
    onSurfaceVariant = Color(0xFF52525B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F4F5),
    surfaceContainer = Color(0xFFECECEF),
    surfaceContainerHigh = Color(0xFFE4E4E7),
    surfaceContainerHighest = Color(0xFFD4D4D8),
    outline = Color(0xFFD4D4D8),
    outlineVariant = Color(0xFFE4E4E7),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val ClassicWarmDarkScheme = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF1C140C),
    primaryContainer = Color(0xFF452D12),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFFB923C),
    onSecondary = Color(0xFF1C140C),
    secondaryContainer = Color(0xFF3E2719),
    onSecondaryContainer = Color(0xFFFFEDD5),
    tertiary = EmeraldSuccess,
    onTertiary = Color(0xFF161311),
    background = Color(0xFF14110F),
    onBackground = Color(0xFFF5EFE6),
    surface = Color(0xFF1E1916),
    onSurface = Color(0xFFF5EFE6),
    surfaceVariant = Color(0xFF2B241F),
    onSurfaceVariant = Color(0xFFC2B5A7),
    surfaceContainerLowest = Color(0xFF0F0C0A),
    surfaceContainerLow = Color(0xFF1A1512),
    surfaceContainer = Color(0xFF221C18),
    surfaceContainerHigh = Color(0xFF2E2620),
    surfaceContainerHighest = Color(0xFF382F28),
    outline = Color(0xFF463A31),
    outlineVariant = Color(0xFF352C25),
    error = CrimsonError,
    onError = Color.White
)

private val ClassicWarmLightScheme = lightColorScheme(
    primary = Color(0xFFB45309),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF451A03),
    secondary = Color(0xFF9A3412),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFEDD5),
    onSecondaryContainer = Color(0xFF431407),
    tertiary = EmeraldSuccessDark,
    onTertiary = Color.White,
    background = Color(0xFFFBF8F3),
    onBackground = Color(0xFF1F1915),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1F1915),
    surfaceVariant = Color(0xFFF1EADF),
    onSurfaceVariant = Color(0xFF6B5D50),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F1E8),
    surfaceContainer = Color(0xFFEFE8DC),
    surfaceContainerHigh = Color(0xFFE7DED0),
    surfaceContainerHighest = Color(0xFFDFD4C4),
    outline = Color(0xFFD6CBB9),
    outlineVariant = Color(0xFFE6DDD0),
    error = Color(0xFFDC2626),
    onError = Color.White
)

val ImageCraftShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

val MinimalistShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

val MaterialExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ImageCraftTheme(
    themeStyle: StudioThemeStyle = StudioThemeStyle.DARKROOM_STUDIO,
    brightnessMode: ThemeBrightnessMode = ThemeBrightnessMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (brightnessMode) {
        ThemeBrightnessMode.DARK -> true
        ThemeBrightnessMode.LIGHT -> false
        ThemeBrightnessMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val colorScheme: ColorScheme = when (themeStyle) {
        StudioThemeStyle.DARKROOM_STUDIO -> if (useDark) DarkroomDarkScheme else DarkroomLightScheme
        StudioThemeStyle.MATERIAL_DESIGN_3 -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (useDark) M3FallbackDarkScheme else M3FallbackLightScheme
            }
        }
        StudioThemeStyle.MINIMALIST_MONO -> if (useDark) MinimalDarkScheme else MinimalLightScheme
        StudioThemeStyle.CLASSIC_WARM -> if (useDark) ClassicWarmDarkScheme else ClassicWarmLightScheme
    }

    val shapes = when (themeStyle) {
        StudioThemeStyle.MINIMALIST_MONO -> MinimalistShapes
        StudioThemeStyle.MATERIAL_DESIGN_3 -> MaterialExpressiveShapes
        else -> ImageCraftShapes
    }

    val uiConfig = StudioUiConfig(
        themeStyle = themeStyle,
        isDark = useDark,
        accentGold = if (useDark) AmberGold else AmberGoldDark,
        accentGoldContainer = if (useDark) AmberGoldContainer else AmberGoldLightContainer,
        successColor = if (useDark) EmeraldSuccess else EmeraldSuccessDark,
        cardBorderWidth = when (themeStyle) {
            StudioThemeStyle.MATERIAL_DESIGN_3 -> 0.5.dp
            else -> 1.dp
        },
        cardElevation = if (themeStyle == StudioThemeStyle.MATERIAL_DESIGN_3) 2.dp else 0.dp
    )

    CompositionLocalProvider(LocalStudioUiConfig provides uiConfig) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ImageCraftTypography,
            shapes = shapes,
            content = content
        )
    }
}
