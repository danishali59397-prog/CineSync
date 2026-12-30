package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Immutable
data class PointerRipple(
  val id: Long,
  val xNorm: Float, // 0f..1f
  val yNorm: Float, // 0f..1f
  val senderName: String,
  val spawnedAtMs: Long = 0L,
  val isMine: Boolean = false,
)

/**
 * Pure-Kotlin coordinate clamping & payload encoder/decoder for the synced "Look Here!" laser pointer.
 * Strictly caps concurrent ripples to 3 for guaranteed smooth FPS on 4GB RAM devices.
 */
object ScreenPointerMath {
  const val MAX_CONCURRENT_RIPPLES = 3
  const val RIPPLE_DURATION_MS = 2500L

  fun clampNormalized(value: Float): Float =
    if (value.isNaN() || value.isInfinite()) 0.5f else value.coerceIn(0f, 1f)

  fun encodeCoords(x: Float, y: Float): String {
    val cx = clampNormalized(x)
    val cy = clampNormalized(y)
    return String.format(Locale.US, "%.4f,%.4f", cx, cy)
  }

  fun decodeCoords(raw: String): Pair<Float, Float>? {
    val parts = raw.trim().split(',')
    if (parts.size != 2) return null
    val x = parts[0].toFloatOrNull() ?: return null
    val y = parts[1].toFloatOrNull() ?: return null
    if (x.isNaN() || y.isNaN() || x.isInfinite() || y.isInfinite()) return null
    return clampNormalized(x) to clampNormalized(y)
  }

  fun appendCapped(existing: List<PointerRipple>, next: PointerRipple): List<PointerRipple> {
    val clamped = next.copy(
      xNorm = clampNormalized(next.xNorm),
      yNorm = clampNormalized(next.yNorm),
    )
    return (existing + clamped).takeLast(MAX_CONCURRENT_RIPPLES)
  }
}

@Composable
fun ScreenPointerOverlay(
  ripples: List<PointerRipple>,
  modifier: Modifier = Modifier,
) {
  val accentPrimary = MaterialTheme.colorScheme.primary
  val accentSecondary = MaterialTheme.colorScheme.secondary

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

    ripples.takeLast(ScreenPointerMath.MAX_CONCURRENT_RIPPLES).forEach { ripple ->
      SinglePointerRipple(
        ripple = ripple,
        widthPx = widthPx,
        heightPx = heightPx,
        color = if (ripple.isMine) accentPrimary else accentSecondary,
      )
    }
  }
}

@Composable
private fun SinglePointerRipple(
  ripple: PointerRipple,
  widthPx: Float,
  heightPx: Float,
  color: Color,
) {
  val progress = remember(ripple.id) { Animatable(0f) }

  LaunchedEffect(ripple.id) {
    progress.snapTo(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(
        durationMillis = ScreenPointerMath.RIPPLE_DURATION_MS.toInt(),
        easing = FastOutSlowInEasing,
      ),
    )
  }

  val p = progress.value
  if (p >= 1f) return
  val fade = if (p < 0.7f) 1f else ((1f - p) / 0.3f).coerceIn(0f, 1f)
  val cx = ripple.xNorm * widthPx
  val cy = ripple.yNorm * heightPx

  Canvas(modifier = Modifier.fillMaxSize()) {
    val center = Offset(cx, cy)
    val ring1 = (12f + p * 86f)
    val ring2 = (6f + ((p * 1.4f).coerceAtMost(1f)) * 52f)
    drawCircle(color = color.copy(alpha = fade * 0.25f), radius = ring1 * 0.65f, center = center)
    drawCircle(color = color.copy(alpha = fade * 0.85f), radius = ring1, center = center, style = Stroke(width = 4f))
    drawCircle(color = color.copy(alpha = fade * 0.9f), radius = ring2, center = center, style = Stroke(width = 3f))
    drawCircle(color = Color.White.copy(alpha = fade), radius = 8f, center = center)
  }

  val tagX = (cx - 48f).coerceIn(8f, (widthPx - 160f).coerceAtLeast(8f))
  val tagY = (cy - 76f).coerceIn(8f, (heightPx - 64f).coerceAtLeast(8f))
  Surface(
    color = Color(0xCC06070B),
    shape = RoundedCornerShape(999.dp),
    modifier = Modifier
      .offset { IntOffset(tagX.roundToInt(), tagY.roundToInt()) }
      .alpha(fade),
  ) {
    Text(
      text = ripple.senderName.ifBlank { "Partner" },
      style = MaterialTheme.typography.labelSmall,
      color = color,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
    )
  }
}
