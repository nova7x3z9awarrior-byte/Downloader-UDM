package com.example.viewmodel

import android.app.ActivityManager
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.webkit.WebView
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.UdmApplication
import com.example.data.BlockedPopupLogEntity
import com.example.data.BookmarkEntity
import com.example.data.BrowserTabEntity
import com.example.data.DownloadEntity
import com.example.data.FeedEntity
import com.example.data.FilterListEntity
import com.example.data.HistoryEntity
import com.example.data.RecentSearchEntity
import com.example.data.SavedCredentialEntity
import com.example.data.SearchSourceEntity
import com.example.data.SecureCrypto
import com.example.data.SiteRuleEntity
import com.example.data.StatsDailyEntity
import com.example.data.TransferKind
import com.example.data.TransferStatus
import com.example.data.UdmSettings
import com.example.data.UserScriptEntity
import com.example.data.WatchEntity
import com.example.engine.AdBlockEngine
import com.example.engine.AdBlockStats
import com.example.engine.DebridStatusResult
import com.example.engine.DetectedMediaItem
import com.example.engine.FormatUtils
import com.example.engine.HttpDownloadEngine
import com.example.engine.ItemDownloadOptions
import com.example.engine.SearchResultItem
import com.example.engine.StorageStats
import com.example.engine.SubtitleSearchResult
import com.example.engine.TorrentFileEntry
import com.example.engine.TorrentParser
import com.example.engine.TransferLiveProgress
import com.example.engine.UrlProbeResult
import com.example.engine.UserScriptValidationResult
import com.example.engine.VideoExtractorEngine
import com.example.service.DownloadForegroundService
import com.example.service.FeedSyncWorker
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class UdmViewModel(application: Application) : AndroidViewModel(application) {
  private val app = application as UdmApplication
  private val db = app.database

  val settings: StateFlow<UdmSettings> =
    app.settingsStore.settingsFlow.stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(5000),
      UdmSettings()
    )

  val downloads: StateFlow<List<DownloadEntity>> =
    db.downloadDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val liveProgress: StateFlow<Map<String, TransferLiveProgress>> = app.httpDownloadEngine.liveProgress

  fun progressFlowFor(id: String): Flow<TransferLiveProgress?> = app.httpDownloadEngine.progressFlowFor(id)

  val userScripts: StateFlow<List<UserScriptEntity>> =
    db.userScriptDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  @Volatile private var cachedApprovedUserScripts: List<UserScriptEntity> = emptyList()

  val statsDaily: StateFlow<List<StatsDailyEntity>> =
    db.statsDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val blockedPopups: StateFlow<List<BlockedPopupLogEntity>> =
    db.blockedPopupDao().observeRecent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val bookmarks: StateFlow<List<BookmarkEntity>> =
    db.bookmarkDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val history: StateFlow<List<HistoryEntity>> =
    db.historyDao().observeRecent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val recentSearches: StateFlow<List<RecentSearchEntity>> =
    db.recentSearchDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val searchSources: StateFlow<List<SearchSourceEntity>> =
    db.searchSourceDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val filterLists: StateFlow<List<FilterListEntity>> =
    db.filterListDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val siteRules: StateFlow<List<SiteRuleEntity>> =
    db.siteRuleDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val feeds: StateFlow<List<FeedEntity>> =
    db.feedDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val watches: StateFlow<List<WatchEntity>> =
    db.watchDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val savedCredentials: StateFlow<List<SavedCredentialEntity>> =
    db.savedCredentialDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val adBlockStats: StateFlow<AdBlockStats> = app.adBlockEngine.stats

  private val _currentTab = MutableStateFlow(MainTab.TRANSFERS)
  val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

  private val _transferFilter = MutableStateFlow(TransferFilter.ALL)
  val transferFilter: StateFlow<TransferFilter> = _transferFilter.asStateFlow()

  private val _transferSort = MutableStateFlow(TransferSort.NEWEST)
  val transferSort: StateFlow<TransferSort> = _transferSort.asStateFlow()

  private val _clipboardLink = MutableStateFlow<String?>(null)
  val clipboardLink: StateFlow<String?> = _clipboardLink.asStateFlow()

  private val _dismissedClipboard = MutableStateFlow<String?>(null)

  private val _searchState = MutableStateFlow(SearchUiState())
  val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

  private val _browserTabs = MutableStateFlow<List<BrowserTabState>>(listOf(BrowserTabState(id = UUID.randomUUID().toString())))
  val browserTabs: StateFlow<List<BrowserTabState>> = _browserTabs.asStateFlow()

  private val _activeBrowserTabId = MutableStateFlow(_browserTabs.value.first().id)
  val activeBrowserTabId: StateFlow<String> = _activeBrowserTabId.asStateFlow()

  val webViewPool = mutableMapOf<String, WebView>()

  private val _isScanningBrowserMedia = MutableStateFlow(false)
  val isScanningBrowserMedia: StateFlow<Boolean> = _isScanningBrowserMedia.asStateFlow()

  private val _pendingPopupPrompt = MutableStateFlow<PendingPopupPrompt?>(null)
  val pendingPopupPrompt: StateFlow<PendingPopupPrompt?> = _pendingPopupPrompt.asStateFlow()

  private val _pendingDownloadConfirm = MutableStateFlow<PendingDownloadConfirm?>(null)
  val pendingDownloadConfirm: StateFlow<PendingDownloadConfirm?> = _pendingDownloadConfirm.asStateFlow()

  private val _pendingTorrent = MutableStateFlow<PendingTorrentDialog?>(null)
  val pendingTorrent: StateFlow<PendingTorrentDialog?> = _pendingTorrent.asStateFlow()

  private val _pendingExtraction = MutableStateFlow<PendingExtractionDialog?>(null)
  val pendingExtraction: StateFlow<PendingExtractionDialog?> = _pendingExtraction.asStateFlow()

  private val _pendingRelink = MutableStateFlow<PendingRelinkDialog?>(null)
  val pendingRelink: StateFlow<PendingRelinkDialog?> = _pendingRelink.asStateFlow()

  private val _subtitleDialog = MutableStateFlow(SubtitleDialogState())
  val subtitleDialog: StateFlow<SubtitleDialogState> = _subtitleDialog.asStateFlow()

  private val _debridStatuses = MutableStateFlow<List<DebridStatusResult>>(emptyList())
  val debridStatuses: StateFlow<List<DebridStatusResult>> = _debridStatuses.asStateFlow()

  private val _isBatteryOptimized = MutableStateFlow(false)
  val isBatteryOptimized: StateFlow<Boolean> = _isBatteryOptimized.asStateFlow()

  private val _filterUpdateInProgress = MutableStateFlow(false)
  val filterUpdateInProgress: StateFlow<Boolean> = _filterUpdateInProgress.asStateFlow()

  private val _ytDlpCheckInProgress = MutableStateFlow(false)
  val ytDlpCheckInProgress: StateFlow<Boolean> = _ytDlpCheckInProgress.asStateFlow()

  private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

  private var searchJob: Job? = null
  private val tabInspectJobs = ConcurrentHashMap<String, Job>()
  private val detectionSessionCounter = AtomicLong(1L)

  init {
    restoreSavedTabs()
    refreshSystemWarnings()
    recoverInterruptedDownloads()
    FeedSyncWorker.schedulePeriodic(app)
    viewModelScope.launch(Dispatchers.IO) {
      app.httpDownloadEngine.ensurePublicCategorySubfolders()
    }
    viewModelScope.launch(Dispatchers.IO) {
      db.userScriptDao().observeAll().collect { list ->
        cachedApprovedUserScripts = list.filter { it.enabled && it.approvedByUser }
      }
    }
  }

  fun selectMainTab(tab: MainTab) {
    _currentTab.value = tab
  }

  fun setTransferFilter(filter: TransferFilter) {
    _transferFilter.value = filter
  }

  fun setTransferSort(sort: TransferSort) {
    _transferSort.value = sort
  }

  fun refreshSystemWarnings() {
    val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val ignoring =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && pm != null) {
        pm.isIgnoringBatteryOptimizations(app.packageName)
      } else true
    val backgroundRestricted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && am != null) {
        am.isBackgroundRestricted
      } else false
    _isBatteryOptimized.value = !ignoring || backgroundRestricted
  }

  fun checkClipboardForLink() {
    if (!settings.value.offerCopiedLinks) {
      _clipboardLink.value = null
      return
    }
    val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
    val looksLikeUrl =
      text.startsWith("http://", true) ||
        text.startsWith("https://", true) ||
        text.startsWith("magnet:?", true) ||
        Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$").matches(text)
    if (looksLikeUrl && text != _dismissedClipboard.value) {
      _clipboardLink.value = text
    }
  }

  fun dismissClipboardPrompt() {
    _dismissedClipboard.value = _clipboardLink.value
    _clipboardLink.value = null
  }

  private fun recoverInterruptedDownloads() {
    viewModelScope.launch(Dispatchers.IO) {
      val s = app.settingsStore.settingsFlow.first()
      if (!s.resumeAfterRestart || s.globalPausedAll) return@launch
      val list = db.downloadDao().getAllOnce()
      val active = list.filter { it.status == TransferStatus.DOWNLOADING || it.status == TransferStatus.QUEUED }
      if (active.isNotEmpty() && app.httpDownloadEngine.evaluateBlockingRule(s) == null) {
        withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
        app.httpDownloadEngine.scheduleQueue(s)
      }
    }
  }

  fun addLinkFromInput(rawInput: String, referer: String = "", userAgent: String = "") {
    val trimmed = rawInput.trim()
    if (trimmed.isBlank()) return
    val normalized =
      if (!trimmed.contains("://") && !TorrentParser.isMagnetUri(trimmed)) "https://$trimmed" else trimmed

    _clipboardLink.value = null
    val curSettings = settings.value

    if (TorrentParser.isMagnetUri(normalized)) {
      val parsed = TorrentParser.parseMagnet(normalized)
      if (parsed != null) {
        if (curSettings.addWithoutAsking) {
          confirmTorrentDownload(parsed, parsed.files)
        } else {
          viewModelScope.launch(Dispatchers.IO) {
            val dup = db.downloadDao().getByUrl(normalized) != null
            _pendingTorrent.value = PendingTorrentDialog(parsed, dup)
          }
        }
      } else {
        _snackbarMessages.tryEmit("Invalid magnet URI")
      }
      return
    }

    if (TorrentParser.isTorrentUrl(normalized)) {
      viewModelScope.launch(Dispatchers.IO) {
        val bytes =
          runCatching {
              app.okHttpClient
                .newCall(okhttp3.Request.Builder().url(normalized).build())
                .execute()
                .use { it.body?.bytes() }
            }
            .getOrNull()
        val parsed = bytes?.let { TorrentParser.parseTorrentBytes(it, normalized) }
        if (parsed != null) {
          if (curSettings.addWithoutAsking) {
            confirmTorrentDownload(parsed, parsed.files)
          } else {
            val dup = db.downloadDao().getByUrl(normalized) != null
            _pendingTorrent.value = PendingTorrentDialog(parsed, dup)
          }
        } else {
          _snackbarMessages.tryEmit("Could not parse .torrent metadata")
        }
      }
      return
    }

    viewModelScope.launch(Dispatchers.IO) {
      if (app.hlsDashEngine.isHls(normalized) ||
        app.hlsDashEngine.isDash(normalized) ||
        app.videoExtractorEngine.isLikelyMediaPage(normalized)) {
        _snackbarMessages.tryEmit("Inspecting media formats...")
        val extraction = app.videoExtractorEngine.extract(normalized)
        if (extraction.formats.isNotEmpty() || app.videoExtractorEngine.isLikelyMediaPage(normalized)) {
          val askEachTime = curSettings.videoDefaultQuality.equals("Ask each time", true)
          if (!askEachTime && curSettings.addWithoutAsking && extraction.formats.isNotEmpty()) {
            val preferred = pickPreferredExtractedFormat(extraction.formats, curSettings)
            startExtractedFormat(extraction.title, normalized, preferred)
          } else {
            _pendingExtraction.value = PendingExtractionDialog(extraction)
          }
          return@launch
        }
      }

      val kind =
        when {
          app.hlsDashEngine.isHls(normalized) -> TransferKind.HLS
          app.hlsDashEngine.isDash(normalized) -> TransferKind.DASH
          else -> TransferKind.DIRECT
        }
      enqueueDirectDownload(
        title = FormatUtils.guessFileName(normalized),
        url = normalized,
        kind = kind,
        referer = referer,
        userAgent = userAgent
      )
    }
  }

  private fun pickPreferredExtractedFormat(
    formats: List<com.example.engine.ExtractedMediaFormat>,
    s: UdmSettings
  ): com.example.engine.ExtractedMediaFormat {
    if (s.videoSaveAs.equals("Audio", true)) {
      return formats.firstOrNull { it.isAudioOnly } ?: formats.first()
    }
    val targetH = s.videoDefaultQuality.removeSuffix("p").toIntOrNull()
    val videos = formats.filter { !it.isAudioOnly }
    if (targetH != null && videos.isNotEmpty()) {
      return videos.firstOrNull {
        val h = it.quality.removeSuffix("p").toIntOrNull()
        h != null && h <= targetH
      } ?: videos.first()
    }
    return formats.first()
  }

  fun openTorrentDocument(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val bytes =
        runCatching { app.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
      if (bytes == null) {
        _snackbarMessages.tryEmit("Unable to read .torrent file")
        return@launch
      }
      val parsed = TorrentParser.parseTorrentBytes(bytes, uri.toString())
      if (parsed == null) {
        _snackbarMessages.tryEmit("Invalid .torrent file")
        return@launch
      }
      if (settings.value.addWithoutAsking) {
        confirmTorrentDownload(parsed, parsed.files)
      } else {
        val dup = db.downloadDao().getAllOnce().any { it.metadataJson.contains(parsed.infoHash) }
        _pendingTorrent.value = PendingTorrentDialog(parsed, dup)
      }
    }
  }

  fun dismissTorrentDialog() {
    _pendingTorrent.value = null
  }

  fun confirmTorrentDownload(
    torrent: com.example.engine.ParsedTorrent,
    selectedFiles: List<TorrentFileEntry>
  ) {
    _pendingTorrent.value = null
    viewModelScope.launch(Dispatchers.IO) {
      val chosen = selectedFiles.filter { it.selected }
      val totalSelected = chosen.sumOf { it.sizeBytes.coerceAtLeast(0L) }
      val filesArr = JSONArray()
      chosen.forEach { f ->
        filesArr.put(JSONObject().apply { put("path", f.path); put("size", f.sizeBytes); put("priority", f.priority) })
      }
      val meta =
        JSONObject()
          .apply {
            put("infoHash", torrent.infoHash)
            put("trackers", JSONArray(torrent.trackers))
            put("files", filesArr)
          }
          .toString()

      val s = settings.value
      val rdToken = SecureCrypto.decrypt(s.realDebridTokenEnc)
      val entity =
        DownloadEntity(
          id = UUID.randomUUID().toString(),
          title = torrent.name,
          url = torrent.rawUriOrPath,
          mimeType = "application/x-bittorrent",
          kind = TransferKind.TORRENT,
          status = if (rdToken.isNotBlank()) TransferStatus.INITIALIZING else TransferStatus.QUEUED,
          totalBytes = if (totalSelected > 0) totalSelected else torrent.totalBytes,
          metadataJson = meta,
          errorMessage =
            if (rdToken.isNotBlank()) ""
            else "Metadata parsed (${chosen.size} files, ${torrent.trackers.size} trackers). Connect Debrid in Settings for cloud cache retrieval."
        )
      db.downloadDao().upsert(entity)

      if (rdToken.isNotBlank() && torrent.isMagnet) {
        val res = app.debridClient.submitMagnetToRealDebrid(s.realDebridTokenEnc, torrent.rawUriOrPath)
        res.onSuccess { rdId ->
          db.downloadDao().upsert(entity.copy(status = TransferStatus.DOWNLOADING, errorMessage = "Debrid job #$rdId queued"))
        }.onFailure { err ->
          db.downloadDao().upsert(entity.copy(status = TransferStatus.ERROR, errorMessage = err.message ?: "Debrid error"))
        }
      }
    }
  }

  fun dismissExtractionDialog() {
    _pendingExtraction.value = null
  }

  fun startExtractedFormat(
    title: String,
    pageUrl: String,
    format: com.example.engine.ExtractedMediaFormat
  ) {
    _pendingExtraction.value = null
    val ext =
      when {
        format.isStream -> ".ts"
        format.isAudioOnly ->
          when (settings.value.audioDefaultFormat) {
            "Opus" -> ".opus"
            "M4A" -> ".m4a"
            else -> ".mp3"
          }
        else -> ".mp4"
      }
    val safeTitle = FormatUtils.sanitizeFileName(title).let { if (it.contains('.')) it else "$it$ext" }
    val kind =
      when {
        format.url.contains(".m3u8", true) -> TransferKind.HLS
        format.url.contains(".mpd", true) -> TransferKind.DASH
        format.isAudioOnly -> TransferKind.AUDIO
        else -> TransferKind.VIDEO
      }
    enqueueDirectDownload(
      title = safeTitle,
      url = format.url,
      kind = kind,
      sourcePageUrl = pageUrl,
      referer = pageUrl
    )
  }

  fun openDownloadConfirm(confirm: PendingDownloadConfirm) {
    _pendingDownloadConfirm.value = confirm
  }

  fun dismissDownloadConfirm() {
    _pendingDownloadConfirm.value = null
  }

  suspend fun probeDownloadConfirmUrl(
    url: String,
    referer: String,
    userAgent: String,
    proxyAddress: String = ""
  ): UrlProbeResult =
    withContext(Dispatchers.IO) {
      app.httpDownloadEngine.probeUrl(
        url = url,
        referer = referer,
        userAgent = userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA },
        proxyAddress = proxyAddress
      )
    }

  fun getStorageStats(): StorageStats = app.httpDownloadEngine.storageStats()

  fun getDefaultDownloadFolderPath(fileName: String, mimeType: String): String {
    val s = settings.value
    if (s.storageTreeUri.isNotBlank()) return s.storageTreeUri
    val category = if (s.sortByTypeSubfolders) FormatUtils.categorySubfolder(fileName, mimeType) else ""
    return app.httpDownloadEngine.publicDownloadDir(category).absolutePath
  }

  fun getSaveFolderPresets(): List<String> {
    app.httpDownloadEngine.ensurePublicCategorySubfolders()
    val dirs =
      FormatUtils.DEFAULT_TYPE_SUBFOLDERS.map { cat ->
        app.httpDownloadEngine.publicDownloadDir(cat)
      } + app.httpDownloadEngine.publicDownloadDir("")
    return dirs.map { it.absolutePath }.distinct()
  }

  private fun resolveCategoryFromSavePath(
    savePathOrTreeUri: String,
    finalTitle: String,
    mimeType: String,
    sortByTypeSubfolders: Boolean
  ): String {
    val cleanPath = savePathOrTreeUri.trimEnd('/', '\\')
    val publicRootPath = app.httpDownloadEngine.publicUdmRootDir().absolutePath.trimEnd('/', '\\')
    return when {
      cleanPath.startsWith("content://", ignoreCase = true) -> {
        if (sortByTypeSubfolders) FormatUtils.categorySubfolder(finalTitle, mimeType) else "__ROOT__"
      }
      cleanPath.isBlank() -> {
        if (sortByTypeSubfolders) FormatUtils.categorySubfolder(finalTitle, mimeType) else "__ROOT__"
      }
      cleanPath.equals(publicRootPath, ignoreCase = true) -> "__ROOT__"
      else -> {
        val matched =
          FormatUtils.DEFAULT_TYPE_SUBFOLDERS.firstOrNull { cat ->
            cleanPath.endsWith("/$cat", ignoreCase = true) || cleanPath.equals(cat, ignoreCase = true)
          }
        matched ?: if (sortByTypeSubfolders) FormatUtils.categorySubfolder(finalTitle, mimeType) else "__ROOT__"
      }
    }
  }

  fun submitConfirmedDownload(
    url: String,
    fileNameStem: String,
    fileExtension: String,
    savePathOrTreeUri: String,
    wifiOnly: Boolean,
    retryEnabled: Boolean,
    useProxy: Boolean,
    proxyAddress: String,
    hiddenFile: Boolean,
    useAdvancedMethod: Boolean,
    partsCount: Int,
    useSystemDownloadManager: Boolean,
    sourcePageUrl: String,
    referer: String,
    userAgent: String,
    mimeType: String,
    kind: TransferKind,
    totalBytes: Long,
    startImmediately: Boolean
  ) {
    _pendingDownloadConfirm.value = null
    val cleanUrl = url.trim()
    if (cleanUrl.isBlank()) return

    val cleanStem = fileNameStem.trim().removePrefix(".")
    val cleanExt = fileExtension.trim().removePrefix(".")
    val rawName =
      when {
        cleanStem.isBlank() && cleanExt.isBlank() -> FormatUtils.guessFileName(cleanUrl, mimeType = mimeType)
        cleanExt.isBlank() -> cleanStem
        else -> "$cleanStem.$cleanExt"
      }
    val prefixedName = if (hiddenFile && !rawName.startsWith(".")) ".$rawName" else rawName
    val finalTitle = FormatUtils.sanitizeFileName(prefixedName)

    if (useSystemDownloadManager) {
      val s = settings.value
      val sub = resolveCategoryFromSavePath(savePathOrTreeUri, finalTitle, mimeType, s.sortByTypeSubfolders)
      val dmSub = if (sub == "__ROOT__") "" else sub
      val result =
        app.httpDownloadEngine.enqueueViaSystemDownloadManager(
          title = finalTitle,
          url = cleanUrl,
          referer = referer,
          userAgent = userAgent,
          mimeType = mimeType,
          wifiOnly = wifiOnly,
          categorySubfolder = dmSub
        )
      result
        .onSuccess { dmId ->
          _snackbarMessages.tryEmit("System DownloadManager #$dmId started: $finalTitle")
        }
        .onFailure { err ->
          _snackbarMessages.tryEmit("System DownloadManager error: ${err.message ?: "Unavailable"}")
        }
      return
    }

    viewModelScope.launch(Dispatchers.IO) {
      val s = settings.value
      val isSafTree = savePathOrTreeUri.startsWith("content://", ignoreCase = true)
      val selectedSubfolder =
        resolveCategoryFromSavePath(savePathOrTreeUri, finalTitle, mimeType, s.sortByTypeSubfolders)
      val stagingCat = if (selectedSubfolder == "__ROOT__") "" else selectedSubfolder
      val stagingDir =
        if (stagingCat.isNotBlank()) File(app.httpDownloadEngine.baseDownloadDir(), stagingCat)
        else app.httpDownloadEngine.baseDownloadDir()
      if (!stagingDir.exists()) stagingDir.mkdirs()

      var stagingFile = File(stagingDir, finalTitle)
      val pubCheckDir = app.httpDownloadEngine.publicDownloadDir(stagingCat)
      if (stagingFile.exists() || File(pubCheckDir, finalTitle).exists()) {
        val stem = finalTitle.substringBeforeLast('.', finalTitle)
        val ext = if (finalTitle.contains('.')) ".${finalTitle.substringAfterLast('.')}" else ""
        var idx = 1
        while ((stagingFile.exists() || File(pubCheckDir, stagingFile.name).exists()) && idx < 500) {
          stagingFile = File(stagingDir, "$stem ($idx)$ext")
          idx++
        }
      }

      val resolvedKind =
        when {
          kind == TransferKind.HLS || app.hlsDashEngine.isHls(cleanUrl, mimeType) -> TransferKind.HLS
          kind == TransferKind.DASH || app.hlsDashEngine.isDash(cleanUrl, mimeType) -> TransferKind.DASH
          else -> kind
        }

      val encodedMeta =
        HttpDownloadEngine.encodeItemOptions(
          ItemDownloadOptions(
            wifiOnly = wifiOnly,
            retryEnabled = retryEnabled,
            proxyAddress = if (useProxy) proxyAddress.trim() else "",
            customTreeUri = if (isSafTree) savePathOrTreeUri else "",
            targetSubfolder = selectedSubfolder
          )
        )

      val effectiveParts = if (useAdvancedMethod) partsCount.coerceIn(1, 32) else 1
      val id = UUID.randomUUID().toString()
      val entity =
        DownloadEntity(
          id = id,
          title = stagingFile.name,
          url = cleanUrl,
          originalUrl = cleanUrl,
          sourcePageUrl = sourcePageUrl,
          referer = referer,
          userAgent = userAgent,
          mimeType = mimeType,
          kind = resolvedKind,
          status = if (startImmediately) TransferStatus.QUEUED else TransferStatus.PAUSED,
          totalBytes = totalBytes.coerceAtLeast(-1L),
          partsCount = effectiveParts,
          filePath = if (isSafTree) "" else stagingFile.absolutePath,
          safUri = "",
          metadataJson = encodedMeta,
          isPausedByRule = false,
          pausedReason = if (!startImmediately) "Added paused by user" else ""
        )

      if (!startImmediately) {
        db.downloadDao().upsert(entity)
        _snackbarMessages.tryEmit("Added to queue (paused): ${entity.title}")
        return@launch
      }

      val ruleReason = app.httpDownloadEngine.evaluateBlockingRuleForItem(entity, s)
      if (ruleReason != null) {
        db.downloadDao().upsert(entity.copy(status = TransferStatus.PAUSED, isPausedByRule = true, pausedReason = ruleReason))
        _snackbarMessages.tryEmit("Queued ($ruleReason)")
        return@launch
      }
      withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
      app.httpDownloadEngine.enqueueAndStart(entity, s)
      _snackbarMessages.tryEmit("Started: ${entity.title}")
    }
  }

  fun enqueueDirectDownload(
    title: String,
    url: String,
    kind: TransferKind = TransferKind.DIRECT,
    sourcePageUrl: String = "",
    referer: String = "",
    userAgent: String = "",
    mimeType: String = "application/octet-stream"
  ) {
    viewModelScope.launch(Dispatchers.IO) {
      val s = settings.value
      val id = UUID.randomUUID().toString()
      val entity =
        DownloadEntity(
          id = id,
          title = FormatUtils.sanitizeFileName(title),
          url = url,
          originalUrl = url,
          sourcePageUrl = sourcePageUrl,
          referer = referer,
          userAgent = userAgent,
          mimeType = mimeType,
          kind = kind,
          status = TransferStatus.QUEUED,
          partsCount = s.partsCount
        )
      val ruleReason = app.httpDownloadEngine.evaluateBlockingRule(s)
      if (ruleReason != null) {
        db.downloadDao().upsert(entity.copy(status = TransferStatus.PAUSED, isPausedByRule = true, pausedReason = ruleReason))
        _snackbarMessages.tryEmit("Queued ($ruleReason)")
        return@launch
      }
      withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
      app.httpDownloadEngine.enqueueAndStart(entity, s)
      _snackbarMessages.tryEmit("Added: ${entity.title}")
    }
  }

  fun togglePauseResume(item: DownloadEntity) {
    if (item.status == TransferStatus.PAUSING) return
    val s = settings.value
    if (item.status.isActive) {
      app.httpDownloadEngine.pause(item.id)
    } else {
      viewModelScope.launch(Dispatchers.IO) {
        val ruleReason = app.httpDownloadEngine.evaluateBlockingRule(s)
        if (ruleReason != null) {
          _snackbarMessages.tryEmit(ruleReason)
        } else {
          db.downloadDao().updateStatus(item.id, TransferStatus.QUEUED)
          withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
          app.httpDownloadEngine.startOrResume(item, s)
        }
      }
    }
  }

  fun pauseAll() {
    viewModelScope.launch(Dispatchers.IO) {
      app.settingsStore.update { it.copy(globalPausedAll = true) }
      app.httpDownloadEngine.pauseAll()
    }
  }

  fun resumeAll() {
    viewModelScope.launch(Dispatchers.IO) {
      app.settingsStore.update { it.copy(globalPausedAll = false) }
      val s = settings.value.copy(globalPausedAll = false)
      withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
      app.httpDownloadEngine.resumeAll(s)
    }
  }

  fun restartTransfer(item: DownloadEntity) {
    DownloadForegroundService.ensureStarted(app)
    app.httpDownloadEngine.restart(item, settings.value)
  }

  fun removeTransfer(item: DownloadEntity, deleteFile: Boolean) {
    app.httpDownloadEngine.cancelAndRemove(item, deleteFile)
  }

  fun renameTransferFile(item: DownloadEntity, newName: String) {
    val sanitized = FormatUtils.sanitizeFileName(newName)
    viewModelScope.launch(Dispatchers.IO) {
      var updatedPath = item.filePath
      if (item.safUri.isNotBlank()) {
        runCatching {
          val uri = Uri.parse(item.safUri)
          val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, sanitized) }
          app.contentResolver.update(uri, values, null, null)
        }
      }
      if (item.filePath.isNotBlank()) {
        val oldFile = File(item.filePath)
        if (oldFile.exists()) {
          val dest = File(oldFile.parentFile, sanitized)
          if (oldFile.renameTo(dest)) updatedPath = dest.absolutePath
        } else if (oldFile.parentFile != null) {
          updatedPath = File(oldFile.parentFile, sanitized).absolutePath
        }
      }
      db.downloadDao().upsert(item.copy(title = sanitized, filePath = updatedPath))
    }
  }

  fun refreshDownloadLink(item: DownloadEntity, newUrl: String) {
    viewModelScope.launch(Dispatchers.IO) {
      val probe = app.httpDownloadEngine.probeUrl(newUrl, item.referer, item.userAgent)
      if (!probe.isAccessible) {
        _snackbarMessages.tryEmit("Replacement link unreachable: ${probe.errorMessage}")
        return@launch
      }
      val sameIdentity =
        (item.totalBytes > 0 && probe.totalBytes == item.totalBytes) ||
          (item.eTag.isNotBlank() && item.eTag == probe.eTag)
      if (sameIdentity || item.downloadedBytes == 0L) {
        val updated =
          item.copy(
            url = probe.finalUrl,
            eTag = probe.eTag,
            lastModified = probe.lastModified,
            supportsRange = probe.supportsRange,
            status = TransferStatus.QUEUED,
            errorMessage = ""
          )
        db.downloadDao().upsert(updated)
        withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
        app.httpDownloadEngine.startOrResume(updated, settings.value)
      } else {
        _pendingRelink.value =
          PendingRelinkDialog(
            downloadId = item.id,
            oldTitle = item.title,
            newUrl = probe.finalUrl,
            newSize = probe.totalBytes,
            oldSize = item.totalBytes,
            identityMatches = false
          )
      }
    }
  }

  fun confirmRelink(keepProgress: Boolean) {
    val dlg = _pendingRelink.value ?: return
    _pendingRelink.value = null
    viewModelScope.launch(Dispatchers.IO) {
      val item = db.downloadDao().getById(dlg.downloadId) ?: return@launch
      if (keepProgress) {
        val updated = item.copy(url = dlg.newUrl, status = TransferStatus.QUEUED, errorMessage = "")
        db.downloadDao().upsert(updated)
        withContext(Dispatchers.Main) { DownloadForegroundService.ensureStarted(app) }
        app.httpDownloadEngine.startOrResume(updated, settings.value)
      } else {
        app.httpDownloadEngine.restart(item.copy(url = dlg.newUrl), settings.value)
      }
    }
  }

  fun dismissRelinkDialog() {
    _pendingRelink.value = null
  }

  private fun resolveShareableUri(item: DownloadEntity): Uri? {
    if (item.safUri.isNotBlank()) {
      val contentUri = Uri.parse(item.safUri)
      val readable =
        runCatching {
          app.contentResolver.openAssetFileDescriptor(contentUri, "r")?.use { true } ?: false
        }.getOrDefault(false)
      if (readable) return contentUri
    }
    if (item.filePath.isNotBlank()) {
      val file = File(item.filePath)
      if (file.exists()) {
        return runCatching {
          FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        }.getOrNull()
      }
    }
    return null
  }

  fun openDownloadedFile(item: DownloadEntity): Intent? {
    val uri = resolveShareableUri(item)
    if (uri == null) {
      _snackbarMessages.tryEmit("File not found on storage")
      return null
    }
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun shareDownloadedFile(item: DownloadEntity): Intent? {
    val uri = resolveShareableUri(item)
    if (uri == null) {
      _snackbarMessages.tryEmit("File not found on storage")
      return null
    }
    return Intent(Intent.ACTION_SEND).apply {
      type = item.mimeType.ifBlank { "*/*" }
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  fun copyToClipboard(label: String, value: String) {
    val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, value))
    _snackbarMessages.tryEmit("Copied to clipboard")
  }

  // --- Search ---

  fun updateSearchQuery(query: String) {
    _searchState.update { it.copy(query = query) }
  }

  fun selectSearchCategory(cat: String) {
    _searchState.update { it.copy(selectedCategory = cat) }
    if (_searchState.value.query.isNotBlank()) runSearch()
  }

  fun updateSearchSort(sortBy: String, minSeeders: Int) {
    _searchState.update { it.copy(sortBy = sortBy, minSeeders = minSeeders) }
  }

  fun runSearch(customQuery: String? = null) {
    val q = (customQuery ?: _searchState.value.query).trim()
    if (q.isBlank()) return
    searchJob?.cancel()
    val s = settings.value
    _searchState.update { it.copy(query = q, isSearching = true, results = emptyList()) }
    searchJob =
      viewModelScope.launch(Dispatchers.IO) {
        db.recentSearchDao().upsert(RecentSearchEntity(query = q, category = _searchState.value.selectedCategory))
        val results =
          app.searchEngine.searchParallel(
            query = q,
            category = _searchState.value.selectedCategory,
            timeoutSec = s.searchTimeoutSec,
            resultsPerSource = s.resultsPerSource,
            hideDeadTorrents = s.hideDeadTorrents,
            trustedUploadersOnly = s.trustedUploadersOnly,
            includeAdult = s.showAdultSources
          ) { statuses ->
            _searchState.update { it.copy(providerStatuses = statuses) }
          }
        _searchState.update { it.copy(isSearching = false, results = results) }
      }
  }

  fun clearRecentSearches() {
    viewModelScope.launch(Dispatchers.IO) { db.recentSearchDao().clearAll() }
  }

  fun addSearchResult(item: SearchResultItem) {
    addLinkFromInput(item.downloadUrl)
    _currentTab.value = MainTab.TRANSFERS
  }

  // --- Browser Tab Management ---

  private fun restoreSavedTabs() {
    viewModelScope.launch(Dispatchers.IO) {
      val s = app.settingsStore.settingsFlow.first()
      if (!s.rememberTabsOnExit) return@launch
      val saved = db.browserTabDao().getSavedNormalTabs()
      if (saved.isNotEmpty()) {
        val mapped =
          saved.map {
            BrowserTabState(id = it.id, title = it.title, url = it.url, isIncognito = false)
          }
        val active = saved.firstOrNull { it.isActive }?.id ?: mapped.first().id
        _browserTabs.value = mapped
        _activeBrowserTabId.value = active
      }
    }
  }

  fun persistNormalTabs() {
    viewModelScope.launch(Dispatchers.IO) {
      val activeId = _activeBrowserTabId.value
      val normal =
        _browserTabs.value
          .filter { !it.isIncognito }
          .mapIndexed { idx, t ->
            BrowserTabEntity(
              id = t.id,
              title = t.title,
              url = t.url,
              sortOrder = idx,
              isIncognito = false,
              isActive = t.id == activeId
            )
          }
      db.browserTabDao().clearAll()
      if (normal.isNotEmpty()) db.browserTabDao().saveTabs(normal)
    }
  }

  fun newBrowserTab(
    url: String = "",
    incognito: Boolean = false,
    switchToTab: Boolean = true
  ) {
    val tab =
      BrowserTabState(
        id = UUID.randomUUID().toString(),
        title = if (incognito) "Private Tab" else "New Tab",
        url = url,
        isIncognito = incognito,
        desktopMode = settings.value.desktopModeDefault
      )
    _browserTabs.update { it + tab }
    if (switchToTab) {
      _activeBrowserTabId.value = tab.id
    }
    if (!incognito) persistNormalTabs()
  }

  fun switchBrowserTab(tabId: String) {
    if (_browserTabs.value.any { it.id == tabId }) {
      _activeBrowserTabId.value = tabId
      persistNormalTabs()
    }
  }

  fun closeBrowserTab(tabId: String) {
    val list = _browserTabs.value
    val idx = list.indexOfFirst { it.id == tabId }
    if (idx == -1) return
    webViewPool.remove(tabId)?.destroy()
    val remaining = list.filterNot { it.id == tabId }
    if (remaining.isEmpty()) {
      val fresh = BrowserTabState(id = UUID.randomUUID().toString())
      _browserTabs.value = listOf(fresh)
      _activeBrowserTabId.value = fresh.id
    } else {
      _browserTabs.value = remaining
      if (_activeBrowserTabId.value == tabId) {
        val nextIdx = (idx - 1).coerceAtLeast(0).coerceAtMost(remaining.lastIndex)
        _activeBrowserTabId.value = remaining[nextIdx].id
      }
    }
    persistNormalTabs()
  }

  fun closeOtherTabs(keepTabId: String) {
    val kept = _browserTabs.value.firstOrNull { it.id == keepTabId } ?: return
    _browserTabs.value.filter { it.id != keepTabId }.forEach { webViewPool.remove(it.id)?.destroy() }
    _browserTabs.value = listOf(kept)
    _activeBrowserTabId.value = kept.id
    persistNormalTabs()
  }

  fun closeAllTabs() {
    _browserTabs.value.forEach { webViewPool.remove(it.id)?.destroy() }
    val fresh = BrowserTabState(id = UUID.randomUUID().toString())
    _browserTabs.value = listOf(fresh)
    _activeBrowserTabId.value = fresh.id
    persistNormalTabs()
  }

  fun reorderBrowserTabs(fromIndex: Int, toIndex: Int) {
    _browserTabs.update { list ->
      if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update list
      val mutable = list.toMutableList()
      val moved = mutable.removeAt(fromIndex)
      mutable.add(toIndex, moved)
      mutable
    }
    persistNormalTabs()
  }

  fun updateTabState(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
    _browserTabs.update { list -> list.map { if (it.id == tabId) transform(it) else it } }
  }

  fun recoverCrashedTabWebView(tabId: String, didCrash: Boolean) {
    viewModelScope.launch(Dispatchers.Main) {
      webViewPool.remove(tabId)?.let { dead ->
        runCatching {
          (dead.parent as? android.view.ViewGroup)?.removeView(dead)
          dead.destroy()
        }
      }
      _browserTabs.update { list ->
        list.map { tab ->
          if (tab.id != tabId) tab
          else tab.copy(
            isLoading = tab.url.isNotBlank(),
            renderGeneration = tab.renderGeneration + 1,
            softwareLayerFallback = tab.softwareLayerFallback || didCrash
          )
        }
      }
    }
  }

  fun showPopupPrompt(tabId: String, sourceHost: String, targetUrl: String) {
    _pendingPopupPrompt.value = PendingPopupPrompt(tabId, sourceHost, targetUrl)
  }

  fun dismissPopupPrompt() {
    _pendingPopupPrompt.value = null
  }

  fun logBlockedPopup(sourceHost: String, targetUrl: String, reason: String) {
    viewModelScope.launch(Dispatchers.IO) {
      app.adBlockEngine.logBlockedPopup(sourceHost, targetUrl, reason)
    }
  }

  fun clearBlockedPopups() {
    viewModelScope.launch(Dispatchers.IO) { db.blockedPopupDao().clearAll() }
  }

  fun switchDetectionServerSession(
    tabId: String,
    serverIdentity: String,
    pageUrl: String,
    videoPageIdentity: String = ""
  ): String {
    tabInspectJobs.remove(tabId)?.cancel()
    _isScanningBrowserMedia.value = false
    val newSessionId = "${tabId}_s${detectionSessionCounter.incrementAndGet()}"
    val cleanServer = serverIdentity.ifBlank { "default" }
    _browserTabs.update { list ->
      list.map { tab ->
        if (tab.id != tabId) tab
        else tab.copy(
          activeDetectionSession =
            DetectionSession(
              sessionId = newSessionId,
              tabId = tabId,
              pageUrl = pageUrl.ifBlank { tab.url },
              videoPageIdentity = videoPageIdentity.ifBlank { tab.title },
              serverIdentity = cleanServer,
              createdAt = System.currentTimeMillis(),
              streams = emptyList(),
              status = DetectionSessionStatus.ACTIVE
            )
        )
      }
    }
    return newSessionId
  }

  fun dismissDetectedMedia(tabId: String, mediaUrl: String) {
    _browserTabs.update { list ->
      list.map { tab ->
        if (tab.id != tabId) tab
        else {
          val filtered = tab.activeDetectionSession.streams.filterNot { it.url == mediaUrl }
          tab.copy(activeDetectionSession = tab.activeDetectionSession.copy(streams = filtered))
        }
      }
    }
  }

  fun clearDetectedMedia(tabId: String) {
    tabInspectJobs.remove(tabId)?.cancel()
    _isScanningBrowserMedia.value = false
    _browserTabs.update { list ->
      list.map { tab ->
        if (tab.id != tabId) tab
        else tab.copy(activeDetectionSession = tab.activeDetectionSession.copy(streams = emptyList()))
      }
    }
  }

  fun recordDetectedMedia(
    tabId: String,
    candidate: DetectedMediaItem,
    expectedSessionId: String? = null
  ) {
    _browserTabs.update { list ->
      list.map { tab ->
        if (tab.id != tabId) tab
        else {
          val session = tab.activeDetectionSession
          if (expectedSessionId != null && session.sessionId != expectedSessionId) {
            // Stale async detection callback from superseded server session: ignore cleanly
            tab
          } else {
            val taggedCandidate =
              if (candidate.serverIdentity.isBlank()) candidate.copy(serverIdentity = session.serverIdentity)
              else candidate
            val exists = session.streams.any { it.url == taggedCandidate.url }
            if (exists) tab
            else {
              val updatedStreams = listOf(taggedCandidate) + session.streams.take(47)
              tab.copy(activeDetectionSession = session.copy(streams = updatedStreams))
            }
          }
        }
      }
    }
  }

  fun inspectTabMediaDownloads(tabId: String) {
    val tab = _browserTabs.value.firstOrNull { it.id == tabId } ?: return
    if (tab.url.isBlank() || tab.url.startsWith("about:")) return
    val targetSession = tab.activeDetectionSession
    val expectedSessionId = targetSession.sessionId
    tabInspectJobs.remove(tabId)?.cancel()
    val job =
      viewModelScope.launch(Dispatchers.IO) {
        _isScanningBrowserMedia.value = true
        _browserTabs.update { list ->
          list.map { t ->
            if (t.id == tabId && t.activeDetectionSession.sessionId == expectedSessionId) {
              t.copy(activeDetectionSession = t.activeDetectionSession.copy(status = DetectionSessionStatus.SCANNING))
            } else t
          }
        }
        try {
          val existingStreams = targetSession.streams.filter { it.isStream }.toList()
          existingStreams.forEach { stream ->
            if (_browserTabs.value.firstOrNull { it.id == tabId }?.activeDetectionSession?.sessionId != expectedSessionId) {
              return@launch
            }
            val headers =
              buildMap {
                if (stream.referer.isNotBlank()) put("Referer", stream.referer)
                if (stream.userAgent.isNotBlank()) put("User-Agent", stream.userAgent)
              }
            val variants =
              when {
                app.hlsDashEngine.isHls(stream.url) -> app.hlsDashEngine.inspectHlsVariants(stream.url, headers)
                app.hlsDashEngine.isDash(stream.url) -> app.hlsDashEngine.inspectDashVariants(stream.url, headers)
                else -> emptyList()
              }
            variants.forEach { v ->
              val qLabel = v.resolution.ifBlank { if (v.isAudioOnly) "Audio" else stream.qualityHint }
              recordDetectedMedia(
                tabId = tabId,
                expectedSessionId = expectedSessionId,
                candidate =
                  DetectedMediaItem(
                    url = v.url,
                    title = stream.title.ifBlank { tab.title },
                    mimeType = v.mimeType,
                    extension = if (v.isAudioOnly) "m4a" else "mp4",
                    sizeBytes = stream.sizeBytes,
                    qualityHint = qLabel,
                    referer = tab.url,
                    userAgent = stream.userAgent,
                    isAudio = v.isAudioOnly,
                    isStream = true,
                    serverIdentity = targetSession.serverIdentity
                  )
              )
            }
          }

          val extraction = app.videoExtractorEngine.extract(tab.url)
          if (_browserTabs.value.firstOrNull { it.id == tabId }?.activeDetectionSession?.sessionId != expectedSessionId) {
            return@launch
          }
          extraction.formats.forEach { f ->
            val ext =
              when {
                f.isStream -> "m3u8"
                f.isAudioOnly -> "mp3"
                f.mimeType.contains("webm", true) -> "webm"
                else -> "mp4"
              }
            recordDetectedMedia(
              tabId = tabId,
              expectedSessionId = expectedSessionId,
              candidate =
                DetectedMediaItem(
                  url = f.url,
                  title = extraction.title.ifBlank { tab.title },
                  mimeType = f.mimeType,
                  extension = ext,
                  sizeBytes = f.estimatedBytes,
                  qualityHint = f.quality,
                  referer = tab.url,
                  userAgent = VideoExtractorEngine.DEFAULT_UA,
                  isAudio = f.isAudioOnly,
                  isStream = f.isStream,
                  serverIdentity = targetSession.serverIdentity
                )
            )
          }
        } catch (_: Throwable) {
        } finally {
          _browserTabs.update { list ->
            list.map { t ->
              if (t.id == tabId && t.activeDetectionSession.sessionId == expectedSessionId) {
                t.copy(activeDetectionSession = t.activeDetectionSession.copy(status = DetectionSessionStatus.ACTIVE))
              } else t
            }
          }
          _isScanningBrowserMedia.value = false
        }
      }
    tabInspectJobs[tabId] = job
  }

  fun recordPageResource(tabId: String, resourceUrl: String) {
    _browserTabs.update { list ->
      list.map { tab ->
        if (tab.id != tabId || tab.pageResources.contains(resourceUrl) || tab.pageResources.size >= 80) tab
        else tab.copy(pageResources = tab.pageResources + resourceUrl)
      }
    }
  }

  fun recordHistoryIfAllowed(tab: BrowserTabState, title: String, url: String) {
    if (!settings.value.saveBrowserHistory || tab.isIncognito || url.isBlank() || url.startsWith("about:")) return
    viewModelScope.launch(Dispatchers.IO) {
      db.historyDao().insert(HistoryEntity(title = title.ifBlank { url }, url = url))
      persistNormalTabs()
    }
  }

  fun toggleBookmark(title: String, url: String) {
    if (url.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      if (db.bookmarkDao().isBookmarked(url)) {
        db.bookmarkDao().deleteByUrl(url)
        _snackbarMessages.tryEmit("Bookmark removed")
      } else {
        db.bookmarkDao().upsert(BookmarkEntity(title = title.ifBlank { url }, url = url))
        _snackbarMessages.tryEmit("Bookmarked")
      }
    }
  }

  fun removeBookmark(id: Long) {
    viewModelScope.launch(Dispatchers.IO) { db.bookmarkDao().deleteById(id) }
  }

  fun deleteHistoryItem(id: Long) {
    viewModelScope.launch(Dispatchers.IO) { db.historyDao().deleteById(id) }
  }

  fun clearHistory() {
    viewModelScope.launch(Dispatchers.IO) { db.historyDao().clearAll() }
  }

  fun toggleSiteAdBlock(host: String) {
    if (host.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val current = db.siteRuleDao().getForHost(host) ?: SiteRuleEntity(host = host)
      val next = current.copy(adBlockDisabled = !current.adBlockDisabled, updatedAt = System.currentTimeMillis())
      db.siteRuleDao().upsert(next)
      app.adBlockEngine.updateSiteRuleInCache(next)
      _snackbarMessages.tryEmit(if (next.adBlockDisabled) "Adblocker disabled on $host" else "Adblocker enabled on $host")
    }
  }

  fun setSitePopupPolicy(host: String, policy: String) {
    if (host.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val current = db.siteRuleDao().getForHost(host) ?: SiteRuleEntity(host = host)
      val next = current.copy(popupPolicy = policy, updatedAt = System.currentTimeMillis())
      db.siteRuleDao().upsert(next)
      app.adBlockEngine.updateSiteRuleInCache(next)
    }
  }

  fun deleteSiteRule(host: String) {
    viewModelScope.launch(Dispatchers.IO) {
      db.siteRuleDao().deleteByHost(host)
      app.adBlockEngine.removeSiteRuleFromCache(host)
    }
  }

  fun saveUserScript(
    id: Long = 0L,
    name: String,
    matchPattern: String,
    scriptCode: String,
    enabled: Boolean = true,
    approvedByUser: Boolean = true
  ): UserScriptValidationResult {
    val validation = AdBlockEngine.validateUserScript(name, matchPattern, scriptCode)
    if (!validation.isValid) return validation
    viewModelScope.launch(Dispatchers.IO) {
      db.userScriptDao().upsert(
        UserScriptEntity(
          id = id,
          name = name.trim(),
          matchPattern = matchPattern.trim(),
          scriptCode = scriptCode.trim(),
          enabled = enabled,
          approvedByUser = approvedByUser,
          updatedAt = System.currentTimeMillis()
        )
      )
      _snackbarMessages.tryEmit("User script saved")
    }
    return validation
  }

  fun toggleUserScript(script: UserScriptEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      db.userScriptDao().setEnabled(script.id, !script.enabled)
    }
  }

  fun setUserScriptApproved(id: Long, approved: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
      db.userScriptDao().setApproved(id, approved)
    }
  }

  fun deleteUserScript(id: Long) {
    viewModelScope.launch(Dispatchers.IO) {
      db.userScriptDao().deleteById(id)
    }
  }

  fun buildUserScriptsJsForUrl(pageUrl: String): String =
    app.adBlockEngine.buildUserScriptsInjectionJs(cachedApprovedUserScripts, pageUrl)

  fun sanitizeNavigationUrl(rawUrl: String): String =
    app.adBlockEngine.stripTrackingParameters(rawUrl, enabled = settings.value.stripTrackingParams)

  fun resetAdBlockStats() {
    app.adBlockEngine.resetStats()
  }

  fun addCustomHideSelector(host: String, selector: String) {
    if (host.isBlank() || selector.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val current = db.siteRuleDao().getForHost(host) ?: SiteRuleEntity(host = host)
      val combined =
        (current.customHideSelectors.split('\n') + selector)
          .map { it.trim() }
          .filter { it.isNotBlank() }
          .distinct()
          .joinToString("\n")
      val next = current.copy(customHideSelectors = combined, updatedAt = System.currentTimeMillis())
      db.siteRuleDao().upsert(next)
      app.adBlockEngine.updateSiteRuleInCache(next)
    }
  }

  fun saveCredential(host: String, username: String, passwordPlain: String) {
    if (host.isBlank() || username.isBlank() || passwordPlain.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val enc = SecureCrypto.encrypt(passwordPlain)
      db.savedCredentialDao().upsert(SavedCredentialEntity(host = host, username = username, encryptedPassword = enc))
      _snackbarMessages.tryEmit("Credential encrypted & saved")
    }
  }

  fun deleteCredential(id: Long) {
    viewModelScope.launch(Dispatchers.IO) { db.savedCredentialDao().deleteById(id) }
  }

  // --- Settings, Filter Lists, Sources, Feeds, Subtitles, Debrid, Backup ---

  fun updateSettings(transform: (UdmSettings) -> UdmSettings) {
    viewModelScope.launch(Dispatchers.IO) {
      app.settingsStore.update(transform)
      val updated = app.settingsStore.settingsFlow.first()
      app.httpDownloadEngine.scheduleQueue(updated)
    }
  }

  fun toggleFilterList(list: FilterListEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      app.adBlockEngine.onListToggled(list, !list.enabled)
    }
  }

  fun updateFilterListNow(list: FilterListEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      val res = app.adBlockEngine.updateFilterList(list)
      res.onSuccess { _snackbarMessages.tryEmit("${it.name} updated (${it.ruleCount} rules)") }
        .onFailure { _snackbarMessages.tryEmit("${list.name}: ${it.message}") }
    }
  }

  fun updateAllEnabledFilterListsNow() {
    if (_filterUpdateInProgress.value) return
    viewModelScope.launch(Dispatchers.IO) {
      _filterUpdateInProgress.value = true
      try {
        val enabled = db.filterListDao().getAllOnce().filter { it.enabled && it.url.isNotBlank() }
        var okCount = 0
        coroutineScope {
          enabled.chunked(4).forEach { batch ->
            val res = batch.map { item -> async { app.adBlockEngine.updateFilterList(item) } }.awaitAll()
            okCount += res.count { it.isSuccess }
          }
        }
        app.settingsStore.update { it.copy(filterListsLastCheckedAt = System.currentTimeMillis()) }
        _snackbarMessages.tryEmit("Updated $okCount of ${enabled.size} active lists")
      } finally {
        _filterUpdateInProgress.value = false
      }
    }
  }

  fun addCustomFilterList(name: String, url: String) {
    viewModelScope.launch(Dispatchers.IO) {
      val res = app.adBlockEngine.addCustomFilterList(name, url)
      res.onSuccess { _snackbarMessages.tryEmit("Added ${it.name} (${it.ruleCount} rules)") }
        .onFailure { _snackbarMessages.tryEmit(it.message ?: "Could not add filter list") }
    }
  }

  fun deleteCustomFilterList(id: String) {
    viewModelScope.launch(Dispatchers.IO) {
      app.adBlockEngine.deleteCustomFilterList(id)
    }
  }

  fun toggleSearchSource(src: SearchSourceEntity) {
    viewModelScope.launch(Dispatchers.IO) { db.searchSourceDao().upsert(src.copy(enabled = !src.enabled)) }
  }

  fun addCustomTorznabSource(name: String, endpoint: String) {
    if (name.isBlank() || endpoint.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val cleanEndpoint = endpoint.trim()
      val formattedUrl =
        if (cleanEndpoint.contains("{query}")) cleanEndpoint
        else if (cleanEndpoint.contains("?")) "$cleanEndpoint&q={query}"
        else "${cleanEndpoint.trimEnd('/')}/api?t=search&q={query}"
      db.searchSourceDao().upsert(
        SearchSourceEntity(
          id = "custom_${System.currentTimeMillis()}",
          name = name.trim(),
          categorySupport = "All,Movies,TV,Anime,Music,Apps,Books",
          endpointUrl = formattedUrl,
          kind = "TORZNAB",
          enabled = true,
          isBuiltIn = false,
          subtitle = "Jackett / Prowlarr",
          monogram = name.trim().take(2).uppercase(),
          sortOrder = 999
        )
      )
      _snackbarMessages.tryEmit("Connected $name")
    }
  }

  fun checkYtDlpReleaseNow() {
    if (_ytDlpCheckInProgress.value) return
    viewModelScope.launch(Dispatchers.IO) {
      _ytDlpCheckInProgress.value = true
      try {
        app.videoExtractorEngine.fetchLatestYtDlpRelease()
          .onSuccess { tag ->
            app.settingsStore.update {
              it.copy(ytDlpVersion = tag, ytDlpLastCheckedAt = System.currentTimeMillis())
            }
            _snackbarMessages.tryEmit("Video helper checked: yt-dlp $tag")
          }
          .onFailure { err ->
            app.settingsStore.update { it.copy(ytDlpLastCheckedAt = System.currentTimeMillis()) }
            _snackbarMessages.tryEmit("Check failed: ${err.message ?: "Network error"}")
          }
      } finally {
        _ytDlpCheckInProgress.value = false
      }
    }
  }

  fun addFeed(title: String, url: String, regex: String) {
    if (url.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val id = db.feedDao().upsert(FeedEntity(title = title.ifBlank { url }, url = url.trim(), matchRegex = regex.trim()))
      val inserted = db.feedDao().getEnabled().firstOrNull { it.id == id }
      if (inserted != null) app.feedAndSubtitleEngine.refreshFeed(inserted)
    }
  }

  fun refreshAllFeedsNow() {
    viewModelScope.launch(Dispatchers.IO) {
      var totalNew = 0
      db.feedDao().getEnabled().forEach { feed ->
        val matched = app.feedAndSubtitleEngine.refreshFeed(feed)
        totalNew += matched.size
        matched.forEach { item ->
          enqueueDirectDownload(item.title, item.link)
          db.feedItemDao().markDownloaded(item.guid)
        }
      }
      _snackbarMessages.tryEmit("Feeds checked ($totalNew new matches)")
    }
  }

  fun deleteFeed(id: Long) {
    viewModelScope.launch(Dispatchers.IO) { db.feedDao().deleteById(id) }
  }

  fun addWatch(title: String, pageUrl: String) {
    if (pageUrl.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      db.watchDao().upsert(WatchEntity(title = title.ifBlank { pageUrl }, pageUrl = pageUrl.trim()))
    }
  }

  fun deleteWatch(id: Long) {
    viewModelScope.launch(Dispatchers.IO) { db.watchDao().deleteById(id) }
  }

  fun searchSubtitles(query: String) {
    _subtitleDialog.value = SubtitleDialogState(isLoading = true, query = query)
    viewModelScope.launch(Dispatchers.IO) {
      val lang = settings.value.subtitleLanguage
      val res = app.feedAndSubtitleEngine.searchSubtitles(query, lang)
      _subtitleDialog.value =
        SubtitleDialogState(
          isLoading = false,
          query = query,
          results = res,
          error = if (res.isEmpty()) "No subtitles found for \"$query\"" else null
        )
    }
  }

  fun downloadSubtitle(sub: SubtitleSearchResult) {
    enqueueDirectDownload("${sub.title}.${sub.format}", sub.downloadUrl, TransferKind.DIRECT)
  }

  fun saveDebridToken(provider: String, rawToken: String) {
    val enc = SecureCrypto.encrypt(rawToken.trim())
    viewModelScope.launch(Dispatchers.IO) {
      app.settingsStore.update { s ->
        when (provider) {
          "Real-Debrid" -> s.copy(realDebridTokenEnc = enc)
          "TorBox" -> s.copy(torBoxTokenEnc = enc)
          "AllDebrid" -> s.copy(allDebridTokenEnc = enc)
          else -> s
        }
      }
      verifyDebridAccounts()
    }
  }

  fun verifyDebridAccounts() {
    viewModelScope.launch(Dispatchers.IO) {
      val s = settings.value
      _debridStatuses.value =
        listOf(
          app.debridClient.verifyRealDebrid(s.realDebridTokenEnc),
          app.debridClient.verifyTorBox(s.torBoxTokenEnc)
        )
    }
  }

  fun exportBackupToUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        val json = app.backupManager.exportSafeBackupJson()
        app.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        _snackbarMessages.tryEmit("Backup exported safely (credentials excluded)")
      }.onFailure {
        _snackbarMessages.tryEmit("Backup failed: ${it.message}")
      }
    }
  }

  fun restoreBackupFromUri(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        val raw = app.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
        app.backupManager.restoreBackupJson(raw)
          .onSuccess { _snackbarMessages.tryEmit(it) }
          .onFailure { _snackbarMessages.tryEmit("Restore error: ${it.message}") }
      }.onFailure {
        _snackbarMessages.tryEmit("Could not read backup file")
      }
    }
  }

  fun clearStatsHistory() {
    viewModelScope.launch(Dispatchers.IO) { db.statsDao().clearAll() }
  }

  fun resolveSearchEngineUrl(input: String, s: UdmSettings): String {
    val trimmed = input.trim()
    val rawUrl =
      when {
        trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
        !trimmed.contains(' ') && trimmed.contains('.') -> {
          if (s.httpsFirst) "https://$trimmed" else "http://$trimmed"
        }
        else -> {
          val q = Uri.encode(trimmed)
          when (s.searchEngine) {
            "Google" -> "https://www.google.com/search?q=$q"
            "Bing" -> "https://www.bing.com/search?q=$q"
            "Brave" -> "https://search.brave.com/search?q=$q"
            "Startpage" -> "https://www.startpage.com/do/search?q=$q"
            "Custom", "SearXNG" ->
              if (s.customSearchTemplate.isNotBlank()) s.customSearchTemplate.replace("{query}", q)
              else "https://searx.be/search?q=$q"
            else -> "https://html.duckduckgo.com/?q=$q"
          }
        }
      }
    val stripped = app.adBlockEngine.stripTrackingParameters(rawUrl, enabled = s.stripTrackingParams)
    return app.adBlockEngine.upgradeHttpToHttpsIfEligible(stripped, s.httpsFirst)
  }

  override fun onCleared() {
    webViewPool.values.forEach { it.destroy() }
    webViewPool.clear()
    super.onCleared()
  }
}
