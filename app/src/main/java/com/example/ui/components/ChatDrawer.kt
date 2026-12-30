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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen

val QUICK_CHAT_PILLS = listOf(
  "Wait 1 min ⏸️",
  "Rewind 10s ⏪",
  "Sync perfect 👌",
  "Break 🍿",
)

@Composable
fun ChatDrawerOverlay(
  visible: Boolean,
  messages: List<ChatMessage>,
  onSendMessage: (String) -> Unit,
  onSendReaction: (String) -> Unit,
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var draft by remember { mutableStateOf("") }
  val listState = rememberLazyListState()

  LaunchedEffect(messages.size, visible) {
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
            ChatBubble(msg)
          }
        }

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

        // Input
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= 280) draft = it },
            placeholder = {
              Text(
                text = "Message partner…",
                style = MaterialTheme.typography.bodySmall,
              )
            },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              focusedBorderColor = MaterialTheme.colorScheme.secondary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
              onSend = {
                val trimmed = draft.trim()
                if (trimmed.isNotEmpty()) {
                  onSendMessage(trimmed)
                  draft = ""
                }
              },
            ),
            modifier = Modifier
              .weight(1f)
              .testTag("chat_input"),
          )
          Surface(
            onClick = {
              val trimmed = draft.trim()
              if (trimmed.isNotEmpty()) {
                onSendMessage(trimmed)
                draft = ""
              }
            },
            color = MaterialTheme.colorScheme.primary,
            shape = CircleShape,
            modifier = Modifier
              .size(48.dp)
              .testTag("send_chat_button"),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = stringResource(R.string.cd_send_message),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ChatBubble(msg: ChatMessage) {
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
      color = if (msg.isMine) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
      } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
      },
      border = BorderStroke(
        width = 1.dp,
        color = if (msg.isMine) {
          MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
        },
      ),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.widthIn(max = 240.dp),
    ) {
      Text(
        text = msg.text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      )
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
          Column {
            Text(
              text = message.senderName,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.secondary,
              maxLines = 1,
            )
            Text(
              text = message.text,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
