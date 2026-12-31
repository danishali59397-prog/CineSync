package com.example.friends

import com.example.sync.PureBase64
import com.example.sync.SyncJson
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM models, friend code utilities, AES-256-GCM encryption helpers,
 * JSON packet codec, and bounded history codecs for CineSync Friends Hub.
 *
 * Strictly isolated from all playback, sync, WebView, and room relay code.
 */
data class FriendEntry(
  val code: String,
  val displayName: String,
  val addedAtMs: Long = 0L,
  val lastSeenMs: Long = 0L,
  val lastMessagePreview: String = "",
  val unreadCount: Int = 0,
) {
  fun isOnline(nowMs: Long = System.currentTimeMillis()): Boolean =
    lastSeenMs > 0L && (nowMs - lastSeenMs) in 0L..ONLINE_WINDOW_MS

  companion object {
    const val ONLINE_WINDOW_MS = 45_000L
  }
}

data class DirectMessage(
  val id: String,
  val senderCode: String,
  val senderName: String,
  val text: String,
  val sentAtMs: Long,
  val isMine: Boolean = false,
)

data class RoomInvitePayload(
  val roomCode: String,
  val hostName: String,
  val hostCode: String,
  val mediaTitle: String,
  val watchMode: String = "LOCAL",
  val sentAtMs: Long = 0L,
)

enum class FriendsPacketType {
  DM,
  ROOM_INVITE,
  PRESENCE_PING,
  PRESENCE_PONG,
}

data class FriendsPacket(
  val type: FriendsPacketType,
  val id: String,
  val senderCode: String,
  val senderName: String,
  val sentAtMs: Long,
  val text: String = "",
  val roomCode: String = "",
  val mediaTitle: String = "",
  val watchMode: String = "LOCAL",
)

object FriendCodeCodec {
  private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
  private const val PREFIX = "CS"
  const val SUFFIX_LENGTH = 4
  const val RAW_LENGTH = 6 // CSXXXX
  private val VALID_RAW_REGEX = Regex("^CS[ABCDEFGHJKLMNPQRSTUVWXYZ23456789]{4}$")
  private val secureRandom = SecureRandom()

  /** Generates a unique 6-character personal friend code displayed as `CS-XXXX`. */
  fun generateFriendCode(): String {
    val suffix = buildString(SUFFIX_LENGTH) {
      repeat(SUFFIX_LENGTH) {
        append(ALPHABET[secureRandom.nextInt(ALPHABET.length)])
      }
    }
    return "$PREFIX-$suffix"
  }

  /** Strips separators/spaces and normalizes to uppercase 6-char form `CSXXXX`. */
  fun normalizeRaw(raw: String): String {
    val cleaned = raw.uppercase().filter { it.isLetterOrDigit() }
    return when {
      cleaned.length == SUFFIX_LENGTH -> PREFIX + cleaned
      cleaned.length >= RAW_LENGTH -> cleaned.take(RAW_LENGTH)
      else -> cleaned
    }
  }

  /** Formats a valid code as `CS-XXXX`, or returns the uppercased trimmed input. */
  fun formatDisplay(raw: String): String {
    val norm = normalizeRaw(raw)
    return if (norm.length == RAW_LENGTH && norm.startsWith(PREFIX)) {
      "${norm.substring(0, 2)}-${norm.substring(2)}"
    } else {
      raw.uppercase().trim()
    }
  }

  fun isValid(raw: String): Boolean = VALID_RAW_REGEX.matches(normalizeRaw(raw))

  /** Computes deterministic SHA-256 hash of sorted pair of friend codes. */
  fun derivePairHash(codeA: String, codeB: String): String {
    val a = formatDisplay(codeA)
    val b = formatDisplay(codeB)
    val (first, second) = if (a <= b) a to b else b to a
    val digest = MessageDigest.getInstance("SHA-256")
      .digest("cinesync-dm:$first:$second".toByteArray(StandardCharsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(it) }
  }

  /** Dedicated encrypted DM topic: `cinesync/dm/{sortedPairHash}`. */
  fun deriveDmTopic(codeA: String, codeB: String): String =
    "cinesync/dm/${derivePairHash(codeA, codeB)}"

  /** Personal inbox topic: `cinesync/inbox/{friendCode}`. */
  fun deriveInboxTopic(friendCode: String): String =
    "cinesync/inbox/${formatDisplay(friendCode)}"
}

/**
 * Self-contained AES-256-GCM + PBKDF2WithHmacSHA256 crypto for DMs & Room Invites.
 * Reuses PureBase64 from the project without modifying RoomCrypto.kt.
 */
object FriendsCrypto {
  private const val PBKDF2_ITERATIONS = 60_000
  private const val KEY_LENGTH_BITS = 256
  private const val GCM_IV_BYTES = 12
  private const val GCM_TAG_BITS = 128
  private val secureRandom = SecureRandom()

  fun deriveDmKey(codeA: String, codeB: String): SecretKeySpec {
    val pairHash = FriendCodeCodec.derivePairHash(codeA, codeB)
    return deriveKey("cinesync-dm-key:$pairHash", "CineSync-DM-v1:$pairHash")
  }

  fun deriveInboxKey(friendCode: String): SecretKeySpec {
    val norm = FriendCodeCodec.formatDisplay(friendCode)
    return deriveKey("cinesync-inbox-key:$norm", "CineSync-Inbox-v1:$norm")
  }

  private fun deriveKey(passwordStr: String, saltStr: String): SecretKeySpec {
    val password = passwordStr.toCharArray()
    val salt = saltStr.toByteArray(StandardCharsets.UTF_8)
    val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
    val keyBytes = try {
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
      password.fill('\u0000')
    }
    return SecretKeySpec(keyBytes, "AES")
  }

  fun encrypt(plaintext: String, key: SecretKeySpec, aadLabel: String): String {
    val iv = ByteArray(GCM_IV_BYTES)
    secureRandom.nextBytes(iv)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(aadLabel.toByteArray(StandardCharsets.UTF_8))
    val ct = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(iv.size + ct.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ct, 0, combined, iv.size, ct.size)
    return PureBase64.encode(combined)
  }

  fun decrypt(envelopeBase64: String, key: SecretKeySpec, aadLabel: String): String? {
    return try {
      val combined = PureBase64.decode(envelopeBase64.trim()) ?: return null
      if (combined.size <= GCM_IV_BYTES + 16) return null
      val iv = combined.copyOfRange(0, GCM_IV_BYTES)
      val ct = combined.copyOfRange(GCM_IV_BYTES, combined.size)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(aadLabel.toByteArray(StandardCharsets.UTF_8))
      String(cipher.doFinal(ct), StandardCharsets.UTF_8)
    } catch (_: Throwable) {
      null
    }
  }
}

object FriendsPacketCodec {
  fun encode(packet: FriendsPacket): String = buildString(192) {
    append('{')
    append("\"t\":\"").append(packet.type.name).append('"')
    append(",\"id\":\"").append(SyncJson.escapeJson(packet.id)).append('"')
    append(",\"sc\":\"").append(SyncJson.escapeJson(packet.senderCode)).append('"')
    append(",\"sn\":\"").append(SyncJson.escapeJson(packet.senderName)).append('"')
    append(",\"at\":").append(packet.sentAtMs)
    if (packet.text.isNotEmpty()) {
      append(",\"tx\":\"").append(SyncJson.escapeJson(packet.text)).append('"')
    }
    if (packet.roomCode.isNotEmpty()) {
      append(",\"rc\":\"").append(SyncJson.escapeJson(packet.roomCode)).append('"')
    }
    if (packet.mediaTitle.isNotEmpty()) {
      append(",\"mt\":\"").append(SyncJson.escapeJson(packet.mediaTitle)).append('"')
    }
    if (packet.watchMode.isNotEmpty() && packet.type == FriendsPacketType.ROOM_INVITE) {
      append(",\"wm\":\"").append(SyncJson.escapeJson(packet.watchMode)).append('"')
    }
    append('}')
  }

  fun decode(json: String): FriendsPacket? {
    val map = SyncJson.parseFlatObject(json) ?: return null
    val typeStr = map["t"] as? String ?: return null
    val type = FriendsPacketType.entries.firstOrNull { it.name == typeStr } ?: return null
    val id = (map["id"] as? String).orEmpty()
    val sc = (map["sc"] as? String).orEmpty()
    if (id.isBlank() || sc.isBlank()) return null
    val at = when (val v = map["at"]) {
      is Long -> v
      is Int -> v.toLong()
      is Double -> v.toLong()
      else -> 0L
    }
    return FriendsPacket(
      type = type,
      id = id,
      senderCode = FriendCodeCodec.formatDisplay(sc),
      senderName = ((map["sn"] as? String).orEmpty()).ifBlank { "Friend" }.take(28),
      sentAtMs = at,
      text = ((map["tx"] as? String).orEmpty()).take(MAX_DM_LENGTH),
      roomCode = ((map["rc"] as? String).orEmpty()).uppercase().take(8),
      mediaTitle = ((map["mt"] as? String).orEmpty()).take(80),
      watchMode = ((map["wm"] as? String).orEmpty()).ifBlank { "LOCAL" }.take(16),
    )
  }

  const val MAX_DM_LENGTH = 500
}

/**
 * Safe line-delimited storage codec for Friends List & bounded DM history
 * (strictly capped at 100 messages per friend for 4GB RAM / 64GB safety).
 */
object FriendsHistoryCodec {
  const val MAX_MESSAGES_PER_FRIEND = 100
  const val MAX_FRIENDS = 50
  private const val FIELD_SEP = "\u001F"
  private const val RECORD_SEP = "\u001E"

  fun encodeFriends(friends: List<FriendEntry>): String =
    friends.take(MAX_FRIENDS).joinToString(RECORD_SEP) { f ->
      listOf(
        f.code,
        f.displayName.clean(),
        f.addedAtMs.toString(),
        f.lastSeenMs.toString(),
        f.lastMessagePreview.clean().take(64),
        f.unreadCount.coerceAtLeast(0).toString(),
      ).joinToString(FIELD_SEP)
    }

  fun decodeFriends(raw: String): List<FriendEntry> {
    if (raw.isBlank()) return emptyList()
    return raw.split(RECORD_SEP).mapNotNull { rec ->
      val p = rec.split(FIELD_SEP)
      if (p.size < 4 || !FriendCodeCodec.isValid(p[0])) return@mapNotNull null
      FriendEntry(
        code = FriendCodeCodec.formatDisplay(p[0]),
        displayName = p[1].ifBlank { FriendCodeCodec.formatDisplay(p[0]) }.take(28),
        addedAtMs = p[2].toLongOrNull() ?: 0L,
        lastSeenMs = p[3].toLongOrNull() ?: 0L,
        lastMessagePreview = p.getOrNull(4).orEmpty(),
        unreadCount = p.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
      )
    }.take(MAX_FRIENDS)
  }

  fun appendMessageCapped(
    existing: List<DirectMessage>,
    incoming: DirectMessage,
  ): List<DirectMessage> {
    if (existing.any { it.id == incoming.id }) return existing
    val combined = existing + incoming
    return if (combined.size > MAX_MESSAGES_PER_FRIEND) {
      combined.takeLast(MAX_MESSAGES_PER_FRIEND)
    } else {
      combined
    }
  }

  fun encodeMessages(messages: List<DirectMessage>): String =
    messages.takeLast(MAX_MESSAGES_PER_FRIEND).joinToString(RECORD_SEP) { m ->
      listOf(
        m.id.clean(),
        m.senderCode,
        m.senderName.clean().take(28),
        m.text.clean().take(FriendsPacketCodec.MAX_DM_LENGTH),
        m.sentAtMs.toString(),
        if (m.isMine) "1" else "0",
      ).joinToString(FIELD_SEP)
    }

  fun decodeMessages(raw: String): List<DirectMessage> {
    if (raw.isBlank()) return emptyList()
    return raw.split(RECORD_SEP).mapNotNull { rec ->
      val p = rec.split(FIELD_SEP)
      if (p.size < 6 || p[0].isBlank()) return@mapNotNull null
      DirectMessage(
        id = p[0],
        senderCode = FriendCodeCodec.formatDisplay(p[1]),
        senderName = p[2].ifBlank { "Friend" },
        text = p[3],
        sentAtMs = p[4].toLongOrNull() ?: 0L,
        isMine = p[5] == "1",
      )
    }.takeLast(MAX_MESSAGES_PER_FRIEND)
  }

  private fun String.clean(): String =
    replace(FIELD_SEP, " ").replace(RECORD_SEP, " ")
}
