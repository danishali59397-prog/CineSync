package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.RecentRoom
import com.example.model.TransportMode
import com.example.model.WatchMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cineSyncDataStore by preferencesDataStore(name = "cinesync_prefs")

class CineSyncPrefs(private val context: Context) {

  private val keyDisplayName = stringPreferencesKey("display_name")
  private val keyCustomBroker = stringPreferencesKey("custom_broker_wss")
  private val keyGithubRepo = stringPreferencesKey("github_repo_override")
  private val keyRecentRooms = stringPreferencesKey("recent_rooms_v1")

  val displayName: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyDisplayName]?.takeIf { it.isNotBlank() } ?: "Cinema Fan"
  }

  val customBrokerUrl: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyCustomBroker].orEmpty()
  }

  val githubRepoOverride: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyGithubRepo].orEmpty()
  }

  val recentRooms: Flow<List<RecentRoom>> = context.cineSyncDataStore.data.map { prefs ->
    decodeRecentRooms(prefs[keyRecentRooms].orEmpty())
  }

  suspend fun saveSettings(name: String, customBroker: String, repoOverride: String) {
    context.cineSyncDataStore.edit { prefs ->
      prefs[keyDisplayName] = name.trim().take(24).ifBlank { "Cinema Fan" }
      prefs[keyCustomBroker] = customBroker.trim()
      prefs[keyGithubRepo] = repoOverride.trim()
    }
  }

  suspend fun addRecentRoom(room: RecentRoom) {
    context.cineSyncDataStore.edit { prefs ->
      val current = decodeRecentRooms(prefs[keyRecentRooms].orEmpty()).toMutableList()
      current.removeAll { it.roomCode == room.roomCode }
      current.add(0, room.copy(lastUsedMs = System.currentTimeMillis()))
      val trimmed = current.take(MAX_RECENT_ROOMS)
      prefs[keyRecentRooms] = encodeRecentRooms(trimmed)
    }
  }

  suspend fun removeRecentRoom(roomCode: String) {
    context.cineSyncDataStore.edit { prefs ->
      val current = decodeRecentRooms(prefs[keyRecentRooms].orEmpty())
        .filterNot { it.roomCode == roomCode }
      prefs[keyRecentRooms] = encodeRecentRooms(current)
    }
  }

  private fun encodeRecentRooms(rooms: List<RecentRoom>): String =
    rooms.joinToString("\n") { r ->
      val safeTitle = r.title.replace("|", " ").replace("\n", " ").take(48)
      listOf(
        r.roomCode,
        r.roomPin,
        safeTitle,
        r.watchMode.name,
        if (r.isHost) "1" else "0",
        r.transportMode.name,
        r.lanHostIp,
        r.lastUsedMs.toString(),
      ).joinToString("|")
    }

  private fun decodeRecentRooms(raw: String): List<RecentRoom> {
    if (raw.isBlank()) return emptyList()
    return raw.lines().mapNotNull { line ->
      val parts = line.split('|')
      if (parts.size < 8) return@mapNotNull null
      RecentRoom(
        roomCode = parts[0],
        roomPin = parts[1],
        title = parts[2],
        watchMode = WatchMode.entries.firstOrNull { it.name == parts[3] } ?: WatchMode.LOCAL,
        isHost = parts[4] == "1",
        transportMode = TransportMode.entries.firstOrNull { it.name == parts[5] } ?: TransportMode.CLOUD_WSS,
        lanHostIp = parts[6],
        lastUsedMs = parts[7].toLongOrNull() ?: 0L,
      )
    }
  }

  companion object {
    private const val MAX_RECENT_ROOMS = 8
  }
}
