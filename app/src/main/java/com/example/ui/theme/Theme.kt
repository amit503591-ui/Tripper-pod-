package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = CopperAmber,
    onPrimary = Color.White,
    primaryContainer = CopperAmberContainer,
    onPrimaryContainer = OnCopperAmber,
    secondary = PodMint,
    onSecondary = Color.White,
    secondaryContainer = PodMintContainer,
    onSecondaryContainer = OnPodMint,
    tertiary = BrassMid,
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = DaylightInk,
    surface = DaylightSurface,
    onSurface = DaylightInk,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightMuted,
    surfaceContainerLowest = DaylightSurface,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurface,
    surfaceContainerHigh = DaylightSurfaceVariant,
    outline = DaylightBorder,
    outlineVariant = DaylightBorderSubtle,
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = Color(0xFF690005)
)

val TripperShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun TripperSyncTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        typography = TripperTypography,
        shapes = TripperShapes,
        content = content
    )
}
