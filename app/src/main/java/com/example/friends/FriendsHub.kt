package com.example.friends

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.LockGreen
import com.example.ui.theme.WarnAmber
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Full-screen OLED Cinema Dark Friends Hub & Direct Lobby Chat overlay.
 * Strictly isolated from playback, WebView, sync, and room relay code.
 */
@Composable
fun FriendsHubOverlay(
  controller: FriendsRelayController,
  activeRoomCode: String? = null,
  activeMediaTitle: String = "",
  activeWatchMode: String = "LOCAL",
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val friends by controller.friends.collectAsStateWithLifecycle()
  val activeFriendCode by controller.activeChatFriendCode.collectAsStateWithLifecycle()
  val chatMessages by controller.activeChatMessages.collectAsStateWithLifecycle()
  val relayStatus by controller.relayStatus.collectAsStateWithLifecycle()
  val statusToast by controller.statusToast.collectAsStateWithLifecycle()

  var showAddDialog by remember { mutableStateOf(false) }
  var friendToRemove by remember { mutableStateOf<FriendEntry?>(null) }
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

  // Refresh online/offline dots gently every 15s while Hub is open
  LaunchedEffect(Unit) {
    controller.pingAllFriendsPresence()
    while (true) {
      delay(15_000L)
      nowMs = System.currentTimeMillis()
    }
  }

  LaunchedEffect(statusToast) {
    val msg = statusToast ?: return@LaunchedEffect
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    controller.clearToast()
  }

  // Always unsubscribe active DM listener when leaving the Friends Hub overlay
  DisposableEffect(Unit) {
    onDispose {
      controller.unsubscribeActiveDm()
    }
  }

  // Back hierarchy: Chat -> Friends List -> Close
  BackHandler(enabled = true) {
    when {
      showAddDialog -> showAddDialog = false
      friendToRemove != null -> friendToRemove = null
      activeFriendCode != null -> controller.unsubscribeActiveDm()
      else -> onDismiss()
    }
  }

  val activeFriend = remember(friends, activeFriendCode) {
    friends.firstOrNull { it.code == activeFriendCode }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    if (activeFriend != null) {
      DirectChatView(
        friend = activeFriend,
        isOnline = activeFriend.isOnline(nowMs),
        messages = chatMessages,
        relayStatus = relayStatus,
        activeRoomCode = activeRoomCode,
        onBack = { controller.unsubscribeActiveDm() },
        onSendMessage = { text -> controller.sendDirectMessage(activeFriend.code, text) },
        onInviteToRoom = if (!activeRoomCode.isNullOrBlank()) {
          {
            controller.sendRoomInvite(
              friendCode = activeFriend.code,
              roomCode = activeRoomCode,
              mediaTitle = activeMediaTitle,
              watchMode = activeWatchMode,
            )
          }
        } else {
          null
        },
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp),
      )
    } else {
      FriendsListView(
        myCode = controller.myCode,
        friends = friends,
        nowMs = nowMs,
        relayStatus = relayStatus,
        activeRoomCode = activeRoomCode,
        onBack = onDismiss,
        onCopyMyCode = {
          val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
          cm?.setPrimaryClip(ClipData.newPlainText("CineSync Friend Code", controller.myCode))
          Toast.makeText(context, "Copied ${controller.myCode}", Toast.LENGTH_SHORT).show()
        },
        onShareMyCode = {
          val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
              Intent.EXTRA_TEXT,
              "Add me on CineSync! My Friend Code is ${controller.myCode}",
            )
          }
          context.startActivity(Intent.createChooser(intent, "Share Friend Code"))
        },
        onAddFriendClick = { showAddDialog = true },
        onOpenChat = { controller.openFriendChat(it.code) },
        onInviteFriend = if (!activeRoomCode.isNullOrBlank()) {
          { friend ->
            controller.sendRoomInvite(
              friendCode = friend.code,
              roomCode = activeRoomCode,
              mediaTitle = activeMediaTitle,
              watchMode = activeWatchMode,
            )
          }
        } else {
          null
        },
        onRemoveFriend = { friendToRemove = it },
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 640.dp),
      )
    }

    if (showAddDialog) {
      AddFriendDialog(
        onAdd = { code, name ->
          val err = controller.addFriend(code, name)
          if (err == null) showAddDialog = false
          err
        },
        onDismiss = { showAddDialog = false },
      )
    }

    friendToRemove?.let { target ->
      AlertDialog(
        onDismissRequest = { friendToRemove = null },
        title = { Text("Remove Friend") },
        text = { Text("Remove ${target.displayName} (${target.code}) and clear local chat history?") },
        confirmButton = {
          Button(
            onClick = {
              controller.removeFriend(target.code)
              friendToRemove = null
            },
          ) {
            Text("Remove")
          }
        },
        dismissButton = {
          TextButton(onClick = { friendToRemove = null }) {
            Text("Cancel")
          }
        },
      )
    }
  }
}

@Composable
private fun FriendsListView(
  myCode: String,
  friends: List<FriendEntry>,
  nowMs: Long,
  relayStatus: FriendsRelayStatus,
  activeRoomCode: String?,
  onBack: () -> Unit,
  onCopyMyCode: () -> Unit,
  onShareMyCode: () -> Unit,
  onAddFriendClick: () -> Unit,
  onOpenChat: (FriendEntry) -> Unit,
  onInviteFriend: ((FriendEntry) -> Unit)?,
  onRemoveFriend: (FriendEntry) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary

  Column(modifier = modifier) {
    // Top Header
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.testTag("friends_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Spacer(Modifier.width(4.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (activeRoomCode != null) "Invite a Friend" else "Friends",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val dotColor = when (relayStatus) {
            FriendsRelayStatus.CONNECTED -> LockGreen
            FriendsRelayStatus.CONNECTING -> WarnAmber
            FriendsRelayStatus.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
          }
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(dotColor),
          )
          Text(
            text = when {
              activeRoomCode != null -> "Room $activeRoomCode • Tap Invite"
              relayStatus == FriendsRelayStatus.CONNECTED -> "Lobby relay online"
              relayStatus == FriendsRelayStatus.CONNECTING -> "Connecting relay…"
              else -> "Relay offline"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      IconButton(
        onClick = onAddFriendClick,
        modifier = Modifier.testTag("friends_add_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.PersonAdd,
          contentDescription = "Add Friend",
          tint = accent,
        )
      }
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Personal Friend Code Card
      item {
        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(
                Brush.horizontalGradient(
                  listOf(accent.copy(alpha = 0.14f), secondary.copy(alpha = 0.06f)),
                ),
              )
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "YOUR FRIEND CODE",
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
              )
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = LockGreen.copy(alpha = 0.14f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.Lock, contentDescription = null, tint = LockGreen, modifier = Modifier.size(11.dp))
                  Text("E2E DM", style = MaterialTheme.typography.labelSmall, color = LockGreen)
                }
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = myCode,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("my_friend_code_text"),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                  onClick = onCopyMyCode,
                  modifier = Modifier.testTag("copy_my_friend_code_button"),
                ) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy friend code", tint = accent)
                }
                IconButton(
                  onClick = onShareMyCode,
                  modifier = Modifier.testTag("share_my_friend_code_button"),
                ) {
                  Icon(Icons.Rounded.Share, contentDescription = "Share friend code", tint = secondary)
                }
              }
            }
            Text(
              text = "Share this code so friends can chat anytime and send 1-tap room invites.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Section label
      item {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Saved Friends (${friends.size})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TextButton(
            onClick = onAddFriendClick,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Add Code")
          }
        }
      }

      if (friends.isEmpty()) {
        item {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.People,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
              )
              Text(
                text = "No friends added yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Tap Add Code and enter a friend's CS-XXXX code to chat or invite them in one tap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      } else {
        items(friends, key = { it.code }) { friend ->
          val online = friend.isOnline(nowMs)
          FriendRowCard(
            friend = friend,
            isOnline = online,
            onOpenChat = { onOpenChat(friend) },
            onInvite = onInviteFriend?.let { cb -> { cb(friend) } },
            onRemove = { onRemoveFriend(friend) },
          )
        }
      }
    }
  }
}

@Composable
private fun FriendRowCard(
  friend: FriendEntry,
  isOnline: Boolean,
  onOpenChat: () -> Unit,
  onInvite: (() -> Unit)?,
  onRemove: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .clickable(onClick = onOpenChat)
      .testTag("friend_row_${friend.code}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Avatar + Online/Offline Dot
      Box(modifier = Modifier.size(46.dp)) {
        Box(
          modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = friend.displayName.firstOrNull()?.uppercase() ?: "F",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
        }
        Box(
          modifier = Modifier
            .size(13.dp)
            .align(Alignment.BottomEnd)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(2.dp)
            .clip(CircleShape)
            .background(if (isOnline) LockGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = friend.displayName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (friend.unreadCount > 0) {
            Box(
              modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
              Text(
                text = friend.unreadCount.coerceAtMost(99).toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
        Text(
          text = if (friend.lastMessagePreview.isNotBlank()) {
            friend.lastMessagePreview
          } else {
            "${friend.code} • ${if (isOnline) "Online" else "Offline"}"
          },
          style = MaterialTheme.typography.bodySmall,
          color = if (friend.lastMessagePreview.isNotBlank()) {
            MaterialTheme.colorScheme.onSurfaceVariant
          } else if (isOnline) {
            LockGreen
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (onInvite != null) {
        Button(
          onClick = onInvite,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("invite_friend_button_${friend.code}"),
        ) {
          Text("Invite", maxLines = 1)
        }
      } else {
        IconButton(
          onClick = onRemove,
          modifier = Modifier.testTag("remove_friend_button_${friend.code}"),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Remove friend",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun DirectChatView(
  friend: FriendEntry,
  isOnline: Boolean,
  messages: List<DirectMessage>,
  relayStatus: FriendsRelayStatus,
  activeRoomCode: String?,
  onBack: () -> Unit,
  onSendMessage: (String) -> Unit,
  onInviteToRoom: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  var draft by remember { mutableStateOf("") }
  val listState = rememberLazyListState()
  val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(
    modifier = modifier
      .imePadding()
      .navigationBarsPadding(),
  ) {
    // Chat Top Bar
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          modifier = Modifier.testTag("dm_back_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Friends")
        }
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(
              modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (isOnline) LockGreen else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)),
            )
            Text(
              text = friend.displayName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = "${friend.code} • AES-256-GCM • ${if (relayStatus == FriendsRelayStatus.CONNECTED) "Live" else "Connecting…"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (onInviteToRoom != null && activeRoomCode != null) {
          Button(
            onClick = onInviteToRoom,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier
              .padding(end = 6.dp)
              .heightIn(min = 48.dp)
              .testTag("dm_invite_to_room_button"),
          ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Invite", maxLines = 1)
          }
        }
      }
    }

    // Message List
    LazyColumn(
      state = listState,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (messages.isEmpty()) {
        item {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = LockGreen, modifier = Modifier.size(28.dp))
            Text(
              text = "Encrypted lobby chat",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Messages are AES-256-GCM encrypted and capped at the last 100 messages on device.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 24.dp),
            )
          }
        }
      } else {
        items(messages, key = { it.id }) { msg ->
          val align = if (msg.isMine) Alignment.End else Alignment.Start
          val bubbleColor = if (msg.isMine) {
            MaterialTheme.colorScheme.primaryContainer
          } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
          }
          val textColor = if (msg.isMine) {
            MaterialTheme.colorScheme.onPrimaryContainer
          } else {
            MaterialTheme.colorScheme.onSurface
          }
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = align,
          ) {
            Surface(
              shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (msg.isMine) 18.dp else 4.dp,
                bottomEnd = if (msg.isMine) 4.dp else 18.dp,
              ),
              color = bubbleColor,
              modifier = Modifier.widthIn(max = 290.dp),
            ) {
              Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                Text(
                  text = msg.text,
                  style = MaterialTheme.typography.bodyMedium,
                  color = textColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                  text = timeFmt.format(Date(msg.sentAtMs)),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.align(Alignment.End),
                )
              }
            }
          }
        }
      }
    }

    // Composer Bar
    Surface(
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it.take(FriendsPacketCodec.MAX_DM_LENGTH) },
          placeholder = { Text("Message ${friend.displayName}…") },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Send,
          ),
          keyboardActions = KeyboardActions(
            onSend = {
              if (draft.isNotBlank()) {
                onSendMessage(draft)
                draft = ""
              }
            },
          ),
          modifier = Modifier
            .weight(1f)
            .testTag("dm_message_input"),
        )
        IconButton(
          onClick = {
            if (draft.isNotBlank()) {
              onSendMessage(draft)
              draft = ""
            }
          },
          modifier = Modifier.testTag("dm_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Send,
            contentDescription = "Send message",
            tint = if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun AddFriendDialog(
  onAdd: (code: String, nickname: String) -> String?,
  onDismiss: () -> Unit,
) {
  var codeInput by remember { mutableStateOf("") }
  var nameInput by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Friend") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = codeInput,
          onValueChange = { raw ->
            codeInput = raw.uppercase().take(7)
            errorText = null
          },
          label = { Text("Friend Code (CS-XXXX)") },
          placeholder = { Text("CS-AB12") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
          isError = errorText != null,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("add_friend_code_input"),
        )
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it.take(24) },
          label = { Text("Nickname (optional)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("add_friend_name_input"),
        )
        if (errorText != null) {
          Text(
            text = errorText.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { errorText = onAdd(codeInput, nameInput) },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("confirm_add_friend_button"),
      ) {
        Text("Add")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text("Cancel")
      }
    },
  )
}

/**
 * Clean non-blocking popup banner shown anywhere inside CineSync when a friend
 * sends an encrypted `ROOM_INVITE` packet to the user's personal inbox topic.
 */
@Composable
fun IncomingRoomInviteBanner(
  invite: RoomInvitePayload?,
  onJoinNow: (RoomInvitePayload) -> Unit,
  onLater: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = invite != null,
    enter = slideInVertically(tween(250)) { -it } + fadeIn(tween(250)),
    exit = slideOutVertically(tween(250)) { -it } + fadeOut(tween(250)),
    modifier = modifier
      .fillMaxWidth()
      .statusBarsPadding()
      .padding(horizontal = 14.dp, vertical = 10.dp),
  ) {
    invite?.let { payload ->
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
        tonalElevation = 10.dp,
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 520.dp)
          .testTag("incoming_room_invite_banner"),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${payload.hostName} invited you to watch ${payload.mediaTitle}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "Room ${payload.roomCode} • Encrypted Sync",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
              )
            }
            IconButton(
              onClick = onLater,
              modifier = Modifier.testTag("invite_banner_close_button"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Dismiss invite")
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = onLater,
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("invite_banner_later_button"),
            ) {
              Text("Later")
            }
            Button(
              onClick = { onJoinNow(payload) },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("invite_banner_join_button"),
            ) {
              Text("Join Now")
            }
          }
        }
      }
    }
  }
}
