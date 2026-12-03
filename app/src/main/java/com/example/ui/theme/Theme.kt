package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LegalLightColorScheme = lightColorScheme(
    primary = InnsNavy,
    onPrimary = Color.White,
    primaryContainer = NavyContainer,
    onPrimaryContainer = InnsNavyDark,
    secondary = AntiqueBrass,
    onSecondary = Color.White,
    secondaryContainer = BrassContainer,
    onSecondaryContainer = Color(0xFF4F3806),
    tertiary = InnsNavyLight,
    onTertiary = Color.White,
    background = ParchmentBackground,
    onBackground = InkPrimary,
    surface = CrispPaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = WarmStoneSurface,
    onSurfaceVariant = InkSecondary,
    outline = SubtleRuleBorder,
    outlineVariant = SubtleRuleBorder,
    error = CautionCitatorFg,
    onError = Color.White,
    errorContainer = CautionCitatorBg,
    onErrorContainer = CautionCitatorFg
)

private val LegalDarkColorScheme = darkColorScheme(
    primary = AntiqueBrassLight,
    onPrimary = InnsNavyDark,
    primaryContainer = InnsNavyLight,
    onPrimaryContainer = DarkParchmentText,
    secondary = AntiqueBrassLight,
    onSecondary = InnsNavyDark,
    secondaryContainer = DarkElevatedSurface,
    onSecondaryContainer = DarkParchmentText,
    tertiary = Color(0xFF93B4E8),
    onTertiary = InnsNavyDark,
    background = DarkInkBg,
    onBackground = DarkParchmentText,
    surface = DarkSurface,
    onSurface = DarkParchmentText,
    surfaceVariant = DarkElevatedSurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkBorder,
    outlineVariant = DarkBorder,
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2)
)

val LegalShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun EWLegalTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) LegalDarkColorScheme else LegalLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LegalTypography,
        shapes = LegalShapes,
        content = content
    )
}
