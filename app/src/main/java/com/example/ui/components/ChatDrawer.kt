package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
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
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.R
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SpoilerChatCodec
import com.example.model.ChatMessage
import com.example.model.ChatReactionReducer
import com.example.model.MessageStatus
import com.example.ui.theme.CinemaCoral
import com.example.ui.theme.GlassChatSurface
import com.example.ui.theme.GlassPillSurface
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.LockGreen
import com.example.ui.theme.OledBorder
import com.example.ui.theme.OledSurfaceElevated
import com.example.ui.theme.SyncCyan
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

val QUICK_CHAT_PILLS = QuickRepliesCodec.DEFAULTS
val CHAT_REACTION_EMOJIS = listOf("❤️", "😂", "😮", "😢", "🔥", "👍")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatDrawerOverlay(
  visible: Boolean,
  messages: List<ChatMessage>,
  quickReplies: List<String> = QuickRepliesCodec.DEFAULTS,
  hasAudioPermission: Boolean = false,
  onRequestAudioPermission: () -> Unit = {},
  partnerName: String = "",
  partnerIsTyping: Boolean = false,
  isAppInForeground: Boolean = true,
  selfSenderId: String = "",
  onSendMessage: (String) -> Unit,
  onSendSpoilerMessage: (String, Boolean) -> Unit = { txt, sp ->
    onSendMessage(SpoilerChatCodec.wrap(txt, sp))
  },
  onSendReply: (String, Boolean, ChatMessage?) -> Unit = { txt, sp, _ ->
    onSendSpoilerMessage(txt, sp)
  },
  onSendReaction: (String) -> Unit,
  onReactToMessage: (String, String) -> Unit = { _, _ -> },
  onTagScene: () -> Unit = {},
  onJumpToScene: (Long) -> Unit = {},
  onCreatePoll: (question: String, optionA: String, optionB: String) -> Unit = { _, _, _ -> },
  onTypingChanged: (Boolean) -> Unit = {},
  onClose: () -> Unit,
  modifier: Modifier = Modifier,
) {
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
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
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
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "AES-256-GCM • ${messages.size}/150",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(
            onClick = {
              onTagScene()
              extrasTrayOpen = false
            },
            modifier = Modifier.testTag("drawer_tag_scene_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.BookmarkAdd,
              contentDescription = "Tag current scene",
              tint = SyncCyan,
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
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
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
                    text = "Double-tap to ❤️, long-press to react,\nor swipe right to reply.",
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
                selfSenderId = selfSenderId,
                onRequestReply = {
                  replyingTo = it
                  extrasTrayOpen = false
                  focusRequestTick++
                },
                onQuoteClick = { targetId -> jumpToQuotedMessage(targetId) },
                onReact = onReactToMessage,
                onJumpToScene = onJumpToScene,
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

        // Non-weighted bottom column: Toggleable Extras Tray + Typing Pill + Fixed 54dp Input Bar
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
                  verticalAlignment = Alignment.CenterVertically,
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
                  Surface(
                    onClick = {
                      onTagScene()
                      extrasTrayOpen = false
                    },
                    color = SyncCyan.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, SyncCyan.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                      .heightIn(min = 48.dp)
                      .testTag("drawer_tray_tag_scene_chip"),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 12.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = "Tag current scene",
                        tint = SyncCyan,
                        modifier = Modifier.size(16.dp),
                      )
                      Text(
                        text = "Tag Scene",
                        style = MaterialTheme.typography.labelMedium,
                        color = SyncCyan,
                        fontWeight = FontWeight.SemiBold,
                      )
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

          PartnerTypingPill(
            partnerName = partnerName,
            visible = partnerIsTyping && visible,
            isAppInForeground = isAppInForeground,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
          )

          CinemaTypingBar(
            quickReplies = quickReplies,
            hasAudioPermission = hasAudioPermission,
            onRequestAudioPermission = onRequestAudioPermission,
            onSend = { text, isSpoiler ->
              onSendReply(text, isSpoiler, replyingTo)
              replyingTo = null
            },
            onQuickReplyTap = { phrase ->
              onSendReply(phrase, false, replyingTo)
              replyingTo = null
            },
            onTypingChanged = onTypingChanged,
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

/**
 * Animated 3-dot "{partnerName} is typing..." pill.
 * Zero idle overhead: rememberInfiniteTransition is ONLY created while visible && isAppInForeground.
 */
@Composable
fun PartnerTypingPill(
  partnerName: String,
  visible: Boolean,
  isAppInForeground: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(150)) + expandVertically(tween(160)),
    exit = fadeOut(tween(120)) + shrinkVertically(tween(140)),
    modifier = modifier,
  ) {
    val label = "${partnerName.ifBlank { "Partner" }} is typing"
    Surface(
      color = OledSurfaceElevated.copy(alpha = 0.94f),
      border = BorderStroke(0.8.dp, OledBorder),
      shape = RoundedCornerShape(999.dp),
      modifier = Modifier.testTag("partner_typing_pill"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (isAppInForeground && visible) {
          val transition = rememberInfiniteTransition(label = "partner_typing_dots")
          Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { index ->
              val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                  animation = tween(durationMillis = 600, delayMillis = index * 140, easing = FastOutSlowInEasing),
                  repeatMode = RepeatMode.Reverse,
                ),
                label = "typing_dot_$index",
              )
              Box(
                modifier = Modifier
                  .size(5.dp)
                  .graphicsLayer {
                    translationY = -phase * 3.5f * density
                    alpha = 0.4f + 0.6f * phase
                  }
                  .background(SyncCyan, CircleShape),
              )
            }
          }
        } else {
          Box(
            modifier = Modifier
              .size(5.dp)
              .background(SyncCyan.copy(alpha = 0.7f), CircleShape),
          )
        }
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = SyncCyan,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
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
  selfSenderId: String = "",
  onRequestReply: ((ChatMessage) -> Unit)? = null,
  onQuoteClick: ((String) -> Unit)? = null,
  onReact: ((String, String) -> Unit)? = null,
  onJumpToScene: ((Long) -> Unit)? = null,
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
  var showReactionBar by remember(msg.id) { mutableStateOf(false) }
  var heartBurstTick by remember(msg.id) { mutableIntStateOf(0) }
  val displayText = if (isSpoiler) SpoilerChatCodec.revealText(msg.text) else msg.text
  val timeLabel = remember(msg.timestampMs) {
    if (msg.timestampMs > 0L) {
      SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
    } else {
      ""
    }
  }
  val groupedReactions = remember(msg.reactions) {
    ChatReactionReducer.groupReactions(msg.reactions)
  }
  val myReactionEmoji = if (selfSenderId.isNotEmpty()) msg.reactions[selfSenderId] else null

  val density = LocalDensity.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val swipeVisualOffset = remember(msg.id) { Animatable(0f) }
  val heartBurstProgress = remember(msg.id) { Animatable(0f) }
  val deadzonePx = remember(density) { with(density) { 20.dp.toPx() } }
  val triggerVisualPx = remember(density) { with(density) { 58.dp.toPx() } }
  val maxVisualPx = remember(density) { with(density) { 72.dp.toPx() } }
  val latestOnRequestReply by rememberUpdatedState(onRequestReply)
  val latestOnReact by rememberUpdatedState(onReact)
  val latestMsg by rememberUpdatedState(msg)

  LaunchedEffect(heartBurstTick) {
    if (heartBurstTick > 0) {
      heartBurstProgress.snapTo(0f)
      heartBurstProgress.animateTo(
        targetValue = 1f,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
      )
      heartBurstProgress.snapTo(0f)
    }
  }

  val entryProgress = remember(msg.id) { Animatable(0f) }
  LaunchedEffect(msg.id) {
    entryProgress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
    )
  }

  val bubbleShape = remember(msg.isMine) {
    RoundedCornerShape(
      topStart = 18.dp,
      topEnd = 18.dp,
      bottomStart = if (msg.isMine) 18.dp else 6.dp,
      bottomEnd = if (msg.isMine) 6.dp else 18.dp,
    )
  }
  val partnerBg = if (isSpoiler && !revealed) {
    MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
  } else {
    Color(0xFF131A27)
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
          IndigoAccent.copy(alpha = 0.38f),
          VioletAccent.copy(alpha = 0.28f),
        ),
      )
    }
  }
  val borderStroke = BorderStroke(
    width = if (msg.isMine) 0.8.dp else 0.6.dp,
    color = when {
      isHighlighted -> SyncCyan.copy(alpha = 0.9f)
      isSpoiler && !revealed -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
      msg.isMine -> IndigoAccent.copy(alpha = 0.45f)
      else -> Color.White.copy(alpha = 0.08f)
    },
  )

  val swipeEnabled = onRequestReply != null
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .graphicsLayer {
        alpha = entryProgress.value
        translationY = (1f - entryProgress.value) * 10f
      }
      .padding(bottom = if (groupedReactions.isNotEmpty()) 14.dp else 0.dp)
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

      Box(contentAlignment = if (msg.isMine) Alignment.BottomStart else Alignment.BottomEnd) {
        // Anchored floating reaction capsule popup on long-press
        if (showReactionBar) {
          val yOffsetPx = remember(density) { with(density) { (-58).dp.roundToPx() } }
          Popup(
            alignment = if (msg.isMine) Alignment.TopEnd else Alignment.TopStart,
            offset = IntOffset(0, yOffsetPx),
            onDismissRequest = { showReactionBar = false },
            properties = PopupProperties(focusable = true),
          ) {
            ReactionPickerCapsule(
              selectedEmoji = myReactionEmoji,
              onSelectEmoji = { emoji ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (emoji == "❤️") heartBurstTick++
                latestOnReact?.invoke(latestMsg.id, emoji)
                showReactionBar = false
              },
              onReplyClick = if (onRequestReply != null) {
                {
                  showReactionBar = false
                  latestOnRequestReply?.invoke(latestMsg)
                }
              } else {
                null
              },
            )
          }
        }

        Surface(
          color = Color.Transparent,
          border = borderStroke,
          shape = bubbleShape,
          modifier = Modifier
            .widthIn(max = 256.dp)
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
              onDoubleClick = {
                if (latestOnReact != null) {
                  haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  heartBurstTick++
                  latestOnReact?.invoke(latestMsg.id, "❤️")
                }
              },
              onLongClick = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                if (latestOnReact != null) {
                  showReactionBar = true
                } else {
                  latestOnRequestReply?.invoke(latestMsg)
                }
              },
            )
            .testTag("chat_bubble_${msg.id}"),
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

            // 1-Tap Clickable Scene Bookmark Chip
            val sceneTs = msg.sceneTimestampMs
            if (sceneTs != null && sceneTs >= 0L) {
              Surface(
                onClick = { onJumpToScene?.invoke(sceneTs) },
                enabled = onJumpToScene != null,
                color = SyncCyan.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, SyncCyan.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                  .padding(bottom = 5.dp)
                  .heightIn(min = 48.dp)
                  .testTag("scene_jump_chip_${msg.id}"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = "Jump to bookmarked scene",
                    tint = SyncCyan,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "${formatShortTime(sceneTs)} • Tap to jump",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = SyncCyan,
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

        // One-shot spring heart pop + radial mini-sparkle burst (draw-phase Canvas only, zero GPU blur)
        if (heartBurstProgress.value > 0.001f) {
          val p = heartBurstProgress.value
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .matchParentSize()
              .graphicsLayer { clip = false },
          ) {
            Canvas(modifier = Modifier.size(72.dp)) {
              val center = Offset(size.width / 2f, size.height / 2f)
              val radius = (12f + p * 28f).dp.toPx()
              val dotAlpha = (1f - p).coerceIn(0f, 1f)
              for (i in 0 until 8) {
                val angle = (i * 45.0) * (PI / 180.0)
                val x = center.x + (cos(angle) * radius).toFloat()
                val y = center.y + (sin(angle) * radius).toFloat()
                drawCircle(
                  color = (if (i % 2 == 0) CinemaCoral else SyncCyan).copy(alpha = dotAlpha),
                  radius = (2.8f * (1f - 0.5f * p)).dp.toPx(),
                  center = Offset(x, y),
                )
              }
            }
            Text(
              text = "❤️",
              fontSize = 26.sp,
              modifier = Modifier.graphicsLayer {
                val pop = if (p < 0.35f) {
                  0.4f + (p / 0.35f) * 0.95f
                } else {
                  1.35f - ((p - 0.35f) / 0.65f) * 0.35f
                }
                scaleX = pop
                scaleY = pop
                alpha = if (p > 0.65f) (1f - (p - 0.65f) / 0.35f).coerceIn(0f, 1f) else 1f
              },
            )
          }
        }

        // Overlapping animated reaction pills at bottom corner of bubble
        if (groupedReactions.isNotEmpty()) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
              .offset(
                x = if (msg.isMine) (-4).dp else 4.dp,
                y = 14.dp,
              )
              .testTag("reaction_pills_${msg.id}"),
          ) {
            groupedReactions.forEach { (emoji, count) ->
              val isMineReaction = myReactionEmoji == emoji
              AnimatedVisibility(
                visible = true,
                enter = scaleIn(
                  animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                  ),
                ) + fadeIn(tween(120)),
                exit = scaleOut(tween(100)) + fadeOut(tween(100)),
              ) {
                Surface(
                  onClick = {
                    if (latestOnReact != null) {
                      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      latestOnReact?.invoke(latestMsg.id, emoji)
                    }
                  },
                  enabled = onReact != null,
                  color = OledSurfaceElevated,
                  border = BorderStroke(
                    width = 0.9.dp,
                    color = if (isMineReaction) SyncCyan else OledBorder,
                  ),
                  shape = RoundedCornerShape(999.dp),
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 24.dp)
                    .testTag("reaction_pill_${msg.id}_$emoji"),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Text(text = emoji, fontSize = 12.sp)
                    if (count > 1) {
                      Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                          fontSize = 10.sp,
                          fontWeight = FontWeight.Bold,
                        ),
                        color = if (isMineReaction) SyncCyan else MaterialTheme.colorScheme.onSurface,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ReactionPickerCapsule(
  selectedEmoji: String?,
  onSelectEmoji: (String) -> Unit,
  onReplyClick: (() -> Unit)?,
) {
  var revealed by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { revealed = true }

  Surface(
    color = OledSurfaceElevated,
    border = BorderStroke(0.9.dp, OledBorder),
    shape = RoundedCornerShape(999.dp),
    shadowElevation = 10.dp,
    modifier = Modifier.testTag("reaction_picker_capsule"),
  ) {
    Row(
      modifier = Modifier
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CHAT_REACTION_EMOJIS.forEachIndexed { idx, emoji ->
        val isSelected = selectedEmoji == emoji
        var itemVisible by remember(emoji) { mutableStateOf(false) }
        LaunchedEffect(revealed) {
          if (revealed) {
            delay(idx * 28L)
            itemVisible = true
          }
        }
        val scale by androidx.compose.animation.core.animateFloatAsState(
          targetValue = if (itemVisible) 1f else 0.35f,
          animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
          ),
          label = "react_stagger_$idx",
        )
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .background(if (isSelected) SyncCyan.copy(alpha = 0.22f) else Color.Transparent)
            .clickable { onSelectEmoji(emoji) }
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
              alpha = if (itemVisible) 1f else 0f
            }
            .testTag("pick_reaction_$emoji"),
        ) {
          Text(text = emoji, fontSize = 20.sp)
        }
      }
      if (onReplyClick != null) {
        Box(
          modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(OledBorder),
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(3.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onReplyClick)
            .padding(horizontal = 10.dp)
            .testTag("reaction_bar_reply_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Reply,
            contentDescription = "Reply to message",
            tint = SyncCyan,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "Reply",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = SyncCyan,
          )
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
