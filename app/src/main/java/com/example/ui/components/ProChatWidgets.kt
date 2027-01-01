package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.os.Build
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.cinema.SpoilerChatCodec
import com.example.model.ChatMessage
import com.example.model.LiveMood
import com.example.model.MAX_DOODLE_BYTES
import com.example.model.PRO_QUICK_CHIPS
import com.example.model.ProQuickChip
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.OledSurface
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.VioletAccent
import java.io.ByteArrayOutputStream

private val NeonPalette = listOf(
  Color(0xFF00E5FF), // Neon Cyan
  Color(0xFF818CF8), // Electric Indigo
  Color(0xFFFF5E7E), // Neon Coral
  Color(0xFFA3E635), // Neon Lime
)

private data class DoodleStroke(
  val color: Color,
  val points: List<Offset>,
)

/**
 * Compact 260x180dp dark Neon Doodle Pad.
 * Instantiated strictly inside Dialog when open -> zero memory/CPU overhead when closed.
 * Compresses drawing into a tiny (<25KB) transparent bitmap and recycles cleanly.
 */
@Composable
fun NeonDoodlePadDialog(
  onDismiss: () -> Unit,
  onSendDoodleBase64: (String) -> Unit,
) {
  val strokes = remember { mutableStateListOf<DoodleStroke>() }
  var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var selectedColorIdx by remember { mutableIntStateOf(0) }
  var canvasSize by remember { mutableStateOf(IntSize(520, 360)) }
  var sizeWarning by remember { mutableStateOf("") }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = Color(0xF50B0F1A),
      border = BorderStroke(1.dp, IndigoAccent.copy(alpha = 0.55f)),
      shape = RoundedCornerShape(22.dp),
      modifier = Modifier
        .padding(16.dp)
        .widthIn(max = 310.dp)
        .testTag("neon_doodle_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "🎨 Neon Doodle",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close doodle pad", tint = Color.White)
          }
        }

        // Exact 260.dp x 180.dp dark neon Canvas
        Box(
          modifier = Modifier
            .width(260.dp)
            .height(180.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF070A12))
            .border(1.dp, OledBorder, RoundedCornerShape(16.dp))
            .onSizeChanged { canvasSize = it }
            .pointerInput(selectedColorIdx) {
              detectDragGestures(
                onDragStart = { start ->
                  sizeWarning = ""
                  activePoints = listOf(start)
                },
                onDrag = { change, _ ->
                  change.consume()
                  activePoints = activePoints + change.position
                },
                onDragEnd = {
                  if (activePoints.size >= 2) {
                    strokes.add(DoodleStroke(NeonPalette[selectedColorIdx], activePoints))
                  }
                  activePoints = emptyList()
                },
                onDragCancel = { activePoints = emptyList() },
              )
            }
            .testTag("neon_doodle_canvas"),
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            fun drawStroke(color: Color, pts: List<Offset>) {
              if (pts.size < 2) return
              val path = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) {
                  lineTo(pts[i].x, pts[i].y)
                }
              }
              // Soft outer neon halo + crisp bright core (zero GPU blur!)
              drawPath(
                path = path,
                color = color.copy(alpha = 0.28f),
                style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
              )
              drawPath(
                path = path,
                color = color,
                style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
              )
            }
            strokes.forEach { drawStroke(it.color, it.points) }
            if (activePoints.isNotEmpty()) {
              drawStroke(NeonPalette[selectedColorIdx], activePoints)
            }
          }
          if (strokes.isEmpty() && activePoints.isEmpty()) {
            Text(
              text = "Draw a quick sticker…",
              color = Color.White.copy(alpha = 0.35f),
              fontSize = 12.sp,
              modifier = Modifier.align(Alignment.Center),
            )
          }
        }

        if (sizeWarning.isNotEmpty()) {
          Text(sizeWarning, color = CinemaCoral, fontSize = 11.sp)
        }

        // 4 neon color dots
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          NeonPalette.forEachIndexed { idx, color ->
            val selected = idx == selectedColorIdx
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) color.copy(alpha = 0.28f) else Color.Transparent)
                .border(
                  width = if (selected) 2.dp else 1.dp,
                  color = if (selected) color else Color.White.copy(alpha = 0.25f),
                  shape = CircleShape,
                )
                .clickable { selectedColorIdx = idx }
                .testTag("doodle_color_$idx"),
            ) {
              Box(
                modifier = Modifier
                  .size(18.dp)
                  .clip(CircleShape)
                  .background(color),
              )
            }
          }
        }

        // Undo | Clear | Send
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
            enabled = strokes.isNotEmpty(),
            modifier = Modifier.heightIn(min = 48.dp).testTag("doodle_undo_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Undo")
          }
          TextButton(
            onClick = {
              strokes.clear()
              sizeWarning = ""
            },
            enabled = strokes.isNotEmpty(),
            modifier = Modifier.heightIn(min = 48.dp).testTag("doodle_clear_button"),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Clear")
          }
          Button(
            onClick = {
              val b64 = renderDoodleToBase64(strokes, canvasSize.width.coerceAtLeast(1), canvasSize.height.coerceAtLeast(1))
              if (b64 != null) {
                onSendDoodleBase64(b64)
                onDismiss()
              } else {
                sizeWarning = "Could not compress doodle under 25KB"
              }
            },
            enabled = strokes.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = IndigoAccent),
            modifier = Modifier.heightIn(min = 48.dp).testTag("doodle_send_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send doodle", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Send")
          }
        }
      }
    }
  }
}

private fun renderDoodleToBase64(
  strokes: List<DoodleStroke>,
  srcWidth: Int,
  srcHeight: Int,
): String? {
  if (strokes.isEmpty()) return null
  val targetW = 260
  val targetH = 180
  val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
  return try {
    val canvas = android.graphics.Canvas(bitmap)
    val scaleX = targetW.toFloat() / srcWidth.coerceAtLeast(1)
    val scaleY = targetH.toFloat() / srcHeight.coerceAtLeast(1)
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
      strokeWidth = 7.5f
    }
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
      strokeWidth = 3.2f
    }
    strokes.forEach { stroke ->
      if (stroke.points.size < 2) return@forEach
      val p = android.graphics.Path().apply {
        moveTo(stroke.points.first().x * scaleX, stroke.points.first().y * scaleY)
        for (i in 1 until stroke.points.size) {
          lineTo(stroke.points[i].x * scaleX, stroke.points[i].y * scaleY)
        }
      }
      val argb = stroke.color.toArgb()
      glowPaint.color = argb
      glowPaint.alpha = 80
      canvas.drawPath(p, glowPaint)
      corePaint.color = argb
      corePaint.alpha = 255
      canvas.drawPath(p, corePaint)
    }

    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Bitmap.CompressFormat.WEBP_LOSSY
    } else {
      @Suppress("DEPRECATION")
      Bitmap.CompressFormat.WEBP
    }
    var bytes: ByteArray? = null
    for (quality in listOf(78, 56, 38)) {
      val bos = ByteArrayOutputStream()
      bitmap.compress(format, quality, bos)
      val attempt = bos.toByteArray()
      if (attempt.size <= MAX_DOODLE_BYTES) {
        bytes = attempt
        break
      }
    }
    if (bytes == null) {
      val bos = ByteArrayOutputStream()
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
      val png = bos.toByteArray()
      if (png.size <= MAX_DOODLE_BYTES) bytes = png
    }
    bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
  } catch (_: Throwable) {
    null
  } finally {
    bitmap.recycle()
  }
}

@Composable
fun DoodleStickerImage(
  base64: String,
  modifier: Modifier = Modifier,
) {
  val imageBitmap = remember(base64) {
    runCatching {
      val bytes = Base64.decode(base64, Base64.NO_WRAP)
      val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching null
      bmp.asImageBitmap()
    }.getOrNull()
  }
  if (imageBitmap != null) {
    Box(
      modifier = modifier
        .width(196.dp)
        .height(136.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(Color(0x99070A12))
        .border(0.8.dp, IndigoAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
        .padding(4.dp),
    ) {
      Image(
        bitmap = imageBitmap,
        contentDescription = "Doodle sticker",
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
fun PinnedMessageStrip(
  pinnedMessage: ChatMessage?,
  onJumpToPinned: (String) -> Unit,
  onUnpin: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = pinnedMessage != null,
    enter = fadeIn(tween(150)) + expandVertically(tween(160)),
    exit = fadeOut(tween(120)) + shrinkVertically(tween(140)),
    modifier = modifier,
  ) {
    val msg = pinnedMessage ?: return@AnimatedVisibility
    val preview = if (SpoilerChatCodec.isSpoiler(msg.text)) {
      "🔒 Spoiler message"
    } else if (!msg.doodleBase64.isNullOrBlank()) {
      "🎨 Neon Doodle"
    } else {
      msg.text
    }
    Surface(
      color = OledSurfaceElevated.copy(alpha = 0.96f),
      border = BorderStroke(0.8.dp, VioletAccent.copy(alpha = 0.55f)),
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .clickable { onJumpToPinned(msg.id) }
        .testTag("pinned_message_strip"),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.PushPin,
          contentDescription = "Pinned message",
          tint = Color(0xFFC084FC),
          modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          text = preview,
          style = MaterialTheme.typography.labelMedium,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = onUnpin,
          modifier = Modifier.testTag("unpin_message_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Unpin message",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
fun LiveMoodPill(
  myMood: LiveMood?,
  partnerMood: LiveMood?,
  onSelectMood: (LiveMood?) -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuOpen by remember { mutableStateOf(false) }

  Box(modifier = modifier) {
    Surface(
      onClick = { menuOpen = true },
      color = if (myMood != null || partnerMood != null) {
        VioletAccent.copy(alpha = 0.22f)
      } else {
        OledSurfaceElevated
      },
      border = BorderStroke(
        width = 0.8.dp,
        color = if (myMood != null || partnerMood != null) VioletAccent.copy(alpha = 0.7f) else OledBorder,
      ),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .heightIn(min = 48.dp)
        .testTag("live_mood_pill"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = buildString {
            append(myMood?.emoji ?: "🍿")
            if (partnerMood != null) {
              append(" ")
              append(partnerMood.emoji)
            }
          },
          fontSize = 13.sp,
        )
      }
    }

    DropdownMenu(
      expanded = menuOpen,
      onDismissRequest = { menuOpen = false },
      modifier = Modifier.background(OledSurface),
    ) {
      LiveMood.entries.forEach { mood ->
        val selected = mood == myMood
        DropdownMenuItem(
          text = {
            Text(
              text = "${mood.emoji} ${mood.label}" + if (selected) "  ✓" else "",
              color = if (selected) SyncCyan else Color.White,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            )
          },
          onClick = {
            onSelectMood(if (selected) null else mood)
            menuOpen = false
          },
        )
      }
    }
  }
}

@Composable
fun CinemaFloatOverlay(
  message: ChatMessage?,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = message != null,
    enter = slideInHorizontally(tween(240), initialOffsetX = { -it }) + fadeIn(tween(220)),
    exit = slideOutHorizontally(tween(260), targetOffsetX = { -it / 2 }) + fadeOut(tween(220)),
    modifier = modifier,
  ) {
    val msg = message ?: return@AnimatedVisibility
    val text = if (SpoilerChatCodec.isSpoiler(msg.text)) "🔒 Spoiler message" else msg.text
    Surface(
      color = Color(0xCC0D1322),
      border = BorderStroke(1.dp, Brush.linearGradient(listOf(SyncCyan, VioletAccent))),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier
        .widthIn(max = 260.dp)
        .clickable(onClick = onDismiss)
        .testTag("cinema_float_overlay"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text("🎬", fontSize = 14.sp)
        Text(
          text = "${if (msg.isMine) "You" else msg.senderName}: $text",
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun SyncPulseHeartbeatOverlay(
  active: Boolean,
  partnerName: String,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = active,
    enter = fadeIn(tween(180)),
    exit = fadeOut(tween(280)),
    modifier = modifier,
  ) {
    val transition = rememberInfiniteTransition(label = "sync_pulse_heart")
    val pulse by transition.animateFloat(
      initialValue = 0.88f,
      targetValue = 1.18f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "sync_pulse_scale",
    )
    Surface(
      color = Color(0xCC160D24),
      border = BorderStroke(1.dp, CinemaCoral.copy(alpha = 0.8f)),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier.testTag("sync_pulse_heartbeat_overlay"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "💞",
          fontSize = 20.sp,
          modifier = Modifier.graphicsLayer {
            scaleX = pulse
            scaleY = pulse
          },
        )
        Text(
          text = "${partnerName.ifBlank { "Partner" }} sent a heartbeat!",
          color = Color.White,
          fontSize = 12.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
fun QuickProChipsRow(
  onChipTap: (ProQuickChip) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    PRO_QUICK_CHIPS.forEachIndexed { idx, chip ->
      Surface(
        onClick = { onChipTap(chip) },
        color = OledSurfaceElevated.copy(alpha = 0.94f),
        border = BorderStroke(0.8.dp, IndigoAccent.copy(alpha = 0.48f)),
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("pro_quick_chip_$idx"),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.padding(horizontal = 12.dp),
        ) {
          Text(
            text = chip.label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
fun LiveStarRatingCard(
  myRating: Int,
  partnerRating: Int,
  partnerName: String,
  onSelectRating: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = OledSurfaceElevated,
    border = BorderStroke(0.8.dp, IndigoAccent.copy(alpha = 0.4f)),
    shape = RoundedCornerShape(14.dp),
    modifier = modifier
      .fillMaxWidth()
      .testTag("live_star_rating_card"),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("⭐ Rate Movie", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        Text(
          text = "You: ${if (myRating > 0) "$myRating/5" else "–"}  •  ${partnerName.ifBlank { "Partner" }}: ${if (partnerRating > 0) "$partnerRating/5" else "–"}",
          color = SyncCyan,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        (1..5).forEach { star ->
          IconButton(
            onClick = { onSelectRating(star) },
            modifier = Modifier.testTag("live_rate_star_$star"),
          ) {
            Icon(
              imageVector = if (star <= myRating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
              contentDescription = "Rate $star stars",
              tint = if (star <= myRating) Color(0xFFFBBF24) else Color.White.copy(alpha = 0.45f),
            )
          }
        }
      }
    }
  }
}

@Composable
fun InlineEditMessageDialog(
  initialText: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var draft by remember(initialText) { mutableStateOf(initialText) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = GlassChatSurface,
    title = { Text("Edit Message", color = Color.White) },
    text = {
      OutlinedTextField(
        value = draft,
        onValueChange = { if (it.length <= 280) draft = it },
        singleLine = false,
        maxLines = 4,
        modifier = Modifier.fillMaxWidth().testTag("edit_message_input"),
      )
    },
    confirmButton = {
      Button(
        onClick = {
          val clean = draft.trim()
          if (clean.isNotEmpty()) onConfirm(clean)
        },
        enabled = draft.trim().isNotEmpty(),
        modifier = Modifier.testTag("edit_message_save_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
