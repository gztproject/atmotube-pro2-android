package com.gztproject.atmotube.ui.theme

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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gztproject.atmotube.core.AirLevel
import com.gztproject.atmotube.core.Metric
import com.gztproject.atmotube.data.ThemeMode

private val LightColors = lightColorScheme(
    primary = Color(0xFF0E7C72),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F1E6),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Color(0xFF4A635F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCE8E2),
    onSecondaryContainer = Color(0xFF05201C),
    tertiary = Color(0xFF3F6375),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC3E8FD),
    onTertiaryContainer = Color(0xFF001E2B),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5F8F7),
    onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF5F8F7),
    onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFDAE5E2),
    onSurfaceVariant = Color(0xFF3F4947),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF4F2),
    surfaceContainer = Color(0xFFE9EFED),
    surfaceContainerHigh = Color(0xFFE3E9E7),
    surfaceContainerHighest = Color(0xFFDDE4E1),
    outline = Color(0xFF6F7977),
    outlineVariant = Color(0xFFBEC9C6),
    inverseSurface = Color(0xFF2B3230),
    inverseOnSurface = Color(0xFFECF2EF),
    inversePrimary = Color(0xFF82D5C9),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF82D5C9),
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF005049),
    onPrimaryContainer = Color(0xFF9EF2E5),
    secondary = Color(0xFFB1CCC6),
    onSecondary = Color(0xFF1C3531),
    secondaryContainer = Color(0xFF334B47),
    onSecondaryContainer = Color(0xFFCCE8E2),
    tertiary = Color(0xFFA7CCE1),
    onTertiary = Color(0xFF0B3445),
    tertiaryContainer = Color(0xFF264B5C),
    onTertiaryContainer = Color(0xFFC3E8FD),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1413),
    onBackground = Color(0xFFDEE4E2),
    surface = Color(0xFF0E1413),
    onSurface = Color(0xFFDEE4E2),
    surfaceVariant = Color(0xFF3F4947),
    onSurfaceVariant = Color(0xFFBEC9C6),
    surfaceContainerLowest = Color(0xFF090F0E),
    surfaceContainerLow = Color(0xFF171D1C),
    surfaceContainer = Color(0xFF1B2120),
    surfaceContainerHigh = Color(0xFF252B2A),
    surfaceContainerHighest = Color(0xFF303635),
    outline = Color(0xFF889391),
    outlineVariant = Color(0xFF3F4947),
    inverseSurface = Color(0xFFDEE4E2),
    inverseOnSurface = Color(0xFF2B3230),
    inversePrimary = Color(0xFF0E7C72),
)

private val AppTypography = Typography().let { base ->
    base.copy(
        displayLarge = base.displayLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
        displayMedium = base.displayMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
        displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** True while the app draws in dark colors, whatever the reason. */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun AtmotubeAirTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val scheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

/** Official EAQI swatches, used for bars, rings and chart bands. */
fun AirLevel.swatch(): Color = when (this) {
    AirLevel.GOOD -> Color(0xFF50F0E6)
    AirLevel.FAIR -> Color(0xFF50CCAA)
    AirLevel.MODERATE -> Color(0xFFF0E641)
    AirLevel.POOR -> Color(0xFFFF5050)
    AirLevel.VERY_POOR -> Color(0xFF960032)
    AirLevel.EXTREMELY_POOR -> Color(0xFF7D2181)
    AirLevel.UNKNOWN -> Color(0xFF8A9592)
}

/** Readable text and line color for a level on the current background. */
@Composable
@ReadOnlyComposable
fun AirLevel.tone(): Color {
    val dark = LocalDarkTheme.current
    return when (this) {
        AirLevel.GOOD -> if (dark) Color(0xFF5FE8DC) else Color(0xFF00796F)
        AirLevel.FAIR -> if (dark) Color(0xFF6BD9B6) else Color(0xFF0B7A55)
        AirLevel.MODERATE -> if (dark) Color(0xFFF2E25C) else Color(0xFF8A6D00)
        AirLevel.POOR -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
        AirLevel.VERY_POOR -> if (dark) Color(0xFFFF8FA6) else Color(0xFF9C0036)
        AirLevel.EXTREMELY_POOR -> if (dark) Color(0xFFE59BEA) else Color(0xFF7D2181)
        AirLevel.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** Soft background for a level: the swatch blended into the surface. */
@Composable
@ReadOnlyComposable
fun AirLevel.container(): Color {
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    if (this == AirLevel.UNKNOWN) return MaterialTheme.colorScheme.surfaceContainerHigh
    val alpha = if (LocalDarkTheme.current) 0.22f else 0.20f
    return blend(swatch(), surface, alpha)
}

/** Line color for metrics with no level. */
@Composable
@ReadOnlyComposable
fun Metric.neutralTone(): Color {
    val dark = LocalDarkTheme.current
    return when (this) {
        Metric.TEMPERATURE -> if (dark) Color(0xFFFFB68A) else Color(0xFFB45309)
        Metric.HUMIDITY -> if (dark) Color(0xFF8CC8FF) else Color(0xFF1D6FB8)
        Metric.PRESSURE -> if (dark) Color(0xFFC5B5FF) else Color(0xFF5B4BB7)
        Metric.TVOC -> if (dark) Color(0xFFB4D77A) else Color(0xFF4D7A0E)
        Metric.BATTERY -> if (dark) Color(0xFF9EE29A) else Color(0xFF2E7D32)
        Metric.PARTICLE_SIZE -> if (dark) Color(0xFFF5B4D8) else Color(0xFFA0306E)
        Metric.PM05_COUNT -> if (dark) Color(0xFF8CC8FF) else Color(0xFF1D6FB8)
        Metric.PM1_COUNT -> if (dark) Color(0xFF6BD9B6) else Color(0xFF0B7A55)
        Metric.PM25_COUNT -> if (dark) Color(0xFFF2E25C) else Color(0xFF8A6D00)
        Metric.PM10_COUNT -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
        else -> MaterialTheme.colorScheme.primary
    }
}

fun blend(top: Color, bottom: Color, alpha: Float): Color = Color(
    red = top.red * alpha + bottom.red * (1 - alpha),
    green = top.green * alpha + bottom.green * (1 - alpha),
    blue = top.blue * alpha + bottom.blue * (1 - alpha),
    alpha = 1f,
)

fun Color.isLight(): Boolean = luminance() > 0.5f
