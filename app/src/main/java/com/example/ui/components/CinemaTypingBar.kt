package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.cinema.SpoilerChatCodec
import com.example.model.ChatMessage
import com.example.model.MessageEffect
import com.example.model.ProQuickChip
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurface
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.VioletAccent

private const val MAX_CHAT_DRAFT_LENGTH = 280

/**
 * Clean minimal Midnight Neo-Cinema chat input bar:
 * Left: compact 36.dp Emoji button | Center: full-width "Message..." field | Right: 40.dp purple Send button.
 *
 * Holds [TextFieldValue] strictly locally via [rememberSaveable] so playback timestamp ticks
 * can NEVER trigger an IME cursor race.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CinemaTypingBar(
  quickReplies: List<String>,
  hasAudioPermission: Boolean,
  onRequestAudioPermission: () -> Unit,
  onSend: (text: String, isSpoiler: Boolean) -> Unit,
  onQuickReplyTap: (String) -> Unit,
  onTypingChanged: (Boolean) -> Unit = {},
  applyImePadding: Boolean = true,
  isFullscreenFloating: Boolean = false,
  showQuickReplies: Boolean = false,
  extrasTrayOpen: Boolean = false,
  onToggleExtrasTray: (() -> Unit)? = null,
  onInputFocused: () -> Unit = {},
  replyingTo: ChatMessage? = null,
  onCancelReply: () -> Unit = {},
  focusRequestTick: Int = 0,
  onSendWithEffect: ((text: String, isSpoiler: Boolean, effect: MessageEffect) -> Unit)? = null,
  onGetCurrentPositionMs: (() -> Long)? = null,
  onOpenDoodlePad: (() -> Unit)? = null,
  onQuickProChipTap: ((ProQuickChip) -> Unit)? = null,
  onSendTimestamp: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusRequester = remember { FocusRequester() }

  // Strictly local IME state — completely decoupled from ViewModel/playback UiState ticks
  var textFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var isFocused by remember { mutableStateOf(false) }
  var lastReportedTyping by remember { mutableStateOf(false) }
  var showSendEffectMenu by remember { mutableStateOf(false) }
  var lastTimestampSentAtMs by remember { mutableLongStateOf(0L) }

  val textColor = if (isFullscreenFloating) Color.White else MaterialTheme.colorScheme.onSurface
  val hintColor = if (isFullscreenFloating) {
    Color.White.copy(alpha = 0.62f)
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }

  val latestOnTypingChanged by rememberUpdatedState(onTypingChanged)
  val latestOnInputFocused by rememberUpdatedState(onInputFocused)

  fun notifyTypingIfChanged(newText: String) {
    val nowTyping = newText.isNotBlank()
    if (nowTyping) {
      lastReportedTyping = true
      latestOnTypingChanged(true)
    } else if (lastReportedTyping) {
      lastReportedTyping = false
      latestOnTypingChanged(false)
    }
  }

  fun submitMessage(effect: MessageEffect = MessageEffect.NONE) {
    val clean = textFieldValue.text.trim()
    if (clean.isNotEmpty()) {
      if (onSendWithEffect != null) {
        onSendWithEffect(clean, false, effect)
      } else {
        onSend(clean, false)
      }
      textFieldValue = TextFieldValue("")
      showSendEffectMenu = false
      notifyTypingIfChanged("")
    }
  }

  LaunchedEffect(focusRequestTick) {
    if (focusRequestTick > 0) {
      runCatching { focusRequester.requestFocus() }
      keyboardController?.show()
    }
  }

  val containerModifier = if (applyImePadding) modifier.imePadding() else modifier

  Column(
    modifier = containerModifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    AnimatedVisibility(
      visible = showQuickReplies && quickReplies.isNotEmpty(),
      enter = fadeIn() + expandVertically(),
      exit = fadeOut() + shrinkVertically(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        quickReplies.forEachIndexed { idx, phrase ->
          Surface(
            onClick = { onQuickReplyTap(phrase) },
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
            border = BorderStroke(0.8.dp, OledBorder),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .heightIn(min = 48.dp)
              .testTag("quick_reply_chip_$idx"),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.padding(horizontal = 14.dp),
            ) {
              Text(
                text = phrase,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }

    AnimatedVisibility(
      visible = replyingTo != null,
      enter = fadeIn(tween(160)) + expandVertically(),
      exit = fadeOut(tween(140)) + shrinkVertically(),
    ) {
      val target = replyingTo
      if (target != null) {
        val replyName = if (target.isMine) "You" else target.senderName
        val snippet = if (SpoilerChatCodec.isSpoiler(target.text)) "Spoiler message" else target.text
        Surface(
          color = if (isFullscreenFloating) GlassChatSurface else OledSurfaceElevated,
          border = BorderStroke(0.8.dp, OledBorder),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .padding(horizontal = 8.dp)
            .testTag("reply_preview_bar"),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 10.dp, end = 4.dp),
          ) {
            Box(
              modifier = Modifier
                .width(3.dp)
                .height(22.dp)
                .background(IndigoAccent, RoundedCornerShape(999.dp)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "Replying to $replyName: $snippet",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onCancelReply)
                .testTag("cancel_reply_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cancel reply",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }

    val capsuleBorderColor = when {
      isFocused -> IndigoAccent.copy(alpha = 0.88f)
      isFullscreenFloating -> Color.White.copy(alpha = 0.22f)
      else -> OledBorder
    }
    val sendBrush = Brush.linearGradient(listOf(IndigoAccent, VioletAccent))

    Surface(
      color = GlassChatSurface,
      border = BorderStroke(
        width = if (isFocused) 1.1.dp else 0.8.dp,
        color = capsuleBorderColor,
      ),
      shape = RoundedCornerShape(28.dp),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 50.dp)
        .padding(horizontal = 8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 50.dp)
          .padding(start = 6.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
      ) {
        // 1. Left: Compact 34.dp Emoji button + 34.dp one-tap live movie timestamp button
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .clickable { onToggleExtrasTray?.invoke() }
            .testTag("extras_tray_toggle_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.EmojiEmotions,
            contentDescription = "Toggle emojis and reactions",
            tint = if (extrasTrayOpen) SyncCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp),
          )
        }

        if (onSendTimestamp != null || onGetCurrentPositionMs != null) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(34.dp)
              .clip(CircleShape)
              .clickable {
                val now = System.currentTimeMillis()
                if (now - lastTimestampSentAtMs >= 2_000L) {
                  lastTimestampSentAtMs = now
                  if (onSendTimestamp != null) {
                    onSendTimestamp()
                  } else {
                    val posMs = onGetCurrentPositionMs?.invoke() ?: 0L
                    val stamp = com.example.sync.FlagshipSyncEngine.formatMovieTimestamp(posMs)
                    onSend("⏱️ Movie Time: $stamp", false)
                  }
                }
              }
              .testTag("send_movie_timestamp_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Schedule,
              contentDescription = "Send current movie timestamp",
              tint = SyncCyan.copy(alpha = 0.88f),
              modifier = Modifier.size(20.dp),
            )
          }
        }

        Spacer(Modifier.width(4.dp))

        // 2. Center: Full-width Message... input field
        BasicTextField(
          value = textFieldValue,
          onValueChange = { incoming ->
            val capped = if (incoming.text.length <= MAX_CHAT_DRAFT_LENGTH) {
              incoming
            } else {
              val trimmed = incoming.text.take(MAX_CHAT_DRAFT_LENGTH)
              incoming.copy(
                text = trimmed,
                selection = TextRange(
                  incoming.selection.start.coerceIn(0, trimmed.length),
                  incoming.selection.end.coerceIn(0, trimmed.length),
                ),
              )
            }
            textFieldValue = capped
            notifyTypingIfChanged(capped.text)
          },
          singleLine = false,
          minLines = 1,
          maxLines = 3,
          textStyle = TextStyle(
            color = textColor,
            fontSize = 15.sp,
            lineHeight = 20.sp,
          ),
          cursorBrush = SolidColor(IndigoAccent),
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Send,
          ),
          keyboardActions = KeyboardActions(
            onSend = { submitMessage() },
          ),
          decorationBox = { innerTextField ->
            Box(
              contentAlignment = Alignment.CenterStart,
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
              if (textFieldValue.text.isEmpty()) {
                Text(
                  text = "Message...",
                  color = hintColor,
                  fontSize = 15.sp,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              innerTextField()
            }
          },
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 40.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
              isFocused = state.isFocused
              if (state.isFocused) latestOnInputFocused()
            }
            .testTag("cinema_typing_input"),
        )

        Spacer(Modifier.width(6.dp))

        // 3. Right: Compact 40.dp purple Send button
        Box {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(40.dp)
              .clip(CircleShape)
              .background(brush = sendBrush, shape = CircleShape)
              .combinedClickable(
                onClick = { submitMessage(MessageEffect.NONE) },
                onLongClick = {
                  if (textFieldValue.text.isNotBlank() && onSendWithEffect != null) {
                    showSendEffectMenu = true
                  } else {
                    submitMessage(MessageEffect.NONE)
                  }
                },
              )
              .testTag("cinema_send_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Send,
              contentDescription = stringResource(R.string.cd_send_message),
              tint = Color.White,
              modifier = Modifier.size(19.dp),
            )
          }
          DropdownMenu(
            expanded = showSendEffectMenu,
            onDismissRequest = { showSendEffectMenu = false },
            modifier = Modifier.background(OledSurface),
          ) {
            listOf(
              MessageEffect.CINEMA_FLOAT to "🎬 Cinema Float (4s on video)",
              MessageEffect.SHOUT to "🔥 Shout (Bold + shake)",
              MessageEffect.WHISPER to "🤫 Whisper (Soft italic glow)",
            ).forEach { (effect, label) ->
              DropdownMenuItem(
                text = { Text(label, color = Color.White, fontSize = 13.sp) },
                onClick = { submitMessage(effect) },
              )
            }
          }
        }
      }
    }
  }
}
