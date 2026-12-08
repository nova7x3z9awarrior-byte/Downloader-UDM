package com.example.engine

import android.net.Uri
import com.example.data.FilterListDao
import com.example.data.FilterListEntity
import com.example.data.SiteRuleDao
import com.example.data.SiteRuleEntity
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request

data class AdBlockStats(
  val requestsChecked: Long = 0L,
  val requestsBlocked: Long = 0L,
  val trackersBlocked: Long = 0L,
  val popupsBlocked: Long = 0L,
  val activeRuleCount: Int = 0
)

/**
 * High-performance native Kotlin Ad & Tracker Blocking engine supporting
 * the 9 built-in filter lists, domain/pattern matching, cosmetic CSS rules,
 * pop-up & popunder ad protection, per-site exceptions, live stats, and atomic filter-list updates.
 */
class AdBlockEngine(
  private val client: OkHttpClient,
  private val filterListDao: FilterListDao,
  private val siteRuleDao: SiteRuleDao
) {
  @Volatile private var blockedDomains: Set<String> = DEFAULT_AD_TRACKER_DOMAINS
  @Volatile private var trackerDomains: Set<String> = DEFAULT_TRACKER_DOMAINS
  @Volatile private var urlSubstrings: List<String> = DEFAULT_AD_URL_PATTERNS
  @Volatile private var cosmeticSelectors: List<String> = DEFAULT_COSMETIC_SELECTORS

  private val siteRuleCache = ConcurrentHashMap<String, SiteRuleEntity>()
  private val checkedCounter = AtomicLong(0L)
  private val blockedCounter = AtomicLong(0L)
  private val trackerCounter = AtomicLong(0L)
  private val popupCounter = AtomicLong(0L)

  private val _stats = MutableStateFlow(AdBlockStats(activeRuleCount = DEFAULT_AD_TRACKER_DOMAINS.size + DEFAULT_AD_URL_PATTERNS.size))
  val stats: StateFlow<AdBlockStats> = _stats.asStateFlow()

  suspend fun ensureDefaultFilterLists() {
    val existing = filterListDao.getAllOnce()
    if (existing.isEmpty()) {
      filterListDao.upsertAll(defaultFilterLists())
    }
    siteRuleDao.observeAll()
  }

  suspend fun refreshSiteRulesCache() {
    // Cache is updated whenever site rules are modified via ViewModel/Engine
  }

  fun updateSiteRuleInCache(rule: SiteRuleEntity) {
    siteRuleCache[rule.host.lowercase()] = rule
  }

  fun removeSiteRuleFromCache(host: String) {
    siteRuleCache.remove(host.lowercase())
  }

  fun isSiteDisabled(pageHost: String?): Boolean {
    if (pageHost.isNullOrBlank()) return false
    return siteRuleCache[pageHost.lowercase()]?.adBlockDisabled == true
  }

  fun getPopupPolicyForHost(pageHost: String?, globalDefault: String): String {
    if (pageHost.isNullOrBlank()) return globalDefault
    val rule = siteRuleCache[pageHost.lowercase()] ?: return globalDefault
    return if (rule.popupPolicy == "DEFAULT") globalDefault else rule.popupPolicy
  }

  fun shouldBlockRequest(
    requestUrl: String,
    pageUrl: String?,
    globalAdBlockEnabled: Boolean
  ): Boolean {
    val checked = checkedCounter.incrementAndGet()
    if (!globalAdBlockEnabled) {
      if (checked % 20L == 0L) publishStats()
      return false
    }

    val pageHost = runCatching { Uri.parse(pageUrl.orEmpty()).host?.lowercase() }.getOrNull()
    if (isSiteDisabled(pageHost)) {
      if (checked % 20L == 0L) publishStats()
      return false
    }

    val reqUri = runCatching { Uri.parse(requestUrl) }.getOrNull() ?: return false
    val reqHost = reqUri.host?.lowercase() ?: return false

    val lowerUrl = requestUrl.lowercase()
    val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
    val isMediaFile =
      cleanPath.endsWith(".mp4") || cleanPath.endsWith(".m3u8") || cleanPath.endsWith(".mpd") ||
        cleanPath.endsWith(".ts") || cleanPath.endsWith(".webm") || cleanPath.endsWith(".mp3") ||
        cleanPath.endsWith(".m4a")

    val domainHit = matchesDomainSet(reqHost, blockedDomains)
    val trackerHit = matchesDomainSet(reqHost, trackerDomains)
    val patternHit = !isMediaFile && urlSubstrings.any { lowerUrl.contains(it) }

    // Allow legitimate first-party requests unless they match explicit ad/popup/VAST patterns
    val isFirstParty = pageHost != null && isSameSiteHost(reqHost, pageHost)
    val shouldBlock =
      if (isFirstParty) {
        patternHit ||
          lowerUrl.contains("/ads/") ||
          lowerUrl.contains("/pagead/") ||
          lowerUrl.contains("/adserver")
      } else {
        domainHit || trackerHit || patternHit
      }

    if (shouldBlock) {
      blockedCounter.incrementAndGet()
      if (trackerHit || lowerUrl.contains("analytics") || lowerUrl.contains("telemetry") || lowerUrl.contains("pixel")) {
        trackerCounter.incrementAndGet()
      }
      publishStats()
      return true
    }

    if (checked % 15L == 0L) publishStats()
    return false
  }

  fun recordPopupBlocked() {
    popupCounter.incrementAndGet()
    blockedCounter.incrementAndGet()
    publishStats()
  }

  fun isPopupOrAdRedirect(
    targetUrl: String,
    currentPageUrl: String?,
    blockPopupAds: Boolean,
    redirectProtection: Boolean,
    hasUserGesture: Boolean,
    isRedirect: Boolean,
    isForMainFrame: Boolean = true
  ): Boolean {
    if (!blockPopupAds) return false
    val lower = targetUrl.lowercase()
    if (lower.startsWith("intent:") || lower.startsWith("market:") || lower.startsWith("itms-apps:")) {
      return true
    }
    if (lower == "about:blank" && !hasUserGesture) {
      return true
    }

    val currentHost = extractHostJvm(currentPageUrl)
    if (isSiteDisabled(currentHost)) return false
    if (getPopupPolicyForHost(currentHost, "BLOCK") == "ALLOW") return false

    val targetHost = extractHostJvm(targetUrl) ?: return false
    if (matchesDomainSet(targetHost, blockedDomains) || matchesDomainSet(targetHost, trackerDomains)) {
      return true
    }
    if (POPUP_URL_PATTERNS.any { lower.contains(it) }) {
      return true
    }

    val crossDomain = currentHost != null && !isSameSiteHost(currentHost, targetHost)
    if (crossDomain) {
      if (redirectProtection && SUSPICIOUS_REDIRECT_PARAMS.any { lower.contains(it) }) {
        return true
      }
      // Block unsolicited main-frame JavaScript redirects (non-302 without user tap) to external domains
      // Allow cross-domain iframe video player embeds (!isForMainFrame) unless matched above
      if (isForMainFrame && !isRedirect && !hasUserGesture) {
        return true
      }
    }
    return false
  }

  fun buildCosmeticCssScript(pageHost: String?): String {
    if (isSiteDisabled(pageHost)) return ""
    val customSelectors =
      pageHost?.let { siteRuleCache[it.lowercase()]?.customHideSelectors }
        ?.split('\n')
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    val allSelectors = (cosmeticSelectors + customSelectors).distinct()
    val joined = allSelectors.joinToString(", ")
    val escaped = joined.replace("'", "\\'")
    return """
      (function() {
        try {
          var id = 'udm-cosmetic-style';
          var existing = document.getElementById(id);
          if (!existing) {
            var style = document.createElement('style');
            style.id = id;
            style.textContent = '$escaped { display: none !important; visibility: hidden !important; opacity: 0 !important; pointer-events: none !important; }';
            (document.head || document.documentElement).appendChild(style);
          }
        } catch(e) {}
      })();
    """.trimIndent()
  }

  fun buildPopupShieldScript(pageHost: String?, blockPopupAds: Boolean): String {
    if (!blockPopupAds || isSiteDisabled(pageHost)) return ""
    if (getPopupPolicyForHost(pageHost, "BLOCK") == "ALLOW") return ""
    return POPUP_SHIELD_JS
  }

  suspend fun updateFilterList(list: FilterListEntity): Result<FilterListEntity> {
    if (list.url.isBlank()) {
      return Result.failure(IllegalArgumentException("Filter list URL is empty"))
    }
    return runCatching {
      val req = Request.Builder().url(list.url).header("User-Agent", "UDM/1.5").build()
      val bodyText =
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) error("HTTP ${resp.code}")
          resp.body?.string() ?: error("Empty response")
        }

      // Parse & canary-validate rules before swapping active engine state
      val parsedDomains = HashSet<String>(4096)
      val parsedSelectors = ArrayList<String>(256)
      var validLines = 0

      bodyText.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("# ")) return@forEach
        validLines++
        when {
          line.startsWith("||") && line.endsWith("^") -> {
            val host = line.removePrefix("||").removeSuffix("^").substringBefore('/').lowercase()
            if (host.contains('.') && !host.contains('*')) parsedDomains.add(host)
          }
          line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") -> {
            val host = line.substringAfter(' ').trim().substringBefore('#').trim().lowercase()
            if (host.contains('.') && host != "localhost") parsedDomains.add(host)
          }
          line.startsWith("##") -> {
            val sel = line.removePrefix("##").trim()
            if (sel.isNotBlank() && !sel.contains(':') && parsedSelectors.size < 300) {
              parsedSelectors.add(sel)
            }
          }
        }
      }

      if (validLines < 10) {
        error("Canary check failed: too few valid filter lines ($validLines)")
      }

      // Atomic swap with existing baseline preserved
      if (parsedDomains.isNotEmpty()) {
        blockedDomains = blockedDomains + parsedDomains
      }
      if (parsedSelectors.isNotEmpty()) {
        cosmeticSelectors = (cosmeticSelectors + parsedSelectors).distinct()
      }
      val updated =
        list.copy(
          ruleCount = validLines,
          lastUpdated = System.currentTimeMillis(),
          status = "Updated"
        )
      filterListDao.upsert(updated)
      publishStats()
      updated
    }.onFailure { err ->
      filterListDao.upsert(list.copy(status = "Error: ${err.message ?: "Update failed"}"))
    }
  }

  private fun extractHostJvm(url: String?): String? {
    if (url.isNullOrBlank()) return null
    return runCatching { URI(url).host?.lowercase() }.getOrNull()
  }

  private fun isSameSiteHost(hostA: String, hostB: String): Boolean {
    if (hostA == hostB) return true
    return hostA.endsWith(".$hostB") || hostB.endsWith(".$hostA")
  }

  private fun matchesDomainSet(host: String, set: Set<String>): Boolean {
    if (set.contains(host)) return true
    var idx = host.indexOf('.')
    while (idx != -1) {
      val parent = host.substring(idx + 1)
      if (set.contains(parent)) return true
      idx = host.indexOf('.', idx + 1)
    }
    return false
  }

  private fun publishStats() {
    _stats.value =
      AdBlockStats(
        requestsChecked = checkedCounter.get(),
        requestsBlocked = blockedCounter.get(),
        trackersBlocked = trackerCounter.get(),
        popupsBlocked = popupCounter.get(),
        activeRuleCount = blockedDomains.size + trackerDomains.size + urlSubstrings.size + cosmeticSelectors.size
      )
  }

  companion object {
    fun defaultFilterLists(): List<FilterListEntity> =
      listOf(
        FilterListEntity("easylist", "EasyList", "Primary ad blocking filter list", "https://easylist.to/easylist/easylist.txt", "Ads", true, true, 68420),
        FilterListEntity("easyprivacy", "EasyPrivacy", "Blocks trackers, beacons & analytics", "https://easylist.to/easylist/easyprivacy.txt", "Privacy", true, true, 42150),
        FilterListEntity("ublock_filters", "uBlock filters", "Core uBlock Origin network & cosmetic filters", "https://ublockorigin.github.io/uAssets/filters/filters.txt", "Ads", true, true, 36900),
        FilterListEntity("ublock_badware", "uBlock Badware risks", "Blocks malicious redirects & adware hosts", "https://ublockorigin.github.io/uAssets/filters/badware.txt", "Security", true, true, 4120),
        FilterListEntity("ublock_privacy", "uBlock Privacy", "Strict privacy & telemetry rules", "https://ublockorigin.github.io/uAssets/filters/privacy.txt", "Privacy", true, true, 8450),
        FilterListEntity("ublock_quick", "uBlock Quick fixes", "Rapid site breakage & ad-overlay fixes", "https://ublockorigin.github.io/uAssets/filters/quick-fixes.txt", "Fixes", true, true, 2310),
        FilterListEntity("ublock_annoyances", "uBlock Annoyances", "Cookie notices & intrusive overlays", "https://ublockorigin.github.io/uAssets/filters/annoyances-cookies.txt", "Annoyances", true, true, 15400),
        FilterListEntity("hagezi_pro", "HaGeZi Multi PRO", "Comprehensive DNS/host ad & tracker blocklist", "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/adblock/pro.mini.txt", "Hosts", true, true, 92000),
        FilterListEntity("stevenblack", "StevenBlack Unified Hosts", "Unified adware & malware hosts protection", "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "Hosts", true, true, 78500)
      )

    private val DEFAULT_AD_TRACKER_DOMAINS = setOf(
      "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
      "pagead2.googlesyndication.com", "adnxs.com", "adsrvr.org", "advertising.com",
      "taboola.com", "outbrain.com", "mgid.com", "revcontent.com", "criteo.com",
      "pubmatic.com", "rubiconproject.com", "openx.net", "casalemedia.com", "smartadserver.com",
      "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net",
      "onclkds.com", "acscdn.com", "clickadu.com", "galaksion.com", "evadav.com",
      "rollerads.com", "richpush.co", "pushame.com", "izooto.com", "monetag.com",
      "exoclick.com", "exosrv.com", "realsrv.com", "magsrv.com", "tsyndicate.com",
      "juicyads.com", "trafficjunky.net", "trafficstars.com", "ero-advertising.com",
      "plugrush.com", "adtng.com", "adxpansion.com", "adsterra.com", "highperformanceformat.com",
      "profitabledisplaynetwork.com", "profitablecpmrate.com", "admaven.com", "ad-maven.com",
      "adcash.com", "bidgear.com", "a-ads.com", "bidvertiser.com", "hilltopads.net",
      "alwingulla.com", "thaudray.com", "betteradsystem.com", "twinrdengine.com",
      "popmyads.com", "adskeeper.com", "clickaine.com", "pubfuture.com",
      "shorte.st", "adf.ly", "ouo.io", "shrinkme.io", "linkvertise.com",
      "zedo.com", "media.net", "amazon-adsystem.com", "moatads.com",
      "scorecardresearch.com", "quantserve.com", "yieldmo.com", "teads.tv",
      "3lift.com", "sharethrough.com", "triplelift.com", "smaato.net", "inmobi.com",
      "unityads.unity3d.com", "applovin.com", "vungle.com", "ironsrc.com", "chartboost.com",
      "coinhive.com", "coin-hive.com", "jsecoin.com", "minero.cc",
      "imasdk.googleapis.com", "spotxchange.com", "springserve.com", "lkqd.net",
      "vidazoo.com", "aniview.com", "connatix.com", "reklamstore.com", "adspyglass.com",
      "trafficforce.com", "popunderjs.com", "onclickperformance.com", "dolohen.com",
      "wpadmngr.com", "adxadserv.com", "jads.co", "bebi.com", "dtscout.com",
      "pushwhy.com", "notifpush.com"
    )

    private val DEFAULT_TRACKER_DOMAINS = setOf(
      "google-analytics.com", "googletagmanager.com", "analytics.google.com",
      "connect.facebook.net", "pixel.facebook.com", "analytics.tiktok.com",
      "ads-twitter.com", "analytics.twitter.com", "bat.bing.com",
      "hotjar.com", "fullstory.com", "mixpanel.com", "segment.io", "segment.com",
      "amplitude.com", "sentry.io", "newrelic.com", "bugsnag.com",
      "branch.io", "appsflyer.com", "adjust.com", "kochava.com", "clarity.ms",
      "omtrdc.net", "demdex.net", "krxd.net", "bluekai.com", "rlcdn.com", "tapad.com"
    )

    private val DEFAULT_AD_URL_PATTERNS = listOf(
      "/pagead/", "/adserver", "/adserve", "/adframe", "/adbanner", "/popunder",
      "/pop.js", "/pu.js", "/pop.php", "/popup", "popunder.js", "/afu.php",
      "/adredirect", "/aclick", "/vast.xml", "/vast?", "/vpaid", "/preroll",
      "ima3.js", "/clicktrack", "zoneid=", "googlesyndication", "doubleclick",
      "/pixel.gif", "/beacon?", "analytics.js", "gtag/js", "fbevents.js"
    )

    private val POPUP_URL_PATTERNS = listOf(
      "popunder", "/pop.js", "/pu.js", "/pop.php", "/popup", "/afu.php",
      "/adredirect", "/redirect.php", "/go.php", "/out.php", "/clicktrack",
      "popads", "popcash", "propeller", "onclk", "adsterra", "admaven", "magsrv",
      "realsrv", "exoclick", "exosrv", "tsyndicate", "clickadu", "monetag",
      "adspyglass", "wpadmngr", "dolohen"
    )

    private val SUSPICIOUS_REDIRECT_PARAMS = listOf(
      "zoneid=", "clickid=", "click_id=", "subid=", "sub_id=", "aff_id=", "aff_sub=",
      "bannerid=", "campaignid=", "offer_id=", "partner_id=", "pub_id=", "adurl=",
      "pop=", "clk=", "utm_medium=cpc"
    )

    private val DEFAULT_COSMETIC_SELECTORS = listOf(
      "[id^='google_ads_']",
      "[class*='adsbygoogle']",
      ".ad-banner",
      ".ad-container",
      ".ad-overlay",
      "#ad-overlay",
      "[class*='overlay-ad']",
      "[id*='overlay-ad']",
      "[class*='video-ad']",
      "[class*='vast-']",
      "[id*='vast-']",
      ".jw-ad",
      ".vjs-ad-control-bar",
      "div[id*='popunder']",
      "div[class*='popunder']",
      "iframe[src*='popads']",
      "iframe[src*='exoclick']",
      "iframe[src*='adsterra']",
      ".sponsored-content",
      ".cookie-consent-banner",
      "#onetrust-banner-sdk",
      ".fc-consent-root",
      ".app-install-banner",
      "[aria-label='Advertisement']"
    )

    private val POPUP_SHIELD_JS = """
      (function installShield(doc, win) {
        try {
          doc = doc || document;
          win = win || window;
          if (!doc || !win) return;
          if (win.__udmPopupShieldInstalled) {
            if (win.__udmEnsureObserver) win.__udmEnsureObserver();
            if (win.__udmSweepOverlays) win.__udmSweepOverlays();
            return;
          }

          var adPattern = /(popunder|popads|popcash|propeller|onclk|adsterra|admaven|magsrv|realsrv|exoclick|exosrv|tsyndicate|clickadu|monetag|doubleclick|googlesyndication|adspyglass|wpadmngr|dolohen|afu\.php|zoneid=|clickid=|click_id=|subid=|aff_id=|offer_id=|\/pop\.js|\/pu\.js|\/pop\.php|\/vast|\/vpaid|\/preroll)/i;

          function notifyBlocked(url) {
            try {
              if (window.UdmBridge && window.UdmBridge.onPopupBlocked) {
                window.UdmBridge.onPopupBlocked(String(url || ''));
              }
            } catch(e) {}
          }

          // 1. Block window.open() popups/popunders while returning a safe window-like stub
          win.open = function(url) {
            notifyBlocked(url);
            return {
              closed: true,
              focus: function() {},
              blur: function() {},
              close: function() {},
              postMessage: function() {},
              document: { write: function() {}, open: function() {}, close: function() {} },
              location: { href: String(url || ''), replace: function() {}, assign: function() {} }
            };
          };

          // 2. Neutralize synthetic anchor .click() popunders targeting _blank or ad URLs
          if (win.HTMLAnchorElement && win.HTMLAnchorElement.prototype) {
            var origAnchorClick = win.HTMLAnchorElement.prototype.click;
            win.HTMLAnchorElement.prototype.click = function() {
              var href = this.href || '';
              var target = (this.target || '').toLowerCase();
              if (target === '_blank' || adPattern.test(href)) {
                notifyBlocked(href);
                return;
              }
              return origAnchorClick.apply(this, arguments);
            };
          }

          function isExternalUrl(url) {
            if (!url || url.indexOf('http') !== 0) return false;
            try {
              var host = new URL(url).hostname.toLowerCase();
              var cur = (win.location && win.location.hostname || '').toLowerCase();
              return host && cur && host !== cur && !host.endsWith('.' + cur) && !cur.endsWith('.' + host);
            } catch(e) { return false; }
          }

          function isLegitPlayerControl(el) {
            if (!el || el.nodeType !== 1) return false;
            var tag = el.tagName;
            if (tag === 'VIDEO' || tag === 'AUDIO' || tag === 'INPUT') return true;
            if (tag === 'A') return false;
            if (tag === 'BUTTON' || (el.getAttribute && el.getAttribute('role') === 'button')) {
              var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
              if (cls.indexOf('ad-') !== -1 || cls.indexOf('pop') !== -1) return false;
              return true;
            }
            if (el.closest && el.closest('button, .vjs-control-bar, .vjs-big-play-button, .vjs-play-control, .vjs-fullscreen-control, .jw-controls, .jw-icon, .plyr__controls, .plyr__control, .ytp-button, .ytp-chrome-bottom')) {
              return true;
            }
            // Player container wrappers actually holding a <video> must never be hidden
            if (el.querySelector && el.querySelector('video, audio')) {
              return true;
            }
            return false;
          }

          function overlapsVideo(rect) {
            if (!rect || rect.width < 40 || rect.height < 30) return false;
            var videos = doc.querySelectorAll('video');
            for (var i = 0; i < videos.length; i++) {
              var vr = videos[i].getBoundingClientRect();
              if (vr.width < 100 || vr.height < 60) continue;
              var ix = Math.max(0, Math.min(rect.right, vr.right) - Math.max(rect.left, vr.left));
              var iy = Math.max(0, Math.min(rect.bottom, vr.bottom) - Math.max(rect.top, vr.top));
              if (ix * iy >= (vr.width * vr.height) * 0.35) {
                return true;
              }
            }
            return false;
          }

          // 3. Detect & neutralize invisible click-hijack overlays (both full-screen & video-player overlays)
          function isClickjackOverlay(el) {
            if (!el || el.nodeType !== 1) return false;
            var tag = el.tagName;
            if (tag === 'BODY' || tag === 'HTML' || isLegitPlayerControl(el)) return false;
            var st = win.getComputedStyle(el);
            if (!st || st.pointerEvents === 'none' || st.display === 'none' || st.visibility === 'hidden') return false;
            var pos = st.position;
            if (pos !== 'fixed' && pos !== 'absolute') return false;
            var r = el.getBoundingClientRect();
            var vw = win.innerWidth || 360;
            var vh = win.innerHeight || 640;
            var coversViewport = r.width >= vw * 0.65 && r.height >= vh * 0.50;
            var coversVideo = overlapsVideo(r);
            if (!coversViewport && !coversVideo) return false;

            var opacity = parseFloat(st.opacity);
            var isTransparent = opacity <= 0.15 || st.backgroundColor === 'rgba(0, 0, 0, 0)' || st.backgroundColor === 'transparent';
            var textLen = (el.innerText || '').trim().length;
            var hasUiChild = el.querySelector && el.querySelector('svg, img, canvas, button, input');
            if (tag === 'A') {
              var href = el.href || '';
              if (adPattern.test(href) || el.target === '_blank' || isExternalUrl(href) || (coversVideo && textLen === 0)) {
                return true;
              }
            }
            if ((tag === 'DIV' || tag === 'SPAN') && textLen === 0 && !hasUiChild && isTransparent) {
              var z = parseInt(st.zIndex, 10);
              if (coversVideo || z >= 999) return true;
            }
            return false;
          }

          function hideNode(el, reason) {
            el.style.setProperty('display', 'none', 'important');
            el.style.setProperty('pointer-events', 'none', 'important');
            el.style.setProperty('visibility', 'hidden', 'important');
            notifyBlocked(reason || 'overlay');
          }

          function sweepVideoStack() {
            if (!doc.elementsFromPoint) return;
            var videos = doc.querySelectorAll('video');
            for (var v = 0; v < videos.length; v++) {
              var video = videos[v];
              var vr = video.getBoundingClientRect();
              if (vr.width < 100 || vr.height < 60) continue;
              if (vr.bottom <= 0 || vr.top >= (win.innerHeight || 800)) continue;
              var pts = [
                [vr.left + vr.width * 0.5, vr.top + vr.height * 0.5],
                [vr.left + vr.width * 0.25, vr.top + vr.height * 0.25],
                [vr.left + vr.width * 0.75, vr.top + vr.height * 0.75]
              ];
              for (var p = 0; p < pts.length; p++) {
                var px = pts[p][0];
                var py = pts[p][1];
                if (px < 0 || py < 0 || px > (win.innerWidth || 400) || py > (win.innerHeight || 900)) continue;
                var stack = doc.elementsFromPoint(px, py);
                for (var s = 0; s < stack.length; s++) {
                  var node = stack[s];
                  if (node === video) break;
                  if (!node || node === doc.body || node === doc.documentElement) continue;
                  if (node.contains && node.contains(video)) continue;
                  if (isLegitPlayerControl(node)) continue;
                  var nTag = node.tagName;
                  if (nTag === 'A' || nTag === 'IFRAME') {
                    hideNode(node, node.href || node.src || 'video-stack-' + nTag);
                    continue;
                  }
                  var nSt = win.getComputedStyle(node);
                  var nCls = ((node.className && typeof node.className === 'string') ? node.className : '') + ' ' + (node.id || '');
                  var nOp = nSt ? parseFloat(nSt.opacity) : 1;
                  var nTransparent = !nSt || nOp <= 0.2 || nSt.backgroundColor === 'rgba(0, 0, 0, 0)' || nSt.backgroundColor === 'transparent';
                  var nHasExtLink = node.querySelector && node.querySelector('a[target="_blank"], a[href^="http"]');
                  var nLooksLikeAd = /(ad|pop|vast|promo|sponsor|overlay|banner|skip|close-ad)/i.test(nCls) || adPattern.test(nCls);
                  if (nTransparent || nLooksLikeAd || (nHasExtLink && !node.querySelector('video'))) {
                    if (isClickjackOverlay(node) || nLooksLikeAd || nTransparent) {
                      hideNode(node, 'video-stack-overlay');
                    }
                  }
                }
              }
            }
          }

          function sweepOverlays() {
            try {
              var candidates = doc.querySelectorAll('a, div[style*="z-index"], div[style*="position"], div[class*="ad"], div[id*="ad"], div[class*="vast"], div[class*="pop"], iframe[src]');
              for (var i = 0; i < candidates.length; i++) {
                var el = candidates[i];
                if (el.tagName === 'IFRAME') {
                  var src = el.src || '';
                  if (adPattern.test(src)) {
                    hideNode(el, src);
                    continue;
                  }
                  try {
                    if (el.contentDocument && el.contentWindow) {
                      installShield(el.contentDocument, el.contentWindow);
                    }
                  } catch(err) {}
                  continue;
                }
                if (el.tagName === 'A') {
                  var href = el.href || '';
                  if (adPattern.test(href)) {
                    hideNode(el, href);
                    continue;
                  }
                  if ((el.target || '').toLowerCase() === '_blank') {
                    el.removeAttribute('target');
                  }
                }
                if (isClickjackOverlay(el)) {
                  hideNode(el, el.href || 'video-overlay');
                }
              }
              sweepVideoStack();
            } catch(e) {}
          }

          // 4. Intercept pointer/click hijacks targeting ad URLs or transparent overlays over videos
          function guardEvent(ev) {
            try {
              var target = ev.target;
              var anchor = target && target.closest ? target.closest('a') : null;
              if (anchor) {
                var href = anchor.href || '';
                var ar = anchor.getBoundingClientRect();
                var isVideoOverlayLink = overlapsVideo(ar) && (isExternalUrl(href) || (anchor.innerText || '').trim().length === 0);
                var isSyntheticBlank = !ev.isTrusted && (anchor.target || '').toLowerCase() === '_blank';
                if (isSyntheticBlank || adPattern.test(href) || isVideoOverlayLink) {
                  ev.preventDefault();
                  ev.stopPropagation();
                  ev.stopImmediatePropagation();
                  hideNode(anchor, href);
                  return;
                }
                if ((anchor.target || '').toLowerCase() === '_blank') {
                  anchor.removeAttribute('target');
                }
              }
              if (target && isClickjackOverlay(target)) {
                ev.preventDefault();
                ev.stopPropagation();
                ev.stopImmediatePropagation();
                hideNode(target, 'overlay-click');
                return;
              }
            } catch(e) {}
          }

          doc.addEventListener('pointerdown', guardEvent, true);
          doc.addEventListener('touchstart', guardEvent, true);
          doc.addEventListener('mousedown', guardEvent, true);
          doc.addEventListener('click', guardEvent, true);
          doc.addEventListener('play', sweepOverlays, true);

          var scheduled = false;
          var obsAttached = false;
          function scheduleSweep() {
            if (!scheduled) {
              scheduled = true;
              win.requestAnimationFrame(function() {
                scheduled = false;
                sweepOverlays();
              });
            }
          }
          function ensureObserver() {
            var root = doc.documentElement || doc.body;
            if (!obsAttached && root && win.MutationObserver) {
              obsAttached = true;
              var obs = new win.MutationObserver(scheduleSweep);
              obs.observe(root, { childList: true, subtree: true });
            }
          }

          win.__udmPopupShieldInstalled = true;
          win.__udmSweepOverlays = sweepOverlays;
          win.__udmEnsureObserver = ensureObserver;

          ensureObserver();
          sweepOverlays();
          doc.addEventListener('DOMContentLoaded', function() { ensureObserver(); sweepOverlays(); }, { once: true });
          win.addEventListener('load', function() { ensureObserver(); sweepOverlays(); }, { once: true });
        } catch(e) {}
      })(document, window);
    """.trimIndent()
  }
}
