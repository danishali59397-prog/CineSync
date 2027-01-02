package com.example.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.example.model.SubtitleConfig
import com.example.model.TrackItem
import com.example.model.WatchMode

/**
 * Low-RAM 4GB / 64GB optimized ExoPlayer factory:
 * - Strict 24 MB buffer cap so heavy 1080p/4K movies never trigger OOM kills.
 * - Hardware decoder priority with safe software fallback.
 * - Automatic AudioFocus handling delegated cleanly to our ViewModel listener.
 */
object CineSyncExoFactory {
  private const val TAG = "CineSyncExoFactory"
  private const val MAX_BUFFER_BYTES = 24 * 1024 * 1024

  @OptIn(UnstableApi::class)
  fun create(
    context: Context,
    slowNetAntiBuffer: Boolean = false,
    useLanDataSource: Boolean = false,
    streamHeaders: Map<String, String> = emptyMap(),
    userAgent: String = "",
  ): ExoPlayer {
    val playbackMs = if (slowNetAntiBuffer) 4_000 else 1_200
    val rebufferMs = if (slowNetAntiBuffer) 6_500 else 2_500
    val minBufferMs = if (slowNetAntiBuffer) 16_000 else 12_000

    val loadControl = DefaultLoadControl.Builder()
      .setTargetBufferBytes(MAX_BUFFER_BYTES)
      .setPrioritizeTimeOverSizeThresholds(false)
      .setBackBuffer(5_000, /* retainBackBufferFromKeyframe = */ false)
      .setBufferDurationsMs(
        /* minBufferMs = */ minBufferMs,
        /* maxBufferMs = */ 28_000,
        /* bufferForPlaybackMs = */ playbackMs,
        /* bufferForPlaybackAfterRebufferMs = */ rebufferMs,
      )
      .build()

    val renderersFactory = DefaultRenderersFactory(context)
      .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
      .setEnableDecoderFallback(true)

    val trackSelector = DefaultTrackSelector(context).apply {
      setParameters(
        buildUponParameters()
          .setAllowVideoMixedMimeTypeAdaptiveness(true)
          .setAllowAudioMixedMimeTypeAdaptiveness(true),
      )
    }

    val audioAttributes = AudioAttributes.Builder()
      .setUsage(C.USAGE_MEDIA)
      .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
      .build()

    val builder = ExoPlayer.Builder(context, renderersFactory)
      .setTrackSelector(trackSelector)
      .setLoadControl(loadControl)
      .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ false)

    if (useLanDataSource) {
      builder.setMediaSourceFactory(
        DefaultMediaSourceFactory(
          com.example.stream.LanMovieDataSource.Factory(),
        ),
      )
    } else if (streamHeaders.isNotEmpty() || userAgent.isNotBlank()) {
      val cleanHeaders = streamHeaders.filterValues { it.isNotBlank() }
      val httpFactory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(10_000)
      val ua = userAgent.ifBlank { cleanHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value.orEmpty() }
      if (ua.isNotBlank()) {
        httpFactory.setUserAgent(ua)
      }
      val nonUaHeaders = cleanHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
      if (nonUaHeaders.isNotEmpty()) {
        httpFactory.setDefaultRequestProperties(nonUaHeaders)
      }
      builder.setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
    }

    return builder
      .build()
      .apply {
        playWhenReady = false
        repeatMode = Player.REPEAT_MODE_OFF
      }
  }

  fun buildMediaItem(
    watchMode: WatchMode,
    mediaRef: String,
    subtitleConfig: SubtitleConfig,
  ): MediaItem? {
    if (mediaRef.isBlank()) return null
    val uri = runCatching { Uri.parse(mediaRef) }.getOrNull() ?: return null
    val builder = MediaItem.Builder().setUri(uri)

    if (watchMode == WatchMode.DIRECT_URL) {
      val lower = mediaRef.lowercase()
      if (lower.contains(".m3u8")) {
        builder.setMimeType(MimeTypes.APPLICATION_M3U8)
      }
    }

    if (subtitleConfig.externalUri.isNotBlank()) {
      val subUri = runCatching { Uri.parse(subtitleConfig.externalUri) }.getOrNull()
      if (subUri != null) {
        val nameLower = subtitleConfig.externalName.lowercase()
        val mime = when {
          nameLower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
          nameLower.endsWith(".ass") || nameLower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
          else -> MimeTypes.APPLICATION_SUBRIP
        }
        val sub = MediaItem.SubtitleConfiguration.Builder(subUri)
          .setMimeType(mime)
          .setLanguage("und")
          .setLabel(subtitleConfig.externalName.ifBlank { "External Subtitle" })
          .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
          .build()
        builder.setSubtitleConfigurations(listOf(sub))
      }
    }

    return builder.build()
  }

  fun extractTracks(tracks: Tracks, trackType: Int): List<TrackItem> {
    val result = ArrayList<TrackItem>()
    tracks.groups.forEachIndexed { groupIdx, group ->
      if (group.type != trackType) return@forEachIndexed
      for (trackIdx in 0 until group.length) {
        val fmt = group.getTrackFormat(trackIdx)
        val lang = fmt.language?.uppercase()?.takeIf { it.isNotBlank() } ?: "UND"
        val label = buildString {
          if (!fmt.label.isNullOrBlank()) {
            append(fmt.label)
          } else {
            append(languageDisplayName(fmt.language))
          }
          if (trackType == C.TRACK_TYPE_AUDIO && fmt.channelCount > 0) {
            append(" • ").append(fmt.channelCount).append("ch")
          }
          if (trackType == C.TRACK_TYPE_TEXT && !fmt.sampleMimeType.isNullOrBlank()) {
            val shortMime = when (fmt.sampleMimeType) {
              MimeTypes.APPLICATION_SUBRIP -> "SRT"
              MimeTypes.TEXT_VTT -> "VTT"
              MimeTypes.TEXT_SSA -> "ASS"
              else -> ""
            }
            if (shortMime.isNotEmpty()) append(" • ").append(shortMime)
          }
        }.ifBlank { "Track ${result.size + 1}" }

        result.add(
          TrackItem(
            id = "${groupIdx}_$trackIdx",
            groupIndex = groupIdx,
            trackIndex = trackIdx,
            label = label,
            language = lang,
            isSelected = group.isTrackSelected(trackIdx),
          ),
        )
      }
    }
    return result
  }

  fun selectTrack(player: ExoPlayer, trackType: Int, item: TrackItem) {
    val group = player.currentTracks.groups.getOrNull(item.groupIndex) ?: return
    val params = player.trackSelectionParameters
      .buildUpon()
      .setTrackTypeDisabled(trackType, false)
      .clearOverridesOfType(trackType)
      .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(item.trackIndex)))
      .build()
    player.trackSelectionParameters = params
  }

  fun setSubtitlesEnabled(player: ExoPlayer, enabled: Boolean) {
    player.trackSelectionParameters = player.trackSelectionParameters
      .buildUpon()
      .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
      .build()
    Log.d(TAG, "Subtitles enabled=$enabled")
  }

  private fun languageDisplayName(code: String?): String = when (code?.lowercase()) {
    "hi", "hin" -> "Hindi"
    "en", "eng" -> "English"
    "ta", "tam" -> "Tamil"
    "te", "tel" -> "Telugu"
    "ml", "mal" -> "Malayalam"
    "bn", "ben" -> "Bengali"
    "ja", "jpn" -> "Japanese"
    "ko", "kor" -> "Korean"
    "es", "spa" -> "Spanish"
    "fr", "fra", "fre" -> "French"
    "de", "deu", "ger" -> "German"
    null, "", "und" -> "Original"
    else -> code.uppercase()
  }
}
