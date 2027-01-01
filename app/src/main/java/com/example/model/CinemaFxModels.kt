package com.example.model

import androidx.compose.runtime.Immutable

/**
 * Six synced, non-emoji full-screen cinematic FX overlays.
 * Optimized for 4GB RAM / 64GB storage phones (pure vector/layer rendering, zero video/GIF assets).
 */
enum class CinemaFxType(
  val displayLabel: String,
  val shortSubtitle: String,
  val durationMs: Long,
) {
  HORROR_FACE("Horror Face", "5s • Spectral face", 5000L),
  SCREEN_CRACK("Screen Crack", "6s • Shattered glass", 6000L),
  ROMANTIC("Romantic", "4s • Rose bokeh glow", 4000L),
  SAD_RAIN("Sad / Rain", "5s • Rain on glass", 5000L),
  FUNNY_POP("Funny / Pop", "3.5s • Confetti burst", 3500L),
  SHOCK_ACTION("Shock / Action", "3s • Flash & speed lines", 3000L);

  companion object {
    fun fromWire(raw: String?): CinemaFxType? {
      if (raw.isNullOrBlank()) return null
      val clean = raw.trim().uppercase()
      return entries.firstOrNull { it.name == clean }
    }
  }
}

@Immutable
data class ActiveCinemaFx(
  val fxId: String,
  val fxType: CinemaFxType,
  val durationMs: Long,
  val senderId: String,
  val sentAtMs: Long,
  val executeAtMs: Long,
)

/**
 * Pure-JVM protocol codec & constants for `CINEMA_FX` MQTT packets.
 * Always published with `retained = false` via SyncTransportEngine.
 */
object CinemaFxProtocol {
  const val EVENT_TYPE_WIRE = "CINEMA_FX"
  const val COOLDOWN_MS = 7_000L
  const val SYNC_LEAD_MS = 120L
  const val MAX_STALE_MS = 12_000L

  fun buildLocalFx(
    fxId: String,
    fxType: CinemaFxType,
    senderId: String,
    nowMs: Long,
  ): ActiveCinemaFx = ActiveCinemaFx(
    fxId = fxId,
    fxType = fxType,
    durationMs = fxType.durationMs,
    senderId = senderId,
    sentAtMs = nowMs,
    executeAtMs = nowMs + SYNC_LEAD_MS,
  )

  fun toSyncEvent(
    fx: ActiveCinemaFx,
    senderName: String,
    isHost: Boolean,
  ): SyncEvent = SyncEvent(
    type = SyncEventType.CINEMA_FX,
    senderId = fx.senderId,
    senderName = senderName,
    isHost = isHost,
    sentAtMs = fx.sentAtMs,
    durationMs = fx.durationMs,
    messageId = fx.fxId,
    executeAtMs = fx.executeAtMs,
    effectName = fx.fxType.name,
  )

  fun fromSyncEvent(event: SyncEvent): ActiveCinemaFx? {
    if (event.type != SyncEventType.CINEMA_FX) return null
    val fxType = CinemaFxType.fromWire(event.effectName) ?: return null
    val safeDuration = if (event.durationMs in 500L..10_000L) event.durationMs else fxType.durationMs
    val fxId = event.messageId.ifBlank { "${event.senderId}_${event.sentAtMs}_${fxType.name}" }
    val executeAt = if (event.executeAtMs > 0L) event.executeAtMs else event.sentAtMs
    return ActiveCinemaFx(
      fxId = fxId,
      fxType = fxType,
      durationMs = safeDuration,
      senderId = event.senderId,
      sentAtMs = event.sentAtMs,
      executeAtMs = executeAt,
    )
  }

  fun isStale(fx: ActiveCinemaFx, nowMs: Long): Boolean {
    if (fx.sentAtMs <= 0L) return false
    return (nowMs - fx.sentAtMs) > MAX_STALE_MS
  }
}

/**
 * Pure-JVM anti-spam guard: 1 active FX at a time + 7s cooldown between triggers.
 */
class CinemaFxCooldownGuard(
  private val cooldownMs: Long = CinemaFxProtocol.COOLDOWN_MS,
) {
  private var lastTriggeredAtMs: Long = -cooldownMs

  fun canTrigger(nowMs: Long, isFxActive: Boolean): Boolean {
    if (isFxActive) return false
    return (nowMs - lastTriggeredAtMs) >= cooldownMs
  }

  fun remainingCooldownMs(nowMs: Long): Long {
    val elapsed = nowMs - lastTriggeredAtMs
    return (cooldownMs - elapsed).coerceAtLeast(0L)
  }

  fun markTriggered(nowMs: Long) {
    lastTriggeredAtMs = nowMs
  }

  fun cooldownUntilMs(): Long = (lastTriggeredAtMs + cooldownMs).coerceAtLeast(0L)

  fun reset() {
    lastTriggeredAtMs = -cooldownMs
  }
}
