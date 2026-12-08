package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.SettingsDataStore
import com.example.data.UdmDatabase
import com.example.engine.AdBlockEngine
import com.example.engine.BackupManager
import com.example.engine.DebridClient
import com.example.engine.FeedAndSubtitleEngine
import com.example.engine.HlsDashEngine
import com.example.engine.HttpDownloadEngine
import com.example.engine.SearchEngine
import com.example.engine.VideoExtractorEngine
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class UdmApplication : Application() {

  lateinit var database: UdmDatabase
    private set

  lateinit var settingsStore: SettingsDataStore
    private set

  lateinit var okHttpClient: OkHttpClient
    private set

  lateinit var hlsDashEngine: HlsDashEngine
    private set

  lateinit var httpDownloadEngine: HttpDownloadEngine
    private set

  lateinit var videoExtractorEngine: VideoExtractorEngine
    private set

  lateinit var adBlockEngine: AdBlockEngine
    private set

  lateinit var searchEngine: SearchEngine
    private set

  lateinit var feedAndSubtitleEngine: FeedAndSubtitleEngine
    private set

  lateinit var debridClient: DebridClient
    private set

  lateinit var backupManager: BackupManager
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    ensureWebViewDirectories()
    createNotificationChannels()

    database = UdmDatabase.getInstance(this)
    settingsStore = SettingsDataStore(this)
    okHttpClient =
      OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    hlsDashEngine = HlsDashEngine(okHttpClient)
    httpDownloadEngine =
      HttpDownloadEngine(this, okHttpClient, database.downloadDao(), hlsDashEngine)
    videoExtractorEngine = VideoExtractorEngine(okHttpClient, hlsDashEngine)
    adBlockEngine =
      AdBlockEngine(okHttpClient, database.filterListDao(), database.siteRuleDao())
    searchEngine = SearchEngine(okHttpClient, database.searchSourceDao())
    feedAndSubtitleEngine =
      FeedAndSubtitleEngine(okHttpClient, database.feedDao(), database.feedItemDao())
    debridClient = DebridClient(okHttpClient)
    backupManager =
      BackupManager(
        settingsStore,
        database.bookmarkDao(),
        database.feedDao(),
        database.searchSourceDao()
      )

    appScope.launch {
      adBlockEngine.ensureDefaultFilterLists()
      searchEngine.ensureDefaultSources()
      database.siteRuleDao().observeAll().collect { rules ->
        rules.forEach { adBlockEngine.updateSiteRuleInCache(it) }
      }
    }
  }

  private fun ensureWebViewDirectories() {
    runCatching {
      val webViewBase = File(cacheDir, "WebView")
      File(webViewBase, "Default/HTTP Cache/Code Cache/js").mkdirs()
      File(webViewBase, "Default/HTTP Cache/Code Cache/wasm").mkdirs()
      File(webViewBase, "Default/GPUCache").mkdirs()
      File(webViewBase, "Crashpad/attachments").mkdirs()
      File(webViewBase, "Crashpad/completed").mkdirs()
      File(webViewBase, "Crashpad/pending").mkdirs()
    }
  }

  private fun createNotificationChannels() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java) ?: return
      val active =
        NotificationChannel(
            CHANNEL_DOWNLOADS,
            getString(R.string.notification_channel_downloads),
            NotificationManager.IMPORTANCE_LOW
          )
          .apply { description = "Ongoing background file and media transfers" }
      val completed =
        NotificationChannel(
            CHANNEL_COMPLETED,
            getString(R.string.notification_channel_completed),
            NotificationManager.IMPORTANCE_DEFAULT
          )
          .apply { description = "Completed download notifications" }
      manager.createNotificationChannel(active)
      manager.createNotificationChannel(completed)
    }
  }

  companion object {
    const val CHANNEL_DOWNLOADS = "udm_downloads_active"
    const val CHANNEL_COMPLETED = "udm_downloads_completed"
  }
}
