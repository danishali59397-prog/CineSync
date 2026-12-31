package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SpoilerChatCodec
import com.example.model.ChatMessage
import com.example.model.MessageStatus
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.SyncCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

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
  onSendReply: (String, Boolean, ChatMessage?) -> Unit = { txt, sp, _ ->
    onSendSpoilerMessage(txt, sp)
  },
  onSendReaction: (String) -> Unit,
  onCreatePoll: (question: String, optionA: String, optionB: String) -> Unit = { _, _, _ -> },
  onTypingChanged: (Boolean) -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var draft by remember { mutableStateOf("") }
  var spoilerArmed by remember { mutableStateOf(false) }
  var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
  var focusRequestTick by remember { mutableIntStateOf(0) }
  var highlightedMsgId by remember { mutableStateOf<String?>(null) }
  var showNewMsgPill by remember { mutableStateOf(false) }
  var showPollForm by remember { mutableStateOf(false) }
  var pollQuestion by remember { mutableStateOf("Watch next episode?") }
  var pollOptA by remember { mutableStateOf("Yes!") }
  var pollOptB by remember { mutableStateOf("Tomorrow") }
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val isImeVisible = WindowInsets.isImeVisible

  val latestMineId by remember(messages) {
    derivedStateOf { messages.lastOrNull { it.isMine && !it.isSystem }?.id }
  }
  val isNearBottom by remember {
    derivedStateOf {
      val info = listState.layoutInfo
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
      info.totalItemsCount <= 1 || lastVisible >= info.totalItemsCount - 2
    }
  }

  LaunchedEffect(highlightedMsgId) {
    if (highlightedMsgId != null) {
      delay(1_200L)
      highlightedMsgId = null
    }
  }

  // Smart auto-scroll: jump when sent by self, near bottom, drawer opens, or keyboard toggles
  LaunchedEffect(messages.size) {
    if (!visible || messages.isEmpty()) return@LaunchedEffect
    val latest = messages.last()
    if (latest.isMine || isNearBottom) {
      showNewMsgPill = false
      listState.animateScrollToItem(messages.lastIndex)
    } else if (!latest.isSystem) {
      showNewMsgPill = true
    }
  }

  LaunchedEffect(visible, isImeVisible) {
    if (visible && messages.isNotEmpty()) {
      showNewMsgPill = false
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  LaunchedEffect(isNearBottom) {
    if (isNearBottom) showNewMsgPill = false
  }

  fun jumpToQuotedMessage(targetId: String) {
    val idx = messages.indexOfFirst { it.id == targetId }
    if (idx >= 0) {
      highlightedMsgId = targetId
      scope.launch { listState.animateScrollToItem(idx) }
    }
  }

  AnimatedVisibility(
    visible = visible,
    enter = slideInHorizontally(tween(200), initialOffsetX = { it }) + fadeIn(tween(180)),
    exit = slideOutHorizontally(tween(180), targetOffsetX = { it }) + fadeOut(tween(160)),
    modifier = modifier,
  ) {
    Surface(
      color = GlassChatSurface,
      border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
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

        // Messages list + floating "↓ New message" pill
        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        ) {
          LazyColumn(
            state = listState,
            modifier = Modifier.matchParentSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (messages.isEmpty()) {
              item(key = "empty_hint", contentType = "empty") {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "Swipe right on any message to reply.\nMessages stay E2E encrypted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
            items(
              items = messages,
              key = { it.id },
              contentType = { if (it.isSystem) "sys" else "msg" },
            ) { msg ->
              ChatBubble(
                msg = msg,
                isLatestMine = msg.isMine && msg.id == latestMineId,
                isHighlighted = msg.id == highlightedMsgId,
                onRequestReply = {
                  replyingTo = it
                  focusRequestTick++
                },
                onQuoteClick = { targetId -> jumpToQuotedMessage(targetId) },
              )
            }
          }

          androidx.compose.animation.AnimatedVisibility(
            visible = showNewMsgPill,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = 8.dp),
          ) {
            NewMessageJumpPill(
              onClick = {
                showNewMsgPill = false
                if (messages.isNotEmpty()) {
                  scope.launch { listState.animateScrollToItem(messages.lastIndex) }
                }
              },
            )
          }
        }

        // Collapse emoji strip while keyboard is open (duplicate QUICK_CHAT_PILLS row removed!)
        AnimatedVisibility(visible = !isImeVisible) {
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
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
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
        }

        // Single compact quick-reply row + Reply Preview + typing bar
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
            onSendReply(text, isSpoiler, replyingTo)
            draft = ""
            spoilerArmed = false
            replyingTo = null
            onTypingChanged(false)
          },
          onQuickReplyTap = { phrase ->
            onSendReply(phrase, false, replyingTo)
            replyingTo = null
          },
          applyImePadding = false,
          showQuickReplies = !isImeVisible,
          replyingTo = replyingTo,
          onCancelReply = { replyingTo = null },
          focusRequestTick = focusRequestTick,
          modifier = Modifier.padding(bottom = 8.dp),
        )
      }
    }
  }
}

@Composable
fun NewMessageJumpPill(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    color = SyncCyan,
    shape = RoundedCornerShape(999.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .testTag("new_message_jump_pill"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.ArrowDownward,
        contentDescription = "Jump to latest message",
        tint = OledObsidian,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = "New message",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = OledObsidian,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChatBubble(
  msg: ChatMessage,
  isLatestMine: Boolean = false,
  isHighlighted: Boolean = false,
  onRequestReply: ((ChatMessage) -> Unit)? = null,
  onQuoteClick: ((String) -> Unit)? = null,
) {
  if (msg.isSystem) {
    Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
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

  val density = LocalDensity.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val swipeOffset = remember(msg.id) { Animatable(0f) }
  val replyThresholdPx = remember(density) { with(density) { 56.dp.toPx() } }
  val maxDragPx = remember(density) { with(density) { 78.dp.toPx() } }
  var thresholdCrossed by remember(msg.id) { mutableStateOf(false) }

  val baseColor = when {
    isSpoiler && !revealed -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
    msg.isMine -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
  }
  val bubbleBg by animateColorAsState(
    targetValue = if (isHighlighted) SyncCyan.copy(alpha = 0.30f) else baseColor,
    animationSpec = tween(durationMillis = 220),
    label = "bubble_highlight",
  )

  val swipeEnabled = onRequestReply != null
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .then(
        if (swipeEnabled) {
          Modifier.pointerInput(msg.id) {
            detectHorizontalDragGestures(
              onDragStart = { thresholdCrossed = false },
              onDragEnd = {
                if (swipeOffset.value >= replyThresholdPx) {
                  onRequestReply?.invoke(msg)
                }
                thresholdCrossed = false
                scope.launch {
                  swipeOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                      dampingRatio = Spring.DampingRatioMediumBouncy,
                      stiffness = Spring.StiffnessMedium,
                    ),
                  )
                }
              },
              onDragCancel = {
                thresholdCrossed = false
                scope.launch { swipeOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMedium)) }
              },
              onHorizontalDrag = { change, dragAmount ->
                val next = (swipeOffset.value + dragAmount).coerceIn(0f, maxDragPx)
                if (next > 0f || swipeOffset.value > 0f) {
                  change.consume()
                  if (!thresholdCrossed && next >= replyThresholdPx) {
                    thresholdCrossed = true
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  } else if (next < replyThresholdPx) {
                    thresholdCrossed = false
                  }
                  scope.launch { swipeOffset.snapTo(next) }
                }
              },
            )
          }
        } else {
          Modifier
        },
      ),
  ) {
    // Swipe-to-reply indicator icon (pure draw-phase alpha/scale, zero recomposition)
    if (swipeEnabled) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .align(Alignment.CenterStart)
          .padding(start = 6.dp)
          .size(30.dp)
          .graphicsLayer {
            val progress = (swipeOffset.value / replyThresholdPx).coerceIn(0f, 1f)
            alpha = progress
            scaleX = 0.7f + 0.35f * progress
            scaleY = 0.7f + 0.35f * progress
          }
          .background(SyncCyan.copy(alpha = 0.2f), CircleShape),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Reply,
          contentDescription = null,
          tint = SyncCyan,
          modifier = Modifier.size(16.dp),
        )
      }
    }

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .offset { IntOffset(swipeOffset.value.roundToInt(), 0) },
      horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start,
    ) {
      Text(
        text = if (msg.isMine) "You" else msg.senderName,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      )
      Surface(
        color = bubbleBg,
        border = BorderStroke(
          width = 1.dp,
          color = when {
            isHighlighted -> SyncCyan.copy(alpha = 0.9f)
            isSpoiler && !revealed -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
            msg.isMine -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            else -> Color.White.copy(alpha = 0.08f)
          },
        ),
        shape = RoundedCornerShape(
          topStart = 16.dp,
          topEnd = 16.dp,
          bottomStart = if (msg.isMine) 16.dp else 4.dp,
          bottomEnd = if (msg.isMine) 4.dp else 16.dp,
        ),
        modifier = Modifier
          .widthIn(max = 246.dp)
          .combinedClickable(
            onClick = { if (isSpoiler) revealed = !revealed },
            onLongClick = {
              if (onRequestReply != null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onRequestReply(msg)
              }
            },
          ),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
          val replyText = msg.replyToText
          if (!replyText.isNullOrBlank()) {
            val quotedId = msg.replyToMsgId
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 5.dp)
                .background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .then(
                  if (!quotedId.isNullOrBlank() && onQuoteClick != null) {
                    Modifier.clickable { onQuoteClick(quotedId) }
                  } else {
                    Modifier
                  },
                )
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("msg_reply_quote_${msg.id}"),
            ) {
              Box(
                modifier = Modifier
                  .width(3.dp)
                  .height(26.dp)
                  .background(SyncCyan, RoundedCornerShape(999.dp)),
              )
              Spacer(Modifier.width(6.dp))
              Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                  text = msg.replyToSender?.takeIf { it.isNotBlank() } ?: "Reply",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                  color = SyncCyan,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = replyText,
                  style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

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
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontWeight = if (isSeen) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (isSeen) SyncCyan else Color(0xFF9AA5BE).copy(alpha = 0.72f),
                modifier = Modifier.testTag(if (isSeen) "msg_receipt_seen_${msg.id}" else "msg_receipt_sent_${msg.id}"),
              )
            }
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
    enter = fadeIn(tween(180)) + slideInHorizontally(initialOffsetX = { -it / 2 }),
    exit = fadeOut(tween(160)) + slideOutHorizontally(targetOffsetX = { -it / 2 }),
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
