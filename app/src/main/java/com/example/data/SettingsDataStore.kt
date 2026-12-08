package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.DensityPreset
import com.example.ui.theme.FontStylePreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.udmPrefsDataStore by preferencesDataStore(name = "udm_settings")

data class UdmSettings(
  // Appearance
  val themeMode: ThemeMode = ThemeMode.OLED,
  val accentPreset: AccentPreset = AccentPreset.LIME,
  val fontStylePreset: FontStylePreset = FontStylePreset.DEFAULT,
  val densityPreset: DensityPreset = DensityPreset.COMFORTABLE,
  val transferNameLines: Int = 2,
  val rememberTabsOnExit: Boolean = true,
  // Browser
  val adBlockEnabled: Boolean = true,
  val cosmeticFilteringEnabled: Boolean = true,
  val blockPopupAds: Boolean = true,
  val httpsFirst: Boolean = true,
  val popupPolicy: String = "BLOCK", // BLOCK, ASK, ALLOW
  val redirectProtection: Boolean = true,
  val searchEngine: String = "DuckDuckGo",
  val customSearchTemplate: String = "",
  val textSizePercent: Int = 100,
  val desktopModeDefault: Boolean = false,
  val pullToRefreshEnabled: Boolean = true,
  // Transfers
  val partsCount: Int = 8,
  val maxConcurrentDownloads: Int = 3,
  val speedLimitKbps: Int = 0, // 0 = Unlimited
  val videoDefaultQuality: String = "1080p",
  val audioDefaultFormat: String = "MP3",
  val storageTreeUri: String = "",
  val storageDisplayPath: String = "Download/UDM",
  val sortByTypeSubfolders: Boolean = false,
  val seedRatioLimit: String = "1.5",
  val seedTimeMinutes: Int = 60,
  // Scheduling
  val schedulingEnabled: Boolean = false,
  val scheduleStartHour: Int = 1,
  val scheduleEndHour: Int = 6,
  // Network & Power
  val wifiOnly: Boolean = false,
  val requireVpn: Boolean = false,
  val pauseBelowBatteryPercent: Int = 20,
  val chargingOnly: Boolean = false,
  // Notifications & Updates
  val notificationsEnabled: Boolean = true,
  val completionNotifications: Boolean = true,
  val autoCheckUpdates: Boolean = true,
  // Subtitles
  val subtitleLanguage: String = "en",
  // Debrid (encrypted tokens)
  val torBoxTokenEnc: String = "",
  val realDebridTokenEnc: String = "",
  val allDebridTokenEnc: String = "",
  // Assistant (experimental)
  val assistantEnabled: Boolean = false,
  val assistantEndpoint: String = "",
  val assistantApiKeyEnc: String = "",
  // Global Pause state
  val globalPausedAll: Boolean = false
)

class SettingsDataStore(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_PRESET = stringPreferencesKey("accent_preset")
    val FONT_STYLE = stringPreferencesKey("font_style")
    val DENSITY = stringPreferencesKey("density")
    val NAME_LINES = intPreferencesKey("name_lines")
    val REMEMBER_TABS = booleanPreferencesKey("remember_tabs")
    val ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
    val COSMETIC_ENABLED = booleanPreferencesKey("cosmetic_enabled")
    val BLOCK_POPUP_ADS = booleanPreferencesKey("block_popup_ads")
    val HTTPS_FIRST = booleanPreferencesKey("https_first")
    val POPUP_POLICY = stringPreferencesKey("popup_policy")
    val REDIRECT_PROTECTION = booleanPreferencesKey("redirect_protection")
    val SEARCH_ENGINE = stringPreferencesKey("search_engine")
    val CUSTOM_SEARCH_TEMPLATE = stringPreferencesKey("custom_search_template")
    val TEXT_SIZE_PERCENT = intPreferencesKey("text_size_percent")
    val DESKTOP_MODE = booleanPreferencesKey("desktop_mode")
    val PULL_TO_REFRESH = booleanPreferencesKey("pull_to_refresh")
    val PARTS_COUNT = intPreferencesKey("parts_count")
    val MAX_CONCURRENT = intPreferencesKey("max_concurrent")
    val SPEED_LIMIT_KBPS = intPreferencesKey("speed_limit_kbps")
    val VIDEO_QUALITY = stringPreferencesKey("video_quality")
    val AUDIO_FORMAT = stringPreferencesKey("audio_format")
    val STORAGE_URI = stringPreferencesKey("storage_uri")
    val STORAGE_DISPLAY = stringPreferencesKey("storage_display")
    val SORT_BY_TYPE = booleanPreferencesKey("sort_by_type")
    val SEED_RATIO = stringPreferencesKey("seed_ratio")
    val SEED_TIME = intPreferencesKey("seed_time")
    val SCHEDULING_ENABLED = booleanPreferencesKey("scheduling_enabled")
    val SCHEDULE_START = intPreferencesKey("schedule_start")
    val SCHEDULE_END = intPreferencesKey("schedule_end")
    val WIFI_ONLY = booleanPreferencesKey("wifi_only")
    val REQUIRE_VPN = booleanPreferencesKey("require_vpn")
    val BATTERY_THRESHOLD = intPreferencesKey("battery_threshold")
    val CHARGING_ONLY = booleanPreferencesKey("charging_only")
    val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
    val COMPLETION_NOTIFS = booleanPreferencesKey("completion_notifs")
    val AUTO_UPDATES = booleanPreferencesKey("auto_updates")
    val SUBTITLE_LANG = stringPreferencesKey("subtitle_lang")
    val TORBOX_TOKEN = stringPreferencesKey("torbox_token")
    val REALDEBRID_TOKEN = stringPreferencesKey("realdebrid_token")
    val ALLDEBRID_TOKEN = stringPreferencesKey("alldebrid_token")
    val ASSISTANT_ENABLED = booleanPreferencesKey("assistant_enabled")
    val ASSISTANT_ENDPOINT = stringPreferencesKey("assistant_endpoint")
    val ASSISTANT_KEY = stringPreferencesKey("assistant_key")
    val GLOBAL_PAUSED = booleanPreferencesKey("global_paused")
  }

  val settingsFlow: Flow<UdmSettings> =
    context.udmPrefsDataStore.data.map { p ->
      UdmSettings(
        themeMode =
          runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "OLED") }.getOrDefault(ThemeMode.OLED),
        accentPreset =
          runCatching { AccentPreset.valueOf(p[Keys.ACCENT_PRESET] ?: "LIME") }
            .getOrDefault(AccentPreset.LIME),
        fontStylePreset =
          runCatching { FontStylePreset.valueOf(p[Keys.FONT_STYLE] ?: "DEFAULT") }
            .getOrDefault(FontStylePreset.DEFAULT),
        densityPreset =
          runCatching { DensityPreset.valueOf(p[Keys.DENSITY] ?: "COMFORTABLE") }
            .getOrDefault(DensityPreset.COMFORTABLE),
        transferNameLines = p[Keys.NAME_LINES] ?: 2,
        rememberTabsOnExit = p[Keys.REMEMBER_TABS] ?: true,
        adBlockEnabled = p[Keys.ADBLOCK_ENABLED] ?: true,
        cosmeticFilteringEnabled = p[Keys.COSMETIC_ENABLED] ?: true,
        blockPopupAds = p[Keys.BLOCK_POPUP_ADS] ?: true,
        httpsFirst = p[Keys.HTTPS_FIRST] ?: true,
        popupPolicy = p[Keys.POPUP_POLICY] ?: "BLOCK",
        redirectProtection = p[Keys.REDIRECT_PROTECTION] ?: true,
        searchEngine = p[Keys.SEARCH_ENGINE] ?: "DuckDuckGo",
        customSearchTemplate = p[Keys.CUSTOM_SEARCH_TEMPLATE] ?: "",
        textSizePercent = p[Keys.TEXT_SIZE_PERCENT] ?: 100,
        desktopModeDefault = p[Keys.DESKTOP_MODE] ?: false,
        pullToRefreshEnabled = p[Keys.PULL_TO_REFRESH] ?: true,
        partsCount = p[Keys.PARTS_COUNT] ?: 8,
        maxConcurrentDownloads = p[Keys.MAX_CONCURRENT] ?: 3,
        speedLimitKbps = p[Keys.SPEED_LIMIT_KBPS] ?: 0,
        videoDefaultQuality = p[Keys.VIDEO_QUALITY] ?: "1080p",
        audioDefaultFormat = p[Keys.AUDIO_FORMAT] ?: "MP3",
        storageTreeUri = p[Keys.STORAGE_URI] ?: "",
        storageDisplayPath = p[Keys.STORAGE_DISPLAY] ?: "Download/UDM",
        sortByTypeSubfolders = p[Keys.SORT_BY_TYPE] ?: false,
        seedRatioLimit = p[Keys.SEED_RATIO] ?: "1.5",
        seedTimeMinutes = p[Keys.SEED_TIME] ?: 60,
        schedulingEnabled = p[Keys.SCHEDULING_ENABLED] ?: false,
        scheduleStartHour = p[Keys.SCHEDULE_START] ?: 1,
        scheduleEndHour = p[Keys.SCHEDULE_END] ?: 6,
        wifiOnly = p[Keys.WIFI_ONLY] ?: false,
        requireVpn = p[Keys.REQUIRE_VPN] ?: false,
        pauseBelowBatteryPercent = p[Keys.BATTERY_THRESHOLD] ?: 20,
        chargingOnly = p[Keys.CHARGING_ONLY] ?: false,
        notificationsEnabled = p[Keys.NOTIFICATIONS_ENABLED] ?: true,
        completionNotifications = p[Keys.COMPLETION_NOTIFS] ?: true,
        autoCheckUpdates = p[Keys.AUTO_UPDATES] ?: true,
        subtitleLanguage = p[Keys.SUBTITLE_LANG] ?: "en",
        torBoxTokenEnc = p[Keys.TORBOX_TOKEN] ?: "",
        realDebridTokenEnc = p[Keys.REALDEBRID_TOKEN] ?: "",
        allDebridTokenEnc = p[Keys.ALLDEBRID_TOKEN] ?: "",
        assistantEnabled = p[Keys.ASSISTANT_ENABLED] ?: false,
        assistantEndpoint = p[Keys.ASSISTANT_ENDPOINT] ?: "",
        assistantApiKeyEnc = p[Keys.ASSISTANT_KEY] ?: "",
        globalPausedAll = p[Keys.GLOBAL_PAUSED] ?: false
      )
    }

  suspend fun update(transform: (UdmSettings) -> UdmSettings) {
    context.udmPrefsDataStore.edit { p ->
      val current =
        UdmSettings(
          themeMode =
            runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "OLED") }.getOrDefault(ThemeMode.OLED),
          accentPreset =
            runCatching { AccentPreset.valueOf(p[Keys.ACCENT_PRESET] ?: "LIME") }
              .getOrDefault(AccentPreset.LIME),
          fontStylePreset =
            runCatching { FontStylePreset.valueOf(p[Keys.FONT_STYLE] ?: "DEFAULT") }
              .getOrDefault(FontStylePreset.DEFAULT),
          densityPreset =
            runCatching { DensityPreset.valueOf(p[Keys.DENSITY] ?: "COMFORTABLE") }
              .getOrDefault(DensityPreset.COMFORTABLE),
          transferNameLines = p[Keys.NAME_LINES] ?: 2,
          rememberTabsOnExit = p[Keys.REMEMBER_TABS] ?: true,
          adBlockEnabled = p[Keys.ADBLOCK_ENABLED] ?: true,
          cosmeticFilteringEnabled = p[Keys.COSMETIC_ENABLED] ?: true,
          blockPopupAds = p[Keys.BLOCK_POPUP_ADS] ?: true,
          httpsFirst = p[Keys.HTTPS_FIRST] ?: true,
          popupPolicy = p[Keys.POPUP_POLICY] ?: "BLOCK",
          redirectProtection = p[Keys.REDIRECT_PROTECTION] ?: true,
          searchEngine = p[Keys.SEARCH_ENGINE] ?: "DuckDuckGo",
          customSearchTemplate = p[Keys.CUSTOM_SEARCH_TEMPLATE] ?: "",
          textSizePercent = p[Keys.TEXT_SIZE_PERCENT] ?: 100,
          desktopModeDefault = p[Keys.DESKTOP_MODE] ?: false,
          pullToRefreshEnabled = p[Keys.PULL_TO_REFRESH] ?: true,
          partsCount = p[Keys.PARTS_COUNT] ?: 8,
          maxConcurrentDownloads = p[Keys.MAX_CONCURRENT] ?: 3,
          speedLimitKbps = p[Keys.SPEED_LIMIT_KBPS] ?: 0,
          videoDefaultQuality = p[Keys.VIDEO_QUALITY] ?: "1080p",
          audioDefaultFormat = p[Keys.AUDIO_FORMAT] ?: "MP3",
          storageTreeUri = p[Keys.STORAGE_URI] ?: "",
          storageDisplayPath = p[Keys.STORAGE_DISPLAY] ?: "Download/UDM",
          sortByTypeSubfolders = p[Keys.SORT_BY_TYPE] ?: false,
          seedRatioLimit = p[Keys.SEED_RATIO] ?: "1.5",
          seedTimeMinutes = p[Keys.SEED_TIME] ?: 60,
          schedulingEnabled = p[Keys.SCHEDULING_ENABLED] ?: false,
          scheduleStartHour = p[Keys.SCHEDULE_START] ?: 1,
          scheduleEndHour = p[Keys.SCHEDULE_END] ?: 6,
          wifiOnly = p[Keys.WIFI_ONLY] ?: false,
          requireVpn = p[Keys.REQUIRE_VPN] ?: false,
          pauseBelowBatteryPercent = p[Keys.BATTERY_THRESHOLD] ?: 20,
          chargingOnly = p[Keys.CHARGING_ONLY] ?: false,
          notificationsEnabled = p[Keys.NOTIFICATIONS_ENABLED] ?: true,
          completionNotifications = p[Keys.COMPLETION_NOTIFS] ?: true,
          autoCheckUpdates = p[Keys.AUTO_UPDATES] ?: true,
          subtitleLanguage = p[Keys.SUBTITLE_LANG] ?: "en",
          torBoxTokenEnc = p[Keys.TORBOX_TOKEN] ?: "",
          realDebridTokenEnc = p[Keys.REALDEBRID_TOKEN] ?: "",
          allDebridTokenEnc = p[Keys.ALLDEBRID_TOKEN] ?: "",
          assistantEnabled = p[Keys.ASSISTANT_ENABLED] ?: false,
          assistantEndpoint = p[Keys.ASSISTANT_ENDPOINT] ?: "",
          assistantApiKeyEnc = p[Keys.ASSISTANT_KEY] ?: "",
          globalPausedAll = p[Keys.GLOBAL_PAUSED] ?: false
        )
      val next = transform(current)
      p[Keys.THEME_MODE] = next.themeMode.name
      p[Keys.ACCENT_PRESET] = next.accentPreset.name
      p[Keys.FONT_STYLE] = next.fontStylePreset.name
      p[Keys.DENSITY] = next.densityPreset.name
      p[Keys.NAME_LINES] = next.transferNameLines
      p[Keys.REMEMBER_TABS] = next.rememberTabsOnExit
      p[Keys.ADBLOCK_ENABLED] = next.adBlockEnabled
      p[Keys.COSMETIC_ENABLED] = next.cosmeticFilteringEnabled
      p[Keys.BLOCK_POPUP_ADS] = next.blockPopupAds
      p[Keys.HTTPS_FIRST] = next.httpsFirst
      p[Keys.POPUP_POLICY] = next.popupPolicy
      p[Keys.REDIRECT_PROTECTION] = next.redirectProtection
      p[Keys.SEARCH_ENGINE] = next.searchEngine
      p[Keys.CUSTOM_SEARCH_TEMPLATE] = next.customSearchTemplate
      p[Keys.TEXT_SIZE_PERCENT] = next.textSizePercent
      p[Keys.DESKTOP_MODE] = next.desktopModeDefault
      p[Keys.PULL_TO_REFRESH] = next.pullToRefreshEnabled
      p[Keys.PARTS_COUNT] = next.partsCount
      p[Keys.MAX_CONCURRENT] = next.maxConcurrentDownloads
      p[Keys.SPEED_LIMIT_KBPS] = next.speedLimitKbps
      p[Keys.VIDEO_QUALITY] = next.videoDefaultQuality
      p[Keys.AUDIO_FORMAT] = next.audioDefaultFormat
      p[Keys.STORAGE_URI] = next.storageTreeUri
      p[Keys.STORAGE_DISPLAY] = next.storageDisplayPath
      p[Keys.SORT_BY_TYPE] = next.sortByTypeSubfolders
      p[Keys.SEED_RATIO] = next.seedRatioLimit
      p[Keys.SEED_TIME] = next.seedTimeMinutes
      p[Keys.SCHEDULING_ENABLED] = next.schedulingEnabled
      p[Keys.SCHEDULE_START] = next.scheduleStartHour
      p[Keys.SCHEDULE_END] = next.scheduleEndHour
      p[Keys.WIFI_ONLY] = next.wifiOnly
      p[Keys.REQUIRE_VPN] = next.requireVpn
      p[Keys.BATTERY_THRESHOLD] = next.pauseBelowBatteryPercent
      p[Keys.CHARGING_ONLY] = next.chargingOnly
      p[Keys.NOTIFICATIONS_ENABLED] = next.notificationsEnabled
      p[Keys.COMPLETION_NOTIFS] = next.completionNotifications
      p[Keys.AUTO_UPDATES] = next.autoCheckUpdates
      p[Keys.SUBTITLE_LANG] = next.subtitleLanguage
      p[Keys.TORBOX_TOKEN] = next.torBoxTokenEnc
      p[Keys.REALDEBRID_TOKEN] = next.realDebridTokenEnc
      p[Keys.ALLDEBRID_TOKEN] = next.allDebridTokenEnc
      p[Keys.ASSISTANT_ENABLED] = next.assistantEnabled
      p[Keys.ASSISTANT_ENDPOINT] = next.assistantEndpoint
      p[Keys.ASSISTANT_KEY] = next.assistantApiKeyEnc
      p[Keys.GLOBAL_PAUSED] = next.globalPausedAll
    }
  }
}
