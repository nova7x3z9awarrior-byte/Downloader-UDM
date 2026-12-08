package com.example.engine

import android.util.Xml
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

data class StreamVariant(
  val id: String,
  val label: String,
  val resolution: String,
  val bandwidthBps: Long,
  val url: String,
  val mimeType: String,
  val isAudioOnly: Boolean = false
)

data class HlsSegment(
  val url: String,
  val durationSec: Double,
  val keyUrl: String? = null,
  val ivBytes: ByteArray? = null,
  val sequenceIndex: Int
)

/**
 * Real HLS (.m3u8) & DASH (.mpd) parser and AES-128 segment downloader.
 */
class HlsDashEngine(private val client: OkHttpClient) {

  fun isHls(url: String, mimeType: String = ""): Boolean {
    val clean = url.substringBefore('?').lowercase()
    return clean.endsWith(".m3u8") ||
      mimeType.contains("mpegurl", ignoreCase = true) ||
      mimeType.contains("vnd.apple.mpegurl", ignoreCase = true)
  }

  fun isDash(url: String, mimeType: String = ""): Boolean {
    val clean = url.substringBefore('?').lowercase()
    return clean.endsWith(".mpd") || mimeType.contains("dash+xml", ignoreCase = true)
  }

  fun inspectHlsVariants(
    masterUrl: String,
    headers: Map<String, String> = emptyMap()
  ): List<StreamVariant> {
    val text = fetchText(masterUrl, headers) ?: return emptyList()
    val lines = text.lines().map { it.trim() }
    val variants = mutableListOf<StreamVariant>()

    var pendingBandwidth = 0L
    var pendingResolution = ""
    for (i in lines.indices) {
      val line = lines[i]
      if (line.startsWith("#EXT-X-STREAM-INF:")) {
        pendingBandwidth =
          Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        pendingResolution =
          Regex("RESOLUTION=(\\d+x\\d+)").find(line)?.groupValues?.getOrNull(1) ?: ""
      } else if (line.isNotBlank() && !line.startsWith("#") && pendingBandwidth >= 0L &&
          lines.getOrNull(i - 1)?.startsWith("#EXT-X-STREAM-INF:") == true) {
        val resolved = resolveUrl(masterUrl, line)
        val height = pendingResolution.substringAfter('x', "").takeIf { it.isNotBlank() }
        val label =
          when {
            height != null -> "${height}p (${pendingBandwidth / 1000} kbps)"
            pendingBandwidth > 0 -> "${pendingBandwidth / 1000} kbps"
            else -> "HLS Stream"
          }
        variants.add(
          StreamVariant(
            id = resolved,
            label = label,
            resolution = pendingResolution,
            bandwidthBps = pendingBandwidth,
            url = resolved,
            mimeType = "application/x-mpegURL"
          )
        )
        pendingBandwidth = 0L
        pendingResolution = ""
      }
    }

    if (variants.isEmpty() && text.contains("#EXTINF:")) {
      variants.add(
        StreamVariant(
          id = masterUrl,
          label = "Default HLS Stream",
          resolution = "Auto",
          bandwidthBps = 0L,
          url = masterUrl,
          mimeType = "application/x-mpegURL"
        )
      )
    }
    return variants.sortedByDescending { it.bandwidthBps }
  }

  fun parseHlsSegments(
    playlistUrl: String,
    headers: Map<String, String> = emptyMap()
  ): List<HlsSegment> {
    val text = fetchText(playlistUrl, headers) ?: return emptyList()
    val lines = text.lines().map { it.trim() }
    val segments = mutableListOf<HlsSegment>()

    var currentKeyUrl: String? = null
    var currentIv: ByteArray? = null
    var mediaSequence = 0
    var pendingDuration = 0.0

    for (line in lines) {
      when {
        line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
          mediaSequence = line.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        line.startsWith("#EXT-X-KEY:") -> {
          val method = Regex("METHOD=([^,]+)").find(line)?.groupValues?.getOrNull(1)
          if (method.equals("AES-128", ignoreCase = true)) {
            val rawUri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
            currentKeyUrl = rawUri?.let { resolveUrl(playlistUrl, it) }
            val ivHex = Regex("IV=0x([0-9a-fA-F]+)").find(line)?.groupValues?.getOrNull(1)
            currentIv = ivHex?.let { hexToBytes(it.padStart(32, '0')) }
          } else if (method.equals("NONE", ignoreCase = true)) {
            currentKeyUrl = null
            currentIv = null
          }
        }
        line.startsWith("#EXTINF:") -> {
          pendingDuration = line.substringAfter(':').substringBefore(',').toDoubleOrNull() ?: 0.0
        }
        line.isNotBlank() && !line.startsWith("#") -> {
          val segIdx = mediaSequence + segments.size
          val effectiveIv =
            currentIv ?: if (currentKeyUrl != null) sequenceToIv(segIdx) else null
          segments.add(
            HlsSegment(
              url = resolveUrl(playlistUrl, line),
              durationSec = pendingDuration,
              keyUrl = currentKeyUrl,
              ivBytes = effectiveIv,
              sequenceIndex = segIdx
            )
          )
          pendingDuration = 0.0
        }
      }
    }
    return segments
  }

  fun inspectDashVariants(
    mpdUrl: String,
    headers: Map<String, String> = emptyMap()
  ): List<StreamVariant> {
    val xmlText = fetchText(mpdUrl, headers) ?: return emptyList()
    val variants = mutableListOf<StreamVariant>()
    runCatching {
      val parser = Xml.newPullParser()
      parser.setInput(xmlText.reader())
      var event = parser.eventType
      var currentMime = ""
      var currentRepId = ""
      var currentBandwidth = 0L
      var currentWidth = ""
      var currentHeight = ""
      var baseUrl = ""

      while (event != XmlPullParser.END_DOCUMENT) {
        when (event) {
          XmlPullParser.START_TAG -> {
            when (parser.name) {
              "AdaptationSet" -> {
                currentMime = parser.getAttributeValue(null, "mimeType") ?: ""
              }
              "Representation" -> {
                currentRepId = parser.getAttributeValue(null, "id") ?: "${variants.size}"
                currentBandwidth =
                  parser.getAttributeValue(null, "bandwidth")?.toLongOrNull() ?: 0L
                currentWidth = parser.getAttributeValue(null, "width") ?: ""
                currentHeight = parser.getAttributeValue(null, "height") ?: ""
                val repMime = parser.getAttributeValue(null, "mimeType")
                if (!repMime.isNullOrBlank()) currentMime = repMime
                baseUrl = ""
              }
              "BaseURL" -> {
                baseUrl = parser.nextText().trim()
              }
            }
          }
          XmlPullParser.END_TAG -> {
            if (parser.name == "Representation" && currentRepId.isNotBlank()) {
              val resolved =
                if (baseUrl.isNotBlank()) resolveUrl(mpdUrl, baseUrl) else mpdUrl
              val isAudio = currentMime.startsWith("audio/")
              val res =
                if (currentWidth.isNotBlank() && currentHeight.isNotBlank()) {
                  "${currentWidth}x${currentHeight}"
                } else ""
              val label =
                when {
                  isAudio -> "Audio (${currentBandwidth / 1000} kbps)"
                  currentHeight.isNotBlank() -> "${currentHeight}p DASH (${currentBandwidth / 1000} kbps)"
                  else -> "DASH (${currentBandwidth / 1000} kbps)"
                }
              variants.add(
                StreamVariant(
                  id = currentRepId,
                  label = label,
                  resolution = res,
                  bandwidthBps = currentBandwidth,
                  url = resolved,
                  mimeType = currentMime.ifBlank { "application/dash+xml" },
                  isAudioOnly = isAudio
                )
              )
              currentRepId = ""
            }
          }
        }
        event = parser.next()
      }
    }
    return variants.sortedByDescending { it.bandwidthBps }
  }

  suspend fun downloadHlsToFile(
    playlistUrl: String,
    outputFile: File,
    headers: Map<String, String>,
    isCancelled: () -> Boolean,
    onProgress: (downloadedBytes: Long, completedSegments: Int, totalSegments: Int, speedBps: Long) -> Unit
  ): Boolean {
    val variants = inspectHlsVariants(playlistUrl, headers)
    val targetUrl = variants.firstOrNull()?.url ?: playlistUrl
    val segments = parseHlsSegments(targetUrl, headers)
    if (segments.isEmpty()) return false

    val keyCache = mutableMapOf<String, ByteArray>()
    val startNs = System.nanoTime()
    var totalWritten = 0L

    outputFile.parentFile?.mkdirs()
    FileOutputStream(outputFile, false).use { out ->
      segments.forEachIndexed { idx, seg ->
        if (isCancelled()) return false
        val raw = fetchBytes(seg.url, headers) ?: return false
        val plain =
          if (seg.keyUrl != null && seg.ivBytes != null) {
            val keyBytes =
              keyCache.getOrPut(seg.keyUrl) {
                fetchBytes(seg.keyUrl, headers) ?: return false
              }
            decryptAes128Cbc(raw, keyBytes, seg.ivBytes)
          } else {
            raw
          }
        out.write(plain)
        totalWritten += plain.size
        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
        onProgress(totalWritten, idx + 1, segments.size, (totalWritten / elapsedSec).toLong())
      }
      out.flush()
    }
    return true
  }

  private fun decryptAes128Cbc(cipherBytes: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
    return cipher.doFinal(cipherBytes)
  }

  private fun fetchText(url: String, headers: Map<String, String>): String? =
    runCatching {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
          if (!resp.isSuccessful) null else resp.body?.string()
        }
      }
      .getOrNull()

  private fun fetchBytes(url: String, headers: Map<String, String>): ByteArray? =
    runCatching {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
          if (!resp.isSuccessful) null else resp.body?.bytes()
        }
      }
      .getOrNull()

  private fun resolveUrl(base: String, relative: String): String =
    runCatching { URI(base).resolve(relative).toString() }.getOrDefault(relative)

  private fun hexToBytes(hex: String): ByteArray {
    val clean = hex.lowercase().replace("0x", "")
    val out = ByteArray(clean.length / 2)
    for (i in out.indices) {
      out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    return out
  }

  private fun sequenceToIv(seq: Int): ByteArray {
    val iv = ByteArray(16)
    iv[12] = ((seq ushr 24) and 0xFF).toByte()
    iv[13] = ((seq ushr 16) and 0xFF).toByte()
    iv[14] = ((seq ushr 8) and 0xFF).toByte()
    iv[15] = (seq and 0xFF).toByte()
    return iv
  }
}
