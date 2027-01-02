package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.cinema.AnimatedFaceEmoji
import com.example.cinema.AnimatedFaceEmojiCatalog
import com.example.cinema.EmojiMoodMotion
import com.example.cinema.ReactionComboTracker
import com.example.model.ReactionParticle
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

val CINESYNC_EMOJIS = AnimatedFaceEmojiCatalog.PRIMARY_ROW_EMOJIS
const val MAX_CONCURRENT_REACTIONS = ReactionComboTracker.MAX_ACTIVE_PARTICLES

/**
 * Lightweight GPU-only floating reaction overlay strictly capped at 18 recycled slots.
 * Bigger 54.sp..64.sp emojis with bouncy pop-in, mood-specific physics, sway/tilt,
 * fan spread, fade-out, and optional floating combo badge (`x2!`..`x6!`).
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
      animationSpec = tween(durationMillis = 2350, easing = FastOutSlowInEasing),
    )
  }

  val p = progress.value
  if (p >= 1f) return

  val motion = remember(particle.emoji) { AnimatedFaceEmojiCatalog.motionFor(particle.emoji) }
  val emojiSizeSp = particle.fontSizeSp.coerceIn(54f, 64f)

  // Pop-in physics: 0.4f -> 1.25f -> 1.0f with gentle settle
  val baseScale = when {
    p < 0.10f -> 0.40f + (p / 0.10f) * 0.85f
    p < 0.22f -> 1.25f - ((p - 0.10f) / 0.12f) * 0.25f
    else -> 1.0f - ((p - 0.22f) / 0.78f) * 0.14f
  }

  val moodScaleMul = when (motion) {
    EmojiMoodMotion.HEARTBEAT -> 1f + 0.14f * abs(sin(p * PI.toFloat() * 5f))
    EmojiMoodMotion.BOUNCE -> 1f + 0.08f * sin(p * PI.toFloat() * 6f)
    EmojiMoodMotion.POP -> if (p < 0.30f) 1.06f else 1f
    else -> 1f
  }

  val moodRotationZ = when (motion) {
    EmojiMoodMotion.SHAKE -> sin(p * PI.toFloat() * 14f) * 12f
    EmojiMoodMotion.WOBBLE -> sin(p * PI.toFloat() * 7f) * 11f
    EmojiMoodMotion.SWAY -> sin(p * PI.toFloat() * 3.5f) * 10f
    EmojiMoodMotion.BOUNCE -> sin(p * PI.toFloat() * 5f) * 9f
    EmojiMoodMotion.HEARTBEAT -> sin(p * PI.toFloat() * 3f) * 6f
    EmojiMoodMotion.POP -> sin(p * PI.toFloat() * 8f) * 8f
    EmojiMoodMotion.FLOAT -> sin(p * PI.toFloat() * 2.5f) * 7f
  }

  val shakeOffsetX = if (motion == EmojiMoodMotion.SHAKE) {
    sin(p * PI.toFloat() * 18f) * 14f * (1f - p * 0.6f)
  } else {
    0f
  }

  val swayOffsetX = sin(p * 6.28f + particle.laneFraction * 5f) * 26f
  val fanSpreadX = particle.fanDriftPx * (p * 1.15f).coerceAtMost(1f)
  val x = (particle.laneFraction * widthPx * 0.58f) + (widthPx * 0.18f) + swayOffsetX + fanSpreadX + shakeOffsetX
  val bounceY = if (motion == EmojiMoodMotion.BOUNCE) {
    -abs(sin(p * PI.toFloat() * 5f)) * 18f * (1f - p * 0.5f)
  } else {
    0f
  }
  val y = heightPx * (0.76f - (p * 0.72f)) + bounceY

  val alpha = when {
    p < 0.08f -> p / 0.08f
    p > 0.72f -> ((1f - p) / 0.28f).coerceIn(0f, 1f)
    else -> 1f
  }

  val finalScale = baseScale * moodScaleMul

  Box(
    modifier = Modifier
      .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
      .graphicsLayer {
        scaleX = finalScale
        scaleY = finalScale
        rotationZ = moodRotationZ.coerceIn(-12f, 12f)
        this.alpha = alpha
      },
  ) {
    Text(
      text = particle.emoji,
      fontSize = emojiSizeSp.sp,
    )
    if (particle.comboCount >= 2 && p < 0.78f) {
      Surface(
        color = Color(0xE60B0F1A),
        border = BorderStroke(1.2.dp, SyncCyan),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .align(Alignment.TopEnd)
          .offset(x = 8.dp, y = (-6).dp),
      ) {
        Text(
          text = "x${particle.comboCount}!",
          color = Color(0xFFFFD54F),
          fontSize = 12.sp,
          fontWeight = FontWeight.ExtraBold,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}

/**
 * 2 compact rows of 12 expressive Animated Face Emojis with lightweight GPU-only
 * `graphicsLayer` animations running strictly while this composable is in composition
 * (stops automatically when the reaction drawer closes / is disposed).
 */
@Composable
fun AnimatedFaceEmojiGrid(
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val transition = rememberInfiniteTransition(label = "animated_face_emojis")
  val phase by transition.animateFloat(
    initialValue = 0f,
    targetValue = (2.0 * PI).toFloat(),
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 2200, easing = LinearEasing),
      repeatMode = RepeatMode.Restart,
    ),
    label = "face_emoji_phase",
  )

  val rows = remember { AnimatedFaceEmojiCatalog.FACES.chunked(6) }

  Surface(
    color = OledSurfaceElevated.copy(alpha = 0.72f),
    border = BorderStroke(0.8.dp, OledBorder),
    shape = RoundedCornerShape(16.dp),
    modifier = modifier
      .fillMaxWidth()
      .testTag("animated_face_emoji_grid"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      rows.forEachIndexed { rowIdx, rowFaces ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          rowFaces.forEachIndexed { colIdx, face ->
            AnimatedFaceEmojiButton(
              face = face,
              phase = phase + (rowIdx * 0.9f) + (colIdx * 0.55f),
              onClick = { onSelect(face.emoji) },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AnimatedFaceEmojiButton(
  face: AnimatedFaceEmoji,
  phase: Float,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .heightIn(min = 48.dp)
      .semantics { contentDescription = "Send ${face.label} reaction" }
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        role = Role.Button,
        onClick = onClick,
      )
      .testTag("animated_face_emoji_${face.label.lowercase().replace(" ", "_")}"),
  ) {
    Text(
      text = face.emoji,
      fontSize = 25.sp,
      modifier = Modifier.graphicsLayer {
        when (face.motion) {
          EmojiMoodMotion.BOUNCE -> {
            translationY = -abs(sin(phase * 1.5f)) * 5.5f
            val s = 1f + 0.08f * abs(sin(phase * 1.5f))
            scaleX = s
            scaleY = s
          }
          EmojiMoodMotion.HEARTBEAT -> {
            val beat = 1f + 0.16f * abs(sin(phase * 1.2f)) * abs(sin(phase * 1.2f))
            scaleX = beat
            scaleY = beat
          }
          EmojiMoodMotion.SHAKE -> {
            translationX = sin(phase * 4.5f) * 3.2f
            rotationZ = sin(phase * 4.5f) * 7f
          }
          EmojiMoodMotion.POP -> {
            val pop = 0.94f + 0.18f * abs(sin(phase * 1.1f))
            scaleX = pop
            scaleY = pop
            rotationZ = sin(phase) * 4f
          }
          EmojiMoodMotion.WOBBLE -> {
            rotationZ = sin(phase * 1.4f) * 10f
            translationY = sin(phase * 1.4f) * 2.2f
          }
          EmojiMoodMotion.SWAY -> {
            rotationZ = sin(phase) * 9f
            translationX = sin(phase) * 3.0f
          }
          EmojiMoodMotion.FLOAT -> {
            translationY = sin(phase * 0.9f) * 4.5f
            rotationZ = sin(phase * 0.9f) * 4f
          }
        }
      },
    )
  }
}
