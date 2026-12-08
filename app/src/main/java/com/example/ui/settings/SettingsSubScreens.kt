package com.example.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.SecureCrypto
import com.example.engine.FormatUtils
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.DensityPreset
import com.example.ui.theme.FontStylePreset
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.UdmViewModel

enum class SettingsDest(val title: String) {
  ABOUT("About"),
  UPDATES("Updates"),
  STATS("Stats"),
  TIPS("Tips"),
  APPEARANCE("Appearance"),
  ASSISTANT("Assistant"),
  BROWSER("Browser"),
  NOTIFICATIONS("Notifications"),
  BACKUP("Backup and restore"),
  SEARCH_SOURCES("Search sources"),
  AUTO_DOWNLOAD("Auto-download"),
  SUBTITLES("Subtitles"),
  ADDING_FINISHING("Adding and finishing"),
  VIDEO_SITES("Video sites"),
  DEBRID("Debrid services"),
  SPEED_SHARING("Speed and sharing"),
  STORAGE("Storage"),
  SCHEDULING("Scheduling"),
  WATCHES("Watches"),
  NETWORK("Network"),
  POWER("Power")
}

@Composable
fun SettingsSubScreenHost(
  dest: SettingsDest,
  viewModel: UdmViewModel,
  onBack: () -> Unit
) {
  BackHandler(enabled = true) { onBack() }
  val colors = LocalUdmColors.current
  val context = LocalContext.current
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val downloads by viewModel.downloads.collectAsStateWithLifecycle()
  val filterLists by viewModel.filterLists.collectAsStateWithLifecycle()
  val searchSources by viewModel.searchSources.collectAsStateWithLifecycle()
  val feeds by viewModel.feeds.collectAsStateWithLifecycle()
  val watches by viewModel.watches.collectAsStateWithLifecycle()
  val subDialog by viewModel.subtitleDialog.collectAsStateWithLifecycle()
  val debridStatuses by viewModel.debridStatuses.collectAsStateWithLifecycle()
  val adBlockStats by viewModel.adBlockStats.collectAsStateWithLifecycle()

  val exportBackupLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
      if (uri != null) viewModel.exportBackupToUri(uri)
    }
  val importBackupLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.restoreBackupFromUri(uri)
    }
  val safFolderLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
          )
        }
        viewModel.updateSettings {
          it.copy(
            storageTreeUri = uri.toString(),
            storageDisplayPath = uri.lastPathSegment ?: "Custom SAF folder"
          )
        }
      }
    }

  Column(modifier = Modifier.fillMaxSize().background(colors.background)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
      }
      Spacer(Modifier.width(4.dp))
      Text(dest.title, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary, fontWeight = FontWeight.Bold)
    }
    HorizontalDivider(color = colors.border)

    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      when (dest) {
        SettingsDest.ABOUT -> {
          SubCard {
            InfoRow("Application", "UDM — Universal Download Manager")
            InfoRow("Version", "1.5 (Maglev Technical Foundation)")
            InfoRow("License", "GPL-3.0 • Open-Source Attribution Preserved")
            InfoRow("Architecture", "Native Kotlin, Jetpack Compose, OkHttp, Room, WebView")
          }
          SubCard {
            Text("Third-party & upstream credits", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
              "Built on the Maglev 1.5 design & feature architecture with Pixelarticons-style iconography, EasyList / EasyPrivacy / uBlock / HaGeZi filter support, OkHttp, Jetpack Room, and AndroidX WorkManager.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
          }
        }
        SettingsDest.UPDATES -> {
          SubCard {
            ToggleRow("Check for updates automatically", settings.autoCheckUpdates) { v ->
              viewModel.updateSettings { it.copy(autoCheckUpdates = v) }
            }
            InfoRow("Installed version", "UDM 1.5")
            InfoRow("Extractor / Filter updates", "SHA-256 & Canary verified")
          }
        }
        SettingsDest.STATS -> {
          val completed = downloads.count { it.status.isCompleted }
          val active = downloads.count { it.status.isActive }
          val totalDownloaded = downloads.sumOf { it.downloadedBytes }
          SubCard {
            InfoRow("Total transfers", downloads.size.toString())
            InfoRow("Completed", completed.toString())
            InfoRow("Active now", active.toString())
            InfoRow("Total data downloaded", FormatUtils.formatBytes(totalDownloaded))
            InfoRow("Ads & trackers blocked", "${adBlockStats.requestsBlocked} (${adBlockStats.trackersBlocked} trackers)")
          }
        }
        SettingsDest.TIPS -> {
          SubCard {
            Text("Quick Tips", style = MaterialTheme.typography.titleSmall, color = colors.accent)
            Spacer(Modifier.height(8.dp))
            Text("• Tap the left tab badge in Browser to slide open your tabs drawer. Long-press a tab to drag-reorder, or swipe left to close.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Text("• Video & audio streams appear right below the Browser address bar—ads and tracking pixels are automatically filtered out.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Text("• Share any link from YouTube, Instagram, or Chrome directly into UDM using Android's Share sheet.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
          }
        }
        SettingsDest.APPEARANCE -> {
          SubCard {
            Text("Theme mode", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              ThemeMode.entries.forEach { mode ->
                ChoicePill(mode.label, settings.themeMode == mode) {
                  viewModel.updateSettings { it.copy(themeMode = mode) }
                }
              }
            }
          }
          SubCard {
            Text("Accent color", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              AccentPreset.entries.forEach { preset ->
                ChoicePill(preset.label, settings.accentPreset == preset) {
                  viewModel.updateSettings { it.copy(accentPreset = preset) }
                }
              }
            }
          }
          SubCard {
            Text("Font style", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              FontStylePreset.entries.forEach { f ->
                ChoicePill(f.label, settings.fontStylePreset == f) {
                  viewModel.updateSettings { it.copy(fontStylePreset = f) }
                }
              }
            }
          }
          SubCard {
            Text("Density & Tabs", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              DensityPreset.entries.forEach { d ->
                ChoicePill(d.label, settings.densityPreset == d) {
                  viewModel.updateSettings { it.copy(densityPreset = d) }
                }
              }
            }
            Spacer(Modifier.height(8.dp))
            ToggleRow("Remember browser tabs on exit", settings.rememberTabsOnExit) { v ->
              viewModel.updateSettings { it.copy(rememberTabsOnExit = v) }
            }
          }
        }
        SettingsDest.ASSISTANT -> {
          var endpoint by remember { mutableStateOf(settings.assistantEndpoint) }
          var apiKey by remember { mutableStateOf(SecureCrypto.decrypt(settings.assistantApiKeyEnc)) }
          SubCard {
            Text("Experimental Assistant", style = MaterialTheme.typography.titleSmall, color = colors.warning)
            Spacer(Modifier.height(4.dp))
            Text("Configure your own compatible endpoint & Keystore-encrypted API key.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            ToggleRow("Enable experimental assistant", settings.assistantEnabled) { v ->
              viewModel.updateSettings { it.copy(assistantEnabled = v) }
            }
            Spacer(Modifier.height(8.dp))
            StyledField(endpoint, { endpoint = it }, "Endpoint URL")
            Spacer(Modifier.height(8.dp))
            StyledField(apiKey, { apiKey = it }, "API Key (encrypted in Keystore)", isPassword = true)
            Spacer(Modifier.height(10.dp))
            Button(
              onClick = {
                viewModel.updateSettings {
                  it.copy(assistantEndpoint = endpoint.trim(), assistantApiKeyEnc = SecureCrypto.encrypt(apiKey.trim()))
                }
              },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Save configuration") }
          }
        }
        SettingsDest.BROWSER -> {
          SubCard {
            ToggleRow("Ad & tracker blocking", settings.adBlockEnabled) { v ->
              viewModel.updateSettings { it.copy(adBlockEnabled = v) }
            }
            ToggleRow("Block pop-up ads", settings.blockPopupAds) { v ->
              viewModel.updateSettings {
                it.copy(
                  blockPopupAds = v,
                  popupPolicy = if (v) "BLOCK" else "ALLOW"
                )
              }
            }
            ToggleRow("Cosmetic element hiding", settings.cosmeticFilteringEnabled) { v ->
              viewModel.updateSettings { it.copy(cosmeticFilteringEnabled = v) }
            }
            ToggleRow("HTTPS-First upgrades", settings.httpsFirst) { v ->
              viewModel.updateSettings { it.copy(httpsFirst = v) }
            }
            ToggleRow("Redirect protection", settings.redirectProtection) { v ->
              viewModel.updateSettings { it.copy(redirectProtection = v) }
            }
            ToggleRow("Desktop site by default", settings.desktopModeDefault) { v ->
              viewModel.updateSettings { it.copy(desktopModeDefault = v) }
            }
            ToggleRow("Pull to refresh", settings.pullToRefreshEnabled) { v ->
              viewModel.updateSettings { it.copy(pullToRefreshEnabled = v) }
            }
          }
          SubCard {
            Text("Search engine", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("DuckDuckGo", "Startpage", "Google", "SearXNG").forEach { eng ->
                ChoicePill(eng, settings.searchEngine == eng) {
                  viewModel.updateSettings { it.copy(searchEngine = eng) }
                }
              }
            }
            if (settings.searchEngine == "SearXNG") {
              var tmpl by remember { mutableStateOf(settings.customSearchTemplate) }
              Spacer(Modifier.height(8.dp))
              StyledField(tmpl, { tmpl = it; viewModel.updateSettings { s -> s.copy(customSearchTemplate = tmpl) } }, "SearXNG URL (use {query})")
            }
          }
          SubCard {
            Text("Pop-up policy: ${settings.popupPolicy}", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("BLOCK", "ASK", "ALLOW").forEach { p ->
                ChoicePill(p, settings.popupPolicy == p) {
                  viewModel.updateSettings {
                    it.copy(
                      popupPolicy = p,
                      blockPopupAds = p != "ALLOW"
                    )
                  }
                }
              }
            }
            Spacer(Modifier.height(10.dp))
            Text("Text zoom: ${settings.textSizePercent}%", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            Slider(
              value = settings.textSizePercent.toFloat(),
              onValueChange = { v -> viewModel.updateSettings { it.copy(textSizePercent = v.toInt()) } },
              valueRange = 75f..150f,
              colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
            )
          }
          SubCard {
            Text("Filter Lists (${filterLists.count { it.enabled }}/${filterLists.size} active)", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            filterLists.forEach { fl ->
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(fl.name, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                  Text("${fl.ruleCount} rules • ${fl.status}", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { viewModel.updateFilterListNow(fl) }, modifier = Modifier.size(36.dp)) {
                  Icon(Icons.Default.Refresh, contentDescription = "Update list", tint = colors.downloadActivity, modifier = Modifier.size(18.dp))
                }
                Switch(
                  checked = fl.enabled,
                  onCheckedChange = { viewModel.toggleFilterList(fl) },
                  colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent)
                )
              }
            }
          }
        }
        SettingsDest.NOTIFICATIONS -> {
          SubCard {
            ToggleRow("Background transfer notifications", settings.notificationsEnabled) { v ->
              viewModel.updateSettings { it.copy(notificationsEnabled = v) }
            }
            ToggleRow("Completion alerts", settings.completionNotifications) { v ->
              viewModel.updateSettings { it.copy(completionNotifications = v) }
            }
          }
        }
        SettingsDest.BACKUP -> {
          SubCard {
            Text("Safe Backup & Restore", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
              "Exports settings, bookmarks, and feeds as JSON. Passwords, API keys, debrid tokens, and cookies are strictly excluded.",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Button(
                onClick = { exportBackupLauncher.launch("udm_backup_${System.currentTimeMillis()}.json") },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                modifier = Modifier.weight(1f)
              ) { Text("Export") }
              OutlinedButton(
                onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.weight(1f)
              ) { Text("Restore", color = colors.textPrimary) }
            }
          }
        }
        SettingsDest.SEARCH_SOURCES -> {
          var customName by remember { mutableStateOf("") }
          var customUrl by remember { mutableStateOf("") }
          SubCard {
            Text("Enabled Search Providers", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            searchSources.forEach { src ->
              Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(src.name, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                  Text("${src.categorySupport} • ${src.lastStatus}", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                Switch(
                  checked = src.enabled,
                  onCheckedChange = { viewModel.toggleSearchSource(src) },
                  colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent)
                )
              }
            }
          }
          SubCard {
            Text("Add Torznab / RSS Source", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            StyledField(customName, { customName = it }, "Provider name")
            Spacer(Modifier.height(8.dp))
            StyledField(customUrl, { customUrl = it }, "RSS / Torznab URL with {query}")
            Spacer(Modifier.height(10.dp))
            Button(
              onClick = {
                viewModel.addCustomTorznabSource(customName, customUrl)
                customName = ""; customUrl = ""
              },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Add source") }
          }
        }
        SettingsDest.AUTO_DOWNLOAD -> {
          var feedTitle by remember { mutableStateOf("") }
          var feedUrl by remember { mutableStateOf("") }
          var feedRegex by remember { mutableStateOf("") }
          SubCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("RSS / Atom Feeds (${feeds.size})", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
              OutlinedButton(onClick = { viewModel.refreshAllFeedsNow() }, border = BorderStroke(1.dp, colors.border)) {
                Text("Check now", color = colors.accent, fontSize = 12.sp)
              }
            }
            Spacer(Modifier.height(8.dp))
            StyledField(feedTitle, { feedTitle = it }, "Feed title")
            Spacer(Modifier.height(6.dp))
            StyledField(feedUrl, { feedUrl = it }, "RSS / Atom XML URL")
            Spacer(Modifier.height(6.dp))
            StyledField(feedRegex, { feedRegex = it }, "Match regex rule (optional)")
            Spacer(Modifier.height(8.dp))
            Button(
              onClick = {
                viewModel.addFeed(feedTitle, feedUrl, feedRegex)
                feedTitle = ""; feedUrl = ""; feedRegex = ""
              },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Add feed") }
          }
          feeds.forEach { f ->
            SubCard {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(f.title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                  Text(f.url, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("${f.lastItemCount} items • Rule: ${f.matchRegex.ifBlank { "All" }}", color = colors.downloadActivity, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { viewModel.deleteFeed(f.id) }) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete feed", tint = colors.error)
                }
              }
            }
          }
        }
        SettingsDest.SUBTITLES -> {
          var subQuery by remember { mutableStateOf("") }
          SubCard {
            Text("Preferred language", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("eng" to "English", "urd" to "Urdu", "spa" to "Spanish", "ara" to "Arabic").forEach { (code, name) ->
                ChoicePill(name, settings.subtitleLanguage == code) {
                  viewModel.updateSettings { it.copy(subtitleLanguage = code) }
                }
              }
            }
            Spacer(Modifier.height(10.dp))
            StyledField(subQuery, { subQuery = it }, "Search subtitles by movie or release name...")
            Spacer(Modifier.height(8.dp))
            Button(
              onClick = { viewModel.searchSubtitles(subQuery) },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text(if (subDialog.isLoading) "Searching..." else "Search OpenSubtitles") }
          }
          subDialog.error?.let { err ->
            Text(err, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
          }
          subDialog.results.forEach { s ->
            SubCard {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(s.title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("${s.language} • ${s.provider} • .${s.format}", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = { viewModel.downloadSubtitle(s) }, border = BorderStroke(1.dp, colors.accent)) {
                  Text("Download", color = colors.accent, fontSize = 12.sp)
                }
              }
            }
          }
        }
        SettingsDest.ADDING_FINISHING -> {
          SubCard {
            Text("Multi-part connections per download: ${settings.partsCount}", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Slider(
              value = settings.partsCount.toFloat(),
              onValueChange = { v -> viewModel.updateSettings { it.copy(partsCount = v.toInt().coerceIn(1, 8)) } },
              valueRange = 1f..8f,
              steps = 6,
              colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
            )
            ToggleRow("Organize downloads into type subfolders", settings.sortByTypeSubfolders) { v ->
              viewModel.updateSettings { it.copy(sortByTypeSubfolders = v) }
            }
          }
        }
        SettingsDest.VIDEO_SITES -> {
          SubCard {
            Text("Default preferred video quality", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("720p", "1080p", "1440p", "2160p").forEach { q ->
                ChoicePill(q, settings.videoDefaultQuality == q) {
                  viewModel.updateSettings { it.copy(videoDefaultQuality = q) }
                }
              }
            }
            Spacer(Modifier.height(10.dp))
            Text("Default audio format", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("MP3", "M4A", "Opus").forEach { a ->
                ChoicePill(a, settings.audioDefaultFormat == a) {
                  viewModel.updateSettings { it.copy(audioDefaultFormat = a) }
                }
              }
            }
          }
        }
        SettingsDest.DEBRID -> {
          LaunchedEffect(Unit) { viewModel.verifyDebridAccounts() }
          var rdToken by remember { mutableStateOf(SecureCrypto.decrypt(settings.realDebridTokenEnc)) }
          var tbToken by remember { mutableStateOf(SecureCrypto.decrypt(settings.torBoxTokenEnc)) }
          SubCard {
            Text("Real-Debrid", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(6.dp))
            StyledField(rdToken, { rdToken = it }, "Real-Debrid API Token", isPassword = true)
            Spacer(Modifier.height(8.dp))
            Button(
              onClick = { viewModel.saveDebridToken("Real-Debrid", rdToken) },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Save & verify") }
          }
          SubCard {
            Text("TorBox (Experimental)", style = MaterialTheme.typography.titleSmall, color = colors.warning)
            Spacer(Modifier.height(6.dp))
            StyledField(tbToken, { tbToken = it }, "TorBox API Token", isPassword = true)
            Spacer(Modifier.height(8.dp))
            Button(
              onClick = { viewModel.saveDebridToken("TorBox", tbToken) },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Save & verify") }
          }
          if (debridStatuses.isNotEmpty()) {
            SubCard {
              debridStatuses.forEach { st ->
                InfoRow(st.providerName, if (st.connected) "${st.username} (${st.statusMessage})" else st.statusMessage)
              }
            }
          }
        }
        SettingsDest.SPEED_SHARING -> {
          SubCard {
            Text("Max concurrent downloads: ${settings.maxConcurrentDownloads}", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Slider(
              value = settings.maxConcurrentDownloads.toFloat(),
              onValueChange = { v -> viewModel.updateSettings { it.copy(maxConcurrentDownloads = v.toInt().coerceIn(1, 6)) } },
              valueRange = 1f..6f,
              steps = 4,
              colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
            )
            Text(
              "Speed limit: ${if (settings.speedLimitKbps <= 0) "Unlimited" else "${settings.speedLimitKbps} KB/s"}",
              style = MaterialTheme.typography.titleSmall,
              color = colors.textPrimary
            )
            Slider(
              value = settings.speedLimitKbps.toFloat(),
              onValueChange = { v -> viewModel.updateSettings { it.copy(speedLimitKbps = v.toInt()) } },
              valueRange = 0f..10240f,
              colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
            )
          }
        }
        SettingsDest.STORAGE -> {
          SubCard {
            InfoRow("Download folder", settings.storageDisplayPath)
            Spacer(Modifier.height(10.dp))
            Button(
              onClick = { safFolderLauncher.launch(null) },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Choose SAF Download Folder") }
          }
        }
        SettingsDest.SCHEDULING -> {
          SubCard {
            ToggleRow("Enable scheduled download window", settings.schedulingEnabled) { v ->
              viewModel.updateSettings { it.copy(schedulingEnabled = v) }
            }
            InfoRow("Active window", String.format("%02d:00 – %02d:00", settings.scheduleStartHour, settings.scheduleEndHour))
          }
        }
        SettingsDest.WATCHES -> {
          var wTitle by remember { mutableStateOf("") }
          var wUrl by remember { mutableStateOf("") }
          SubCard {
            Text("Page Watches (${watches.size})", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Spacer(Modifier.height(8.dp))
            StyledField(wTitle, { wTitle = it }, "Watch label")
            Spacer(Modifier.height(6.dp))
            StyledField(wUrl, { wUrl = it }, "Page URL to watch")
            Spacer(Modifier.height(8.dp))
            Button(
              onClick = { viewModel.addWatch(wTitle, wUrl); wTitle = ""; wUrl = "" },
              colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) { Text("Add watch") }
          }
          watches.forEach { w ->
            SubCard {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(w.title, color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                  Text(w.pageUrl, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { viewModel.deleteWatch(w.id) }) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete watch", tint = colors.error)
                }
              }
            }
          }
        }
        SettingsDest.NETWORK -> {
          SubCard {
            ToggleRow("Wi-Fi only downloads", settings.wifiOnly) { v ->
              viewModel.updateSettings { it.copy(wifiOnly = v) }
            }
            ToggleRow("Require active VPN", settings.requireVpn) { v ->
              viewModel.updateSettings { it.copy(requireVpn = v) }
            }
          }
        }
        SettingsDest.POWER -> {
          SubCard {
            Text("Pause below battery: ${settings.pauseBelowBatteryPercent}%", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Slider(
              value = settings.pauseBelowBatteryPercent.toFloat(),
              onValueChange = { v -> viewModel.updateSettings { it.copy(pauseBelowBatteryPercent = v.toInt()) } },
              valueRange = 5f..50f,
              colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
            )
            ToggleRow("Download only while charging", settings.chargingOnly) { v ->
              viewModel.updateSettings { it.copy(chargingOnly = v) }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SubCard(content: @Composable ColumnScope.() -> Unit) {
  val colors = LocalUdmColors.current
  Surface(
    color = colors.card,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, colors.border),
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(modifier = Modifier.padding(16.dp), content = content)
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  val colors = LocalUdmColors.current
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
    Spacer(Modifier.width(12.dp))
    Text(
      value,
      style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
  val colors = LocalUdmColors.current
  Row(
    modifier = Modifier.fillMaxWidth().clickable { onToggle(!checked) }.padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
    Switch(
      checked = checked,
      onCheckedChange = onToggle,
      colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent)
    )
  }
}

@Composable
private fun ChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
  val colors = LocalUdmColors.current
  Surface(
    color = if (selected) colors.accentContainer else colors.raised,
    shape = RoundedCornerShape(10.dp),
    border = BorderStroke(1.dp, if (selected) colors.accent else colors.border),
    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
  ) {
    Text(
      label,
      color = if (selected) colors.accent else colors.textPrimary,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
    )
  }
}

@Composable
private fun StyledField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  isPassword: Boolean = false
) {
  val colors = LocalUdmColors.current
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label, color = colors.textSecondary) },
    singleLine = true,
    visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
      ),
    modifier = Modifier.fillMaxWidth()
  )
}
