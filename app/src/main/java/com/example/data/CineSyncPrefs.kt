package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.CinemaAudioPreset
import com.example.audio.CinemaSubtitleStyle
import com.example.audio.SubtitleColorChoice
import com.example.model.RecentRoom
import com.example.model.TransportMode
import com.example.model.WatchMode
import com.example.cinema.QuickRepliesCodec
import com.example.perf.TurboLiteMode
import com.example.player.SeriesQueueEngine
import com.example.ui.theme.CinemaMoodTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.cineSyncDataStore by preferencesDataStore(name = "cinesync_prefs")

class CineSyncPrefs(private val context: Context) {

  private val keyDisplayName = stringPreferencesKey("display_name")
  private val keyCustomBroker = stringPreferencesKey("custom_broker_wss")
  private val keyGithubRepo = stringPreferencesKey("github_repo_override")
  private val keyRecentRooms = stringPreferencesKey("recent_rooms_v1")
  private val keyAutoPip = booleanPreferencesKey("auto_pip_enabled")
  private val keyMuteVoiceNotes = booleanPreferencesKey("mute_voice_notes")
  private val keySkipIntroSec = intPreferencesKey("skip_intro_sec")
  private val keyEyeCareDim = floatPreferencesKey("eye_care_dim")
  private val keyAudioPreset = stringPreferencesKey("audio_preset")
  private val keySubColor = stringPreferencesKey("sub_color")
  private val keySubBgOpacity = floatPreferencesKey("sub_bg_opacity")
  private val keySubBottomMargin = floatPreferencesKey("sub_bottom_margin")
  private val keySubSize = floatPreferencesKey("sub_size")
  private val keyWatchHistory = stringPreferencesKey("watch_history_v2")
  private val keyBookmarksPrefix = "bookmarks_v2_"
  private val keyMoodTheme = stringPreferencesKey("cinema_mood_theme_v3")
  private val keyHapticsEnabled = booleanPreferencesKey("haptics_enabled_v3")
  private val keyMemories = stringPreferencesKey("watch_memories_v3")
  private val keyTurboLiteMode = stringPreferencesKey("turbo_lite_mode_v4")
  private val keyQuickReplies = stringPreferencesKey("custom_quick_replies_v4")
  private val keySlowNetAntiBuffer = booleanPreferencesKey("slow_net_anti_buffer_v5")
  private val keySoundboardMuted = booleanPreferencesKey("soundboard_muted_v5")
  private val keyTurnServerUrl = stringPreferencesKey("turn_server_url_v5")
  private val keyTurnUsername = stringPreferencesKey("turn_username_v5")
  private val keyTurnCredential = stringPreferencesKey("turn_credential_v5")
  private val keyStreamQuality = stringPreferencesKey("stream_quality_v5")

  val displayName: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyDisplayName]?.takeIf { it.isNotBlank() } ?: "Cinema Fan"
  }

  val customBrokerUrl: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyCustomBroker].orEmpty()
  }

  val githubRepoOverride: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyGithubRepo].orEmpty()
  }

  val autoPipEnabled: Flow<Boolean> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyAutoPip] ?: true
  }

  val muteVoiceNotes: Flow<Boolean> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyMuteVoiceNotes] ?: false
  }

  val skipIntroSeconds: Flow<Int> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keySkipIntroSec]?.takeIf { it in SeriesQueueEngine.SKIP_INTRO_PRESETS }
      ?: SeriesQueueEngine.DEFAULT_SKIP_INTRO_SECONDS
  }

  val eyeCareDimFraction: Flow<Float> = context.cineSyncDataStore.data.map { prefs ->
    (prefs[keyEyeCareDim] ?: 0f).coerceIn(0f, 0.40f)
  }

  val audioPreset: Flow<CinemaAudioPreset> = context.cineSyncDataStore.data.map { prefs ->
    CinemaAudioPreset.entries.firstOrNull { it.name == prefs[keyAudioPreset] }
      ?: CinemaAudioPreset.ORIGINAL
  }

  val subtitleStyle: Flow<CinemaSubtitleStyle> = context.cineSyncDataStore.data.map { prefs ->
    CinemaSubtitleStyle(
      enabled = true,
      sizeSp = (prefs[keySubSize] ?: 18f).coerceIn(13f, 30f),
      colorChoice = SubtitleColorChoice.entries.firstOrNull { it.name == prefs[keySubColor] }
        ?: SubtitleColorChoice.WHITE,
      bgOpacity = (prefs[keySubBgOpacity] ?: 0f).coerceIn(0f, 0.85f),
      bottomMarginFraction = (prefs[keySubBottomMargin] ?: 0.07f).coerceIn(0.02f, 0.20f),
    )
  }

  val recentRooms: Flow<List<RecentRoom>> = context.cineSyncDataStore.data.map { emptyList() }

  val watchHistory: Flow<List<WatchHistoryEntry>> = context.cineSyncDataStore.data.map { emptyList() }

  val moodTheme: Flow<CinemaMoodTheme> = context.cineSyncDataStore.data.map { prefs ->
    CinemaMoodTheme.entries.firstOrNull { it.name == prefs[keyMoodTheme] }
      ?: CinemaMoodTheme.OBSIDIAN_GOLD
  }

  val hapticsEnabled: Flow<Boolean> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyHapticsEnabled] ?: true
  }

  val memories: Flow<List<MovieMemory>> = context.cineSyncDataStore.data.map { prefs ->
    WatchMemoryScrapbook.decodeMemories(prefs[keyMemories].orEmpty())
  }

  val turboLiteMode: Flow<TurboLiteMode> = context.cineSyncDataStore.data.map { prefs ->
    TurboLiteMode.entries.firstOrNull { it.name == prefs[keyTurboLiteMode] }
      ?: TurboLiteMode.AUTO
  }

  val customQuickReplies: Flow<List<String>> = context.cineSyncDataStore.data.map { prefs ->
    QuickRepliesCodec.decode(prefs[keyQuickReplies].orEmpty())
  }

  val slowNetAntiBuffer: Flow<Boolean> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keySlowNetAntiBuffer] ?: false
  }

  val soundboardMuted: Flow<Boolean> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keySoundboardMuted] ?: false
  }

  val turnServerUrl: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyTurnServerUrl].orEmpty()
  }

  val turnUsername: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyTurnUsername].orEmpty()
  }

  val turnCredential: Flow<String> = context.cineSyncDataStore.data.map { prefs ->
    prefs[keyTurnCredential].orEmpty()
  }

  val streamQualityPreset: Flow<com.example.model.StreamQualityPreset> = context.cineSyncDataStore.data.map { prefs ->
    com.example.model.StreamQualityPreset.entries.firstOrNull { it.name == prefs[keyStreamQuality] }
      ?: com.example.model.StreamQualityPreset.SMOOTH_480P
  }

  fun bookmarksForRoom(roomKey: String): Flow<List<SceneBookmark>> {
    val prefKey = stringPreferencesKey(keyBookmarksPrefix + roomKey.take(32))
    return context.cineSyncDataStore.data.map { prefs ->
      WatchHistoryCodec.decodeBookmarks(prefs[prefKey].orEmpty())
    }
  }

  suspend fun saveSettings(name: String, customBroker: String, repoOverride: String, autoPip: Boolean) {
    context.cineSyncDataStore.edit { prefs ->
      prefs[keyDisplayName] = name.trim().take(24).ifBlank { "Cinema Fan" }
      prefs[keyCustomBroker] = customBroker.trim()
      prefs[keyGithubRepo] = repoOverride.trim()
      prefs[keyAutoPip] = autoPip
    }
  }

  suspend fun setMuteVoiceNotes(muted: Boolean) {
    context.cineSyncDataStore.edit { it[keyMuteVoiceNotes] = muted }
  }

  suspend fun setSkipIntroSeconds(seconds: Int) {
    context.cineSyncDataStore.edit {
      it[keySkipIntroSec] = if (seconds in SeriesQueueEngine.SKIP_INTRO_PRESETS) seconds else 85
    }
  }

  suspend fun setEyeCareDim(fraction: Float) {
    context.cineSyncDataStore.edit { it[keyEyeCareDim] = fraction.coerceIn(0f, 0.40f) }
  }

  suspend fun setAudioPreset(preset: CinemaAudioPreset) {
    context.cineSyncDataStore.edit { it[keyAudioPreset] = preset.name }
  }

  suspend fun setMoodTheme(theme: CinemaMoodTheme) {
    context.cineSyncDataStore.edit { it[keyMoodTheme] = theme.name }
  }

  suspend fun setHapticsEnabled(enabled: Boolean) {
    context.cineSyncDataStore.edit { it[keyHapticsEnabled] = enabled }
  }

  suspend fun saveMemory(memory: MovieMemory) {
    context.cineSyncDataStore.edit { prefs ->
      val current = WatchMemoryScrapbook.decodeMemories(prefs[keyMemories].orEmpty())
      val updated = WatchMemoryScrapbook.upsertMemory(current, memory)
      prefs[keyMemories] = WatchMemoryScrapbook.encodeMemories(updated)
    }
  }

  suspend fun removeMemory(id: String) {
    context.cineSyncDataStore.edit { prefs ->
      val current = WatchMemoryScrapbook.decodeMemories(prefs[keyMemories].orEmpty())
        .filterNot { it.id == id }
      prefs[keyMemories] = WatchMemoryScrapbook.encodeMemories(current)
    }
  }

  suspend fun setTurboLiteMode(mode: TurboLiteMode) {
    context.cineSyncDataStore.edit { it[keyTurboLiteMode] = mode.name }
  }

  suspend fun saveQuickReplies(replies: List<String>) {
    context.cineSyncDataStore.edit { it[keyQuickReplies] = QuickRepliesCodec.encode(replies) }
  }

  suspend fun setSlowNetAntiBuffer(enabled: Boolean) {
    context.cineSyncDataStore.edit { it[keySlowNetAntiBuffer] = enabled }
  }

  suspend fun setSoundboardMuted(muted: Boolean) {
    context.cineSyncDataStore.edit { it[keySoundboardMuted] = muted }
  }

  suspend fun saveTurnConfig(url: String, username: String, credential: String) {
    context.cineSyncDataStore.edit { prefs ->
      prefs[keyTurnServerUrl] = url.trim().take(240)
      prefs[keyTurnUsername] = username.trim().take(120)
      prefs[keyTurnCredential] = credential.trim().take(160)
    }
  }

  suspend fun setStreamQualityPreset(preset: com.example.model.StreamQualityPreset) {
    context.cineSyncDataStore.edit { it[keyStreamQuality] = preset.name }
  }

  suspend fun saveSubtitleStyle(style: CinemaSubtitleStyle) {
    context.cineSyncDataStore.edit { prefs ->
      prefs[keySubSize] = style.sizeSp.coerceIn(13f, 30f)
      prefs[keySubColor] = style.colorChoice.name
      prefs[keySubBgOpacity] = style.bgOpacity.coerceIn(0f, 0.85f)
      prefs[keySubBottomMargin] = style.bottomMarginFraction.coerceIn(0.02f, 0.20f)
    }
  }

  suspend fun saveBookmarksForRoom(roomKey: String, bookmarks: List<SceneBookmark>) {
    val prefKey = stringPreferencesKey(keyBookmarksPrefix + roomKey.take(32))
    context.cineSyncDataStore.edit { prefs ->
      prefs[prefKey] = WatchHistoryCodec.encodeBookmarks(bookmarks)
    }
  }

  /** Zero-history privacy mode: never save watch history, recent rooms, or search history. */
  suspend fun upsertWatchHistory(@Suppress("UNUSED_PARAMETER") entry: WatchHistoryEntry) = Unit

  suspend fun removeWatchHistory(@Suppress("UNUSED_PARAMETER") key: String) = Unit

  suspend fun addRecentRoom(@Suppress("UNUSED_PARAMETER") room: RecentRoom) = Unit

  suspend fun removeRecentRoom(@Suppress("UNUSED_PARAMETER") roomCode: String) = Unit

  /** Silently purges legacy watch history, recent rooms, and any saved search/history keys on launch. */
  suspend fun purgeLegacyHistory() {
    runCatching {
      context.cineSyncDataStore.edit { prefs ->
        prefs.remove(keyWatchHistory)
        prefs.remove(keyRecentRooms)
        val extraKeys = prefs.asMap().keys.filter { key ->
          val name = key.name.lowercase()
          name.contains("history") || name.contains("recent_room") || name.contains("search_quer") || name.contains("saved_url")
        }
        for (k in extraKeys) {
          prefs.remove(k)
        }
      }
    }
    runCatching {
      val sp = context.getSharedPreferences("cinesync_prefs", Context.MODE_PRIVATE)
      val editor = sp.edit()
      var changed = false
      for (key in sp.all.keys) {
        val lower = key.lowercase()
        if (lower.contains("history") || lower.contains("recent_room") || lower.contains("search_quer") || lower.contains("saved_url")) {
          editor.remove(key)
          changed = true
        }
      }
      if (changed) editor.apply()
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
