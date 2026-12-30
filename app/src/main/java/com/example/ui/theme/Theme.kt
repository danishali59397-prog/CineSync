package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val CineSyncOledScheme = darkColorScheme(
  primary = CinemaCoral,
  onPrimary = OledObsidian,
  primaryContainer = CinemaCoralDim,
  onPrimaryContainer = CinemaCoral,
  secondary = SyncCyan,
  onSecondary = OledObsidian,
  secondaryContainer = SyncCyanDim,
  onSecondaryContainer = SyncCyan,
  tertiary = LockGreen,
  onTertiary = OledObsidian,
  background = OledObsidian,
  onBackground = InkPrimary,
  surface = OledSurface,
  onSurface = InkPrimary,
  surfaceVariant = OledSurfaceElevated,
  onSurfaceVariant = InkSecondary,
  surfaceContainerLowest = OledObsidian,
  surfaceContainerLow = OledSurface,
  surfaceContainer = OledSurfaceElevated,
  surfaceContainerHigh = OledSurfaceHigh,
  surfaceContainerHighest = Color(0xFF232B40),
  outline = OledBorder,
  outlineVariant = Color(0xFF1A2030),
  error = ErrorRose,
  onError = OledObsidian,
)

private val CineSyncShapes = Shapes(
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(22.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CineSyncTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = CineSyncOledScheme,
    typography = CineSyncTypography,
    shapes = CineSyncShapes,
    content = content,
  )
}
