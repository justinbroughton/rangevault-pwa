package com.rangevault.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

object RangeColors {
    val TacticalOrange = Color(0xFFFF7043)
    val TacticalOrangeDark = Color(0xFFD84315)
    val TacticalAmber = Color(0xFFFFB300)
    val SyncEmerald = Color(0xFF4CAF50)
    val AlertCrimson = Color(0xFFEF5350)
    val SkyInfo = Color(0xFF4FC3F7)
    val PurpleMatch = Color(0xFFBA68C8)

    val OledBackground = Color(0xFF121212)
    val OledSurface = Color(0xFF1A1C1E)
    val OledSurfaceVariant = Color(0xFF24272B)
    val OledOutline = Color(0xFF3A3F47)

    val LightBackground = Color(0xFFF6F7F9)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFEBEEF2)
    val LightOutline = Color(0xFFCFD6DF)
}

private val OledDarkColorScheme = darkColorScheme(
    primary = RangeColors.TacticalOrange,
    onPrimary = Color(0xFF140A07),
    primaryContainer = Color(0xFF4D2114),
    onPrimaryContainer = Color(0xFFFFDBCF),
    secondary = RangeColors.SkyInfo,
    onSecondary = Color(0xFF061E29),
    secondaryContainer = Color(0xFF15384A),
    onSecondaryContainer = Color(0xFFCDEEFF),
    tertiary = RangeColors.TacticalAmber,
    onTertiary = Color(0xFF231900),
    background = RangeColors.OledBackground,
    onBackground = Color(0xFFF2F4F7),
    surface = RangeColors.OledSurface,
    onSurface = Color(0xFFF2F4F7),
    surfaceVariant = RangeColors.OledSurfaceVariant,
    onSurfaceVariant = Color(0xFFB3BAC5),
    outline = RangeColors.OledOutline,
    error = RangeColors.AlertCrimson,
    onError = Color(0xFF2B0808)
)

private val DaylightColorScheme = lightColorScheme(
    primary = RangeColors.TacticalOrangeDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDD2),
    onPrimaryContainer = Color(0xFF3B1206),
    secondary = Color(0xFF0277BD),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6EEFF),
    onSecondaryContainer = Color(0xFF04273D),
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    background = RangeColors.LightBackground,
    onBackground = Color(0xFF14171A),
    surface = RangeColors.LightSurface,
    onSurface = Color(0xFF14171A),
    surfaceVariant = RangeColors.LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF4E5764),
    outline = RangeColors.LightOutline,
    error = Color(0xFFC62828),
    onError = Color.White
)

private val RangeTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun RangeVaultTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    // Clamp OS Dynamic Type / Font Scale so large system accessibility settings never shatter
    // compact mobile navigation bars, top bars, or side-by-side action buttons.
    val currentDensity = LocalDensity.current
    val clampedDensity = Density(
        density = currentDensity.density,
        fontScale = currentDensity.fontScale.coerceIn(0.85f, 1.05f)
    )
    CompositionLocalProvider(LocalDensity provides clampedDensity) {
        MaterialTheme(
            colorScheme = if (darkTheme) OledDarkColorScheme else DaylightColorScheme,
            typography = RangeTypography,
            content = content
        )
    }
}
