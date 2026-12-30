package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cinema.CinemaSleepTimer
import com.example.cinema.QuickRepliesCodec
import com.example.cinema.SleepTimerMode
import com.example.cinema.SleepTimerState

@Composable
fun SleepTimerSheet(
  state: SleepTimerState,
  onSelectMode: (SleepTimerMode) -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainer,
    shape = RoundedCornerShape(24.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp),
  ) {
    Column(modifier = Modifier.padding(20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Cinema Sleep Timer",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
          if (state.isActive) {
            Text(
              text = "Active: ${CinemaSleepTimer.formatRemaining(state)} remaining",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
        }
      }
      Spacer(Modifier.height(6.dp))
      Text(
        text = "Smoothly fades movie audio over the last 10 seconds before pausing.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(14.dp))
      SleepTimerMode.entries.forEach { mode ->
        val selected = state.mode == mode
        Surface(
          onClick = {
            onSelectMode(mode)
            onDismiss()
          },
          color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
          border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
          ),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .heightIn(min = 48.dp)
            .testTag("sleep_timer_${mode.name.lowercase()}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = mode.label,
              style = MaterialTheme.typography.titleSmall,
              color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            if (selected) {
              Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
          }
        }
      }
    }
  }
}

@Composable
fun QuickRepliesSettingsSection(
  quickReplies: List<String>,
  onAdd: (String) -> Unit,
  onUpdate: (Int, String) -> Unit,
  onRemove: (Int) -> Unit,
  onResetDefaults: () -> Unit,
) {
  var newPhrase by remember { mutableStateOf("") }
  var editingIdx by remember { mutableIntStateOf(-1) }
  var editingText by remember { mutableStateOf("") }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "Custom Quick-Replies (${quickReplies.size}/${QuickRepliesCodec.MAX_PHRASES})",
        style = MaterialTheme.typography.titleSmall,
      )
      TextButton(onClick = onResetDefaults) {
        Text("Reset")
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedTextField(
        value = newPhrase,
        onValueChange = { if (it.length <= QuickRepliesCodec.MAX_PHRASE_LEN) newPhrase = it },
        placeholder = { Text("Add phrase…") },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
          .weight(1f)
          .testTag("custom_reply_input"),
      )
      OutlinedButton(
        onClick = {
          val clean = newPhrase.trim()
          if (clean.isNotEmpty()) {
            onAdd(clean)
            newPhrase = ""
          }
        },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("custom_reply_add_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = "Add quick reply", modifier = Modifier.size(18.dp))
      }
    }

    quickReplies.forEachIndexed { idx, phrase ->
      if (editingIdx == idx) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          OutlinedTextField(
            value = editingText,
            onValueChange = { if (it.length <= QuickRepliesCodec.MAX_PHRASE_LEN) editingText = it },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              onUpdate(idx, editingText)
              editingIdx = -1
            },
          ) {
            Icon(Icons.Rounded.Check, contentDescription = "Save phrase", tint = MaterialTheme.colorScheme.primary)
          }
        }
      } else {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
          ) {
            Text(
              text = phrase,
              style = MaterialTheme.typography.bodySmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier
                .weight(1f)
                .clickable {
                  editingIdx = idx
                  editingText = phrase
                }
                .padding(vertical = 12.dp),
            )
            IconButton(
              onClick = {
                editingIdx = idx
                editingText = phrase
              },
            ) {
              Icon(Icons.Rounded.Edit, contentDescription = "Edit phrase", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onRemove(idx) }) {
              Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Remove phrase",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}
