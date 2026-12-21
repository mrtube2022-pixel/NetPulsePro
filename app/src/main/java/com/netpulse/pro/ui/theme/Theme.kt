package com.netpulse.pro.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class ThemeMode { DARK, LIGHT, SYSTEM }

object NetPulseColors {
    val CyanPrimary = Color(0xFF06B6D4)
    val CyanBright = Color(0xFF22D3EE)
    val EmeraldGood = Color(0xFF10B981)
    val AmberWarn = Color(0xFFF59E0B)
    val RoseAlert = Color(0xFFF43F5E)
    val VioletAccent = Color(0xFF8B5CF6)

    val DarkBg = Color(0xFF0B1120)
    val DarkSurface = Color(0xFF111827)
    val DarkSurfaceVariant = Color(0xFF1E293B)
    val DarkOutline = Color(0xFF334155)
    val DarkOnSurface = Color(0xFFF1F5F9)
    val DarkOnSurfaceMuted = Color(0xFF94A3B8)

    val LightBg = Color(0xFFF8FAFC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFF1F5F9)
    val LightOutline = Color(0xFFCBD5E1)
    val LightOnSurface = Color(0xFF0F172A)
    val LightOnSurfaceMuted = Color(0xFF475569)
}

private val DarkColorScheme = darkColorScheme(
    primary = NetPulseColors.CyanPrimary,
    onPrimary = Color(0xFF042F3A),
    primaryContainer = Color(0xFF083344),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = NetPulseColors.EmeraldGood,
    onSecondary = Color(0xFF022C22),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = NetPulseColors.VioletAccent,
    onTertiary = Color.White,
    error = NetPulseColors.RoseAlert,
    onError = Color.White,
    errorContainer = Color(0xFF4C0519),
    onErrorContainer = Color(0xFFFECDD3),
    background = NetPulseColors.DarkBg,
    onBackground = NetPulseColors.DarkOnSurface,
    surface = NetPulseColors.DarkSurface,
    onSurface = NetPulseColors.DarkOnSurface,
    surfaceVariant = NetPulseColors.DarkSurfaceVariant,
    onSurfaceVariant = NetPulseColors.DarkOnSurfaceMuted,
    outline = NetPulseColors.DarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0891B2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),
    onPrimaryContainer = Color(0xFF164E63),
    secondary = Color(0xFF059669),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = Color(0xFF7C3AED),
    onTertiary = Color.White,
    error = Color(0xFFE11D48),
    onError = Color.White,
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF881337),
    background = NetPulseColors.LightBg,
    onBackground = NetPulseColors.LightOnSurface,
    surface = NetPulseColors.LightSurface,
    onSurface = NetPulseColors.LightOnSurface,
    surfaceVariant = NetPulseColors.LightSurfaceVariant,
    onSurfaceVariant = NetPulseColors.LightOnSurfaceMuted,
    outline = NetPulseColors.LightOutline
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun NetPulseTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (isDark) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        content = content
    )
}
