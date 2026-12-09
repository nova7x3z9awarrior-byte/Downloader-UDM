package com.example

import com.example.data.FilterListDao
import com.example.data.FilterListEntity
import com.example.data.SiteRuleDao
import com.example.data.SiteRuleEntity
import com.example.data.UdmDatabase
import com.example.engine.AdBlockEngine
import com.example.engine.AdResourceType
import com.example.engine.FormatUtils
import com.example.engine.HlsDashEngine
import com.example.engine.HttpDownloadEngine
import com.example.engine.ItemDownloadOptions
import com.example.engine.MediaSniffer
import com.example.engine.NavigationAction
import com.example.engine.PublicSuffixHelper
import com.example.engine.TorrentParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UdmEnginesUnitTest {

  private fun createStubAdBlockEngine(): AdBlockEngine {
    val filterDao =
      object : FilterListDao {
        override fun observeAll(): Flow<List<FilterListEntity>> = emptyFlow()
        override suspend fun getAllOnce(): List<FilterListEntity> = emptyList()
        override suspend fun upsertAll(items: List<FilterListEntity>) {}
        override suspend fun upsert(item: FilterListEntity) {}
        override suspend fun deleteCustom(id: String) {}
      }
    val siteDao =
      object : SiteRuleDao {
        override fun observeAll(): Flow<List<SiteRuleEntity>> = emptyFlow()
        override suspend fun getAllOnce(): List<SiteRuleEntity> = emptyList()
        override suspend fun getForHost(host: String): SiteRuleEntity? = null
        override suspend fun upsert(rule: SiteRuleEntity) {}
        override suspend fun deleteByHost(host: String) {}
      }
    return AdBlockEngine(OkHttpClient(), filterDao, siteDao)
  }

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

  @Test
  fun publicSuffixHelper_resolvesRegistrableDomainsAndLanHosts() {
    assertEquals("bbc.co.uk", PublicSuffixHelper.registrableDomain("cdn.media.bbc.co.uk"))
    assertEquals("alice.github.io", PublicSuffixHelper.registrableDomain("docs.alice.github.io"))
    assertTrue(PublicSuffixHelper.isSameSite("a.bbc.co.uk", "b.bbc.co.uk"))
    assertFalse(PublicSuffixHelper.isSameSite("alice.github.io", "bob.github.io"))
    assertTrue(PublicSuffixHelper.isPrivateOrLanHost("192.168.1.42"))
    assertTrue(PublicSuffixHelper.isPrivateOrLanHost("localhost"))
    assertFalse(PublicSuffixHelper.isPrivateOrLanHost("93.184.216.34"))
  }

  @Test
  fun adBlockEngine_handlesExceptionsImportantModifiersBadfilterAndRemoval() {
    val engine = createStubAdBlockEngine()
    val rules =
      """
      ||tracker.bad.test^${'$'}third-party
      @@||tracker.bad.test/allow.js^
      ||strict.bad.test^${'$'}important,script
      @@||strict.bad.test^
      ||retired.bad.test^
      ||retired.bad.test^${'$'}badfilter
      """.trimIndent()
    engine.loadRawSubscriptionForTest("custom_sub", rules)

    // Third-party tracker blocked, exception overrides normal rule
    assertTrue(
      engine.shouldBlockRequest(
        requestUrl = "https://tracker.bad.test/beacon.js",
        pageUrl = "https://example.com/article",
        globalAdBlockEnabled = true
      )
    )
    assertFalse(
      engine.shouldBlockRequest(
        requestUrl = "https://tracker.bad.test/allow.js",
        pageUrl = "https://example.com/article",
        globalAdBlockEnabled = true
      )
    )
    // $important script overrides @@ exception
    assertTrue(
      engine.shouldBlockRequest(
        requestUrl = "https://strict.bad.test/run.js",
        pageUrl = "https://example.com/article",
        globalAdBlockEnabled = true,
        resourceType = AdResourceType.SCRIPT
      )
    )
    // $badfilter neutralizes matching rule
    assertFalse(
      engine.shouldBlockRequest(
        requestUrl = "https://retired.bad.test/ok.js",
        pageUrl = "https://example.com/article",
        globalAdBlockEnabled = true
      )
    )
    // Removing subscription restores non-baseline custom domains cleanly
    engine.unloadSubscriptionForTest("custom_sub")
    assertFalse(
      engine.shouldBlockRequest(
        requestUrl = "https://strict.bad.test/run.js",
        pageUrl = "https://example.com/article",
        globalAdBlockEnabled = true,
        resourceType = AdResourceType.SCRIPT
      )
    )
  }

  @Test
  fun adBlockEngine_evaluatesPopupsAndRedirectsIndependently() {
    val engine = createStubAdBlockEngine()

    // Redirect protection active even if popups are not blocked
    val redirectDecision =
      engine.evaluateNavigation(
        targetUrl = "https://click.other.test/out?aff=1&clickid=xyz",
        currentPageUrl = "https://video.example.com/watch",
        blockPopupAds = false,
        redirectProtection = true,
        globalPopupPolicy = "ALLOW",
        hasUserGesture = true,
        isRedirect = true
      )
    assertEquals(NavigationAction.BLOCK_REDIRECT, redirectDecision.action)

    // ASK policy asks user on clean new-window pop-up
    val askDecision =
      engine.evaluateNavigation(
        targetUrl = "https://partner.example.org/details",
        currentPageUrl = "https://video.example.com/watch",
        blockPopupAds = true,
        redirectProtection = true,
        globalPopupPolicy = "ASK",
        hasUserGesture = true,
        isRedirect = false,
        isNewWindowRequest = true
      )
    assertEquals(NavigationAction.ASK_POPUP, askDecision.action)

    // Trusted OAuth popup allowed even under BLOCK
    val authDecision =
      engine.evaluateNavigation(
        targetUrl = "https://accounts.google.com/o/oauth2/v2/auth",
        currentPageUrl = "https://video.example.com/watch",
        blockPopupAds = true,
        redirectProtection = true,
        globalPopupPolicy = "BLOCK",
        hasUserGesture = true,
        isRedirect = false,
        isNewWindowRequest = true
      )
    assertEquals(NavigationAction.ALLOW, authDecision.action)
  }

  @Test
  fun httpDownloadEngine_validatesContentRangeETagAndScheduleWindow() {
    assertTrue(HttpDownloadEngine.isValidContentRange("bytes 500-999/1000", 500L))
    assertTrue(HttpDownloadEngine.isValidContentRange("bytes 2147483648-4294967295/5000000000", 2_147_483_648L))
    assertFalse(HttpDownloadEngine.isValidContentRange("bytes 0-999/1000", 500L))
    assertTrue(HttpDownloadEngine.hasRemoteValidatorChanged("\"v1\"", "\"v2\"", "", ""))
    assertFalse(HttpDownloadEngine.hasRemoteValidatorChanged("\"v1\"", "\"v1\"", "", ""))

    // Overnight 22:00 -> 06:00 window wraparound
    assertTrue(HttpDownloadEngine.isHourInScheduleWindow(23, 22, 6))
    assertTrue(HttpDownloadEngine.isHourInScheduleWindow(3, 22, 6))
    assertFalse(HttpDownloadEngine.isHourInScheduleWindow(14, 22, 6))
  }

  @Test
  fun hlsDashEngine_parsesMapByteRangeAndDashDrm() {
    val engine = HlsDashEngine(OkHttpClient())
    val m3u8 =
      """
      #EXTM3U
      #EXT-X-MEDIA-SEQUENCE:10
      #EXT-X-MAP:URI="init.mp4",BYTERANGE="512@0"
      #EXTINF:4.0,
      #EXT-X-BYTERANGE:1000@512
      video.mp4
      #EXTINF:4.0,
      #EXT-X-BYTERANGE:1500
      video.mp4
      """.trimIndent()
    val segs = engine.parseHlsSegmentsFromText("https://cdn.example.com/stream/list.m3u8", m3u8)
    assertEquals(2, segs.size)
    assertEquals("https://cdn.example.com/stream/init.mp4", segs[0].initSegmentUrl)
    assertEquals(512L, segs[0].byteRangeStart)
    assertEquals(1512L, segs[1].byteRangeStart)
    assertEquals(1500L, segs[1].byteRangeLength)

    val drmMpd =
      """
      <MPD mediaPresentationDuration="PT10S">
        <Period>
          <AdaptationSet mimeType="video/mp4">
            <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/>
            <Representation id="1" bandwidth="1200000" width="1280" height="720">
              <SegmentTemplate media="seg-${'$'}Number${'$'}.m4s" initialization="init.m4s" duration="5" timescale="1" startNumber="1"/>
            </Representation>
          </AdaptationSet>
        </Period>
      </MPD>
      """.trimIndent()
    val reps = engine.parseDashRepresentations("https://cdn.example.com/dash/manifest.mpd", drmMpd)
    assertEquals(1, reps.size)
    assertTrue(reps.first().isDrmProtected)
    assertEquals(2, reps.first().segmentUrls.size)
  }

  @Test
  fun udmDatabase_hasExplicitVersion1To2Migration() {
    assertEquals(1, UdmDatabase.MIGRATION_1_2.startVersion)
    assertEquals(2, UdmDatabase.MIGRATION_1_2.endVersion)
  }

  @Test
  fun adBlockEngine_supportsAdvancedCosmeticStyleAndProceduralRules() {
    val engine = createStubAdBlockEngine()
    val rules =
      """
      ##.global-promo-slot
      #@#.global-promo-slot
      ~safe.example.com##.excluded-on-safe
      example.com##.custom-banner
      example.com#$#.nag-overlay { visibility: hidden !important; height: 0 !important; }
      example.com##.hint-card:style(min-height: 0 !important; opacity: 0 !important;)
      example.com##.promo-label:has-text(/sponsored pick/i):upward(.card-wrapper)
      example.com##.toast-ad:remove()
      """.trimIndent()
    engine.loadRawSubscriptionForTest("adv_cosmetic", rules)

    val exampleCss = engine.buildCosmeticCssScript("sub.example.com")
    assertFalse("Generic #@#.global-promo-slot exception should suppress .global-promo-slot", exampleCss.contains(".global-promo-slot"))
    assertTrue("Domain cosmetic selector should be included", exampleCss.contains(".custom-banner"))
    assertTrue("Excluded domain selector ~safe.example.com should apply on example.com", exampleCss.contains(".excluded-on-safe"))
    assertTrue("AdGuard #${'$'}# rule should be emitted", exampleCss.contains(".nag-overlay"))
    assertTrue(":style(...) rule should be emitted", exampleCss.contains(".hint-card"))
    assertTrue("Collapse properties must zero reserved height", exampleCss.contains("height: 0 !important"))

    val safeCss = engine.buildCosmeticCssScript("safe.example.com")
    assertFalse("Excluded domain ~safe.example.com should not hide .excluded-on-safe on safe.example.com", safeCss.contains(".excluded-on-safe"))

    val shieldJs =
      engine.buildPopupShieldScript(
        pageHost = "example.com",
        blockPopupAds = false,
        globalPopupPolicy = "ALLOW",
        adBlockEnabled = true,
        cosmeticEnabled = true
      )
    assertTrue("Layout-collapse shield must still generate when popup policy is ALLOW", shieldJs.isNotBlank())
    assertTrue("Procedural :has-text/:upward rule should be serialized", shieldJs.contains("sponsored pick"))
    assertTrue("Procedural :remove() rule should be serialized", shieldJs.contains(".toast-ad"))
    assertTrue("DOM shield must include MutationObserver & parent collapsing", shieldJs.contains("collapseParentChain") && shieldJs.contains("MutationObserver"))
    assertTrue("DOM shield must expose __udmNotifyBlockedUrl", shieldJs.contains("__udmNotifyBlockedUrl"))
    assertTrue("DOM shield must protect video players and auth/payment forms", shieldJs.contains("hasProtectedContent") && shieldJs.contains(".video-js") && shieldJs.contains("input[type=\"password\"]"))

    engine.unloadSubscriptionForTest("adv_cosmetic")
    val afterUnloadCss = engine.buildCosmeticCssScript("example.com")
    assertFalse("Unloading subscription must remove its domain rules", afterUnloadCss.contains(".custom-banner"))
    assertFalse("Unloading subscription must remove its procedural rules", engine.buildPopupShieldScript("example.com", false, "ALLOW", true, true).contains("sponsored pick"))
  }

  @Test
  fun httpDownloadEngine_persistsItemOptionsAndHiddenFileName() {
    val encoded =
      HttpDownloadEngine.encodeItemOptions(
        ItemDownloadOptions(
          wifiOnly = true,
          retryEnabled = false,
          proxyAddress = "127.0.0.1:8888",
          customTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
        )
      )
    val decoded = HttpDownloadEngine.parseItemOptions(encoded)
    assertEquals(true, decoded.wifiOnly)
    assertEquals(false, decoded.retryEnabled)
    assertEquals("127.0.0.1:8888", decoded.proxyAddress)
    assertEquals("content://com.android.externalstorage.documents/tree/primary%3ADownload", decoded.customTreeUri)

    val hidden = FormatUtils.sanitizeFileName(".Blade.Runner.2049.mkv")
    assertTrue("Hidden file dot prefix must be preserved", hidden.startsWith("."))
    assertEquals(".Blade.Runner.2049.mkv", hidden)
  }

  @Test
  fun formatUtils_categorySubfolderMapsAllSixFolders() {
    assertEquals("Video", FormatUtils.categorySubfolder("movie.mkv", "video/x-matroska"))
    assertEquals("Audio", FormatUtils.categorySubfolder("track.mp3", "audio/mpeg"))
    assertEquals("Images", FormatUtils.categorySubfolder("wallpaper.webp", "image/webp"))
    assertEquals("Compressed", FormatUtils.categorySubfolder("backup.zip", "application/zip"))
    assertEquals("Documents", FormatUtils.categorySubfolder("manual.pdf", "application/pdf"))
    assertEquals("Other", FormatUtils.categorySubfolder("installer.apk", "application/vnd.android.package-archive"))
    assertEquals(
      listOf("Video", "Audio", "Images", "Compressed", "Documents", "Other"),
      FormatUtils.DEFAULT_TYPE_SUBFOLDERS
    )
  }
}
