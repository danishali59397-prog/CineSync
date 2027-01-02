package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.LensBlur
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.ActiveCinemaFx
import com.example.model.CinemaFxType
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Compact room top-bar trigger button opening the 6-option cinematic FX menu.
 * No emojis — monochrome Material vector icons only.
 */
@Composable
fun CinemaFxMenuButton(
  fxCooldownUntilMs: Long,
  isFxActive: Boolean,
  onSelectFx: (CinemaFxType) -> Unit,
  tint: Color = SyncCyan,
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  var nowTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

  // Update countdown label only while dropdown is open (zero idle cost).
  LaunchedEffect(expanded, fxCooldownUntilMs) {
    while (expanded) {
      val now = System.currentTimeMillis()
      nowTickMs = now
      if (now >= fxCooldownUntilMs && !isFxActive) break
      delay(400L)
    }
  }

  val remainingSec = ((fxCooldownUntilMs - nowTickMs).coerceAtLeast(0L) + 999L) / 1000L
  val coolingDown = remainingSec > 0L || isFxActive

  Box(modifier = modifier) {
    IconButton(
      onClick = {
        nowTickMs = System.currentTimeMillis()
        expanded = true
      },
      modifier = Modifier.testTag("cinema_fx_button"),
    ) {
      Icon(
        imageVector = Icons.Rounded.AutoAwesome,
        contentDescription = "Cinema FX",
        tint = if (coolingDown) tint.copy(alpha = 0.55f) else tint,
      )
    }

    DropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      shape = RoundedCornerShape(14.dp),
      containerColor = OledSurfaceElevated,
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Cinema FX",
          style = MaterialTheme.typography.labelLarge,
          color = Color(0xFFF3F6FC),
          fontWeight = FontWeight.Bold,
        )
        if (coolingDown) {
          Text(
            text = if (isFxActive) "Active" else "Wait ${remainingSec}s",
            fontSize = 11.sp,
            color = SyncCyan,
            fontWeight = FontWeight.Medium,
          )
        }
      }
      HorizontalDivider(color = OledBorder, thickness = 0.6.dp)
      CinemaFxType.entries.forEach { fxType ->
        DropdownMenuItem(
          enabled = !coolingDown,
          leadingIcon = {
            Icon(
              imageVector = fxType.menuIcon(),
              contentDescription = null,
              tint = if (coolingDown) Color(0xFF64748B) else fxType.accentTint(),
              modifier = Modifier.size(19.dp),
            )
          },
          text = {
            Column {
              Text(
                text = fxType.displayLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (coolingDown) Color(0xFF64748B) else Color(0xFFF3F6FC),
              )
              Text(
                text = fxType.shortSubtitle,
                fontSize = 10.5.sp,
                color = Color(0xFF94A3B8),
              )
            }
          },
          onClick = {
            expanded = false
            onSelectFx(fxType)
          },
          modifier = Modifier.testTag("cinema_fx_option_${fxType.name.lowercase()}"),
        )
      }
    }
  }
}

private fun CinemaFxType.menuIcon(): ImageVector = when (this) {
  CinemaFxType.HORROR_FACE -> Icons.Rounded.VisibilityOff
  CinemaFxType.SCREEN_CRACK -> Icons.Rounded.BrokenImage
  CinemaFxType.ROMANTIC -> Icons.Rounded.LensBlur
  CinemaFxType.SAD_RAIN -> Icons.Rounded.WaterDrop
  CinemaFxType.FUNNY_POP -> Icons.Rounded.Celebration
  CinemaFxType.SHOCK_ACTION -> Icons.Rounded.Bolt
}

private fun CinemaFxType.accentTint(): Color = when (this) {
  CinemaFxType.HORROR_FACE -> Color(0xFFCBD5E1)
  CinemaFxType.SCREEN_CRACK -> Color(0xFF93C5FD)
  CinemaFxType.ROMANTIC -> Color(0xFFFDA4AF)
  CinemaFxType.SAD_RAIN -> Color(0xFF7DD3FC)
  CinemaFxType.FUNNY_POP -> Color(0xFFFDE047)
  CinemaFxType.SHOCK_ACTION -> Color(0xFFF8FAFC)
}

/**
 * Isolated full-screen non-blocking Cinema FX overlay.
 * - Composes NOTHING when idle (`activeFx == null || !isAppInForeground`).
 * - Zero touch interception (users can tap/pause/chat underneath).
 * - GPU-composited `graphicsLayer` animations & cached vector geometry (zero blur / zero GIFs / zero per-frame allocations).
 * - Immediately cancels on `ON_STOP` and `onDispose`.
 */
@Composable
fun CinemaFxOverlay(
  activeFx: ActiveCinemaFx?,
  isAppInForeground: Boolean,
  onFxFinished: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (activeFx == null || !isAppInForeground) return

  val fx = activeFx
  val lifecycleOwner = LocalLifecycleOwner.current
  val context = androidx.compose.ui.platform.LocalContext.current
  val progress = remember(fx.fxId) { Animatable(0f) }

  DisposableEffect(lifecycleOwner, fx.fxId) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        onFxFinished(fx.fxId)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(fx.fxId) {
    val leadDelay = (fx.executeAtMs - System.currentTimeMillis()).coerceIn(0L, 450L)
    if (leadDelay > 0L) delay(leadDelay)
    if (fx.fxType == CinemaFxType.HORROR_FACE ||
      fx.fxType == CinemaFxType.SCREEN_CRACK ||
      fx.fxType == CinemaFxType.SHOCK_ACTION
    ) {
      com.example.cinema.CinemaHaptics.pulseFxImpact(context, enabled = true)
    }
    progress.snapTo(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(
        durationMillis = fx.durationMs.toInt().coerceIn(500, 10_000),
        easing = LinearEasing,
      ),
    )
    onFxFinished(fx.fxId)
  }

  Box(modifier = modifier.fillMaxSize()) {
    when (fx.fxType) {
      CinemaFxType.HORROR_FACE -> HorrorFaceOverlayLayer(progress = progress::value)
      CinemaFxType.SCREEN_CRACK -> ScreenCrackOverlayLayer(fxId = fx.fxId, progress = progress::value)
      CinemaFxType.ROMANTIC -> RomanticBokehOverlayLayer(fxId = fx.fxId, progress = progress::value)
      CinemaFxType.SAD_RAIN -> SadRainOverlayLayer(fxId = fx.fxId, progress = progress::value)
      CinemaFxType.FUNNY_POP -> FunnyPopConfettiOverlayLayer(fxId = fx.fxId, progress = progress::value)
      CinemaFxType.SHOCK_ACTION -> ShockActionOverlayLayer(fxId = fx.fxId, progress = progress::value)
    }
  }
}

// ---------------------------------------------------------------------------
// 1. HORROR_FACE (5000ms) — Monochrome painterly spectral face (no emojis)
//    0–250ms dim flash -> slow eerie zoom 0.90f..1.12f + alpha flicker 0.40..0.60 -> fade out
// ---------------------------------------------------------------------------
@Composable
private fun HorrorFaceOverlayLayer(progress: () -> Float) {
  // Vignette layer (pure GPU alpha)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val t = progress()
        alpha = when {
          t < 0.05f -> (t / 0.05f) * 0.72f
          t < 0.84f -> 0.56f + 0.10f * sin(t * 28f)
          else -> ((1f - t) / 0.16f).coerceIn(0f, 1f) * 0.56f
        }
      }
      .drawWithCache {
        val radius = maxOf(size.width, size.height) * 0.78f
        val vignette = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to Color.Transparent,
            0.46f to Color(0x5504060A),
            1.0f to Color(0xD8020306),
          ),
          center = Offset(size.width * 0.5f, size.height * 0.48f),
          radius = radius,
        )
        onDrawBehind {
          drawRect(brush = vignette)
        }
      },
  )

  // Cached vector/painterly spectral face transformed purely on GPU layer
  Box(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val t = progress()
        val scale = 0.90f + 0.22f * ((t - 0.05f).coerceIn(0f, 0.95f) / 0.95f)
        scaleX = scale
        scaleY = scale
        translationX = sin(t * 21f) * 3.5f
        alpha = when {
          t < 0.05f -> (t / 0.05f) * 0.56f
          t < 0.84f -> {
            val flicker = 0.50f + 0.07f * sin(t * 51f) + 0.03f * cos(t * 89f)
            flicker.coerceIn(0.40f, 0.60f)
          }
          else -> ((1f - t) / 0.16f).coerceIn(0f, 1f) * 0.50f
        }
      }
      .drawWithCache {
        val cx = size.width * 0.5f
        val cy = size.height * 0.48f
        val fh = minOf(size.height * 0.66f, size.width * 0.92f)
        val fw = fh * 0.66f

        val outerMist = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to Color(0x880B0D12),
            0.55f to Color(0x6605070A),
            1.0f to Color.Transparent,
          ),
          center = Offset(cx, cy),
          radius = fh * 0.82f,
        )

        // Gaunt pale spectral cranium & cheekbone silhouette
        val facePath = Path().apply {
          moveTo(cx, cy - fh * 0.48f)
          cubicTo(cx + fw * 0.48f, cy - fh * 0.46f, cx + fw * 0.52f, cy - fh * 0.06f, cx + fw * 0.41f, cy + fh * 0.12f)
          cubicTo(cx + fw * 0.34f, cy + fh * 0.24f, cx + fw * 0.29f, cy + fh * 0.42f, cx, cy + fh * 0.51f)
          cubicTo(cx - fw * 0.29f, cy + fh * 0.42f, cx - fw * 0.34f, cy + fh * 0.24f, cx - fw * 0.41f, cy + fh * 0.12f)
          cubicTo(cx - fw * 0.52f, cy - fh * 0.06f, cx - fw * 0.48f, cy - fh * 0.46f, cx, cy - fh * 0.48f)
          close()
        }
        val skinBrush = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to Color(0xD6CBD3DC),
            0.42f to Color(0xAD9EA7B3),
            0.78f to Color(0x66565E6A),
            1.0f to Color.Transparent,
          ),
          center = Offset(cx, cy - fh * 0.10f),
          radius = fh * 0.62f,
        )

        // Hollow left & right eye sockets
        val leftEye = Path().apply {
          moveTo(cx - fw * 0.31f, cy - fh * 0.08f)
          cubicTo(cx - fw * 0.24f, cy - fh * 0.19f, cx - fw * 0.08f, cy - fh * 0.16f, cx - fw * 0.07f, cy - fh * 0.05f)
          cubicTo(cx - fw * 0.08f, cy + fh * 0.05f, cx - fw * 0.25f, cy + fh * 0.04f, cx - fw * 0.31f, cy - fh * 0.08f)
          close()
        }
        val rightEye = Path().apply {
          moveTo(cx + fw * 0.31f, cy - fh * 0.08f)
          cubicTo(cx + fw * 0.24f, cy - fh * 0.19f, cx + fw * 0.08f, cy - fh * 0.16f, cx + fw * 0.07f, cy - fh * 0.05f)
          cubicTo(cx + fw * 0.08f, cy + fh * 0.05f, cx + fw * 0.25f, cy + fh * 0.04f, cx + fw * 0.31f, cy - fh * 0.08f)
          close()
        }

        // Shadowed gaunt cheek hollows
        val leftCheekHollow = Brush.radialGradient(
          colors = listOf(Color(0x990A0C10), Color.Transparent),
          center = Offset(cx - fw * 0.25f, cy + fh * 0.13f),
          radius = fw * 0.26f,
        )
        val rightCheekHollow = Brush.radialGradient(
          colors = listOf(Color(0x990A0C10), Color.Transparent),
          center = Offset(cx + fw * 0.25f, cy + fh * 0.13f),
          radius = fw * 0.26f,
        )

        // Subtle nasal shadow
        val nosePath = Path().apply {
          moveTo(cx, cy - fh * 0.03f)
          lineTo(cx - fw * 0.055f, cy + fh * 0.12f)
          quadraticTo(cx, cy + fh * 0.15f, cx + fw * 0.055f, cy + fh * 0.12f)
          close()
        }

        // Gaunt parted mouth shadow
        val mouthPath = Path().apply {
          moveTo(cx - fw * 0.15f, cy + fh * 0.26f)
          cubicTo(cx - fw * 0.08f, cy + fh * 0.19f, cx + fw * 0.08f, cy + fh * 0.19f, cx + fw * 0.15f, cy + fh * 0.26f)
          cubicTo(cx + fw * 0.11f, cy + fh * 0.40f, cx - fw * 0.11f, cy + fh * 0.40f, cx - fw * 0.15f, cy + fh * 0.26f)
          close()
        }

        val mistTopLeft = Path().apply {
          moveTo(cx - fw * 0.42f, cy - fh * 0.36f)
          quadraticTo(cx - fw * 0.68f, cy - fh * 0.08f, cx - fw * 0.48f, cy + fh * 0.44f)
          quadraticTo(cx - fw * 0.28f, cy + fh * 0.28f, cx - fw * 0.30f, cy - fh * 0.10f)
          close()
        }
        val mistTopRight = Path().apply {
          moveTo(cx + fw * 0.42f, cy - fh * 0.36f)
          quadraticTo(cx + fw * 0.68f, cy - fh * 0.08f, cx + fw * 0.48f, cy + fh * 0.44f)
          quadraticTo(cx + fw * 0.28f, cy + fh * 0.28f, cx + fw * 0.30f, cy - fh * 0.10f)
          close()
        }

        val leftCheekLight = Brush.radialGradient(
          colors = listOf(Color(0x66E2E8F0), Color.Transparent),
          center = Offset(cx - fw * 0.18f, cy + fh * 0.04f),
          radius = fw * 0.19f,
        )
        val rightCheekLight = Brush.radialGradient(
          colors = listOf(Color(0x66E2E8F0), Color.Transparent),
          center = Offset(cx + fw * 0.18f, cy + fh * 0.04f),
          radius = fw * 0.19f,
        )

        onDrawBehind {
          drawCircle(brush = outerMist, radius = fh * 0.82f, center = Offset(cx, cy))
          drawPath(path = mistTopLeft, color = Color(0x66050608))
          drawPath(path = mistTopRight, color = Color(0x66050608))
          drawPath(path = facePath, brush = skinBrush)
          // Cheekbone dim highlights
          drawCircle(brush = leftCheekLight, radius = fw * 0.19f, center = Offset(cx - fw * 0.18f, cy + fh * 0.04f))
          drawCircle(brush = rightCheekLight, radius = fw * 0.19f, center = Offset(cx + fw * 0.18f, cy + fh * 0.04f))
          drawCircle(brush = leftCheekHollow, radius = fw * 0.26f, center = Offset(cx - fw * 0.25f, cy + fh * 0.13f))
          drawCircle(brush = rightCheekHollow, radius = fw * 0.26f, center = Offset(cx + fw * 0.25f, cy + fh * 0.13f))
          // Deep hollow eye sockets + ghostly pinpoint sheen
          drawPath(path = leftEye, color = Color(0xEB040507))
          drawPath(path = rightEye, color = Color(0xEB040507))
          drawCircle(color = Color(0x88DCE3EC), radius = fw * 0.018f, center = Offset(cx - fw * 0.19f, cy - fh * 0.065f))
          drawCircle(color = Color(0x88DCE3EC), radius = fw * 0.018f, center = Offset(cx + fw * 0.19f, cy - fh * 0.065f))
          drawPath(path = nosePath, color = Color(0xA607080C))
          drawPath(path = mouthPath, color = Color(0xDC050609))
        }
      },
  )
}

// ---------------------------------------------------------------------------
// 2. SCREEN_CRACK (6000ms) — Shattered glass spiderweb with dual shadow/specular pass
//    0–180ms ±6.dp micro-shake -> hold alpha 0.72f -> fade out 5200–6000ms
// ---------------------------------------------------------------------------
private class GlassCrackRay(
  val pointsNorm: List<Offset>,
  val strokeWidthPx: Float,
  val forks: List<Pair<Offset, Offset>>,
)

@Composable
private fun ScreenCrackOverlayLayer(fxId: String, progress: () -> Float) {
  val shakePx = with(LocalDensity.current) { 6.dp.toPx() }
  val geometry = remember(fxId) {
    val rng = Random(fxId.hashCode())
    val impact = Offset(0.62f, 0.38f)
    val rayCount = 14
    val baseAngles = FloatArray(rayCount) { i ->
      val step = (2f * PI.toFloat()) / rayCount
      i * step + (rng.nextFloat() - 0.5f) * step * 0.42f
    }
    val rays = List(rayCount) { i ->
      val angle = baseAngles[i]
      val segments = 7
      val pts = ArrayList<Offset>(segments + 1)
      val forks = ArrayList<Pair<Offset, Offset>>()
      pts.add(impact)
      var r = 0.03f
      for (s in 1..segments) {
        r += 0.09f + rng.nextFloat() * 0.075f
        val jitterA = angle + (rng.nextFloat() - 0.5f) * 0.14f
        val p = Offset(impact.x + cos(jitterA) * r * 1.15f, impact.y + sin(jitterA) * r * 1.15f)
        pts.add(p)
        if (s in 2..5 && rng.nextFloat() > 0.35f) {
          val forkAngle = jitterA + (if (rng.nextBoolean()) 1f else -1f) * (0.35f + rng.nextFloat() * 0.45f)
          val forkLen = 0.07f + rng.nextFloat() * 0.10f
          forks.add(p to Offset(p.x + cos(forkAngle) * forkLen, p.y + sin(forkAngle) * forkLen))
        }
      }
      GlassCrackRay(
        pointsNorm = pts,
        strokeWidthPx = if (i % 3 == 0) 2.5f else 1.55f,
        forks = forks,
      )
    }
    val ringIndices = listOf(1, 2, 3, 4, 5)
    Pair(impact, rays to ringIndices)
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val t = progress()
        alpha = when {
          t < 0.03f -> 0.85f
          t < 0.867f -> 0.72f
          else -> ((1f - t) / 0.133f).coerceIn(0f, 1f) * 0.72f
        }
        translationX = if (t < 0.03f) {
          val decay = 1f - (t / 0.03f)
          sin(t * 280f) * shakePx * decay
        } else {
          0f
        }
      }
      .drawWithCache {
        val (impactNorm, pair) = geometry
        val (rays, ringIndices) = pair
        val w = size.width
        val h = size.height
        val impactPt = Offset(impactNorm.x * w, impactNorm.y * h)

        val shadowLines = mutableListOf<Pair<Offset, Offset>>()
        val highlightLines = mutableListOf<Triple<Offset, Offset, Float>>()

        rays.forEach { ray ->
          for (i in 0 until ray.pointsNorm.lastIndex) {
            val a = Offset(ray.pointsNorm[i].x * w, ray.pointsNorm[i].y * h)
            val b = Offset(ray.pointsNorm[i + 1].x * w, ray.pointsNorm[i + 1].y * h)
            shadowLines.add(a + Offset(1.5f, 1.5f) to b + Offset(1.5f, 1.5f))
            highlightLines.add(Triple(a, b, ray.strokeWidthPx))
          }
          ray.forks.forEach { (fa, fb) ->
            val a = Offset(fa.x * w, fa.y * h)
            val b = Offset(fb.x * w, fb.y * h)
            shadowLines.add(a + Offset(1.2f, 1.2f) to b + Offset(1.2f, 1.2f))
            highlightLines.add(Triple(a, b, 1.0f))
          }
        }

        // Irregular concentric spiderweb rings connecting adjacent rays
        ringIndices.forEach { segIdx ->
          for (i in rays.indices) {
            if ((i + segIdx) % 5 == 0) continue // natural fracture gap
            val p1 = rays[i].pointsNorm.getOrNull(segIdx) ?: continue
            val p2 = rays[(i + 1) % rays.size].pointsNorm.getOrNull(segIdx) ?: continue
            val a = Offset(p1.x * w, p1.y * h)
            val b = Offset(p2.x * w, p2.y * h)
            shadowLines.add(a + Offset(1.1f, 1.1f) to b + Offset(1.1f, 1.1f))
            highlightLines.add(Triple(a, b, if (segIdx <= 2) 1.6f else 1.05f))
          }
        }

        val craterGlow = Brush.radialGradient(
          colors = listOf(Color(0xCCFFFFFF), Color(0x55DCE8F8), Color.Transparent),
          center = impactPt,
          radius = minOf(w, h) * 0.085f,
        )

        onDrawBehind {
          // Hairline dark shadows for realistic glass depth
          shadowLines.forEach { (a, b) ->
            drawLine(color = Color(0x88000000), start = a, end = b, strokeWidth = 1.9f, cap = StrokeCap.Round)
          }
          // Crisp specular white edges
          highlightLines.forEach { (a, b, sw) ->
            drawLine(color = Color(0xDCF1F5F9), start = a, end = b, strokeWidth = sw, cap = StrokeCap.Round)
          }
          // Impact chip crater
          drawCircle(brush = craterGlow, radius = minOf(w, h) * 0.085f, center = impactPt)
          drawCircle(
            color = Color(0xEEFFFFFF),
            radius = minOf(w, h) * 0.018f,
            center = impactPt,
            style = Stroke(width = 2.1f),
          )
        }
      },
  )
}

// ---------------------------------------------------------------------------
// 3. ROMANTIC (4000ms) — Soft rose/gold light leaks + 8 rising bokeh circles (no hearts)
// ---------------------------------------------------------------------------
private data class BokehSpec(
  val xNorm: Float,
  val startYNorm: Float,
  val riseNorm: Float,
  val driftNorm: Float,
  val radiusNorm: Float,
  val color: Color,
  val peakAlpha: Float,
)

@Composable
private fun RomanticBokehOverlayLayer(fxId: String, progress: () -> Float) {
  val specs = remember(fxId) {
    val palette = listOf(
      Color(0xFFFDA4AF),
      Color(0xFFFBCFE8),
      Color(0xFFFDE68A),
      Color(0xFFF9A8D4),
    )
    val rng = Random(fxId.hashCode() + 17)
    List(8) { i ->
      BokehSpec(
        xNorm = 0.08f + rng.nextFloat() * 0.84f,
        startYNorm = 0.72f + rng.nextFloat() * 0.36f,
        riseNorm = 0.48f + rng.nextFloat() * 0.38f,
        driftNorm = (rng.nextFloat() - 0.5f) * 0.14f,
        radiusNorm = 0.055f + rng.nextFloat() * 0.065f,
        color = palette[i % palette.size],
        peakAlpha = 0.22f + rng.nextFloat() * 0.16f,
      )
    }
  }

  Canvas(modifier = Modifier.fillMaxSize()) {
    val t = progress()
    val envelope = when {
      t < 0.18f -> t / 0.18f
      t < 0.78f -> 1f
      else -> ((1f - t) / 0.22f).coerceIn(0f, 1f)
    }
    val w = size.width
    val h = size.height
    val baseR = minOf(w, h)

    // Soft rose top-left & warm champagne bottom-right light leaks
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFFFB7185).copy(alpha = 0.26f * envelope), Color.Transparent),
        center = Offset(w * 0.10f, h * 0.14f),
        radius = baseR * 0.92f,
      ),
      radius = baseR * 0.92f,
      center = Offset(w * 0.10f, h * 0.14f),
    )
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFFFCD34D).copy(alpha = 0.22f * envelope), Color.Transparent),
        center = Offset(w * 0.92f, h * 0.88f),
        radius = baseR * 0.85f,
      ),
      radius = baseR * 0.85f,
      center = Offset(w * 0.92f, h * 0.88f),
    )

    // Rising soft translucent bokeh orbs
    specs.forEach { b ->
      val r = baseR * b.radiusNorm
      val x = w * (b.xNorm + sin(t * PI.toFloat() * 2f) * b.driftNorm * 0.5f)
      val y = h * (b.startYNorm - b.riseNorm * t)
      val a = b.peakAlpha * envelope
      drawCircle(
        brush = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to b.color.copy(alpha = a * 0.45f),
            0.72f to b.color.copy(alpha = a),
            0.92f to b.color.copy(alpha = a * 0.7f),
            1.0f to Color.Transparent,
          ),
          center = Offset(x, y),
          radius = r,
        ),
        radius = r,
        center = Offset(x, y),
      )
    }
  }
}

// ---------------------------------------------------------------------------
// 4. SAD_RAIN (5000ms) — Cool blue mist vignette + 16 sliding glass rain streaks
// ---------------------------------------------------------------------------
private data class RainDropSpec(
  val xNorm: Float,
  val phase: Float,
  val speed: Float,
  val lengthNorm: Float,
  val widthPx: Float,
  val alpha: Float,
)

@Composable
private fun SadRainOverlayLayer(fxId: String, progress: () -> Float) {
  val drops = remember(fxId) {
    val rng = Random(fxId.hashCode() + 31)
    List(16) {
      RainDropSpec(
        xNorm = 0.04f + rng.nextFloat() * 0.92f,
        phase = rng.nextFloat(),
        speed = 1.25f + rng.nextFloat() * 1.15f,
        lengthNorm = 0.09f + rng.nextFloat() * 0.14f,
        widthPx = 1.4f + rng.nextFloat() * 1.8f,
        alpha = 0.30f + rng.nextFloat() * 0.32f,
      )
    }
  }

  Canvas(modifier = Modifier.fillMaxSize()) {
    val t = progress()
    val envelope = when {
      t < 0.12f -> t / 0.12f
      t < 0.82f -> 1f
      else -> ((1f - t) / 0.18f).coerceIn(0f, 1f)
    }
    val w = size.width
    val h = size.height

    // Cool blue-gray mist vignette keeping the movie center clear
    drawRect(
      brush = Brush.radialGradient(
        colorStops = arrayOf(
          0.0f to Color(0xFF0F2942).copy(alpha = 0.06f * envelope),
          0.55f to Color(0xFF0C1F35).copy(alpha = 0.24f * envelope),
          1.0f to Color(0xFF071321).copy(alpha = 0.48f * envelope),
        ),
        center = Offset(w * 0.5f, h * 0.5f),
        radius = maxOf(w, h) * 0.78f,
      ),
    )

    // Sliding glass rain streaks with soft glowing droplet beads
    drops.forEach { d ->
      val travel = (d.phase + t * d.speed) % 1.25f
      val headY = (travel - 0.12f) * h
      val tailY = headY - d.lengthNorm * h
      val x = d.xNorm * w
      val tiltX = x - d.lengthNorm * h * 0.055f
      val a = d.alpha * envelope
      drawLine(
        brush = Brush.linearGradient(
          colors = listOf(Color.Transparent, Color(0xFFBAE6FD).copy(alpha = a)),
          start = Offset(tiltX, tailY),
          end = Offset(x, headY),
        ),
        start = Offset(tiltX, tailY),
        end = Offset(x, headY),
        strokeWidth = d.widthPx,
        cap = StrokeCap.Round,
      )
      drawCircle(
        color = Color(0xFFE0F2FE).copy(alpha = a * 1.15f),
        radius = d.widthPx * 1.35f,
        center = Offset(x, headY),
      )
    }
  }
}

// ---------------------------------------------------------------------------
// 5. FUNNY_POP (3500ms) — Confetti ribbons from top corners + warm spotlight glow
// ---------------------------------------------------------------------------
private data class ConfettiSpec(
  val startX: Float,
  val vx: Float,
  val vy: Float,
  val swayAmp: Float,
  val swayFreq: Float,
  val spinOffset: Float,
  val spinSpeed: Float,
  val widthDp: Float,
  val heightDp: Float,
  val color: Color,
)

@Composable
private fun FunnyPopConfettiOverlayLayer(fxId: String, progress: () -> Float) {
  val specs = remember(fxId) {
    val palette = listOf(
      Color(0xFFFDE047),
      Color(0xFFFB7185),
      Color(0xFF2DD4BF),
      Color(0xFF60A5FA),
      Color(0xFFC084FC),
      Color(0xFFFEF3C7),
    )
    val rng = Random(fxId.hashCode() + 59)
    List(28) { i ->
      val fromLeft = i % 2 == 0
      ConfettiSpec(
        startX = if (fromLeft) -0.02f + rng.nextFloat() * 0.14f else 0.88f + rng.nextFloat() * 0.14f,
        vx = if (fromLeft) 0.12f + rng.nextFloat() * 0.34f else -(0.12f + rng.nextFloat() * 0.34f),
        vy = 0.55f + rng.nextFloat() * 0.60f,
        swayAmp = 0.02f + rng.nextFloat() * 0.04f,
        swayFreq = 4f + rng.nextFloat() * 6f,
        spinOffset = rng.nextFloat() * 360f,
        spinSpeed = (if (rng.nextBoolean()) 1f else -1f) * (240f + rng.nextFloat() * 260f),
        widthDp = 8f + rng.nextFloat() * 5f,
        heightDp = 3.5f + rng.nextFloat() * 2.5f,
        color = palette[i % palette.size],
      )
    }
  }

  Canvas(modifier = Modifier.fillMaxSize()) {
    val t = progress()
    val envelope = when {
      t < 0.08f -> t / 0.08f
      t < 0.75f -> 1f
      else -> ((1f - t) / 0.25f).coerceIn(0f, 1f)
    }
    val w = size.width
    val h = size.height
    val density = this.density

    // Warm golden edge spotlight burst
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFFFDE047).copy(alpha = 0.24f * envelope), Color.Transparent),
        center = Offset(w * 0.05f, h * 0.05f),
        radius = minOf(w, h) * 0.78f,
      ),
      radius = minOf(w, h) * 0.78f,
      center = Offset(w * 0.05f, h * 0.05f),
    )
    drawCircle(
      brush = Brush.radialGradient(
        colors = listOf(Color(0xFFFB7185).copy(alpha = 0.20f * envelope), Color.Transparent),
        center = Offset(w * 0.95f, h * 0.05f),
        radius = minOf(w, h) * 0.78f,
      ),
      radius = minOf(w, h) * 0.78f,
      center = Offset(w * 0.95f, h * 0.05f),
    )

    // Drifting, fluttering confetti ribbons
    val gravity = t * t * 0.65f
    specs.forEach { c ->
      val x = w * (c.startX + c.vx * t + sin(t * c.swayFreq) * c.swayAmp)
      val y = h * (-0.04f + c.vy * t + gravity * 0.55f)
      val cw = c.widthDp * density
      val flutterScale = 0.35f + 0.65f * kotlin.math.abs(cos(t * c.swayFreq * 1.4f))
      val ch = (c.heightDp * density) * flutterScale
      val angle = c.spinOffset + c.spinSpeed * t
      rotate(degrees = angle, pivot = Offset(x, y)) {
        drawRect(
          color = c.color.copy(alpha = 0.90f * envelope),
          topLeft = Offset(x - cw * 0.5f, y - ch * 0.5f),
          size = Size(cw, ch),
        )
      }
    }
  }
}

// ---------------------------------------------------------------------------
// 6. SHOCK_ACTION (3000ms) — Brief white rim flash + micro-shake + speed lines
// ---------------------------------------------------------------------------
private data class SpeedRaySpec(
  val angleRad: Float,
  val innerRatio: Float,
  val widthRad: Float,
  val isHighlight: Boolean,
)

@Composable
private fun ShockActionOverlayLayer(fxId: String, progress: () -> Float) {
  val shakePx = with(LocalDensity.current) { 5.dp.toPx() }
  val rays = remember(fxId) {
    val rng = Random(fxId.hashCode() + 97)
    val count = 36
    List(count) { i ->
      val step = (2f * PI.toFloat()) / count
      SpeedRaySpec(
        angleRad = i * step + (rng.nextFloat() - 0.5f) * step * 0.45f,
        innerRatio = 0.44f + rng.nextFloat() * 0.24f,
        widthRad = 0.012f + rng.nextFloat() * 0.024f,
        isHighlight = i % 4 == 0,
      )
    }
  }

  // Dark radial cinema speed lines + 1-time micro-shake
  Box(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val t = progress()
        alpha = when {
          t < 0.06f -> t / 0.06f
          t < 0.22f -> 0.90f
          else -> ((1f - t) / 0.78f).coerceIn(0f, 1f) * 0.82f
        }
        translationX = if (t < 0.08f) {
          val decay = 1f - (t / 0.08f)
          sin(t * 170f) * shakePx * decay
        } else {
          0f
        }
        val zoom = 1.0f + t * 0.06f
        scaleX = zoom
        scaleY = zoom
      }
      .drawWithCache {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val outerR = kotlin.math.hypot(cx.toDouble(), cy.toDouble()).toFloat() * 1.15f
        val innerBase = minOf(cx, cy)

        val darkPath = Path()
        val brightPath = Path()
        rays.forEach { ray ->
          val rIn = innerBase * ray.innerRatio
          val a1 = ray.angleRad - ray.widthRad
          val a2 = ray.angleRad + ray.widthRad
          val target = if (ray.isHighlight) brightPath else darkPath
          target.moveTo(cx + cos(ray.angleRad) * rIn, cy + sin(ray.angleRad) * rIn)
          target.lineTo(cx + cos(a1) * outerR, cy + sin(a1) * outerR)
          target.lineTo(cx + cos(a2) * outerR, cy + sin(a2) * outerR)
          target.close()
        }

        onDrawBehind {
          drawPath(path = darkPath, color = Color(0xBB05070B))
          drawPath(path = brightPath, color = Color(0x66F8FAFC))
          drawPath(
            path = darkPath,
            color = Color(0x44000000),
            style = Stroke(width = 1.0f, join = StrokeJoin.Miter),
          )
        }
      },
  )

  // Crisp brief white rim flash (0–150ms)
  Box(
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer {
        val t = progress()
        alpha = if (t < 0.05f) {
          (1f - t / 0.05f) * 0.75f
        } else if (t < 0.16f) {
          ((0.16f - t) / 0.11f) * 0.22f
        } else {
          0f
        }
      }
      .drawWithCache {
        val flashBrush = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to Color.Transparent,
            0.52f to Color(0x44FFFFFF),
            1.0f to Color(0xEEFFFFFF),
          ),
          center = Offset(size.width * 0.5f, size.height * 0.5f),
          radius = maxOf(size.width, size.height) * 0.72f,
        )
        onDrawBehind {
          drawRect(brush = flashBrush)
        }
      },
  )
}
