package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SpoilerChatCodec
import com.example.model.ChatMessage
import com.example.model.MessageStatus
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledObsidian
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
  var extrasTrayOpen by remember { mutableStateOf(false) }
  var focusRequestTick by remember { mutableIntStateOf(0) }
  var highlightedMsgId by remember { mutableStateOf<String?>(null) }
  var showNewMsgPill by remember { mutableStateOf(false) }
  var showPollForm by remember { mutableStateOf(false) }
  var pollQuestion by remember { mutableStateOf("Watch next episode?") }
  var pollOptA by remember { mutableStateOf("Yes!") }
  var pollOptB by remember { mutableStateOf("Tomorrow") }
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  val reversedMessages = remember(messages) { messages.asReversed() }

  val latestMineId by remember(messages) {
    derivedStateOf { messages.lastOrNull { it.isMine && !it.isSystem }?.id }
  }
  val isNearBottom by remember {
    derivedStateOf { listState.firstVisibleItemIndex <= 1 }
  }

  LaunchedEffect(highlightedMsgId) {
    if (highlightedMsgId != null) {
      delay(1_200L)
      highlightedMsgId = null
    }
  }

  // Bottom-anchored (reverseLayout = true): index 0 is ALWAYS the newest message.
  LaunchedEffect(messages.size) {
    if (!visible || messages.isEmpty()) return@LaunchedEffect
    val latest = messages.last()
    if (latest.isMine || isNearBottom) {
      showNewMsgPill = false
      listState.animateScrollToItem(0)
    } else if (!latest.isSystem) {
      showNewMsgPill = true
    }
  }

  LaunchedEffect(visible) {
    if (!visible) extrasTrayOpen = false
  }

  LaunchedEffect(isNearBottom) {
    if (isNearBottom) showNewMsgPill = false
  }

  fun jumpToQuotedMessage(targetId: String) {
    val idx = reversedMessages.indexOfFirst { it.id == targetId }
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
      border = BorderStroke(0.8.dp, OledBorder),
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

        // Bottom-anchored messages list + floating "↓ Latest" pill
        Box(
          modifier = Modifier
            .weight(1f, fill = true)
            .fillMaxWidth(),
        ) {
          LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.matchParentSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
          ) {
            if (reversedMessages.isEmpty()) {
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
              items = reversedMessages,
              key = { it.id },
              contentType = { if (it.isSystem) "sys" else "msg" },
            ) { msg ->
              ChatBubble(
                msg = msg,
                isLatestMine = msg.isMine && msg.id == latestMineId,
                isHighlighted = msg.id == highlightedMsgId,
                onRequestReply = {
                  replyingTo = it
                  extrasTrayOpen = false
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
                if (reversedMessages.isNotEmpty()) {
                  scope.launch { listState.animateScrollToItem(0) }
                }
              },
            )
          }
        }

        // Non-weighted bottom column: Toggleable Extras Tray + Reply Banner + Fixed 54dp Input Bar
        Column(modifier = Modifier.fillMaxWidth()) {
          AnimatedVisibility(
            visible = extrasTrayOpen,
            enter = fadeIn(tween(150)) + expandVertically(tween(180)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160)),
          ) {
            Surface(
              color = OledSurfaceElevated.copy(alpha = 0.96f),
              border = BorderStroke(0.8.dp, OledBorder),
              shape = RoundedCornerShape(18.dp),
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("drawer_extras_tray"),
            ) {
              Column(
                modifier = Modifier.padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  CINESYNC_EMOJIS.forEach { emoji ->
                    Surface(
                      onClick = {
                        onSendReaction(emoji)
                        extrasTrayOpen = false
                      },
                      color = GlassPillSurface,
                      border = BorderStroke(0.8.dp, OledBorder),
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
                if (quickReplies.isNotEmpty()) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .horizontalScroll(rememberScrollState())
                      .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    quickReplies.forEachIndexed { idx, phrase ->
                      Surface(
                        onClick = {
                          onSendReply(phrase, false, replyingTo)
                          replyingTo = null
                          extrasTrayOpen = false
                        },
                        color = GlassPillSurface,
                        border = BorderStroke(0.8.dp, OledBorder),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                          .heightIn(min = 48.dp)
                          .testTag("drawer_quick_reply_chip_$idx"),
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
              }
            }
          }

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
            showQuickReplies = false,
            extrasTrayOpen = extrasTrayOpen,
            onToggleExtrasTray = { extrasTrayOpen = !extrasTrayOpen },
            onInputFocused = { extrasTrayOpen = false },
            replyingTo = replyingTo,
            onCancelReply = { replyingTo = null },
            focusRequestTick = focusRequestTick,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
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
    color = OledSurfaceElevated.copy(alpha = 0.96f),
    border = BorderStroke(0.8.dp, IndigoAccent.copy(alpha = 0.65f)),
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
        tint = SyncCyan,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = "Latest",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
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
  val swipeVisualOffset = remember(msg.id) { Animatable(0f) }
  val deadzonePx = remember(density) { with(density) { 20.dp.toPx() } }
  val triggerVisualPx = remember(density) { with(density) { 58.dp.toPx() } }
  val maxVisualPx = remember(density) { with(density) { 72.dp.toPx() } }
  val latestOnRequestReply by rememberUpdatedState(onRequestReply)
  val latestMsg by rememberUpdatedState(msg)

  val bubbleShape = remember(msg.isMine) {
    RoundedCornerShape(
      topStart = 18.dp,
      topEnd = 18.dp,
      bottomStart = if (msg.isMine) 18.dp else 5.dp,
      bottomEnd = if (msg.isMine) 5.dp else 18.dp,
    )
  }
  val partnerBg = if (isSpoiler && !revealed) {
    MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
  } else {
    OledSurfaceElevated
  }
  val highlightOverlay by animateColorAsState(
    targetValue = if (isHighlighted) SyncCyan.copy(alpha = 0.28f) else Color.Transparent,
    animationSpec = tween(durationMillis = 220),
    label = "bubble_highlight",
  )
  val ownBrush = remember(isSpoiler, revealed) {
    if (isSpoiler && !revealed) {
      Brush.linearGradient(listOf(Color(0x33FB7185), Color(0x28FB7185)))
    } else {
      Brush.linearGradient(
        listOf(
          IndigoAccent.copy(alpha = 0.36f),
          VioletAccent.copy(alpha = 0.28f),
        ),
      )
    }
  }
  val borderStroke = BorderStroke(
    width = 0.8.dp,
    color = when {
      isHighlighted -> SyncCyan.copy(alpha = 0.9f)
      isSpoiler && !revealed -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
      msg.isMine -> IndigoAccent.copy(alpha = 0.45f)
      else -> OledBorder
    },
  )

  val swipeEnabled = onRequestReply != null
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .then(
        if (swipeEnabled) {
          Modifier.pointerInput(msg.id) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
              val down = awaitFirstDown(requireUnconsumed = false)
              var totalDx = 0f
              var totalDy = 0f
              var lockedHorizontal = false
              var thresholdCrossed = false

              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break

                val pan = change.positionChange()
                totalDx += pan.x
                totalDy += pan.y

                if (!lockedHorizontal) {
                  // Ignore leftward drags immediately
                  if (totalDx < -touchSlop) break
                  // Yield immediately to LazyColumn on vertical scroll dominance
                  if (abs(totalDy) > touchSlop && abs(totalDy) >= abs(totalDx)) break
                  // Lock strictly after 20dp rightward deadzone AND 1.7x horizontal dominance
                  if (totalDx >= deadzonePx && totalDx > abs(totalDy) * 1.7f) {
                    lockedHorizontal = true
                  } else {
                    continue
                  }
                }

                change.consume()
                val visual = ((totalDx - deadzonePx) * 0.52f).coerceIn(0f, maxVisualPx)
                if (!thresholdCrossed && visual >= triggerVisualPx) {
                  thresholdCrossed = true
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                } else if (visual < triggerVisualPx) {
                  thresholdCrossed = false
                }
                scope.launch { swipeVisualOffset.snapTo(visual) }
              }

              if (lockedHorizontal) {
                if (swipeVisualOffset.value >= triggerVisualPx) {
                  latestOnRequestReply?.invoke(latestMsg)
                }
                scope.launch {
                  swipeVisualOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                      dampingRatio = Spring.DampingRatioNoBouncy,
                      stiffness = Spring.StiffnessMediumLow,
                    ),
                  )
                }
              } else if (swipeVisualOffset.value > 0f) {
                scope.launch {
                  swipeVisualOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                      dampingRatio = Spring.DampingRatioNoBouncy,
                      stiffness = Spring.StiffnessMediumLow,
                    ),
                  )
                }
              }
            }
          }
        } else {
          Modifier
        },
      ),
  ) {
    // Crisp ↩ reply indicator (draw-phase only; invisible until strictly past deadzone)
    if (swipeEnabled) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .align(Alignment.CenterStart)
          .padding(start = 6.dp)
          .size(30.dp)
          .graphicsLayer {
            val progress = (swipeVisualOffset.value / triggerVisualPx).coerceIn(0f, 1f)
            alpha = progress
            scaleX = 0.65f + 0.35f * progress
            scaleY = 0.65f + 0.35f * progress
          }
          .background(IndigoAccent.copy(alpha = 0.24f), CircleShape),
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
        .graphicsLayer { translationX = swipeVisualOffset.value },
      horizontalAlignment = if (msg.isMine) Alignment.End else Alignment.Start,
    ) {
      Text(
        text = if (msg.isMine) "You" else msg.senderName,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      )
      Surface(
        color = Color.Transparent,
        border = borderStroke,
        shape = bubbleShape,
        modifier = Modifier
          .widthIn(max = 252.dp)
          .clip(bubbleShape)
          .then(
            if (msg.isMine) {
              Modifier.background(brush = ownBrush, shape = bubbleShape)
            } else {
              Modifier.background(color = partnerBg, shape = bubbleShape)
            },
          )
          .background(color = highlightOverlay, shape = bubbleShape)
          .combinedClickable(
            onClick = { if (isSpoiler) revealed = !revealed },
            onLongClick = {
              val callback = latestOnRequestReply
              if (callback != null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                callback(latestMsg)
              }
            },
          ),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          val replyText = msg.replyToText
          if (!replyText.isNullOrBlank()) {
            val quotedId = msg.replyToMsgId
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .background(Color(0x5207090F), RoundedCornerShape(10.dp))
                .then(
                  if (!quotedId.isNullOrBlank() && onQuoteClick != null) {
                    Modifier.clickable { onQuoteClick(quotedId) }
                  } else {
                    Modifier
                  },
                )
                .padding(horizontal = 8.dp, vertical = 5.dp)
                .testTag("msg_reply_quote_${msg.id}"),
            ) {
              Box(
                modifier = Modifier
                  .width(3.dp)
                  .height(26.dp)
                  .background(if (msg.isMine) SyncCyan else IndigoAccent, RoundedCornerShape(999.dp)),
              )
              Spacer(Modifier.width(7.dp))
              Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                  text = msg.replyToSender?.takeIf { it.isNotBlank() } ?: "Reply",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                  color = if (msg.isMine) SyncCyan else Color(0xFFA5B4FC),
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
