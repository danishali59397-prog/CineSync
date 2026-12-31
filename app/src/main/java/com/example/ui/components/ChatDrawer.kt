package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ChatMessage
import com.example.model.MessageStatus
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen
import com.example.ui.theme.SyncCyan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.clickable
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SpoilerChatCodec

val QUICK_CHAT_PILLS = QuickRepliesCodec.DEFAULTS

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatDrawerOverlay(
  visible: Boolean,
  messages: List<ChatMessage>,
  quickReplies: List<String> = QuickRepliesCodec.DEFAULTS,
  hasAudioPermission: Boolean = false,
  onRequestAudioPermission: () -> Unit = {},
  onSendMessage: (String) -> Unit,
  onSendSpoilerMessage: (String, Boolean) -> Unit = { txt, sp ->
    onSendMessage(SpoilerChatCodec.wrap(txt, sp))
  },
  onSendReaction: (String) -> Unit,
  onCreatePoll: (question: String, optionA: String, optionB: String) -> Unit = { _, _, _ -> },
  onTypingChanged: (Boolean) -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var draft by remember { mutableStateOf("") }
  var spoilerArmed by remember { mutableStateOf(false) }
  var showPollForm by remember { mutableStateOf(false) }
  var pollQuestion by remember { mutableStateOf("Watch next episode?") }
  var pollOptA by remember { mutableStateOf("Yes!") }
  var pollOptB by remember { mutableStateOf("Tomorrow") }
  val listState = rememberLazyListState()
  val isImeVisible = WindowInsets.isImeVisible
  val latestMineId = remember(messages) {
    messages.lastOrNull { it.isMine && !it.isSystem }?.id
  }

  LaunchedEffect(messages.size, visible, isImeVisible) {
    if (visible && messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  AnimatedVisibility(
    visible = visible,
    enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
    exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      color = GlassChatSurface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
      shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
      modifier = Modifier
        .fillMaxHeight()
        .widthIn(min = 280.dp, max = 340.dp)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding(),
    ) {
      Column(modifier = Modifier.fillMaxHeight()) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = LockGreen,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(6.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Encrypted Room Chat",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "AES-256-GCM • ${messages.size}/150",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = { showPollForm = !showPollForm },
            modifier = Modifier.testTag("open_poll_creator_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Poll,
              contentDescription = stringResource(R.string.cd_create_poll),
              tint = if (showPollForm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            )
          }
          IconButton(
            onClick = onClose,
            modifier = Modifier.testTag("close_chat_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_close),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
        }

        AnimatedVisibility(visible = showPollForm) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Column(
              verticalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.padding(10.dp),
            ) {
              Text(
                text = "Quick Live Poll (15s pill)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
              )
              OutlinedTextField(
                value = pollQuestion,
                onValueChange = { pollQuestion = it.take(80) },
                label = { Text("Question") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("poll_question_input"),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                  value = pollOptA,
                  onValueChange = { pollOptA = it.take(24) },
                  label = { Text("Option A") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                  value = pollOptB,
                  onValueChange = { pollOptB = it.take(24) },
                  label = { Text("Option B") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
              }
              Button(
                onClick = {
                  val q = pollQuestion.trim()
                  if (q.isNotEmpty()) {
                    onCreatePoll(q, pollOptA.trim().ifBlank { "Yes" }, pollOptB.trim().ifBlank { "No" })
                    showPollForm = false
                  }
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("launch_poll_button"),
              ) {
                Text("Launch Poll")
              }
            }
          }
        }

        // Messages
        LazyColumn(
          state = listState,
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (messages.isEmpty()) {
            item {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = "Send a note or tap a reaction.\nMessages stay E2E encrypted.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
          items(messages, key = { it.id }) { msg ->
            ChatBubble(msg = msg, isLatestMine = msg.isMine && msg.id == latestMineId)
          }
        }

        // Collapse emoji & quick-reply strips while keyboard is open so messages & input stay visible
        AnimatedVisibility(visible = !isImeVisible) {
          Column(modifier = Modifier.fillMaxWidth()) {
            // Emoji reaction strip
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              CINESYNC_EMOJIS.forEach { emoji ->
                Surface(
                  onClick = { onSendReaction(emoji) },
                  color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                  shape = CircleShape,
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("reaction_btn_$emoji"),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(text = emoji, fontSize = 20.sp)
                  }
                }
              }
            }

            // Quick pills
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              QUICK_CHAT_PILLS.forEach { pill ->
                Surface(
                  onClick = { onSendMessage(pill) },
                  color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                  shape = RoundedCornerShape(12.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                  modifier = Modifier.height(48.dp),
                ) {
                  Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                  ) {
                    Text(
                      text = pill,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }
        }

        // Zero-flicker landscape typing bar with custom quick replies, spoiler toggle & voice dictation
        CinemaTypingBar(
          draft = draft,
          quickReplies = quickReplies,
          spoilerArmed = spoilerArmed,
          hasAudioPermission = hasAudioPermission,
          onRequestAudioPermission = onRequestAudioPermission,
          onDraftChange = { next ->
            val wasEmpty = draft.isBlank()
            draft = next
            val isEmpty = next.isBlank()
            if (wasEmpty != isEmpty) onTypingChanged(!isEmpty)
          },
          onToggleSpoiler = { spoilerArmed = !spoilerArmed },
          onSend = { text, isSpoiler ->
            onSendSpoilerMessage(text, isSpoiler)
            draft = ""
            spoilerArmed = false
            onTypingChanged(false)
          },
          onQuickReplyTap = { phrase -> onSendMessage(phrase) },
          applyImePadding = false,
          showQuickReplies = !isImeVisible,
          modifier = Modifier.padding(bottom = 8.dp),
        )
      }
    }
  }
}

@Composable
internal fun ChatBubble(
  msg: ChatMessage,
  isLatestMine: Boolean = false,
) {
  if (msg.isSystem) {
    Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          text = msg.text,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }
    return
  }

  val isSpoiler = remember(msg.text) { SpoilerChatCodec.isSpoiler(msg.text) }
  var revealed by remember(msg.id) { mutableStateOf(msg.isMine) }
  val displayText = if (isSpoiler) SpoilerChatCodec.revealText(msg.text) else msg.text
  val timeLabel = remember(msg.timestampMs) {
    if (msg.timestampMs > 0L) {
      SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    } else {
      ""
    }
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start,
  ) {
    Text(
      text = if (msg.isMine) "You" else msg.senderName,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
    Surface(
      color = if (isSpoiler && !revealed) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
      } else if (msg.isMine) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
      } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
      },
      border = BorderStroke(
        width = 1.dp,
        color = if (isSpoiler && !revealed) {
          MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
        } else if (msg.isMine) {
          MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        },
      ),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier
        .widthIn(max = 240.dp)
        .then(
          if (isSpoiler) {
            Modifier.clickable { revealed = !revealed }
          } else {
            Modifier
          },
        ),
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
        Text(
          text = if (isSpoiler && !revealed) "🙈 Spoiler — Tap to Reveal" else displayText,
          style = MaterialTheme.typography.bodySmall,
          color = if (isSpoiler && !revealed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.align(Alignment.End),
        ) {
          if (timeLabel.isNotEmpty()) {
            Text(
              text = timeLabel,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            )
          }
          if (msg.isMine) {
            val isSeen = msg.status == MessageStatus.SEEN
            Text(
              text = when {
                isSeen && isLatestMine -> "Seen ✓✓"
                isSeen -> "✓✓"
                else -> "✓"
              },
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
              color = if (isSeen) SyncCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              modifier = Modifier.testTag(if (isSeen) "msg_receipt_seen_${msg.id}" else "msg_receipt_sent_${msg.id}"),
            )
          }
        }
      }
    }
  }
}

@Composable
fun ChatCornerToast(
  message: ChatMessage?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = message != null,
    enter = fadeIn() + slideInHorizontally(initialOffsetX = { -it / 2 }),
    exit = fadeOut() + slideOutHorizontally(targetOffsetX = { -it / 2 }),
    modifier = modifier,
  ) {
    if (message != null) {
      Surface(
        onClick = onClick,
        color = GlassPillSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
          .widthIn(max = 260.dp)
          .padding(12.dp)
          .testTag("chat_preview_toast"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .background(MaterialTheme.colorScheme.secondary, CircleShape),
          )
          val toastSpoiler = SpoilerChatCodec.isSpoiler(message.text)
          Text(
            text = if (toastSpoiler) {
              "💬 ${message.senderName}: Spoiler — tap to open"
            } else {
              "💬 ${message.senderName}: ${message.text}"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (toastSpoiler) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
