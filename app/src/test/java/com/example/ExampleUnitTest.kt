package com.example

import com.example.navigation.BackNavigationLogic
import com.example.player.YouTubeUrlParser
import com.example.sync.MqttPacket
import com.example.sync.MqttPacketCodec
import com.example.sync.PlaybackSyncController
import com.example.sync.RoomCrypto
import com.example.sync.SyncJson
import com.example.model.ControlPolicy
import com.example.model.SyncEvent
import com.example.model.SyncEventType
import com.example.model.WatchMode
import com.example.update.AppUpdateVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class CineSyncCoreUnitTest {

  // 1. RoomCrypto: PBKDF2 + AES-256-GCM + wrong PIN rejection + AAD room binding + invite parsing
  @Test
  fun roomCrypto_encryptDecryptRoundTrip_andRejectsWrongPinOrTamper() {
    val code = "CS7K9M"
    val pin = "4829"
    val key = RoomCrypto.deriveKey(code, pin)
    val wrongKey = RoomCrypto.deriveKey(code, "9999")
    val payload = """{"t":"CHAT","tx":"Ready for the plot twist? 🔥"}"""

    val env1 = RoomCrypto.encrypt(payload, key, code)
    val env2 = RoomCrypto.encrypt(payload, key, code)
    // Random 12-byte IV ensures identical plaintext produces different ciphertexts
    assertNotEquals(env1, env2)

    assertEquals(payload, RoomCrypto.decrypt(env1, key, code))
    assertEquals(payload, RoomCrypto.decrypt(env2, key, code))

    // Wrong PIN must fail GCM tag verification
    assertNull(RoomCrypto.decrypt(env1, wrongKey, code))
    // Wrong room AAD must fail GCM tag verification
    assertNull(RoomCrypto.decrypt(env1, key, "OTHER1"))
    // Tampered ciphertext must fail GCM tag verification
    val tampered = env1.dropLast(2) + if (env1.endsWith("AA")) "BB" else "AA"
    assertNull(RoomCrypto.decrypt(tampered, key, code))

    // Topic hashing must be deterministic and not leak PIN or plain code
    val topic = RoomCrypto.deriveTopic(code)
    assertTrue(topic.startsWith("cinesync/v1/"))
    assertFalse(topic.contains(code, ignoreCase = true))
    assertFalse(topic.contains(pin))

    // Invite formatting & round-trip parser
    val invite = RoomCrypto.formatInviteMessage(code, pin, "Interstellar", "Local Movie", "192.168.1.42")
    val parsed = RoomCrypto.parseInvite(invite)
    assertNotNull(parsed)
    assertEquals(code, parsed?.first)
    assertEquals(pin, parsed?.second)
    assertEquals("192.168.1.42", parsed?.third)
  }

  @Test
  fun syncJson_encodesAndDecodesSpecialCharacters() {
    val event = SyncEvent(
      type = SyncEventType.CHAT,
      senderId = "u1",
      senderName = "Aisha \"Pro\"",
      isHost = true,
      sentAtMs = 1_750_000_123L,
      positionMs = 95_400L,
      durationMs = 7_200_000L,
      isPlaying = true,
      controlPolicy = ControlPolicy.HOST_ONLY,
      watchMode = WatchMode.LOCAL,
      text = "Line1\nLine2 \\ \"quotes\" 👌",
      messageId = "m42",
    )
    val encoded = SyncJson.encodeEvent(event)
    val decoded = SyncJson.decodeEvent(encoded)
    assertNotNull(decoded)
    assertEquals(event, decoded)
  }

  // 2. PlaybackSyncController: drift deadzone, soft speed-sync, hysteresis, hard seek, clock & scene offset
  @Test
  fun playbackSync_driftZonesAndHysteresis() {
    val ctrl = PlaybackSyncController()

    // < 120ms -> Hold
    assertEquals(
      PlaybackSyncController.DriftDecision.Hold,
      ctrl.evaluateDrift(expectedPosMs = 10_080L, localPosMs = 10_000L),
    )

    // 120ms..1500ms behind -> 1.04x catch-up
    val behind = ctrl.evaluateDrift(expectedPosMs = 10_400L, localPosMs = 10_000L)
    assertTrue(behind is PlaybackSyncController.DriftDecision.SpeedAdjust)
    assertEquals(1.04f, (behind as PlaybackSyncController.DriftDecision.SpeedAdjust).speed, 0.001f)

    // Still at 90ms (above 60ms release threshold) -> keeps speed-syncing
    val hysteresisHold = ctrl.evaluateDrift(expectedPosMs = 10_090L, localPosMs = 10_000L)
    assertTrue(hysteresisHold is PlaybackSyncController.DriftDecision.SpeedAdjust)

    // Drops below 60ms -> smoothly returns to 1.00x
    val release = ctrl.evaluateDrift(expectedPosMs = 10_040L, localPosMs = 10_000L)
    assertTrue(release is PlaybackSyncController.DriftDecision.SpeedAdjust)
    assertEquals(1.00f, (release as PlaybackSyncController.DriftDecision.SpeedAdjust).speed, 0.001f)

    // 120ms..1500ms ahead -> 0.96x slow-down
    val ahead = ctrl.evaluateDrift(expectedPosMs = 10_000L, localPosMs = 10_500L)
    assertTrue(ahead is PlaybackSyncController.DriftDecision.SpeedAdjust)
    assertEquals(0.96f, (ahead as PlaybackSyncController.DriftDecision.SpeedAdjust).speed, 0.001f)

    // > 1500ms -> HardSeek
    val hard = ctrl.evaluateDrift(expectedPosMs = 20_000L, localPosMs = 18_000L)
    assertTrue(hard is PlaybackSyncController.DriftDecision.HardSeek)
    assertEquals(20_000L, (hard as PlaybackSyncController.DriftDecision.HardSeek).targetPosMs)
  }

  @Test
  fun playbackSync_clockOffsetAndSceneOffsetAndDurationDiff() {
    val ctrl = PlaybackSyncController()
    // Remote clock is 500ms ahead of local, RTT = 80ms
    ctrl.recordPong(t0 = 1_000L, tRemote = 1_540L, t1 = 1_080L)
    ctrl.recordPong(t0 = 2_000L, tRemote = 2_540L, t1 = 2_080L)
    ctrl.recordPong(t0 = 3_000L, tRemote = 3_600L, t1 = 3_200L) // jittery spike
    assertEquals(500L, ctrl.clockOffsetMs)
    assertEquals(80L, ctrl.medianRttMs)

    // Clamped ±30.0s in 0.1s steps
    ctrl.setSceneOffsetMs(45_000L)
    assertEquals(30_000L, ctrl.userSceneOffsetMs)
    ctrl.setSceneOffsetMs(-45_000L)
    assertEquals(-30_000L, ctrl.userSceneOffsetMs)
    ctrl.setSceneOffsetMs(2_340L)
    assertEquals(2_300L, ctrl.userSceneOffsetMs)

    val expected = ctrl.expectedLocalPosition(
      hostPosMs = 10_000L,
      hostSentAtMs = 5_000L,
      hostIsPlaying = true,
      localNowMs = 5_500L, // syncedNow = 6_000 -> elapsed 1_000
    )
    assertEquals(13_300L, expected)

    // Duration comparison
    val match = ctrl.compareDurations(7_200_000L, 7_200_400L)
    assertTrue(match.isExactMatch)
    assertTrue(match.summary.contains("Exact Duration Match"))

    val diff = ctrl.compareDurations(7_212_500L, 7_200_000L)
    assertFalse(diff.isExactMatch)
    assertEquals(12_500L, diff.suggestedOffsetMs)
  }

  // 3. Pure-Kotlin MQTT 3.1.1 packet encoder/decoder framing
  @Test
  fun mqttCodec_roundTripsPublishSubscribePingAndPartialStreams() {
    val connect = MqttPacketCodec.encodeConnect("cinesync_test_1", keepAliveSeconds = 15)
    assertEquals(MqttPacketCodec.TYPE_CONNECT shl 4, connect[0].toInt() and 0xF0)

    val sub = MqttPacketCodec.encodeSubscribe(packetId = 7, topicFilter = "cinesync/v1/abc", qos = 0)
    assertEquals((MqttPacketCodec.TYPE_SUBSCRIBE shl 4) or 0x02, sub[0].toInt() and 0xFF)

    val payload = "encrypted-envelope-data-".repeat(20).toByteArray(StandardCharsets.UTF_8)
    val pub = MqttPacketCodec.encodePublish("cinesync/v1/abc", payload, qos = 1, packetId = 42)
    val connAck = byteArrayOf(0x20, 0x02, 0x00, 0x00)
    val pingResp = byteArrayOf(0xD0.toByte(), 0x00)

    val combined = connAck + pub + pingResp
    // Feed in split chunks to test streaming reassembly
    val (firstPass, leftover) = MqttPacketCodec.decodeStream(combined.copyOfRange(0, 10))
    assertEquals(1, firstPass.size)
    assertTrue(firstPass[0] is MqttPacket.ConnAck)
    assertTrue(leftover.isNotEmpty())

    val (secondPass, finalLeftover) = MqttPacketCodec.decodeStream(leftover + combined.copyOfRange(10, combined.size))
    assertTrue(finalLeftover.isEmpty())
    assertEquals(2, secondPass.size)
    val decodedPub = secondPass[0] as MqttPacket.Publish
    assertEquals("cinesync/v1/abc", decodedPub.topic)
    assertEquals(1, decodedPub.qos)
    assertEquals(42, decodedPub.packetId)
    assertTrue(decodedPub.payload.contentEquals(payload))
    assertEquals(MqttPacket.PingResp, secondPass[1])
  }

  // 4. SHA-256 update verifier & BackHandler navigation hierarchy
  @Test
  fun appUpdateVerifier_validatesGitHubHttpsSha256AndCertFingerprint() {
    val helloSha = AppUpdateVerifier.computeSha256("hello".toByteArray(StandardCharsets.UTF_8))
    assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", helloSha)
    assertTrue(AppUpdateVerifier.isSha256Match(helloSha, helloSha.uppercase()))
    assertFalse(AppUpdateVerifier.isSha256Match(helloSha, "0".repeat(64)))

    val certA = "AA:BB:CC:DD:" + "11:".repeat(27) + "22"
    val certANorm = certA.replace(":", "").lowercase()
    assertTrue(AppUpdateVerifier.isCertificateFingerprintMatch(certA, certANorm))
    assertFalse(AppUpdateVerifier.isCertificateFingerprintMatch(certA, "ff".repeat(32)))

    assertTrue(AppUpdateVerifier.isValidGitHubReleaseUrl("https://github.com/user/CineSync/releases/download/latest/CineSync.apk"))
    assertFalse(AppUpdateVerifier.isValidGitHubReleaseUrl("http://github.com/user/CineSync/releases/download/latest/CineSync.apk"))
    assertFalse(AppUpdateVerifier.isValidGitHubReleaseUrl("https://evil.example.com/CineSync.apk"))
    assertFalse(AppUpdateVerifier.isValidGitHubReleaseUrl("https://github.com/user/../evil/CineSync.apk"))

    val json = """{"versionCode":12,"versionName":"1.0.12","apkUrl":"https://github.com/user/CineSync/releases/download/latest/CineSync.apk","sha256":"$helloSha","notes":"Fix"}"""
    val manifest = AppUpdateVerifier.parseVersionJson(json)
    assertNotNull(manifest)
    assertEquals(12, manifest?.versionCode)
    assertTrue(AppUpdateVerifier.isNewerVersion(11, manifest!!.versionCode))
    assertFalse(AppUpdateVerifier.isNewerVersion(12, manifest.versionCode))
  }

  @Test
  fun backNavigationLogic_enforcesFullHierarchy() {
    assertEquals(
      BackNavigationLogic.BackAction.DismissLeaveConfirm,
      BackNavigationLogic.resolveBack(true, true, true, false, 0L, 1000L),
    )
    assertEquals(
      BackNavigationLogic.BackAction.CloseTopOverlay,
      BackNavigationLogic.resolveBack(true, false, true, false, 0L, 1000L),
    )
    assertEquals(
      BackNavigationLogic.BackAction.PromptLeaveRoom,
      BackNavigationLogic.resolveBack(false, false, true, false, 0L, 1000L),
    )
    assertEquals(
      BackNavigationLogic.BackAction.LeaveSoloPlayer,
      BackNavigationLogic.resolveBack(false, false, true, true, 0L, 1000L),
    )
    assertEquals(
      BackNavigationLogic.BackAction.ShowExitToast(5000L),
      BackNavigationLogic.resolveBack(false, false, false, false, 0L, 5000L),
    )
    assertEquals(
      BackNavigationLogic.BackAction.ExitApp,
      BackNavigationLogic.resolveBack(false, false, false, false, 5000L, 6500L),
    )
  }

  @Test
  fun youtubeUrlParser_extractsIdsCleanly() {
    assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
    assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=42"))
    assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://youtube.com/shorts/dQw4w9WgXcQ"))
    assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("dQw4w9WgXcQ"))
    assertNull(YouTubeUrlParser.extractVideoId("https://example.com/movie.mp4"))
  }
}
