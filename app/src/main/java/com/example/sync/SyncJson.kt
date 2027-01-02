package com.example.sync

import com.example.model.ControlPolicy
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode

/**
 * Tiny, zero-dependency, pure-Kotlin JSON encoder/decoder for CineSync protocol payloads
 * and update manifests. Runs identically on Android API 24–37+ and pure-JVM unit tests.
 */
object SyncJson {

  fun encodeEvent(event: SyncEvent): String = buildString(256) {
    append('{')
    appendField("t", event.type.name, first = true)
    appendField("sid", event.senderId)
    appendField("sn", event.senderName)
    appendBool("h", event.isHost)
    appendLong("at", event.sentAtMs)
    appendLong("pos", event.positionMs)
    appendLong("dur", event.durationMs)
    appendBool("pl", event.isPlaying)
    appendBool("rdy", event.ready)
    appendField("pol", event.controlPolicy.name)
    appendField("wm", event.watchMode.name)
    appendField("mr", event.mediaRef)
    appendField("mt", event.mediaTitle)
    appendField("tx", event.text)
    appendField("mid", event.messageId)
    appendLong("ps", event.pingSeq)
    appendLong("po", event.pingOrigMs)
    appendLong("cd", event.countdownStartAtMs)
    appendField("nt", event.note)
    appendLong("sq", event.seq)
    if (event.executeAtMs > 0L) appendLong("ex", event.executeAtMs)
    event.replyToMsgId?.takeIf { it.isNotBlank() }?.let { appendField("rid", it) }
    event.replyToSender?.takeIf { it.isNotBlank() }?.let { appendField("rs", it.take(40)) }
    event.replyToText?.takeIf { it.isNotBlank() }?.let { appendField("rt", it.take(MAX_REPLY_TEXT_LEN)) }
    if (event.type == SyncEventType.CHAT_REACT) {
      val emoji = event.reactionEmoji?.takeIf { it.isNotBlank() }
      if (emoji != null) {
        appendField("re", emoji.take(16))
      } else {
        append(",\"re\":null")
      }
    } else {
      event.reactionEmoji?.takeIf { it.isNotBlank() }?.let { appendField("re", it.take(16)) }
    }
    if (event.type == SyncEventType.CHAT_TYPING || event.isTypingFlag) {
      appendBool("ty", event.isTypingFlag)
    }
    event.sceneTimestampMs?.takeIf { it >= 0L }?.let { appendLong("sts", it) }
    if (event.type == SyncEventType.CINEMA_FX) {
      event.effectName.takeIf { it.isNotBlank() && it != "NONE" }?.let { appendField("fxType", it.take(24)) }
    } else {
      event.effectName.takeIf { it.isNotBlank() && it != "NONE" }?.let { appendField("ef", it.take(24)) }
    }
    if (event.type == SyncEventType.SYNC_HEARTBEAT || event.type == SyncEventType.SYNC_STATE || event.playbackRate != 1.0f) {
      append(",\"pr\":")
      append(event.playbackRate)
    }
    if (event.type == SyncEventType.BUFFERING || event.isBuffering) {
      appendBool("buf", event.isBuffering)
    }
    if (event.syncEpoch > 0L) appendLong("ep", event.syncEpoch)
    if (event.t2Ms > 0L) appendLong("t2", event.t2Ms)
    if (event.t3Ms > 0L) appendLong("t3", event.t3Ms)
    if (event.t4Ms > 0L) appendLong("t4", event.t4Ms)
    if (event.actionSeq > 0L) appendLong("asq", event.actionSeq)
    if (event.originPeerId.isNotBlank()) appendField("opid", event.originPeerId.take(48))
    if (event.sourcePageUrl.isNotBlank()) appendField("spu", event.sourcePageUrl.take(512))
    append('}')
  }

  fun decodeEvent(json: String): SyncEvent? {
    val map = parseFlatObject(json) ?: return null
    val typeName = map["t"] as? String ?: return null
    val type = SyncEventType.entries.firstOrNull { it.name == typeName } ?: return null
    val policyName = map["pol"] as? String
    val watchModeName = map["wm"] as? String
    return SyncEvent(
      type = type,
      senderId = map.string("sid"),
      senderName = map.string("sn").ifBlank { "Partner" },
      isHost = map.bool("h"),
      sentAtMs = map.long("at"),
      positionMs = map.long("pos"),
      durationMs = map.long("dur"),
      isPlaying = map.bool("pl"),
      ready = map.bool("rdy"),
      controlPolicy = ControlPolicy.entries.firstOrNull { it.name == policyName }
        ?: ControlPolicy.EVERYONE,
      watchMode = WatchMode.entries.firstOrNull { it.name == watchModeName }
        ?: WatchMode.LOCAL,
      mediaRef = map.string("mr"),
      mediaTitle = map.string("mt"),
      text = map.string("tx"),
      messageId = map.string("mid"),
      pingSeq = map.long("ps"),
      pingOrigMs = map.long("po"),
      countdownStartAtMs = map.long("cd"),
      note = map.string("nt"),
      seq = map.long("sq"),
      executeAtMs = map.long("ex"),
      replyToMsgId = map.nullableString("rid"),
      replyToSender = map.nullableString("rs"),
      replyToText = map.nullableString("rt")?.take(MAX_REPLY_TEXT_LEN),
      reactionEmoji = map.nullableString("re")?.take(16),
      isTypingFlag = map.bool("ty"),
      sceneTimestampMs = map.nullableLong("sts")?.takeIf { it >= 0L },
      effectName = map.string("fxType").ifBlank { map.string("ef") },
      playbackRate = (map["pr"] as? Number)?.toFloat()?.takeIf { it.isFinite() && it in 0.25f..4.0f } ?: 1.0f,
      isBuffering = map.bool("buf"),
      syncEpoch = map.long("ep"),
      t2Ms = map.long("t2"),
      t3Ms = map.long("t3"),
      t4Ms = map.long("t4"),
      actionSeq = map.long("asq"),
      originPeerId = map.string("opid"),
      sourcePageUrl = map.string("spu"),
    )
  }

  fun parseFlatObject(raw: String): Map<String, Any?>? {
    val s = raw.trim()
    if (s.length < 2 || s.first() != '{' || s.last() != '}') return null
    val out = LinkedHashMap<String, Any?>()
    var i = 1
    val n = s.length - 1
    while (i < n) {
      i = skipWs(s, i, n)
      if (i >= n) break
      if (s[i] != '"') return null
      val (key, afterKey) = parseString(s, i, n) ?: return null
      i = skipWs(s, afterKey, n)
      if (i >= n || s[i] != ':') return null
      i = skipWs(s, i + 1, n)
      if (i >= n) return null
      val (value, afterVal) = parseValue(s, i, n) ?: return null
      out[key] = value
      i = skipWs(s, afterVal, n)
      if (i >= n) break
      if (s[i] == ',') {
        i++
      } else {
        return null
      }
    }
    return out
  }

  fun escapeJson(value: String): String = buildString(value.length + 4) {
    for (ch in value) {
      when (ch) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\b' -> append("\\b")
        '\u000C' -> append("\\f")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> if (ch.code < 0x20) {
          append("\\u")
          append(ch.code.toString(16).padStart(4, '0'))
        } else {
          append(ch)
        }
      }
    }
  }

  private fun StringBuilder.appendField(key: String, value: String, first: Boolean = false) {
    if (!first) append(',')
    append('"').append(key).append("\":\"").append(escapeJson(value)).append('"')
  }

  private fun StringBuilder.appendLong(key: String, value: Long) {
    append(",\"").append(key).append("\":").append(value)
  }

  private fun StringBuilder.appendBool(key: String, value: Boolean) {
    append(",\"").append(key).append("\":").append(value)
  }

  private fun skipWs(s: String, start: Int, end: Int): Int {
    var i = start
    while (i < end && s[i].isWhitespace()) i++
    return i
  }

  private fun parseString(s: String, start: Int, end: Int): Pair<String, Int>? {
    if (start >= end || s[start] != '"') return null
    val sb = StringBuilder()
    var i = start + 1
    while (i < end) {
      val ch = s[i]
      if (ch == '"') return sb.toString() to (i + 1)
      if (ch == '\\') {
        i++
        if (i >= end) return null
        when (val esc = s[i]) {
          '"' -> sb.append('"')
          '\\' -> sb.append('\\')
          '/' -> sb.append('/')
          'b' -> sb.append('\b')
          'f' -> sb.append('\u000C')
          'n' -> sb.append('\n')
          'r' -> sb.append('\r')
          't' -> sb.append('\t')
          'u' -> {
            if (i + 4 >= end) return null
            val hex = s.substring(i + 1, i + 5)
            val code = hex.toIntOrNull(16) ?: return null
            sb.append(code.toChar())
            i += 4
          }
          else -> sb.append(esc)
        }
      } else {
        sb.append(ch)
      }
      i++
    }
    return null
  }

  private fun parseValue(s: String, start: Int, end: Int): Pair<Any?, Int>? {
    val ch = s[start]
    return when {
      ch == '"' -> parseString(s, start, end)
      s.startsWith("true", start) -> true to (start + 4)
      s.startsWith("false", start) -> false to (start + 5)
      s.startsWith("null", start) -> null to (start + 4)
      ch == '-' || ch.isDigit() -> {
        var i = start + 1
        while (i < end && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) {
          i++
        }
        val numStr = s.substring(start, i)
        val num = numStr.toLongOrNull() ?: numStr.toDoubleOrNull() ?: return null
        num to i
      }
      else -> null
    }
  }

  private fun Map<String, Any?>.string(key: String): String = this[key] as? String ?: ""
  private fun Map<String, Any?>.nullableString(key: String): String? = (this[key] as? String)?.takeIf { it.isNotBlank() }
  private fun Map<String, Any?>.bool(key: String): Boolean = this[key] as? Boolean ?: false
  private fun Map<String, Any?>.long(key: String): Long = when (val v = this[key]) {
    is Long -> v
    is Int -> v.toLong()
    is Double -> v.toLong()
    is String -> v.toLongOrNull() ?: 0L
    else -> 0L
  }
  private fun Map<String, Any?>.nullableLong(key: String): Long? = when (val v = this[key]) {
    is Long -> v
    is Int -> v.toLong()
    is Double -> v.toLong()
    is String -> v.toLongOrNull()
    else -> null
  }

  const val MAX_REPLY_TEXT_LEN = 140
}
