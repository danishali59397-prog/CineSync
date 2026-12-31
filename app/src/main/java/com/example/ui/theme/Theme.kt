package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class CinemaMoodTheme(
  val label: String,
  val subtitle: String,
  val swatchColor: Color,
) {
  OBSIDIAN_GOLD("Midnight Neo", "OLED Indigo", GoldPrimary),
  CRIMSON_IMAX("Crimson IMAX", "Theater Red", CrimsonPrimary),
  MIDNIGHT_NEON("Midnight Neon", "Cyber Cyan", NeonPrimary),
  COZY_AMBER("Cozy Amber", "Late Night", AmberPrimary),
}

private fun buildMoodScheme(
  bg: Color,
  surface: Color,
  elevated: Color,
  primary: Color,
  primaryDim: Color,
  secondary: Color,
  secondaryDim: Color,
  high: Color,
  highest: Color,
  border: Color,
) = darkColorScheme(
  primary = primary,
  onPrimary = bg,
  primaryContainer = primaryDim,
  onPrimaryContainer = primary,
  secondary = secondary,
  onSecondary = bg,
  secondaryContainer = secondaryDim,
  onSecondaryContainer = secondary,
  tertiary = LockGreen,
  onTertiary = bg,
  background = bg,
  onBackground = InkPrimary,
  surface = surface,
  onSurface = InkPrimary,
  surfaceVariant = elevated,
  onSurfaceVariant = InkSecondary,
  surfaceContainerLowest = bg,
  surfaceContainerLow = surface,
  surfaceContainer = elevated,
  surfaceContainerHigh = high,
  surfaceContainerHighest = highest,
  outline = border,
  outlineVariant = Color(0xFF1A2030),
  error = ErrorRose,
  onError = bg,
)

private val ObsidianGoldScheme = buildMoodScheme(
  bg = GoldBg,
  surface = GoldSurface,
  elevated = GoldSurfaceElevated,
  primary = GoldPrimary,
  primaryDim = GoldPrimaryDim,
  secondary = GoldSecondary,
  secondaryDim = GoldSecondaryDim,
  high = Color(0xFF192132),
  highest = Color(0xFF202A3F),
  border = Color(0x14FFFFFF),
).copy(
  onPrimary = Color.White,
  onPrimaryContainer = Color(0xFFC7D2FE),
)

private val CrimsonImaxScheme = buildMoodScheme(
  bg = CrimsonBg,
  surface = CrimsonSurface,
  elevated = CrimsonSurfaceElevated,
  primary = CrimsonPrimary,
  primaryDim = CrimsonPrimaryDim,
  secondary = CrimsonSecondary,
  secondaryDim = CrimsonSecondaryDim,
  high = Color(0xFF261A1F),
  highest = Color(0xFF322128),
  border = Color(0xFF3B262E),
)

private val MidnightNeonScheme = buildMoodScheme(
  bg = NeonBg,
  surface = NeonSurface,
  elevated = NeonSurfaceElevated,
  primary = NeonPrimary,
  primaryDim = NeonPrimaryDim,
  secondary = NeonSecondary,
  secondaryDim = NeonSecondaryDim,
  high = Color(0xFF1A2444),
  highest = Color(0xFF223057),
  border = Color(0xFF253459),
)

private val CozyAmberScheme = buildMoodScheme(
  bg = AmberBg,
  surface = AmberSurface,
  elevated = AmberSurfaceElevated,
  primary = AmberPrimary,
  primaryDim = AmberPrimaryDim,
  secondary = AmberSecondary,
  secondaryDim = AmberSecondaryDim,
  high = Color(0xFF2A2016),
  highest = Color(0xFF36291C),
  border = Color(0xFF3E3021),
)

private val CineSyncShapes = Shapes(
  small = RoundedCornerShape(12.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CineSyncTheme(
  moodTheme: CinemaMoodTheme = CinemaMoodTheme.OBSIDIAN_GOLD,
  content: @Composable () -> Unit,
) {
  val scheme = when (moodTheme) {
    CinemaMoodTheme.OBSIDIAN_GOLD -> ObsidianGoldScheme
    CinemaMoodTheme.CRIMSON_IMAX -> CrimsonImaxScheme
    CinemaMoodTheme.MIDNIGHT_NEON -> MidnightNeonScheme
    CinemaMoodTheme.COZY_AMBER -> CozyAmberScheme
  }
  MaterialTheme(
    colorScheme = scheme,
    typography = CineSyncTypography,
    shapes = CineSyncShapes,
    content = content,
  )
}

