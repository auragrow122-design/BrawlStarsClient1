package com.asxar.azam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AccentTheme

object AsxarColors {
    val DeepBlack = Color(0xFF04060B)
    val SurfaceDark = Color(0xFF0A0E17)
    val CardSurface = Color(0xFF0F1524)
    val CardBorder = Color(0xFF1D283E)
    val NeonBlue = Color(0xFF00D2FF)
    val NeonPurple = Color(0xFFA855F7)
    val NeonEmerald = Color(0xFF10B981)
    val NeonAmber = Color(0xFFF59E0B)
    val NeonCrimson = Color(0xFFFF2E4C)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

fun primaryAccentFor(theme: AccentTheme): Color = when (theme) {
    AccentTheme.RED_PURPLE -> AsxarColors.NeonCrimson
    AccentTheme.RED_BLUE -> AsxarColors.NeonBlue
    AccentTheme.NEON_BLUE -> AsxarColors.NeonBlue
    AccentTheme.NEON_PURPLE -> AsxarColors.NeonPurple
    AccentTheme.DUAL_CYBER -> AsxarColors.NeonBlue
}

fun secondaryAccentFor(theme: AccentTheme): Color = when (theme) {
    AccentTheme.RED_PURPLE -> AsxarColors.NeonPurple
    AccentTheme.RED_BLUE -> AsxarColors.NeonCrimson
    AccentTheme.NEON_BLUE -> Color(0xFF38BDF8)
    AccentTheme.NEON_PURPLE -> Color(0xFFC084FC)
    AccentTheme.DUAL_CYBER -> AsxarColors.NeonPurple
}

private val AsxarDarkColorScheme = darkColorScheme(
    primary = AsxarColors.NeonCrimson,
    secondary = AsxarColors.NeonPurple,
    tertiary = AsxarColors.NeonEmerald,
    background = AsxarColors.DeepBlack,
    surface = AsxarColors.SurfaceDark,
    surfaceVariant = AsxarColors.CardSurface,
    onPrimary = Color(0xFF020617),
    onSecondary = Color.White,
    onBackground = AsxarColors.TextPrimary,
    onSurface = AsxarColors.TextPrimary,
    onSurfaceVariant = AsxarColors.TextSecondary,
    outline = AsxarColors.CardBorder,
    error = AsxarColors.NeonCrimson
)

private val AsxarTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp
    )
)

@Composable
fun AsxarAzamTheme(
    accentTheme: AccentTheme = AccentTheme.RED_PURPLE,
    content: @Composable () -> Unit
) {
    val scheme = AsxarDarkColorScheme.copy(
        primary = primaryAccentFor(accentTheme),
        secondary = secondaryAccentFor(accentTheme)
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = AsxarTypography,
        content = content
    )
}
