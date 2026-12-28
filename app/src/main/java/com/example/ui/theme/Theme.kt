package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class SemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color
)

private val LightSemanticColors = SemanticColors(
    success = SuccessGreen,
    onSuccess = OnSuccessGreen,
    successContainer = SuccessGreenContainer,
    onSuccessContainer = OnSuccessGreenContainer,
    warning = WarningAmber,
    warningContainer = CreamSecondaryContainer,
    onWarningContainer = OnCreamSecondaryContainer
)

private val DarkSemanticColors = SemanticColors(
    success = DarkForestPrimary,
    onSuccess = DarkOnForestPrimary,
    successContainer = DarkSuccessContainer,
    onSuccessContainer = DarkOnSuccessContainer,
    warning = DarkMarigoldSecondary,
    warningContainer = DarkCreamContainer,
    onWarningContainer = DarkOnCreamContainer
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = ForestPrimary,
    onPrimary = OnForestPrimary,
    primaryContainer = MintPrimaryContainer,
    onPrimaryContainer = OnMintPrimaryContainer,
    secondary = MarigoldSecondary,
    onSecondary = OnMarigoldSecondary,
    secondaryContainer = CreamSecondaryContainer,
    onSecondaryContainer = OnCreamSecondaryContainer,
    error = ErrorRed,
    onError = OnErrorRed,
    errorContainer = ErrorRedContainer,
    onErrorContainer = OnErrorRedContainer,
    background = WarmSurface,
    onBackground = OnWarmSurface,
    surface = WarmSurface,
    onSurface = OnWarmSurface,
    surfaceVariant = SurfaceVariantSage,
    onSurfaceVariant = OnSurfaceVariantSage,
    surfaceContainerLowest = SurfaceLowest,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = OutlineSage,
    outlineVariant = OutlineVariantSage,
    inverseSurface = InverseDarkSurface,
    inverseOnSurface = InverseOnLightSurface
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkForestPrimary,
    onPrimary = DarkOnForestPrimary,
    primaryContainer = DarkMintContainer,
    onPrimaryContainer = DarkOnMintContainer,
    secondary = DarkMarigoldSecondary,
    onSecondary = DarkOnMarigoldSecondary,
    secondaryContainer = DarkCreamContainer,
    onSecondaryContainer = DarkOnCreamContainer,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    inverseSurface = InverseOnLightSurface,
    inverseOnSurface = InverseDarkSurface
)

val ClientFinderShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ClientFinderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ClientFinderTypography,
            shapes = ClientFinderShapes,
            content = content
        )
    }
}
