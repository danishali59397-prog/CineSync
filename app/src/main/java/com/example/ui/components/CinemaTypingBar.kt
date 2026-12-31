package com.example.ui.components

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.VioletAccent

private const val MAX_CHAT_DRAFT_LENGTH = 280

/**
 * Isolated Midnight Neo-Cinema chat input bar.
 *
 * Holds [TextFieldValue] and spoiler mode strictly locally via [rememberSaveable] so playback
 * timestamp ticks and shared ViewModel UiState emissions can NEVER trigger an IME cursor race.
 * Only notifies [onTypingChanged] when empty/non-empty status flips, and passes only the final
 * trimmed string to [onSend].
 */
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
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusRequester = remember { FocusRequester() }

  // Strictly local IME state — completely decoupled from ViewModel/playback UiState ticks
  var textFieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(""))
  }
  var spoilerArmed by rememberSaveable { mutableStateOf(false) }
  var isDictating by remember { mutableStateOf(false) }
  var isFocused by remember { mutableStateOf(false) }
  var lastReportedTyping by remember { mutableStateOf(false) }

  val textColor = if (isFullscreenFloating) Color.White else MaterialTheme.colorScheme.onSurface
  val hintColor = if (isFullscreenFloating) {
    Color.White.copy(alpha = 0.62f)
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }

  val latestValue by rememberUpdatedState(textFieldValue)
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

  fun submitMessage() {
    val clean = textFieldValue.text.trim()
    if (clean.isNotEmpty()) {
      onSend(clean, spoilerArmed)
      textFieldValue = TextFieldValue("")
      spoilerArmed = false
      notifyTypingIfChanged("")
    }
  }

  LaunchedEffect(focusRequestTick) {
    if (focusRequestTick > 0) {
      runCatching { focusRequester.requestFocus() }
      keyboardController?.show()
    }
  }

  val speechRecognizer = remember {
    runCatching {
      if (SpeechRecognizer.isRecognitionAvailable(context)) {
        SpeechRecognizer.createSpeechRecognizer(context)
      } else {
        null
      }
    }.getOrNull()
  }

  DisposableEffect(speechRecognizer) {
    val listener = object : RecognitionListener {
      override fun onReadyForSpeech(params: Bundle?) { isDictating = true }
      override fun onBeginningOfSpeech() = Unit
      override fun onRmsChanged(rmsdB: Float) = Unit
      override fun onBufferReceived(buffer: ByteArray?) = Unit
      override fun onEndOfSpeech() { isDictating = false }
      override fun onError(error: Int) { isDictating = false }
      override fun onPartialResults(partialResults: Bundle?) = Unit
      override fun onEvent(eventType: Int, params: Bundle?) = Unit
      override fun onResults(results: Bundle?) {
        isDictating = false
        val spoken = results
          ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
          ?.firstOrNull()
          ?.trim()
          .orEmpty()
        if (spoken.isNotEmpty()) {
          val current = latestValue.text
          val merged = (if (current.isBlank()) spoken else "${current.trimEnd()} $spoken")
            .take(MAX_CHAT_DRAFT_LENGTH)
          textFieldValue = TextFieldValue(
            text = merged,
            selection = TextRange(merged.length),
          )
          notifyTypingIfChanged(merged)
        }
      }
    }
    speechRecognizer?.setRecognitionListener(listener)
    onDispose {
      runCatching { speechRecognizer?.destroy() }
    }
  }

  fun startDictation() {
    if (!hasAudioPermission) {
      onRequestAudioPermission()
      return
    }
    val sr = speechRecognizer
    if (sr == null) {
      Toast.makeText(context, "Voice dictation unavailable on this device", Toast.LENGTH_SHORT).show()
      return
    }
    if (isDictating) {
      runCatching { sr.stopListening() }
      isDictating = false
      return
    }
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
      putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
    val ok = runCatching { sr.startListening(intent) }.isSuccess
    if (!ok) {
      Toast.makeText(context, "Could not start voice dictation", Toast.LENGTH_SHORT).show()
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
              .padding(start = 10.dp, end = 2.dp),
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
                .minimumInteractiveComponentSize()
                .width(40.dp)
                .height(38.dp)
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
      spoilerArmed -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
      isFocused -> IndigoAccent.copy(alpha = 0.88f)
      isFullscreenFloating -> Color.White.copy(alpha = 0.22f)
      else -> OledBorder
    }
    val sendBrush = if (spoilerArmed) {
      Brush.linearGradient(listOf(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.error))
    } else {
      Brush.linearGradient(listOf(IndigoAccent, VioletAccent))
    }

    Surface(
      color = GlassChatSurface,
      border = BorderStroke(
        width = if (isFocused || spoilerArmed) 1.1.dp else 0.8.dp,
        color = capsuleBorderColor,
      ),
      shape = RoundedCornerShape(28.dp),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 54.dp)
        .padding(horizontal = 8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 54.dp)
          .padding(horizontal = 4.dp, vertical = 3.dp),
      ) {
        if (onToggleExtrasTray != null) {
          IconButton(
            onClick = onToggleExtrasTray,
            modifier = Modifier.testTag("extras_tray_toggle_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.EmojiEmotions,
              contentDescription = "Toggle reactions and quick replies",
              tint = if (extrasTrayOpen) SyncCyan else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(21.dp),
            )
          }
        }

        IconButton(
          onClick = { spoilerArmed = !spoilerArmed },
          modifier = Modifier.testTag("spoiler_toggle_button"),
        ) {
          Icon(
            imageVector = if (spoilerArmed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
            contentDescription = stringResource(R.string.cd_spoiler_toggle),
            tint = if (spoilerArmed) {
              MaterialTheme.colorScheme.error
            } else if (isFullscreenFloating) {
              Color.White.copy(alpha = 0.8f)
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(19.dp),
          )
        }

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
                  text = if (spoilerArmed) "Spoiler message…" else "Message partner…",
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
            .heightIn(min = 48.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
              isFocused = state.isFocused
              if (state.isFocused) latestOnInputFocused()
            }
            .testTag("cinema_typing_input"),
        )

        IconButton(
          onClick = { startDictation() },
          modifier = Modifier.testTag("dictation_mic_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Mic,
            contentDescription = stringResource(R.string.cd_dictate_message),
            tint = if (isDictating) SyncCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
          )
        }

        Spacer(Modifier.width(2.dp))
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(brush = sendBrush, shape = CircleShape)
            .clickable { submitMessage() }
            .testTag("cinema_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Send,
            contentDescription = stringResource(R.string.cd_send_message),
            tint = Color.White,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
