package com.example.data

import androidx.compose.runtime.Immutable
import com.example.model.TransportMode
import com.example.model.WatchMode

@Immutable
data class SceneBookmark(
  val id: String,
  val timestampMs: Long,
  val label: String,
  val createdBy: String,
  val createdAtMs: Long,
)

@Immutable
data class WatchHistoryEntry(
  val key: String, // unique roomCode+mediaTitle or mediaRef hash
  val roomCode: String,
  val roomPin: String,
  val title: String,
  val mediaRef: String,
  val watchMode: WatchMode,
  val transportMode: TransportMode,
  val lanHostIp: String,
  val isHost: Boolean,
  val lastPositionMs: Long,
  val durationMs: Long,
  val sceneOffsetMs: Long,
  val updatedAtMs: Long,
)

/**
 * Pure-Kotlin helpers for sorting/deduplicating Shared Scene Bookmarks and
 * serializing "Resume Together" Watch History (strictly capped at 30 entries).
 */
object WatchHistoryCodec {
  const val MAX_HISTORY_ENTRIES = 30
  const val MAX_BOOKMARKS = 60

  fun upsertBookmark(list: List<SceneBookmark>, bookmark: SceneBookmark): List<SceneBookmark> {
    return (list.filterNot { it.id == bookmark.id } + bookmark)
      .sortedBy { it.timestampMs }
      .take(MAX_BOOKMARKS)
  }

  fun removeBookmark(list: List<SceneBookmark>, id: String): List<SceneBookmark> =
    list.filterNot { it.id == id }

  fun encodeBookmarks(list: List<SceneBookmark>): String =
    list.take(MAX_BOOKMARKS).joinToString("\n") { b ->
      val cleanLabel = sanitizeField(b.label, 48)
      val cleanAuthor = sanitizeField(b.createdBy, 24)
      listOf(b.id, b.timestampMs.toString(), cleanLabel, cleanAuthor, b.createdAtMs.toString())
        .joinToString("|")
    }

  fun decodeBookmarks(raw: String): List<SceneBookmark> {
    if (raw.isBlank()) return emptyList()
    return raw.lines().mapNotNull { line ->
      val p = line.split('|')
      if (p.size < 5) return@mapNotNull null
      val ts = p[1].toLongOrNull() ?: return@mapNotNull null
      SceneBookmark(
        id = p[0],
        timestampMs = ts.coerceAtLeast(0L),
        label = p[2],
        createdBy = p[3],
        createdAtMs = p[4].toLongOrNull() ?: 0L,
      )
    }.sortedBy { it.timestampMs }
  }

  private fun dedupIdentity(entry: WatchHistoryEntry): String {
    val normMedia = entry.mediaRef.trim().lowercase()
    val normTitle = entry.title.trim().lowercase()
    return "${entry.roomCode.trim().uppercase()}|${normMedia.ifBlank { normTitle }}"
  }

  fun deduplicateHistory(list: List<WatchHistoryEntry>): List<WatchHistoryEntry> {
    val seen = HashSet<String>()
    return list
      .sortedByDescending { it.updatedAtMs }
      .filter { entry ->
        val byKey = entry.key.trim()
        val id = dedupIdentity(entry)
        seen.add(id) && (byKey.isEmpty() || seen.add("k:$byKey"))
      }
      .take(MAX_HISTORY_ENTRIES)
  }

  fun upsertHistory(list: List<WatchHistoryEntry>, entry: WatchHistoryEntry): List<WatchHistoryEntry> {
    val targetId = dedupIdentity(entry)
    return (listOf(entry) + list.filterNot { it.key == entry.key || dedupIdentity(it) == targetId })
      .sortedByDescending { it.updatedAtMs }
      .take(MAX_HISTORY_ENTRIES)
  }

  fun encodeHistory(list: List<WatchHistoryEntry>): String =
    deduplicateHistory(list).joinToString("\n") { h ->
      listOf(
        sanitizeField(h.key, 64),
        sanitizeField(h.roomCode, 12),
        sanitizeField(h.roomPin, 8),
        sanitizeField(h.title, 60),
        sanitizeField(h.mediaRef, 260),
        h.watchMode.name,
        h.transportMode.name,
        sanitizeField(h.lanHostIp, 40),
        if (h.isHost) "1" else "0",
        h.lastPositionMs.toString(),
        h.durationMs.toString(),
        h.sceneOffsetMs.toString(),
        h.updatedAtMs.toString(),
      ).joinToString("|")
    }

  fun decodeHistory(raw: String): List<WatchHistoryEntry> {
    if (raw.isBlank()) return emptyList()
    val decoded = raw.lines().mapNotNull { line ->
      val p = line.split('|')
      if (p.size < 13) return@mapNotNull null
      WatchHistoryEntry(
        key = p[0],
        roomCode = p[1],
        roomPin = p[2],
        title = p[3],
        mediaRef = p[4],
        watchMode = WatchMode.entries.firstOrNull { it.name == p[5] } ?: WatchMode.LOCAL,
        transportMode = TransportMode.entries.firstOrNull { it.name == p[6] } ?: TransportMode.CLOUD_WSS,
        lanHostIp = p[7],
        isHost = p[8] == "1",
        lastPositionMs = p[9].toLongOrNull() ?: 0L,
        durationMs = p[10].toLongOrNull() ?: 0L,
        sceneOffsetMs = p[11].toLongOrNull() ?: 0L,
        updatedAtMs = p[12].toLongOrNull() ?: 0L,
      )
    }
    return deduplicateHistory(decoded)
  }

  private fun sanitizeField(value: String, maxLen: Int): String =
    value.replace("|", " ").replace("\n", " ").replace("\r", " ").take(maxLen)
}
