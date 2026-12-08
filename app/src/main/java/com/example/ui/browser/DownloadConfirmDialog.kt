package com.example.ui.browser

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.TransferKind
import com.example.data.UdmSettings
import com.example.engine.FormatUtils
import com.example.engine.StorageStats
import com.example.engine.UrlProbeResult
import com.example.engine.VideoExtractorEngine
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily
import com.example.viewmodel.PendingDownloadConfirm
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun DownloadConfirmDialog(
  pending: PendingDownloadConfirm,
  settings: UdmSettings,
  storageStats: StorageStats,
  defaultFolderPath: String,
  folderPresets: List<String>,
  onProbeUrl: suspend (url: String, referer: String, userAgent: String, proxyAddress: String) -> UrlProbeResult,
  onCopyLink: (String) -> Unit,
  onDismiss: () -> Unit,
  onConfirm: (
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
    referer: String,
    userAgent: String,
    mimeType: String,
    totalBytes: Long,
    startImmediately: Boolean
  ) -> Unit
) {
  val colors = LocalUdmColors.current
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val urlFocusRequester = remember { FocusRequester() }

  val initialFileName = remember(pending.url, pending.title, pending.mimeType) {
    val raw = pending.title.ifBlank { FormatUtils.guessFileName(pending.url, mimeType = pending.mimeType) }
    FormatUtils.sanitizeFileName(raw)
  }
  val initialStem = remember(initialFileName) {
    if (initialFileName.contains('.')) initialFileName.substringBeforeLast('.') else initialFileName
  }
  val initialExt = remember(initialFileName, pending.mimeType, pending.isStream) {
    val guessedExt =
      if (initialFileName.contains('.')) initialFileName.substringAfterLast('.') else ""
    if (guessedExt.isNotBlank() && guessedExt.length <= 6) {
      guessedExt.lowercase(Locale.US)
    } else if (pending.isStream) {
      "mp4"
    } else if (pending.mimeType.contains("audio/", true)) {
      "mp3"
    } else {
      "mp4"
    }
  }

  var editableUrl by remember(pending) { mutableStateOf(pending.url) }
  var fileNameStem by remember(pending) { mutableStateOf(initialStem) }
  var fileExtension by remember(pending) { mutableStateOf(initialExt) }
  var savePath by remember(pending, defaultFolderPath) { mutableStateOf(defaultFolderPath) }
  var presetIndex by remember(folderPresets) {
    mutableIntStateOf(folderPresets.indexOf(defaultFolderPath).coerceAtLeast(0))
  }

  var showFullUrl by remember { mutableStateOf(true) }
  var showHeadersDetails by remember { mutableStateOf(false) }
  var wifiOnly by remember(pending, settings.wifiOnly) { mutableStateOf(settings.wifiOnly) }
  var retryEnabled by remember(pending, settings.retryDelayMinutes) { mutableStateOf(settings.retryDelayMinutes > 0) }
  var useProxy by remember { mutableStateOf(false) }
  var proxyAddress by remember { mutableStateOf("") }
  var hiddenFile by remember { mutableStateOf(false) }
  var useAdvancedMethod by remember(pending, settings.partsCount) { mutableStateOf(settings.partsCount > 1) }
  var partsCount by remember(pending, settings.partsCount) { mutableIntStateOf(settings.partsCount.coerceIn(1, 32)) }
  var showAdvanceOptions by remember { mutableStateOf(false) }
  var useSystemDownloadManager by remember { mutableStateOf(false) }

  var referer by remember(pending) { mutableStateOf(pending.referer) }
  var userAgent by remember(pending) {
    mutableStateOf(pending.userAgent.ifBlank { VideoExtractorEngine.DEFAULT_UA })
  }
  var detectedMime by remember(pending) { mutableStateOf(pending.mimeType) }
  var detectedBytes by remember(pending) { mutableLongStateOf(pending.estimatedBytes) }
  var resumeSupported by remember(pending) { mutableStateOf<Boolean?>(null) }
  var eTagValue by remember { mutableStateOf("") }
  var isProbing by remember { mutableStateOf(false) }

  fun runProbe() {
    if (isProbing || editableUrl.isBlank()) return
    coroutineScope.launch {
      isProbing = true
      val result =
        onProbeUrl(
          editableUrl.trim(),
          referer.trim(),
          userAgent.trim(),
          if (useProxy) proxyAddress.trim() else ""
        )
      isProbing = false
      if (result.isAccessible) {
        resumeSupported = result.supportsRange
        if (result.totalBytes > 0L) detectedBytes = result.totalBytes
        if (result.mimeType.isNotBlank()) detectedMime = result.mimeType
        if (result.eTag.isNotBlank()) eTagValue = result.eTag
        if (result.fileName.isNotBlank() && result.fileName != "download" && !result.fileName.startsWith("download_")) {
          if (fileNameStem.startsWith("media_") || fileNameStem.startsWith("udm_")) {
            fileNameStem = result.fileName.substringBeforeLast('.', result.fileName)
            val probedExt = result.fileName.substringAfterLast('.', "")
            if (probedExt.isNotBlank() && probedExt.length <= 6) {
              fileExtension = probedExt.lowercase(Locale.US)
            }
          }
        }
      } else {
        resumeSupported = null
      }
    }
  }

  LaunchedEffect(pending.url) {
    if (!pending.isStream && pending.url.startsWith("http", ignoreCase = true)) {
      runProbe()
    }
  }

  val folderPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
          )
        }
        savePath = uri.toString()
      }
    }

  val resumeText =
    when (resumeSupported) {
      true -> "Yes"
      false -> "No"
      null -> "N/A"
    }
  val numberFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
  val sizeLine =
    when {
      isProbing && detectedBytes <= 0L -> "Probing size..."
      detectedBytes > 0L -> "${FormatUtils.formatBytes(detectedBytes)} (${numberFormat.format(detectedBytes)} bytes)"
      pending.isStream -> "Stream (chunked download)"
      else -> "Size unknown (tap probe icon)"
    }
  val freePctText = String.format(Locale.US, "%.1f%%", storageStats.freePercent)
  val storageValueColor = if (storageStats.freePercent < 5.0 && storageStats.totalBytes > 0L) colors.warning else colors.downloadActivity
  val displaySavePath =
    if (savePath.startsWith("content://")) {
      "SAF: ${Uri.parse(savePath).lastPathSegment ?: savePath}"
    } else {
      savePath
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      color = colors.card,
      shape = RoundedCornerShape(16.dp),
      border = BorderStroke(1.dp, colors.border),
      shadowElevation = 12.dp,
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 20.dp)
          .widthIn(max = 420.dp)
          .testTag("download_confirm_dialog")
    ) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(max = 640.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Header Row: "Download file!" + Probe/Parts icon button
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Download file!",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
          )
          IconButton(
            onClick = { runProbe() },
            enabled = !isProbing,
            modifier = Modifier.size(36.dp).testTag("download_confirm_probe_btn")
          ) {
            if (isProbing) {
              CircularProgressIndicator(
                color = colors.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp)
              )
            } else {
              Icon(
                imageVector = Icons.Default.Dns,
                contentDescription = "Probe link & file info",
                tint = colors.accent,
                modifier = Modifier.size(20.dp)
              )
            }
          }
        }

        // Link (Resume: ...) + Copy / Preview / Eye / Chevron bar
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Link (Resume: $resumeText)",
            color = colors.textSecondary,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f)
          )
          IconButton(
            onClick = { onCopyLink(editableUrl) },
            modifier = Modifier.size(34.dp).testTag("download_confirm_copy_btn")
          ) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy link", tint = colors.textSecondary, modifier = Modifier.size(17.dp))
          }
          IconButton(
            onClick = {
              val mimeHint =
                if (detectedMime.startsWith("video/") || detectedMime.startsWith("audio/")) detectedMime
                else if (pending.kind == TransferKind.AUDIO) "audio/*"
                else "video/*"
              val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(editableUrl), mimeHint)
              }
              runCatching { context.startActivity(viewIntent) }
                .onFailure {
                  runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(editableUrl))) }
                }
            },
            modifier = Modifier.size(34.dp).testTag("download_confirm_preview_btn")
          ) {
            Icon(Icons.Default.PlayCircleOutline, contentDescription = "Play preview", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
          }
          IconButton(
            onClick = { showFullUrl = !showFullUrl },
            modifier = Modifier.size(34.dp).testTag("download_confirm_toggle_url_btn")
          ) {
            Icon(
              imageVector = if (showFullUrl) Icons.Default.Visibility else Icons.Default.VisibilityOff,
              contentDescription = if (showFullUrl) "Mask URL" else "Show full URL",
              tint = colors.textSecondary,
              modifier = Modifier.size(18.dp)
            )
          }
          IconButton(
            onClick = { showHeadersDetails = !showHeadersDetails },
            modifier = Modifier.size(34.dp).testTag("download_confirm_headers_btn")
          ) {
            Icon(
              imageVector = if (showHeadersDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
              contentDescription = "Toggle request details",
              tint = colors.textSecondary,
              modifier = Modifier.size(19.dp)
            )
          }
        }

        // Expandable Headers / MIME Details
        AnimatedVisibility(visible = showHeadersDetails, enter = expandVertically(), exit = shrinkVertically()) {
          Surface(
            color = colors.raised,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
              Text("MIME: $detectedMime", color = colors.textPrimary, style = MaterialTheme.typography.labelSmall, fontFamily = SpaceMonoFontFamily)
              if (referer.isNotBlank()) {
                Text("Referer: $referer", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (eTagValue.isNotBlank()) {
                Text("ETag: $eTagValue", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }

        // Share link + Editable URL line with Pencil icon
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          IconButton(
            onClick = {
              val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, editableUrl)
              }
              runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share download link")) }
            },
            modifier = Modifier.size(32.dp).testTag("download_confirm_share_btn")
          ) {
            Icon(Icons.Default.Share, contentDescription = "Share link", tint = colors.textSecondary, modifier = Modifier.size(17.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            if (showFullUrl) {
              BasicTextField(
                value = editableUrl,
                onValueChange = { editableUrl = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                  color = colors.textSecondary,
                  fontFamily = SpaceMonoFontFamily,
                  fontSize = 11.sp
                ),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth().focusRequester(urlFocusRequester).testTag("download_confirm_url_input")
              )
            } else {
              Text(
                text = editableUrl.take(26) + "••••••••" + editableUrl.takeLast(10),
                color = colors.textSecondary,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceMonoFontFamily, fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
              )
            }
            Spacer(Modifier.height(3.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)
          }
          IconButton(
            onClick = {
              showFullUrl = true
              runCatching { urlFocusRequester.requestFocus() }
            },
            modifier = Modifier.size(32.dp)
          ) {
            Icon(Icons.Default.Edit, contentDescription = "Edit URL", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
          }
        }

        // "Save as:" + filename stem & extension
        Text(
          text = "Save as:",
          color = colors.textSecondary,
          style = MaterialTheme.typography.labelMedium
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.Bottom
        ) {
          Column(modifier = Modifier.weight(1f)) {
            BasicTextField(
              value = fileNameStem,
              onValueChange = { fileNameStem = it },
              maxLines = 3,
              textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
              ),
              cursorBrush = SolidColor(colors.accent),
              modifier = Modifier.fillMaxWidth().testTag("download_confirm_name_input")
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)
          }
          Column(modifier = Modifier.width(68.dp)) {
            BasicTextField(
              value = fileExtension,
              onValueChange = { fileExtension = it.take(8) },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = colors.accent,
                fontFamily = SpaceMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
              ),
              cursorBrush = SolidColor(colors.accent),
              modifier = Modifier.fillMaxWidth().testTag("download_confirm_ext_input")
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)
          }
        }

        // Probed File Size + Live Storage Info
        Text(
          text = sizeLine,
          color = colors.textSecondary,
          style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceMonoFontFamily, fontSize = 12.sp),
          modifier = Modifier.testTag("download_confirm_size_text")
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "Storage: ",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
          )
          Text(
            text = "${FormatUtils.formatBytes(storageStats.freeBytes)}/${FormatUtils.formatBytes(storageStats.totalBytes)}, $freePctText ",
            color = storageValueColor,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = SpaceMonoFontFamily, fontSize = 12.sp)
          )
          Text(
            text = "free",
            color = colors.textSecondary,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
          )
        }

        // Save Path Row with Folder Cycle + SAF Picker
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          IconButton(
            onClick = {
              if (folderPresets.isNotEmpty()) {
                val nextIdx = (presetIndex + 1) % folderPresets.size
                presetIndex = nextIdx
                savePath = folderPresets[nextIdx]
              }
            },
            modifier = Modifier.size(34.dp).testTag("download_confirm_folder_cycle_btn")
          ) {
            Icon(Icons.Default.History, contentDescription = "Cycle recent folders", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = displaySavePath,
              color = colors.textPrimary,
              style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)
          }
          IconButton(
            onClick = { runCatching { folderPickerLauncher.launch(null) } },
            modifier = Modifier.size(34.dp).testTag("download_confirm_folder_picker_btn")
          ) {
            Icon(Icons.Default.CreateNewFolder, contentDescription = "Browse folder", tint = colors.accent, modifier = Modifier.size(19.dp))
          }
        }

        // Checkboxes matching screenshot
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          CompactConfirmCheckbox(
            checked = wifiOnly,
            onCheckedChange = { wifiOnly = it },
            label = "Wifi only",
            accentLabel = wifiOnly,
            modifier = Modifier.testTag("download_confirm_wifi_cb")
          )
          CompactConfirmCheckbox(
            checked = retryEnabled,
            onCheckedChange = { retryEnabled = it },
            label = "Retry",
            modifier = Modifier.testTag("download_confirm_retry_cb")
          )
          CompactConfirmCheckbox(
            checked = useProxy,
            onCheckedChange = {
              useProxy = it
              if (it) showAdvanceOptions = true
            },
            label = "Use proxy",
            modifier = Modifier.testTag("download_confirm_proxy_cb")
          )
        }

        CompactConfirmCheckbox(
          checked = hiddenFile,
          onCheckedChange = { hiddenFile = it },
          label = "Hidden file",
          modifier = Modifier.testTag("download_confirm_hidden_cb")
        )

        CompactConfirmCheckbox(
          checked = useAdvancedMethod,
          onCheckedChange = { useAdvancedMethod = it },
          label = "Use advance download method",
          modifier = Modifier.testTag("download_confirm_adv_method_cb")
        )

        CompactConfirmCheckbox(
          checked = showAdvanceOptions,
          onCheckedChange = { showAdvanceOptions = it },
          label = "Advance option",
          modifier = Modifier.testTag("download_confirm_adv_opt_cb")
        )

        AnimatedVisibility(visible = showAdvanceOptions, enter = expandVertically(), exit = shrinkVertically()) {
          Surface(
            color = colors.raised,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              if (useAdvancedMethod) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Text("Parts", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 4, 8, 16, 32).forEach { p ->
                      val sel = partsCount == p
                      Surface(
                        color = if (sel) colors.accent else colors.card,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (sel) colors.accent else colors.border),
                        modifier = Modifier.clickable { partsCount = p }
                      ) {
                        Text(
                          text = p.toString(),
                          color = if (sel) colors.onAccent else colors.textPrimary,
                          style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceMonoFontFamily, fontWeight = FontWeight.Bold),
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                      }
                    }
                  }
                }
              }
              CompactInlineField(label = "Referer", value = referer, onValueChange = { referer = it })
              CompactInlineField(label = "User-Agent", value = userAgent, onValueChange = { userAgent = it })
              if (useProxy) {
                CompactInlineField(
                  label = "Proxy (host:port)",
                  value = proxyAddress,
                  onValueChange = { proxyAddress = it }
                )
              }
            }
          }
        }

        CompactConfirmCheckbox(
          checked = useSystemDownloadManager,
          onCheckedChange = { useSystemDownloadManager = it },
          label = "Use system download manager (UDM can't track this download)",
          modifier = Modifier.testTag("download_confirm_sys_dm_cb")
        )

        Spacer(Modifier.height(2.dp))

        // Bottom Buttons: ADD | CANCEL | START
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          TextButton(
            onClick = {
              onConfirm(
                editableUrl,
                fileNameStem,
                fileExtension,
                savePath,
                wifiOnly,
                retryEnabled,
                useProxy,
                proxyAddress,
                hiddenFile,
                useAdvancedMethod,
                partsCount,
                useSystemDownloadManager,
                referer,
                userAgent,
                detectedMime,
                detectedBytes,
                false
              )
            },
            modifier = Modifier.testTag("download_confirm_add_btn")
          ) {
            Text("ADD", color = colors.downloadActivity, fontWeight = FontWeight.Bold, fontSize = 13.sp)
          }

          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.testTag("download_confirm_cancel_btn")
            ) {
              Text("CANCEL", color = colors.textSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            TextButton(
              onClick = {
                onConfirm(
                  editableUrl,
                  fileNameStem,
                  fileExtension,
                  savePath,
                  wifiOnly,
                  retryEnabled,
                  useProxy,
                  proxyAddress,
                  hiddenFile,
                  useAdvancedMethod,
                  partsCount,
                  useSystemDownloadManager,
                  referer,
                  userAgent,
                  detectedMime,
                  detectedBytes,
                  true
                )
              },
              modifier = Modifier.testTag("download_confirm_start_btn")
            ) {
              Text("START", color = colors.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompactConfirmCheckbox(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  label: String,
  accentLabel: Boolean = false,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  Row(
    modifier = modifier.clickable { onCheckedChange(!checked) }.padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Checkbox(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = CheckboxDefaults.colors(
        checkedColor = colors.accent,
        uncheckedColor = colors.textSecondary,
        checkmarkColor = colors.onAccent
      ),
      modifier = Modifier.size(22.dp)
    )
    Spacer(Modifier.width(6.dp))
    Text(
      text = label,
      color = if (accentLabel) colors.warning else colors.textPrimary,
      style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
      maxLines = 2
    )
  }
}

@Composable
private fun CompactInlineField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit
) {
  val colors = LocalUdmColors.current
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(label, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp)
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .background(colors.card, RoundedCornerShape(6.dp))
          .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
      BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary, fontFamily = SpaceMonoFontFamily, fontSize = 11.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier = Modifier.fillMaxWidth()
      )
    }
  }
}
