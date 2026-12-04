package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val IraDarkColorScheme = darkColorScheme(
    primary = IraCyan,
    onPrimary = DeepObsidian,
    primaryContainer = Color(0xFF102A3A),
    onPrimaryContainer = IraCyanBright,
    secondary = IraViolet,
    onSecondary = TextBright,
    secondaryContainer = Color(0xFF281746),
    onSecondaryContainer = Color(0xFFE9D5FF),
    tertiary = IraIndigo,
    background = DeepObsidian,
    onBackground = TextBright,
    surface = NebulaSurface,
    onSurface = TextBright,
    surfaceVariant = NebulaSurfaceElevated,
    onSurfaceVariant = TextDim,
    outline = Color(0xFF283558),
    error = ErrorCoral,
    onError = Color(0xFF2D0A10),
    errorContainer = ErrorContainerDark,
    onErrorContainer = ErrorCoral
)

private val IraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp)
)

@Composable
fun IraTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = IraDarkColorScheme,
        typography = IraTypography,
        shapes = IraShapes,
        content = content
    )
}
