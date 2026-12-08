package com.example.ui.browser

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.BookmarkEntity
import com.example.data.HistoryEntity
import com.example.data.SavedCredentialEntity
import com.example.data.SecureCrypto
import com.example.engine.DetectedMediaItem
import com.example.engine.FormatUtils
import com.example.ui.icons.UdmPixelIcons
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily

@Composable
fun BookmarksDialog(
  bookmarks: List<BookmarkEntity>,
  currentUrl: String,
  currentTitle: String,
  onDismiss: () -> Unit,
  onOpenBookmark: (String) -> Unit,
  onAddCurrent: () -> Unit,
  onRemove: (Long) -> Unit
) {
  val colors = LocalUdmColors.current
  var query by remember { mutableStateOf("") }
  val filtered =
    remember(bookmarks, query) {
      if (query.isBlank()) bookmarks
      else bookmarks.filter { it.title.contains(query, true) || it.url.contains(query, true) }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.card,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("Bookmarks", color = colors.textPrimary)
        if (currentUrl.isNotBlank()) {
          TextButton(onClick = onAddCurrent) {
            Text("+ Bookmark current", color = colors.accent)
          }
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search bookmarks...", color = colors.textSecondary) },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = colors.accent,
              unfocusedBorderColor = colors.border,
              focusedTextColor = colors.textPrimary,
              unfocusedTextColor = colors.textPrimary
            ),
          modifier = Modifier.fillMaxWidth()
        )
        if (filtered.isEmpty()) {
          Text("No bookmarks saved.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        } else {
          LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.id }) { bm ->
              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth().clickable { onOpenBookmark(bm.url); onDismiss() }
              ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(bm.title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(bm.url, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  IconButton(onClick = { onRemove(bm.id) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete bookmark", tint = colors.error, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close", color = colors.accent) }
    }
  )
}

@Composable
fun HistoryDialog(
  history: List<HistoryEntity>,
  onDismiss: () -> Unit,
  onOpenUrl: (String) -> Unit,
  onDeleteItem: (Long) -> Unit,
  onClearAll: () -> Unit
) {
  val colors = LocalUdmColors.current
  var query by remember { mutableStateOf("") }
  val filtered =
    remember(history, query) {
      if (query.isBlank()) history
      else history.filter { it.title.contains(query, true) || it.url.contains(query, true) }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.card,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("History", color = colors.textPrimary)
        if (history.isNotEmpty()) {
          TextButton(onClick = onClearAll) { Text("Clear all", color = colors.error) }
        }
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search history...", color = colors.textSecondary) },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = colors.accent,
              unfocusedBorderColor = colors.border,
              focusedTextColor = colors.textPrimary,
              unfocusedTextColor = colors.textPrimary
            ),
          modifier = Modifier.fillMaxWidth()
        )
        if (filtered.isEmpty()) {
          Text("No browsing history.", color = colors.textSecondary, style = MaterialTheme.typography.bodySmall)
        } else {
          LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.id }) { item ->
              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth().clickable { onOpenUrl(item.url); onDismiss() }
              ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.url, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  IconButton(onClick = { onDeleteItem(item.id) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = colors.accent) } }
  )
}

@Composable
fun PasswordManagerDialog(
  credentials: List<SavedCredentialEntity>,
  currentHost: String,
  onDismiss: () -> Unit,
  onSaveCredential: (host: String, username: String, passwordPlain: String) -> Unit,
  onDeleteCredential: (Long) -> Unit,
  onCopyPassword: (String) -> Unit
) {
  val colors = LocalUdmColors.current
  var host by remember { mutableStateOf(currentHost) }
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.card,
    title = { Text("Password Manager (Keystore AES-256)", color = colors.textPrimary) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = host,
          onValueChange = { host = it },
          label = { Text("Website host", color = colors.textSecondary) },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedTextColor = colors.textPrimary, unfocusedTextColor = colors.textPrimary),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("Username / Email", color = colors.textSecondary) },
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedTextColor = colors.textPrimary, unfocusedTextColor = colors.textPrimary),
          modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("Password", color = colors.textSecondary) },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
          colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, unfocusedBorderColor = colors.border, focusedTextColor = colors.textPrimary, unfocusedTextColor = colors.textPrimary),
          modifier = Modifier.fillMaxWidth()
        )
        Button(
          onClick = {
            if (host.isNotBlank() && username.isNotBlank() && password.isNotBlank()) {
              onSaveCredential(host, username, password)
              username = ""; password = ""
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text("Encrypt & Save", fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          items(credentials, key = { it.id }) { cred ->
            Surface(color = colors.raised, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, colors.border)) {
              Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(cred.host, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                  Text(cred.username, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = { onCopyPassword(SecureCrypto.decrypt(cred.encryptedPassword)) }) {
                  Text("Copy", color = colors.accent)
                }
                IconButton(onClick = { onDeleteCredential(cred.id) }, modifier = Modifier.size(34.dp)) {
                  Icon(Icons.Default.Delete, contentDescription = "Delete", tint = colors.error, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = colors.accent) } }
  )
}

@Composable
fun DetectedMediaDownloadsDialog(
  mediaItems: List<DetectedMediaItem>,
  hideSmallFiles: Boolean = true,
  isScanning: Boolean,
  canScan: Boolean,
  onRescan: () -> Unit,
  onDismiss: () -> Unit,
  onDownloadMedia: (DetectedMediaItem) -> Unit
) {
  val colors = LocalUdmColors.current
  var showSmallOverride by remember { mutableStateOf(false) }
  val hiddenCount =
    remember(mediaItems, hideSmallFiles) {
      if (!hideSmallFiles) 0
      else mediaItems.count { item ->
        val threshold = if (item.mimeType.startsWith("image/", true)) 51_200L else 1_048_576L
        item.sizeBytes in 1L until threshold
      }
    }
  val sortedMedia =
    remember(mediaItems, hideSmallFiles, showSmallOverride) {
      mediaItems
        .filter { item ->
          if (!hideSmallFiles || showSmallOverride || item.sizeBytes <= 0L) true
          else {
            val threshold = if (item.mimeType.startsWith("image/", true)) 51_200L else 1_048_576L
            item.sizeBytes >= threshold
          }
        }
        .sortedWith(
          compareByDescending<DetectedMediaItem> { qualitySortScore(it.qualityHint) }
            .thenByDescending { it.detectedAt }
        )
    }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
    Surface(
      color = colors.card,
      shape = RoundedCornerShape(18.dp),
      border = BorderStroke(1.dp, colors.border),
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 20.dp)
          .widthIn(max = 520.dp)
          .testTag("detected_media_downloads_dialog")
    ) {
      Column(modifier = Modifier.padding(18.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Surface(
              color = colors.accentContainer,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f)),
              modifier = Modifier.size(34.dp)
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = UdmPixelIcons.DownloadArrow,
                  contentDescription = null,
                  tint = colors.accent,
                  modifier = Modifier.size(18.dp)
                )
              }
            }
            Text(
              text = "Downloads",
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary,
              fontWeight = FontWeight.Bold
            )
            if (sortedMedia.isNotEmpty()) {
              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, colors.border)
              ) {
                Text(
                  text = sortedMedia.size.toString(),
                  color = colors.downloadActivity,
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = SpaceMonoFontFamily),
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
              }
            }
          }
          if (isScanning) {
            CircularProgressIndicator(
              color = colors.downloadActivity,
              strokeWidth = 2.dp,
              modifier = Modifier.size(18.dp)
            )
          }
        }

        Spacer(Modifier.height(14.dp))

        if (sortedMedia.isEmpty()) {
          Surface(
            color = colors.raised,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth()
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 22.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              Icon(
                imageVector = UdmPixelIcons.DownloadArrow,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(26.dp)
              )
              Text(
                text = if (isScanning) "Scanning page for downloads..." else "No downloads detected yet",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold
              )
              Text(
                text =
                  if (canScan) "Start playing a video or audio on the page, or tap Scan."
                  else "Open a webpage first to detect downloadable videos or audio.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
              )
            }
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            items(sortedMedia, key = { it.url }) { m ->
              val qualityLabel =
                m.qualityHint.ifBlank {
                  m.extension.uppercase().ifBlank { if (m.isAudio) "AUDIO" else "VIDEO" }
                }
              val formatLabel = m.extension.uppercase().ifBlank { if (m.isStream) "STREAM" else "FILE" }
              val sizeLabel =
                when {
                  m.sizeBytes > 0L -> FormatUtils.formatBytes(m.sizeBytes)
                  m.isStream -> "Stream"
                  else -> "Direct"
                }

              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable {
                      onDownloadMedia(m)
                      onDismiss()
                    }
                    .testTag("detected_media_popup_item")
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Surface(
                    color = colors.card,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.size(38.dp)
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = if (m.isAudio) Icons.Default.AudioFile else Icons.Default.VideoFile,
                        contentDescription = null,
                        tint = colors.downloadActivity,
                        modifier = Modifier.size(19.dp)
                      )
                    }
                  }

                  Spacer(Modifier.width(10.dp))

                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                  ) {
                    Text(
                      text = m.title,
                      color = colors.textPrimary,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis
                    )

                    // Lower section with quality pill prominently shown alongside format & size
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                      Surface(
                        color = colors.accentContainer,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f))
                      ) {
                        Text(
                          text = qualityLabel,
                          color = colors.accent,
                          style =
                            MaterialTheme.typography.labelSmall.copy(
                              fontFamily = SpaceMonoFontFamily,
                              fontWeight = FontWeight.Bold,
                              fontSize = 11.sp
                            ),
                          maxLines = 1,
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                      }

                      Text(
                        text = "$formatLabel • $sizeLabel",
                        color = colors.textSecondary,
                        style =
                          MaterialTheme.typography.labelSmall.copy(
                            fontFamily = SpaceMonoFontFamily,
                            fontSize = 11.sp
                          ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                      )
                    }
                  }

                  Spacer(Modifier.width(8.dp))

                  Surface(
                    color = colors.accent,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(36.dp)
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = UdmPixelIcons.DownloadArrow,
                        contentDescription = "Download $qualityLabel",
                        tint = colors.onAccent,
                        modifier = Modifier.size(18.dp)
                      )
                    }
                  }
                }
              }
            }
          }
        }

        Spacer(Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (hiddenCount > 0) {
            TextButton(onClick = { showSmallOverride = !showSmallOverride }) {
              Text(
                text = if (showSmallOverride) "Hide $hiddenCount small" else "Show $hiddenCount small",
                color = colors.textSecondary,
                fontSize = 12.sp
              )
            }
          } else {
            Spacer(Modifier.width(1.dp))
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (canScan) {
              TextButton(onClick = onRescan, enabled = !isScanning) {
                Text(
                  text = if (isScanning) "Scanning..." else "Scan page",
                  color = colors.downloadActivity,
                  fontWeight = FontWeight.SemiBold
                )
              }
              Spacer(Modifier.width(4.dp))
            }
            TextButton(onClick = onDismiss) {
              Text("Close", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }
}

private fun qualitySortScore(quality: String): Int {
  val digits = Regex("(\\d{3,4})p", RegexOption.IGNORE_CASE).find(quality)?.groupValues?.getOrNull(1)?.toIntOrNull()
  if (digits != null) return 1000 + digits
  val q = quality.lowercase()
  return when {
    q.contains("4k") || q.contains("2160") -> 3160
    q.contains("hls") -> 500
    q.contains("dash") -> 450
    q.contains("mp4") || q.contains("video") -> 300
    q.contains("audio") || q.contains("mp3") -> 200
    else -> 100
  }
}

@Composable
fun PageResourcesDialog(
  mediaItems: List<DetectedMediaItem>,
  resources: List<String>,
  onDismiss: () -> Unit,
  onDownloadMedia: (DetectedMediaItem) -> Unit,
  onDownloadUrl: (String) -> Unit
) {
  val colors = LocalUdmColors.current
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = colors.card,
    title = { Text("Detected Media & Resources", color = colors.textPrimary) },
    text = {
      LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (mediaItems.isNotEmpty()) {
          item { Text("Captured Audio / Video (${mediaItems.size})", style = MaterialTheme.typography.labelLarge, color = colors.accent) }
          items(mediaItems, key = { it.url }) { m ->
            Surface(
              color = colors.raised,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, colors.border),
              modifier = Modifier.fillMaxWidth().clickable { onDownloadMedia(m); onDismiss() }
            ) {
              Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(m.title, color = colors.textPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text("${m.qualityHint} • ${m.mimeType} • ${FormatUtils.formatBytes(m.sizeBytes)}", color = colors.textSecondary, style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily))
                }
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.Download, contentDescription = "Download", tint = colors.accent)
              }
            }
          }
        }
        if (resources.isNotEmpty()) {
          item { Text("Recent Network Resources (${resources.size})", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary) }
          items(resources, key = { it }) { res ->
            Surface(
              color = colors.background,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, colors.border),
              modifier = Modifier.fillMaxWidth().clickable { onDownloadUrl(res); onDismiss() }
            ) {
              Text(res, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = colors.accent) } }
  )
}
