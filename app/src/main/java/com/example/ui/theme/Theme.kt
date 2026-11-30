package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

@Immutable
data class KestrelExtendedColors(
    val emerald: Color = VerifiedEmerald,
    val emeraldContainer: Color = EmeraldContainer,
    val crimson: Color = CrimsonRose,
    val crimsonContainer: Color = CrimsonContainer,
    val diffAddedBg: Color = DiffAddedBg,
    val diffRemovedBg: Color = DiffRemovedBg,
    val amber: Color = SignalAmber,
    val amberContainer: Color = AmberContainer,
    val cyan: Color = TelemetryCyan,
    val cyanContainer: Color = CyanContainer,
    val borderSubtle: Color = SlateOutline,
    val textMuted: Color = SlateMuted,
    val textDim: Color = SlateDim,
    val surfaceDeep: Color = ObsidianVoid,
    val surfaceElevated: Color = ElevatedSlate,
)

val LocalKestrelColors = staticCompositionLocalOf { KestrelExtendedColors() }

private val KestrelDarkColorScheme = darkColorScheme(
    primary = ElectricTeal,
    onPrimary = OnTealDark,
    primaryContainer = TealContainer,
    onPrimaryContainer = ElectricTeal,
    secondary = SignalAmber,
    onSecondary = OnAmberDark,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = SignalAmber,
    tertiary = TelemetryCyan,
    onTertiary = ObsidianVoid,
    tertiaryContainer = CyanContainer,
    onTertiaryContainer = TelemetryCyan,
    background = ObsidianVoid,
    onBackground = SoftMist,
    surface = CarbonSurface,
    onSurface = SoftMist,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = SlateMuted,
    outline = SlateOutline,
    outlineVariant = SlateSubtle,
    error = CrimsonRose,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonRose,
)

private val KestrelShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun KestrelTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalKestrelColors provides KestrelExtendedColors()
    ) {
        MaterialTheme(
            colorScheme = KestrelDarkColorScheme,
            typography = KestrelTypography,
            shapes = KestrelShapes,
            content = content
        )
    }
}
