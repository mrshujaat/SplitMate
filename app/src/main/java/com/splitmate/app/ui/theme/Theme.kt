package com.splitmate.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Payvia-style palette: clean white, electric blue, near-black navy text.
val ElectricBlue = Color(0xFF2634F0)
val DeepBlue = Color(0xFF141A8C)
val AppBackground = Color(0xFFF4F5FB)
val CardWhite = Color(0xFFFFFFFF)
val NavyText = Color(0xFF0E1023)
val GrayText = Color(0xFF8A8FA3)
val LineGray = Color(0xFFE4E6F0)
val Positive = Color(0xFF16C784)   // gets money back / income green
val Negative = Color(0xFFF6465D)   // owes / expense red

/** Gradient for the hero balance card, like the reference's Total Balance. */
val HeroGradient = Brush.linearGradient(listOf(DeepBlue, ElectricBlue))

val AvatarColors = listOf(
    Color(0xFF2634F0), Color(0xFF16C784), Color(0xFFF6465D), Color(0xFF8B5CF6),
    Color(0xFFF59E0B), Color(0xFF06B6D4), Color(0xFFEC4899), Color(0xFF10B981)
)

fun avatarColor(index: Int): Color = AvatarColors[index.mod(AvatarColors.size)]

private val ColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    secondary = Positive,
    onSecondary = Color.White,
    background = AppBackground,
    onBackground = NavyText,
    surface = CardWhite,
    onSurface = NavyText,
    surfaceVariant = Color(0xFFEFF1FA),
    onSurfaceVariant = GrayText,
    surfaceContainer = CardWhite,
    surfaceContainerHigh = CardWhite,
    surfaceContainerHighest = Color(0xFFEFF1FA),
    error = Negative,
    onError = Color.White,
    outline = LineGray,
    outlineVariant = LineGray
)

// Big, bold, tight numbers — like the reference's $56,893.30
val MoneyStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Bold,
    fontSize = 16.sp,
    letterSpacing = (-0.2).sp
)

val MoneyStyleLarge = MoneyStyle.copy(fontSize = 40.sp, letterSpacing = (-1).sp)

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        letterSpacing = (-0.6).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = (-0.2).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        letterSpacing = 0.6.sp
    )
)

// Very rounded, soft cards and pill buttons like the reference.
private val AppShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp)
)

@Composable
fun SplitMateTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
