package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.example.model.ReactionParticle
import kotlin.math.roundToInt
import kotlin.math.sin

val CINESYNC_EMOJIS = listOf("❤️", "😂", "😮", "🔥", "😭", "👏")
const val MAX_CONCURRENT_REACTIONS = 8

/**
 * Lightweight GPU-friendly floating emoji overlay strictly capped at 8 recycled slots.
 */
@Composable
fun FloatingReactionsLayer(
  particles: List<ReactionParticle>,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

    particles.take(MAX_CONCURRENT_REACTIONS).forEach { particle ->
      if (particle.active && particle.emoji.isNotEmpty()) {
        FloatingEmojiSlot(
          particle = particle,
          widthPx = widthPx,
          heightPx = heightPx,
        )
      }
    }
  }
}

@Composable
private fun FloatingEmojiSlot(
  particle: ReactionParticle,
  widthPx: Float,
  heightPx: Float,
) {
  val progress = remember(particle.id) { Animatable(0f) }

  LaunchedEffect(particle.id) {
    progress.snapTo(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
    )
  }

  val p = progress.value
  if (p >= 1f) return

  val x = (particle.laneFraction * widthPx * 0.65f) + (widthPx * 0.25f) + sin(p * 6.28f) * 28f
  val y = heightPx * (0.82f - (p * 0.68f))
  val alpha = when {
    p < 0.12f -> p / 0.12f
    p > 0.72f -> ((1f - p) / 0.28f).coerceIn(0f, 1f)
    else -> 1f
  }
  val scale = if (p < 0.15f) 0.65f + (p / 0.15f) * 0.55f else 1.15f - p * 0.2f

  Text(
    text = particle.emoji,
    fontSize = 30.sp,
    modifier = Modifier
      .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .alpha(alpha),
  )
}
