package com.example.cinema

/**
 * Pure-Kotlin Universal YouTube Extractor & Embed Error Mapper.
 * Supports watch?v=, youtu.be/, shorts/, live/, embed/, m.youtube.com,
 * pasted share text containing a URL, and bare 11-character video IDs.
 */
object SmartMediaBrain {

  data class YouTubeErrorInfo(
    val code: Int,
    val title: String,
    val message: String,
    val isBlockedEmbed: Boolean,
  )

  private val BARE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
  private val PATTERNS = listOf(
    Regex("""(?:https?://)?(?:www\.|m\.|music\.)?youtube\.com/watch\?(?:[^#\s]*&)?v=([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""[?&]v=([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""(?:https?://)?youtu\.be/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/shorts/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/live/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""(?:https?://)?(?:www\.|m\.)?youtube(?:-nocookie)?\.com/embed/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
    Regex("""(?:https?://)?(?:www\.|m\.)?youtube\.com/v/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE),
  )

  fun extractYouTubeVideoId(raw: String): String? {
    val input = raw.trim()
    if (input.isEmpty()) return null
    if (BARE_ID_REGEX.matches(input)) return input

    for (pattern in PATTERNS) {
      val match = pattern.find(input)
      if (match != null) return match.groupValues[1]
    }
    return null
  }

  fun isSafeHttpUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > 512) return false
    if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) return false
    return trimmed.startsWith("https://", ignoreCase = true) ||
      trimmed.startsWith("http://", ignoreCase = true)
  }

  fun mapYouTubeError(code: Int): YouTubeErrorInfo = when (code) {
    101, 150 -> YouTubeErrorInfo(
      code = code,
      title = "Uploader blocked external playback",
      message = "The video owner disabled embedded playback in other apps. Pick another YouTube video or paste a direct link.",
      isBlockedEmbed = true,
    )
    100 -> YouTubeErrorInfo(
      code = code,
      title = "Video unavailable",
      message = "This video was removed or marked private by the uploader.",
      isBlockedEmbed = true,
    )
    2 -> YouTubeErrorInfo(
      code = code,
      title = "Invalid YouTube link",
      message = "Could not recognize that video ID. Try pasting the full share link.",
      isBlockedEmbed = true,
    )
    5 -> YouTubeErrorInfo(
      code = code,
      title = "Player error",
      message = "This video failed to play in the embedded player. Tap Change Video to pick another.",
      isBlockedEmbed = true,
    )
    152, 153 -> YouTubeErrorInfo(
      code = code,
      title = "YouTube embed blocked ($code)",
      message = "YouTube rejected embedded playback for this video even after retrying. Pick another link or open it directly.",
      isBlockedEmbed = true,
    )
    else -> YouTubeErrorInfo(
      code = code,
      title = "YouTube playback error ($code)",
      message = "Could not load this video right now. Try another link.",
      isBlockedEmbed = false,
    )
  }
}
