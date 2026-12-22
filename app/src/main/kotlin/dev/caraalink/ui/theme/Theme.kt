package dev.caraalink.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.caraalink.settings.AppSettings.ThemeMode

/** Semantic accent tokens that pair cleanly with both light/dark and dynamic color schemes. */
@Immutable
data class StatusColors(
    val amber: Color,
    val onAmber: Color,
    val amberContainer: Color,
    val onAmberContainer: Color,
    val tealGlow: Color,
    val amberGlow: Color,
    val idleGlow: Color,
    val cardBorder: Color,
    val iconBadgeContainer: Color,
)

private val DarkStatusColors = StatusColors(
    amber = Color(0xFFFBBF24),
    onAmber = Color(0xFF1F1200),
    amberContainer = Color(0xFF332308),
    onAmberContainer = Color(0xFFFDE68A),
    tealGlow = Color(0xFF0E3430),
    amberGlow = Color(0xFF2D1E08),
    idleGlow = Color(0xFF111C21),
    cardBorder = Color(0xFF222D33),
    iconBadgeContainer = Color(0xFF1A292E),
)

private val LightStatusColors = StatusColors(
    amber = Color(0xFFB45309),
    onAmber = Color(0xFFFFFFFF),
    amberContainer = Color(0xFFFEF3C7),
    onAmberContainer = Color(0xFF451A03),
    tealGlow = Color(0xFFCCFBF1),
    amberGlow = Color(0xFFFEF3C7),
    idleGlow = Color(0xFFE5F2F2),
    cardBorder = Color(0xFFD5E1E3),
    iconBadgeContainer = Color(0xFFE0F2F1),
)

val LocalStatusColors = staticCompositionLocalOf { DarkStatusColors }
val LocalIsDarkTheme = compositionLocalOf { true }

private val EasyautoDarkScheme = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042320),
    primaryContainer = Color(0xFF0F3B36),
    onPrimaryContainer = Color(0xFF99F6E4),
    secondary = Color(0xFF5EEAD4),
    onSecondary = Color(0xFF042422),
    secondaryContainer = Color(0xFF182A2E),
    onSecondaryContainer = Color(0xFFCCFBF1),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF1F1200),
    tertiaryContainer = Color(0xFF332308),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = Color(0xFFFBBF24),
    onError = Color(0xFF1F1200),
    background = Color(0xFF0B0F12),
    onBackground = Color(0xFFEAF2F3),
    surface = Color(0xFF0B0F12),
    onSurface = Color(0xFFEAF2F3),
    surfaceVariant = Color(0xFF1C272D),
    onSurfaceVariant = Color(0xFF8AA3A8),
    surfaceContainerLowest = Color(0xFF080B0D),
    surfaceContainerLow = Color(0xFF101519),
    surfaceContainer = Color(0xFF141A1E),
    surfaceContainerHigh = Color(0xFF1A2227),
    surfaceContainerHighest = Color(0xFF202B31),
    outline = Color(0xFF2C3A42),
    outlineVariant = Color(0xFF1E282E),
)

private val EasyautoLightScheme = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF042F2E),
    secondary = Color(0xFF0D9488),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE0F2F1),
    onSecondaryContainer = Color(0xFF0F3D39),
    tertiary = Color(0xFFB45309),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFEF3C7),
    onTertiaryContainer = Color(0xFF451A03),
    error = Color(0xFFB45309),
    onError = Color(0xFFFFFFFF),
    background = Color(0xFFF3F7F8),
    onBackground = Color(0xFF0F191C),
    surface = Color(0xFFF3F7F8),
    onSurface = Color(0xFF0F191C),
    surfaceVariant = Color(0xFFE2ECEE),
    onSurfaceVariant = Color(0xFF4F666C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FBFB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEEF4F5),
    surfaceContainerHighest = Color(0xFFE3ECED),
    outline = Color(0xFFBCCDD1),
    outlineVariant = Color(0xFFDDE7E9),
)

private val EasyautoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

private val BaseType = Typography()
private val EasyautoTypography = BaseType.copy(
    displaySmall = BaseType.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
    headlineLarge = BaseType.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMedium = BaseType.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = BaseType.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = BaseType.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = BaseType.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = BaseType.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMedium = BaseType.labelMedium.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun EasyautoLinkTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val context = LocalContext.current
    val baseScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        isDark -> EasyautoDarkScheme
        else -> EasyautoLightScheme
    }
    val scheme = if (themeMode == ThemeMode.AMOLED) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0D0F),
            surfaceContainer = Color(0xFF101519),
            surfaceContainerHigh = Color(0xFF161D22),
            surfaceContainerHighest = Color(0xFF1C252B),
        )
    } else {
        baseScheme
    }
    val statusColors = if (isDark) {
        DarkStatusColors.copy(
            tealGlow = if (dynamicColor) scheme.primaryContainer else DarkStatusColors.tealGlow,
            iconBadgeContainer = if (dynamicColor) scheme.secondaryContainer else DarkStatusColors.iconBadgeContainer,
            cardBorder = if (dynamicColor) scheme.outlineVariant else DarkStatusColors.cardBorder,
        )
    } else {
        LightStatusColors.copy(
            tealGlow = if (dynamicColor) scheme.primaryContainer else LightStatusColors.tealGlow,
            iconBadgeContainer = if (dynamicColor) scheme.secondaryContainer else LightStatusColors.iconBadgeContainer,
            cardBorder = if (dynamicColor) scheme.outlineVariant else LightStatusColors.cardBorder,
        )
    }
    CompositionLocalProvider(
        LocalStatusColors provides statusColors,
        LocalIsDarkTheme provides isDark,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = EasyautoShapes,
            typography = EasyautoTypography,
            content = content,
        )
    }
}
