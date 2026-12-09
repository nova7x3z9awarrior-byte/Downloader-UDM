package com.example.viewmodel

import com.example.data.TransferKind
import com.example.data.TransferStatus
import com.example.engine.DetectedMediaItem
import com.example.engine.ExtractionResult
import com.example.engine.ParsedTorrent
import com.example.engine.ProviderStatusSnapshot
import com.example.engine.SearchResultItem
import com.example.engine.SubtitleSearchResult

enum class MainTab(val route: String, val label: String) {
  TRANSFERS("transfers", "Transfers"),
  SEARCH("search", "Search"),
  BROWSER("browser", "Browser"),
  SETTINGS("settings", "Settings"),
  FEEDS("feeds", "Feeds"),
  ASSISTANT("assistant", "Assistant")
}

enum class TransferFilter(val label: String) {
  ALL("All"),
  DOWNLOADING("Downloading"),
  SEEDING("Seeding"),
  PAUSED("Paused"),
  DONE("Done"),
  ERRORS("Errors")
}

enum class TransferSort(val label: String) {
  NEWEST("Newest"),
  NAME("Name"),
  SIZE("Size"),
  PROGRESS("Progress")
}

enum class DetectionSessionStatus {
  ACTIVE,
  SCANNING,
  SUPERSEDED,
  IDLE
}

data class DetectionSession(
  val sessionId: String,
  val tabId: String,
  val pageUrl: String = "",
  val videoPageIdentity: String = "",
  val serverIdentity: String = "default",
  val createdAt: Long = System.currentTimeMillis(),
  val streams: List<DetectedMediaItem> = emptyList(),
  val status: DetectionSessionStatus = DetectionSessionStatus.ACTIVE
)

data class BrowserTabState(
  val id: String,
  val title: String = "New Tab",
  val url: String = "",
  val isIncognito: Boolean = false,
  val isLoading: Boolean = false,
  val progress: Int = 0,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val desktopMode: Boolean = false,
  val isSecure: Boolean = true,
  val activeDetectionSession: DetectionSession = DetectionSession(
    sessionId = "${id}_s0",
    tabId = id,
    pageUrl = url
  ),
  val pageResources: List<String> = emptyList(),
  val blockedOnPage: Int = 0,
  val renderGeneration: Int = 0,
  val softwareLayerFallback: Boolean = false
) {
  val detectedMedia: List<DetectedMediaItem>
    get() = activeDetectionSession.streams
}

data class SearchUiState(
  val query: String = "",
  val selectedCategory: String = "All",
  val isSearching: Boolean = false,
  val results: List<SearchResultItem> = emptyList(),
  val providerStatuses: List<ProviderStatusSnapshot> = emptyList(),
  val sortBy: String = "Seeders", // Seeders, Size, Title
  val minSeeders: Int = 0
)

data class PendingPopupPrompt(
  val tabId: String,
  val sourceHost: String,
  val targetUrl: String
)

data class PendingDownloadConfirm(
  val url: String,
  val title: String,
  val sourcePageUrl: String = "",
  val referer: String = "",
  val userAgent: String = "",
  val mimeType: String = "application/octet-stream",
  val kind: TransferKind = TransferKind.DIRECT,
  val estimatedBytes: Long = -1L,
  val isStream: Boolean = false
)

data class PendingTorrentDialog(
  val torrent: ParsedTorrent,
  val isDuplicate: Boolean = false
)

data class PendingExtractionDialog(
  val result: ExtractionResult
)

data class PendingRelinkDialog(
  val downloadId: String,
  val oldTitle: String,
  val newUrl: String,
  val newSize: Long,
  val oldSize: Long,
  val identityMatches: Boolean
)

data class SubtitleDialogState(
  val isLoading: Boolean = false,
  val query: String = "",
  val results: List<SubtitleSearchResult> = emptyList(),
  val error: String? = null
)

fun TransferStatus.matchesFilter(filter: TransferFilter): Boolean =
  when (filter) {
    TransferFilter.ALL -> true
    TransferFilter.DOWNLOADING ->
      this == TransferStatus.DOWNLOADING ||
        this == TransferStatus.RESOLVING ||
        this == TransferStatus.QUEUED ||
        this == TransferStatus.INITIALIZING ||
        this == TransferStatus.VERIFYING ||
        this == TransferStatus.CHECKING ||
        this == TransferStatus.MOVING
    TransferFilter.SEEDING -> this == TransferStatus.SEEDING
    TransferFilter.PAUSED -> this == TransferStatus.PAUSED || this == TransferStatus.PAUSING
    TransferFilter.DONE -> this == TransferStatus.FINISHED || this == TransferStatus.COMPLETED
    TransferFilter.ERRORS -> this == TransferStatus.ERROR || this == TransferStatus.NEEDS_LINK
  }
