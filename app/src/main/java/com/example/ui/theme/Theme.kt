package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.domain.model.NightDisplayMode
import java.util.Calendar

private val ColorOutlineSubtle = Color(0xFF232A36)

private val CockpitDarkColorScheme = darkColorScheme(
    primary = CopperAmber,
    onPrimary = OnCopperAmber,
    primaryContainer = CopperAmberContainer,
    onPrimaryContainer = CopperAmber,
    secondary = PodMint,
    onSecondary = OnPodMint,
    secondaryContainer = PodMintContainer,
    onSecondaryContainer = PodMint,
    tertiary = BrassLight,
    onTertiary = OnCopperAmber,
    background = ObsidianBg,
    onBackground = GaugeIvory,
    surface = ObsidianSurface,
    onSurface = GaugeIvory,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = SteelMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = MachinedBorder,
    outlineVariant = ColorOutlineSubtle,
    error = SignalCrimson,
    onError = GaugeIvory,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimson
)

// Stealth Night Vision mode — deep pitch-black OLED surfaces with muted crimson-amber accents
private val StealthNightColorScheme = darkColorScheme(
    primary = Color(0xFFD95B43),
    onPrimary = Color(0xFF1A0704),
    primaryContainer = Color(0xFF2B110D),
    onPrimaryContainer = Color(0xFFE87E68),
    secondary = Color(0xFFC98A3A),
    onSecondary = Color(0xFF1A1003),
    secondaryContainer = Color(0xFF291C0B),
    onSecondaryContainer = Color(0xFFDDA254),
    tertiary = Color(0xFFA8473B),
    onTertiary = Color(0xFF1A0704),
    background = Color(0xFF040507),
    onBackground = Color(0xFFD6C8C0),
    surface = Color(0xFF0A0B0E),
    onSurface = Color(0xFFD6C8C0),
    surfaceVariant = Color(0xFF13151B),
    onSurfaceVariant = Color(0xFF8C7E78),
    surfaceContainerLowest = Color(0xFF040507),
    surfaceContainerLow = Color(0xFF0A0B0E),
    surfaceContainer = Color(0xFF13151B),
    surfaceContainerHigh = Color(0xFF1A1D24),
    outline = Color(0xFF332322),
    outlineVariant = Color(0xFF211716),
    error = Color(0xFFE54D42),
    onError = Color(0xFF1A0504),
    errorContainer = Color(0xFF3A1210),
    onErrorContainer = Color(0xFFFF8A80)
)

private val DaylightColorScheme = lightColorScheme(
    primary = CopperAmberDeep,
    onPrimary = DaylightSurface,
    primaryContainer = Color(0xFFFFE3BF),
    onPrimaryContainer = OnCopperAmber,
    secondary = Color(0xFF0E7C5B),
    onSecondary = DaylightSurface,
    secondaryContainer = Color(0xFFC5F4E4),
    onSecondaryContainer = OnPodMint,
    tertiary = BrassMid,
    onTertiary = DaylightSurface,
    background = DaylightBg,
    onBackground = DaylightInk,
    surface = DaylightSurface,
    onSurface = DaylightInk,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = DaylightMuted,
    surfaceContainerLowest = DaylightSurface,
    surfaceContainerLow = DaylightBg,
    surfaceContainer = DaylightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDFD9CC),
    outline = Color(0xFFC6BFAF),
    outlineVariant = Color(0xFFDDD6C8),
    error = SignalCrimson,
    onError = DaylightSurface,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF690005)
)

val TripperShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun TripperSyncTheme(
    nightMode: NightDisplayMode = NightDisplayMode.COCKPIT_DARK,
    content: @Composable () -> Unit
) {
    val resolvedMode = remember(nightMode) {
        if (nightMode == NightDisplayMode.AUTO_DUSK) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            when {
                hour in 6..17 -> NightDisplayMode.DAYLIGHT
                hour in 18..20 -> NightDisplayMode.COCKPIT_DARK
                else -> NightDisplayMode.STEALTH_NIGHT
            }
        } else {
            nightMode
        }
    }

    val colorScheme = when (resolvedMode) {
        NightDisplayMode.DAYLIGHT -> DaylightColorScheme
        NightDisplayMode.STEALTH_NIGHT -> StealthNightColorScheme
        else -> CockpitDarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TripperTypography,
        shapes = TripperShapes,
        content = content
    )
}
