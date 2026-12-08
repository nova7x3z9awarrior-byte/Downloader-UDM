package com.example

import com.example.engine.FormatUtils
import com.example.engine.MediaSniffer
import com.example.engine.TorrentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UdmEnginesUnitTest {

  @Test
  fun bencodeTorrentParser_decodesSingleFileAndInfoHash() {
    val raw =
      "d8:announce24:http://tracker.local/ann4:infod6:lengthi1024e4:name9:sample.ts12:piece lengthi16384e6:pieces20:12345678901234567890ee"
        .toByteArray(Charsets.ISO_8859_1)

    val parsed = TorrentParser.parseTorrentBytes(raw, "test.torrent")
    assertNotNull(parsed)
    assertEquals("sample.ts", parsed!!.name)
    assertEquals(1024L, parsed.totalBytes)
    assertEquals(1, parsed.files.size)
    assertEquals("http://tracker.local/ann", parsed.trackers.first())
    assertEquals(40, parsed.infoHash.length)
  }

  @Test
  fun mediaSniffer_filtersAdsAndDetectsVideoStreams() {
    val adUrl = "https://pagead2.googlesyndication.com/pagead/video.mp4"
    assertNull(MediaSniffer.classifyMediaCandidate(adUrl, "video/mp4", 1_000_000L))

    val pixelUrl = "https://tracker.example.com/pixel.gif"
    assertNull(MediaSniffer.classifyMediaCandidate(pixelUrl, "image/gif", 100L))

    val hlsUrl = "https://cdn.example.com/video/1080p/master.m3u8?token=abc"
    val detected = MediaSniffer.classifyMediaCandidate(hlsUrl, "application/x-mpegURL", -1L, "Demo Clip")
    assertNotNull(detected)
    assertTrue(detected!!.isStream)
    assertEquals("1080p", detected.qualityHint)
  }

  @Test
  fun formatUtils_guessesFilenameFromContentDisposition() {
    val name =
      FormatUtils.guessFileName(
        url = "https://example.com/dl?id=42",
        contentDisposition = "attachment; filename=\"UDM_Release_1.5.zip\"",
        mimeType = "application/zip"
      )
    assertEquals("UDM_Release_1.5.zip", name)
  }
}
