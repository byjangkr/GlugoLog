package com.glucolog.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object GlucoColors {
    val TealPrimary = Color(0xFF0D9488)
    val TealDark = Color(0xFF0F766E)
    val TealContainer = Color(0xFFCCFBF1)
    val OceanAccent = Color(0xFF0284C7)

    val SafeGreen = Color(0xFF0D9488)
    val SafeBg = Color(0xFFE6F7F5)

    val OverRed = Color(0xFFEF4444)
    val OverRedDark = Color(0xFFDC2626)
    val OverBg = Color(0xFFFEE2E2)

    val ThresholdLine = Color(0xFFF97316)
    val ThresholdTwoHourLine = Color(0xFF7C3AED)
    val FastingLine = Color(0xFF0284C7)
    val FastingBg = Color(0xFFE0F2FE)
    val Background = Color(0xFFF4F8F8)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceMuted = Color(0xFFF1F5F9)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF94A3B8)
    val BorderLight = Color(0xFFE2E8F0)
}

private val LightColorScheme = lightColorScheme(
    primary = GlucoColors.TealPrimary,
    onPrimary = Color.White,
    primaryContainer = GlucoColors.TealContainer,
    onPrimaryContainer = GlucoColors.TealDark,
    secondary = GlucoColors.OceanAccent,
    onSecondary = Color.White,
    background = GlucoColors.Background,
    onBackground = GlucoColors.TextPrimary,
    surface = GlucoColors.Surface,
    onSurface = GlucoColors.TextPrimary,
    surfaceVariant = GlucoColors.SurfaceMuted,
    onSurfaceVariant = GlucoColors.TextSecondary,
    error = GlucoColors.OverRed,
    onError = Color.White,
    outline = GlucoColors.BorderLight
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        color = GlucoColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = GlucoColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        color = GlucoColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = GlucoColors.TextSecondary
    )
)

@Composable
fun GlucoLogTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = AppTypography,
        content = content
    )
}

