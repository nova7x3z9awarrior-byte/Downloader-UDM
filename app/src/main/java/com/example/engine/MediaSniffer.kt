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
  val isImage: Boolean = false,
  val isStream: Boolean = false,
  val serverIdentity: String = "",
  val detectedAt: Long = System.currentTimeMillis()
)

/**
 * Separates genuine downloadable video/audio/HLS/DASH/image media from ads,
 * tracking pixels, CSS, JS, fonts, and decorative page assets.
 */
object MediaSniffer {

  private val VIDEO_EXTENSIONS = setOf("mp4", "webm", "mkv", "mov", "m4v", "ts")
  private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
  private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "avif")
  private val STREAM_EXTENSIONS = setOf("m3u8", "mpd")

  private val IGNORED_EXTENSIONS = setOf(
    "js", "css", "woff", "woff2", "ttf", "otf", "eot",
    "svg", "ico", "json", "xml", "html", "htm", "vtt", "srt"
  )

  private val AD_NOISE_PATTERNS = listOf(
    "doubleclick", "googlesyndication", "analytics", "beacon",
    "pixel", "telemetry", "impression", "adservice", "vast", "vpaid", "prebid",
    "1x1", "spacer", "favicon"
  )

  const val SMALL_VIDEO_AUDIO_THRESHOLD_BYTES = 1_048_576L // 1 MB
  const val SMALL_IMAGE_THRESHOLD_BYTES = 51_200L // 50 KB

  fun isSmallMediaItem(item: DetectedMediaItem): Boolean {
    if (item.isStream) return false
    if (item.sizeBytes <= 0L) return false
    return if (item.isImage) {
      item.sizeBytes < SMALL_IMAGE_THRESHOLD_BYTES
    } else {
      item.sizeBytes < SMALL_VIDEO_AUDIO_THRESHOLD_BYTES
    }
  }

  fun classifyMediaCandidate(
    url: String,
    mimeType: String? = null,
    contentLength: Long = -1L,
    pageTitle: String = "",
    referer: String = "",
    userAgent: String = "",
    serverIdentity: String = ""
  ): DetectedMediaItem? {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
    val lowerUrl = url.lowercase(Locale.US)
    if (AD_NOISE_PATTERNS.any { lowerUrl.contains(it) }) return null

    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val path = uri.path.orEmpty().lowercase(Locale.US)
    val ext = path.substringAfterLast('.', "").substringBefore('?').substringBefore('#')
    val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()

    if (ext in IGNORED_EXTENSIONS &&
      !cleanMime.startsWith("video/") &&
      !cleanMime.startsWith("audio/") &&
      !(cleanMime.startsWith("image/") && !cleanMime.contains("svg") && !cleanMime.contains("icon"))
    ) {
      return null
    }
    if (cleanMime.startsWith("text/") || cleanMime.contains("javascript") || cleanMime.contains("font") || cleanMime.contains("svg")) {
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
    val isImage =
      !isStream && !isVideo && !isAudio &&
        (ext in IMAGE_EXTENSIONS || (cleanMime.startsWith("image/") && !cleanMime.contains("svg") && !cleanMime.contains("icon")))

    if (!isStream && !isVideo && !isAudio && !isImage) return null

    // Drop tiny beacons / tracking pixels unconditionally
    if (isImage && contentLength in 1L..2048L) return null
    // Drop tiny non-stream media segments (< 48 KB) that are UI sound effects or tracker stubs
    if ((isVideo || isAudio) && !isStream && contentLength in 1L..49152L) return null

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
        isImage -> ext.uppercase(Locale.US).ifBlank { "IMAGE" }
        else -> ext.uppercase(Locale.US).ifBlank { "VIDEO" }
      }

    val inferredName =
      FormatUtils.guessFileName(url, mimeType = cleanMime).let { guessed ->
        if (pageTitle.isNotBlank() && guessed.startsWith("download_")) {
          val suffix =
            when {
              ext.isNotBlank() -> ".$ext"
              isAudio -> ".mp3"
              isImage -> ".jpg"
              else -> ".mp4"
            }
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
            isImage -> "image/${if (ext == "jpg") "jpeg" else ext.ifBlank { "jpeg" }}"
            else -> "video/${ext.ifBlank { "mp4" }}"
          }
        },
      extension = ext.ifBlank { if (isAudio) "mp3" else if (isImage) "jpg" else "mp4" },
      sizeBytes = contentLength,
      qualityHint = quality,
      referer = referer,
      userAgent = userAgent,
      isAudio = isAudio,
      isImage = isImage,
      isStream = isStream,
      serverIdentity = serverIdentity
    )
  }
}
