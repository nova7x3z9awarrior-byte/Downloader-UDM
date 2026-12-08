package com.example.engine

import java.net.URI
import java.util.Locale

data class DetectedMediaItem(
  val url: String,
  val title: String,
  val mimeType: String,
  val extension: String,
  val sizeBytes: Long = -1L,
  val qualityHint: String = "",
  val referer: String = "",
  val userAgent: String = "",
  val isAudio: Boolean = false,
  val isStream: Boolean = false,
  val detectedAt: Long = System.currentTimeMillis()
)

/**
 * Separates genuine downloadable video/audio/HLS/DASH streams from ads,
 * tracking pixels, CSS, JS, fonts, and decorative page assets.
 */
object MediaSniffer {

  private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "ts")
  private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
  private val STREAM_EXTENSIONS = setOf("m3u8", "mpd")

  private val IGNORED_EXTENSIONS = setOf(
    "js", "css", "woff", "woff2", "ttf", "otf", "eot",
    "png", "jpg", "jpeg", "gif", "webp", "svg", "ico",
    "json", "xml", "html", "htm", "vtt", "srt"
  )

  private val AD_NOISE_PATTERNS = listOf(
    "doubleclick", "googlesyndication", "analytics", "beacon",
    "pixel", "telemetry", "impression", "adservice", "vast", "vpaid", "prebid"
  )

  fun classifyMediaCandidate(
    url: String,
    mimeType: String? = null,
    contentLength: Long = -1L,
    pageTitle: String = "",
    referer: String = "",
    userAgent: String = ""
  ): DetectedMediaItem? {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
    val lowerUrl = url.lowercase(Locale.US)
    if (AD_NOISE_PATTERNS.any { lowerUrl.contains(it) }) return null

    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val path = uri.path.orEmpty().lowercase(Locale.US)
    val ext = path.substringAfterLast('.', "").substringBefore('?').substringBefore('#')
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()

    if (ext in IGNORED_EXTENSIONS && !cleanMime.startsWith("video/") && !cleanMime.startsWith("audio/")) {
      return null
    }
    if (cleanMime.startsWith("image/") || cleanMime.startsWith("text/") || cleanMime.contains("javascript") || cleanMime.contains("font")) {
      return null
    }
    // Filter tiny non-stream media segments (< 48 KB) that are usually UI sound effects or tracker stubs
    if (contentLength in 1L..49152L && ext !in STREAM_EXTENSIONS) {
      return null
    }

    val isStream =
      ext in STREAM_EXTENSIONS ||
        cleanMime.contains("mpegurl") ||
        cleanMime.contains("dash+xml")
    val isVideo =
      ext in VIDEO_EXTENSIONS || cleanMime.startsWith("video/")
    val isAudio =
      ext in AUDIO_EXTENSIONS || cleanMime.startsWith("audio/")

    if (!isStream && !isVideo && !isAudio) return null

    val quality =
      when {
        lowerUrl.contains("2160") || lowerUrl.contains("4k") -> "2160p"
        lowerUrl.contains("1440") -> "1440p"
        lowerUrl.contains("1080") -> "1080p"
        lowerUrl.contains("720") -> "720p"
        lowerUrl.contains("480") -> "480p"
        lowerUrl.contains("360") -> "360p"
        ext == "m3u8" -> "HLS"
        ext == "mpd" -> "DASH"
        isAudio -> ext.uppercase(Locale.US).ifBlank { "AUDIO" }
        else -> ext.uppercase(Locale.US).ifBlank { "VIDEO" }
      }

    val inferredName =
      FormatUtils.guessFileName(url, mimeType = cleanMime).let { guessed ->
        if (pageTitle.isNotBlank() && guessed.startsWith("download_")) {
          val suffix = if (ext.isNotBlank()) ".$ext" else ".mp4"
          FormatUtils.sanitizeFileName(pageTitle.take(60)) + suffix
        } else {
          guessed
        }
      }

    return DetectedMediaItem(
      url = url,
      title = inferredName,
      mimeType =
        cleanMime.ifBlank {
          when {
            ext == "m3u8" -> "application/x-mpegURL"
            ext == "mpd" -> "application/dash+xml"
            isAudio -> "audio/${ext.ifBlank { "mpeg" }}"
            else -> "video/${ext.ifBlank { "mp4" }}"
          }
        },
      extension = ext.ifBlank { if (isAudio) "mp3" else "mp4" },
      sizeBytes = contentLength,
      qualityHint = quality,
      referer = referer,
      userAgent = userAgent,
      isAudio = isAudio,
      isStream = isStream
    )
  }
}
