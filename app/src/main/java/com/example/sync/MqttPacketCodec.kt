package com.example.sync

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Tiny, pure-Kotlin MQTT 3.1.1 packet encoder/decoder for WebSocket (wss://) binary frames.
 * Zero dependency on org.eclipse.paho.android.service (which crashes on Android 12+).
 */
sealed class MqttPacket {
  data class ConnAck(val sessionPresent: Boolean, val returnCode: Int) : MqttPacket()
  data class Publish(val topic: String, val payload: ByteArray, val qos: Int = 0, val packetId: Int = 0) : MqttPacket() {
    override fun equals(other: Any?): Boolean {
      if (this === other) return true
      if (other !is Publish) return false
      return topic == other.topic && payload.contentEquals(other.payload) && qos == other.qos && packetId == other.packetId
    }

    override fun hashCode(): Int {
      var result = topic.hashCode()
      result = 31 * result + payload.contentHashCode()
      result = 31 * result + qos
      result = 31 * result + packetId
      return result
    }
  }
  data class SubAck(val packetId: Int, val returnCodes: List<Int>) : MqttPacket()
  data class PubAck(val packetId: Int) : MqttPacket()
  data object PingResp : MqttPacket()
  data object PingReq : MqttPacket()
}

object MqttPacketCodec {
  const val TYPE_CONNECT = 1
  const val TYPE_CONNACK = 2
  const val TYPE_PUBLISH = 3
  const val TYPE_PUBACK = 4
  const val TYPE_SUBSCRIBE = 8
  const val TYPE_SUBACK = 9
  const val TYPE_PINGREQ = 12
  const val TYPE_PINGRESP = 13
  const val TYPE_DISCONNECT = 14

  fun encodeConnect(clientId: String, keepAliveSeconds: Int = 15, cleanSession: Boolean = true): ByteArray {
    val body = ByteArrayOutputStream()
    writeUtf8String(body, "MQTT")
    body.write(0x04) // Protocol level 4 = MQTT 3.1.1
    body.write(if (cleanSession) 0x02 else 0x00)
    body.write((keepAliveSeconds shr 8) and 0xFF)
    body.write(keepAliveSeconds and 0xFF)
    writeUtf8String(body, clientId)
    return frame(TYPE_CONNECT shl 4, body.toByteArray())
  }

  fun encodeSubscribe(packetId: Int, topicFilter: String, qos: Int = 0): ByteArray {
    val body = ByteArrayOutputStream()
    body.write((packetId shr 8) and 0xFF)
    body.write(packetId and 0xFF)
    writeUtf8String(body, topicFilter)
    body.write(qos and 0x03)
    // Fixed header flags for SUBSCRIBE must be 0010 (0x02)
    return frame((TYPE_SUBSCRIBE shl 4) or 0x02, body.toByteArray())
  }

  fun encodePublish(topic: String, payload: ByteArray, qos: Int = 0, packetId: Int = 0, retain: Boolean = false): ByteArray {
    val body = ByteArrayOutputStream(topic.length + payload.size + 4)
    writeUtf8String(body, topic)
    if (qos > 0) {
      body.write((packetId shr 8) and 0xFF)
      body.write(packetId and 0xFF)
    }
    body.write(payload)
    val flags = ((qos and 0x03) shl 1) or (if (retain) 0x01 else 0x00)
    return frame((TYPE_PUBLISH shl 4) or flags, body.toByteArray())
  }

  fun encodePubAck(packetId: Int): ByteArray {
    val body = byteArrayOf(((packetId shr 8) and 0xFF).toByte(), (packetId and 0xFF).toByte())
    return frame(TYPE_PUBACK shl 4, body)
  }

  fun encodePingReq(): ByteArray = byteArrayOf((TYPE_PINGREQ shl 4).toByte(), 0x00)

  fun encodeDisconnect(): ByteArray = byteArrayOf((TYPE_DISCONNECT shl 4).toByte(), 0x00)

  fun encodeRemainingLength(length: Int): ByteArray {
    require(length in 0..268_435_455) { "Invalid MQTT remaining length: $length" }
    val out = ByteArrayOutputStream(4)
    var x = length
    do {
      var encoded = x % 128
      x /= 128
      if (x > 0) encoded = encoded or 128
      out.write(encoded)
    } while (x > 0)
    return out.toByteArray()
  }

  /**
   * Decodes one or more MQTT packets from a raw byte buffer.
   * Returns (decodedPackets, remainingUnconsumedBytes).
   */
  fun decodeStream(bytes: ByteArray): Pair<List<MqttPacket>, ByteArray> {
    val packets = ArrayList<MqttPacket>()
    var offset = 0
    while (offset < bytes.size) {
      if (bytes.size - offset < 2) break
      val header = bytes[offset].toInt() and 0xFF
      val packetType = header ushr 4
      val flags = header and 0x0F

      // Decode variable Remaining Length
      var multiplier = 1
      var remainingLength = 0
      var pos = offset + 1
      var foundEnd = false
      var malformed = false
      while (pos < bytes.size) {
        val digit = bytes[pos].toInt() and 0xFF
        remainingLength += (digit and 127) * multiplier
        pos++
        if ((digit and 128) == 0) {
          foundEnd = true
          break
        }
        multiplier *= 128
        if (multiplier > 128 * 128 * 128) {
          malformed = true
          break
        }
      }
      if (malformed) {
        // Drop corrupt stream safely
        return packets to ByteArray(0)
      }
      if (!foundEnd || bytes.size - pos < remainingLength) break

      val bodyStart = pos
      val bodyEnd = pos + remainingLength
      val parsed = parsePacket(packetType, flags, bytes, bodyStart, bodyEnd)
      if (parsed != null) packets.add(parsed)
      offset = bodyEnd
    }
    val leftover = if (offset < bytes.size) bytes.copyOfRange(offset, bytes.size) else ByteArray(0)
    return packets to leftover
  }

  private fun parsePacket(
    type: Int,
    flags: Int,
    bytes: ByteArray,
    start: Int,
    end: Int,
  ): MqttPacket? = when (type) {
    TYPE_CONNACK -> {
      if (end - start < 2) null
      else MqttPacket.ConnAck(
        sessionPresent = (bytes[start].toInt() and 0x01) != 0,
        returnCode = bytes[start + 1].toInt() and 0xFF,
      )
    }
    TYPE_PUBLISH -> {
      if (end - start < 2) return null
      val topicLen = ((bytes[start].toInt() and 0xFF) shl 8) or (bytes[start + 1].toInt() and 0xFF)
      var cursor = start + 2
      if (cursor + topicLen > end) return null
      val topic = String(bytes, cursor, topicLen, StandardCharsets.UTF_8)
      cursor += topicLen
      val qos = (flags ushr 1) and 0x03
      var packetId = 0
      if (qos > 0) {
        if (cursor + 2 > end) return null
        packetId = ((bytes[cursor].toInt() and 0xFF) shl 8) or (bytes[cursor + 1].toInt() and 0xFF)
        cursor += 2
      }
      val payload = bytes.copyOfRange(cursor, end)
      MqttPacket.Publish(topic = topic, payload = payload, qos = qos, packetId = packetId)
    }
    TYPE_SUBACK -> {
      if (end - start < 2) null
      else {
        val packetId = ((bytes[start].toInt() and 0xFF) shl 8) or (bytes[start + 1].toInt() and 0xFF)
        val codes = (start + 2 until end).map { bytes[it].toInt() and 0xFF }
        MqttPacket.SubAck(packetId, codes)
      }
    }
    TYPE_PUBACK -> {
      if (end - start < 2) null
      else {
        val packetId = ((bytes[start].toInt() and 0xFF) shl 8) or (bytes[start + 1].toInt() and 0xFF)
        MqttPacket.PubAck(packetId)
      }
    }
    TYPE_PINGRESP -> MqttPacket.PingResp
    TYPE_PINGREQ -> MqttPacket.PingReq
    else -> null
  }

  private fun frame(firstByte: Int, body: ByteArray): ByteArray {
    val remLen = encodeRemainingLength(body.size)
    val packet = ByteArray(1 + remLen.size + body.size)
    packet[0] = firstByte.toByte()
    System.arraycopy(remLen, 0, packet, 1, remLen.size)
    System.arraycopy(body, 0, packet, 1 + remLen.size, body.size)
    return packet
  }

  private fun writeUtf8String(out: ByteArrayOutputStream, value: String) {
    val bytes = value.toByteArray(StandardCharsets.UTF_8)
    out.write((bytes.size shr 8) and 0xFF)
    out.write(bytes.size and 0xFF)
    out.write(bytes)
  }
}
