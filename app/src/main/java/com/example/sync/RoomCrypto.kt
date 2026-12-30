package com.example.sync

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-End Room Encryption for CineSync.
 * - Derives a 256-bit AES key via PBKDF2WithHmacSHA256 from normalized RoomCode + RoomPIN.
 * - Encrypts every payload using AES/GCM/NoPadding with a random 12-byte IV per packet.
 * - Binds the room topic/code as AAD so packets cannot be replayed across rooms.
 * - Uses pure-Kotlin RFC 4648 Base64 so it works on API 24+ and pure-JVM unit tests.
 */
object RoomCrypto {
  private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
  private const val ROOM_CODE_LENGTH = 6
  private const val PIN_LENGTH = 4
  private const val PBKDF2_ITERATIONS = 100_000
  private const val KEY_LENGTH_BITS = 256
  private const val GCM_IV_BYTES = 12
  private const val GCM_TAG_BITS = 128

  private val secureRandom = SecureRandom()

  fun generateRoomCode(): String = buildString(ROOM_CODE_LENGTH) {
    repeat(ROOM_CODE_LENGTH) {
      append(CODE_ALPHABET[secureRandom.nextInt(CODE_ALPHABET.length)])
    }
  }

  fun generatePin(): String = buildString(PIN_LENGTH) {
    repeat(PIN_LENGTH) {
      append(secureRandom.nextInt(10))
    }
  }

  fun normalizeRoomCode(raw: String): String =
    raw.uppercase().filter { it.isLetterOrDigit() }.take(ROOM_CODE_LENGTH)

  fun normalizePin(raw: String): String =
    raw.filter { it.isDigit() }.take(PIN_LENGTH)

  /**
   * Computes a non-reversible topic hash so brokers never see the actual Room PIN or plain code.
   */
  fun deriveTopic(roomCode: String): String {
    val norm = normalizeRoomCode(roomCode)
    val digest = MessageDigest.getInstance("SHA-256")
      .digest("cinesync-topic-v1:$norm".toByteArray(StandardCharsets.UTF_8))
    val shortHex = digest.take(12).joinToString("") { "%02x".format(it) }
    return "cinesync/v1/$shortHex"
  }

  fun deriveKey(roomCode: String, pin: String): SecretKeySpec {
    val normCode = normalizeRoomCode(roomCode)
    val normPin = normalizePin(pin)
    val password = "$normCode:$normPin".toCharArray()
    val salt = "CineSync-E2E-v1:$normCode".toByteArray(StandardCharsets.UTF_8)
    val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
    val keyBytes = try {
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
      password.fill('\u0000')
    }
    return SecretKeySpec(keyBytes, "AES")
  }

  /**
   * Encrypts [plaintext] returning Base64( IV[12] || Ciphertext+GCMTag[16] ).
   */
  fun encrypt(plaintext: String, key: SecretKeySpec, roomCode: String): String {
    val iv = ByteArray(GCM_IV_BYTES)
    secureRandom.nextBytes(iv)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(normalizeRoomCode(roomCode).toByteArray(StandardCharsets.UTF_8))
    val ct = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    val combined = ByteArray(iv.size + ct.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ct, 0, combined, iv.size, ct.size)
    return PureBase64.encode(combined)
  }

  /**
   * Decrypts Base64( IV[12] || Ciphertext+GCMTag[16] ).
   * Returns null if PIN/key is wrong, payload is tampered, or AAD mismatches.
   */
  fun decrypt(envelopeBase64: String, key: SecretKeySpec, roomCode: String): String? {
    return try {
      val combined = PureBase64.decode(envelopeBase64.trim()) ?: return null
      if (combined.size <= GCM_IV_BYTES + 16) return null
      val iv = combined.copyOfRange(0, GCM_IV_BYTES)
      val ct = combined.copyOfRange(GCM_IV_BYTES, combined.size)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD(normalizeRoomCode(roomCode).toByteArray(StandardCharsets.UTF_8))
      val plain = cipher.doFinal(ct)
      String(plain, StandardCharsets.UTF_8)
    } catch (_: Throwable) {
      null
    }
  }

  fun buildJoinDeepLink(roomCode: String, pin: String, lanHostIp: String = ""): String = buildString {
    append("cinesync://join?code=").append(normalizeRoomCode(roomCode))
    append("&pin=").append(normalizePin(pin))
    val cleanIp = lanHostIp.trim()
    if (cleanIp.isNotEmpty() && IPV4_REGEX.matches(cleanIp)) {
      append("&ip=").append(cleanIp)
    }
  }

  private val IPV4_REGEX = Regex("""^(?:\d{1,3}\.){3}\d{1,3}$""")

  fun formatInviteMessage(
    roomCode: String,
    pin: String,
    title: String,
    modeLabel: String,
    lanHostIp: String = "",
  ): String = buildString {
    append("Join my CineSync Movie Room!\n")
    if (title.isNotBlank()) append("Movie: $title ($modeLabel)\n")
    append("Room Code: ${normalizeRoomCode(roomCode)}\n")
    append("Room PIN: ${normalizePin(pin)}")
    if (lanHostIp.isNotBlank()) {
      append("\nLAN Host IP: $lanHostIp")
    }
    append("\nTap to Join: ").append(buildJoinDeepLink(roomCode, pin, lanHostIp))
    append("\nEnd-to-End Encrypted • Zero Lag")
  }

  /**
   * Parses a cinesync://join?code=XXXXXX&pin=YYYY[&ip=1.2.3.4] URI strictly.
   * Returns Triple(normalizedCode, normalizedPin, optionalLanIp) or null if invalid.
   */
  fun parseDeepLink(rawUri: String): Triple<String, String, String>? {
    val trimmed = rawUri.trim()
    if (!trimmed.startsWith("cinesync://join", ignoreCase = true)) return null
    val query = trimmed.substringAfter('?', "")
    if (query.isEmpty()) return null
    val params = query.split('&').mapNotNull { pair ->
      val idx = pair.indexOf('=')
      if (idx <= 0) return@mapNotNull null
      pair.substring(0, idx).lowercase() to pair.substring(idx + 1)
    }.toMap()
    val code = normalizeRoomCode(params["code"].orEmpty())
    val pin = normalizePin(params["pin"].orEmpty())
    val ip = params["ip"].orEmpty().trim().takeIf { IPV4_REGEX.matches(it) }.orEmpty()
    if (code.length != ROOM_CODE_LENGTH || pin.length != PIN_LENGTH) return null
    return Triple(code, pin, ip)
  }

  fun parseInvite(text: String): Triple<String, String, String>? {
    parseDeepLink(text)?.let { return it }
    val embeddedLink = Regex("""cinesync://join\?[^\s]+""", RegexOption.IGNORE_CASE).find(text)
    if (embeddedLink != null) {
      parseDeepLink(embeddedLink.value)?.let { return it }
    }
    val codeMatch = Regex("""(?:Code[:\s]+)([A-Z0-9]{6})""", RegexOption.IGNORE_CASE).find(text)
    val pinMatch = Regex("""(?:PIN[:\s]+)([0-9]{4})""", RegexOption.IGNORE_CASE).find(text)
    val ipMatch = Regex("""(?:IP[:\s]+)([0-9]{1,3}(?:\.[0-9]{1,3}){3})""", RegexOption.IGNORE_CASE).find(text)
    if (codeMatch != null && pinMatch != null) {
      val code = normalizeRoomCode(codeMatch.groupValues[1])
      val pin = normalizePin(pinMatch.groupValues[1])
      if (code.length == ROOM_CODE_LENGTH && pin.length == PIN_LENGTH) {
        return Triple(code, pin, ipMatch?.groupValues?.get(1).orEmpty())
      }
    }
    return null
  }
}

/**
 * Pure-Kotlin RFC 4648 Base64 codec (no android.util.Base64 dependency, API 24+ safe).
 */
internal object PureBase64 {
  private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
  private val DECODE_TABLE = IntArray(128) { -1 }.apply {
    for (i in ALPHABET.indices) {
      this[ALPHABET[i].code] = i
    }
  }

  fun encode(data: ByteArray): String {
    if (data.isEmpty()) return ""
    val out = StringBuilder(((data.size + 2) / 3) * 4)
    var i = 0
    while (i < data.size) {
      val b0 = data[i].toInt() and 0xFF
      val b1 = if (i + 1 < data.size) data[i + 1].toInt() and 0xFF else 0
      val b2 = if (i + 2 < data.size) data[i + 2].toInt() and 0xFF else 0
      out.append(ALPHABET[b0 ushr 2])
      out.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
      out.append(if (i + 1 < data.size) ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
      out.append(if (i + 2 < data.size) ALPHABET[b2 and 0x3F] else '=')
      i += 3
    }
    return out.toString()
  }

  fun decode(text: String): ByteArray? {
    val clean = text.filterNot { it == '\n' || it == '\r' || it == ' ' || it == '\t' }
    if (clean.isEmpty()) return ByteArray(0)
    if (clean.length % 4 != 0) return null
    val pad = when {
      clean.endsWith("==") -> 2
      clean.endsWith("=") -> 1
      else -> 0
    }
    val outLen = (clean.length / 4) * 3 - pad
    val out = ByteArray(outLen)
    var inIdx = 0
    var outIdx = 0
    while (inIdx < clean.length) {
      val c0 = decodeChar(clean[inIdx]) ?: return null
      val c1 = decodeChar(clean[inIdx + 1]) ?: return null
      val c2 = if (clean[inIdx + 2] == '=') 0 else decodeChar(clean[inIdx + 2]) ?: return null
      val c3 = if (clean[inIdx + 3] == '=') 0 else decodeChar(clean[inIdx + 3]) ?: return null
      val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
      if (outIdx < outLen) out[outIdx++] = ((triple shr 16) and 0xFF).toByte()
      if (outIdx < outLen) out[outIdx++] = ((triple shr 8) and 0xFF).toByte()
      if (outIdx < outLen) out[outIdx++] = (triple and 0xFF).toByte()
      inIdx += 4
    }
    return out
  }

  private fun decodeChar(ch: Char): Int? {
    val code = ch.code
    if (code >= 128) return null
    val v = DECODE_TABLE[code]
    return if (v >= 0) v else null
  }
}
