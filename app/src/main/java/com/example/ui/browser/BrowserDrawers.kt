package com.example.ui.browser

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.AdBlockStats
import com.example.ui.icons.UdmPixelIcons
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily
import com.example.viewmodel.BrowserTabState
import kotlinx.coroutines.flow.StateFlow

@Composable
fun LeftTabDrawerOverlay(
  drawerFraction: Float,
  tabs: List<BrowserTabState>,
  activeTabId: String,
  isReordering: Boolean,
  onSetReordering: (Boolean) -> Unit,
  onDragDelta: (deltaX: Float) -> Unit,
  onDragRelease: (velocityX: Float) -> Unit,
  onDismiss: () -> Unit,
  onSelectTab: (String) -> Unit,
  onCloseTab: (String) -> Unit,
  onNewTab: (incognito: Boolean) -> Unit,
  onCloseOtherTabs: () -> Unit,
  onCloseAllTabs: () -> Unit,
  onReorder: (from: Int, to: Int) -> Unit
) {
  if (drawerFraction <= 0.005f) return

  val colors = LocalUdmColors.current
  val density = LocalDensity.current
  val drawerWidthPx = with(density) { 300.dp.toPx() }

  Box(modifier = Modifier.fillMaxSize()) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .graphicsLayer { alpha = drawerFraction.coerceIn(0f, 1f) }
          .background(Color.Black.copy(alpha = 0.62f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss
          )
    )

    Surface(
      color = colors.card,
      border = BorderStroke(1.dp, colors.border),
      modifier =
        Modifier.align(Alignment.CenterEnd)
          .fillMaxHeight()
          .width(300.dp)
          .graphicsLayer {
            translationX = ((1f - drawerFraction.coerceIn(0f, 1f)) * drawerWidthPx)
          }
          .pointerInput(Unit) {
            val tracker = VelocityTracker()
            detectHorizontalDragGestures(
              onDragStart = { tracker.resetTracking() },
              onHorizontalDrag = { change, dragAmount ->
                tracker.addPosition(change.uptimeMillis, change.position)
                onDragDelta(dragAmount)
              },
              onDragEnd = {
                val vx = runCatching { tracker.calculateVelocity().x }.getOrDefault(0f)
                onDragRelease(vx)
              },
              onDragCancel = { onDragRelease(0f) }
            )
          }
          .testTag("browser_left_tab_drawer")
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            "Tabs (${tabs.size})",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold
          )
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (isReordering) {
              TextButton(onClick = { onSetReordering(false) }) {
                Text("Done", color = colors.accent, fontWeight = FontWeight.SemiBold)
              }
            } else {
              IconButton(
                onClick = { onNewTab(true); onDismiss() },
                modifier = Modifier.size(40.dp)
              ) {
                Icon(
                  Icons.Default.VisibilityOff,
                  contentDescription = "New incognito tab",
                  tint = colors.downloadActivity,
                  modifier = Modifier.size(20.dp)
                )
              }
              IconButton(
                onClick = { onNewTab(false); onDismiss() },
                modifier = Modifier.size(40.dp).testTag("tab_drawer_new_tab")
              ) {
                Icon(Icons.Default.Add, contentDescription = "New tab", tint = colors.accent)
              }
            }
          }
        }

        if (isReordering) {
          Text(
            "Reordering mode • Drag or tap arrows to move tabs",
            style = MaterialTheme.typography.labelSmall,
            color = colors.accent,
            modifier = Modifier.padding(bottom = 8.dp)
          )
        } else {
          Text(
            "Tap to switch • Long-press to reorder • Swipe right to close",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(bottom = 8.dp)
          )
        }

        LazyColumn(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          itemsIndexed(tabs, key = { _, t -> t.id }) { index, tab ->
            val isActive = tab.id == activeTabId
            var dragY by remember { mutableFloatStateOf(0f) }
            val host =
              runCatching { Uri.parse(tab.url).host }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: "Start Page"

            Surface(
              color = if (isActive) colors.raised else colors.background,
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(if (isActive) 1.5.dp else 1.dp, if (isActive) colors.accent else colors.border),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .pointerInput(index, tabs.size) {
                    detectDragGesturesAfterLongPress(
                      onDragStart = {
                        onSetReordering(true)
                        dragY = 0f
                      },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        dragY += dragAmount.y
                        if (dragY > 68f && index < tabs.lastIndex) {
                          onReorder(index, index + 1)
                          dragY = 0f
                        } else if (dragY < -68f && index > 0) {
                          onReorder(index, index - 1)
                          dragY = 0f
                        }
                      },
                      onDragEnd = { dragY = 0f }
                    )
                  }
                  .clickable {
                    if (!isReordering) {
                      onSelectTab(tab.id)
                      onDismiss()
                    }
                  }
                  .testTag("tab_drawer_item_${tab.id}")
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
              ) {
                Surface(
                  color = if (tab.isIncognito) colors.downloadActivity.copy(alpha = 0.2f) else colors.card,
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.size(34.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else UdmPixelIcons.Globe,
                      contentDescription = null,
                      tint = if (isActive) colors.accent else colors.textSecondary,
                      modifier = Modifier.size(18.dp)
                    )
                  }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    tab.title.ifBlank { "New Tab" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isActive) colors.accent else colors.textPrimary,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    if (tab.isIncognito) "Incognito • $host" else host,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
                if (isReordering) {
                  IconButton(
                    onClick = { if (index > 0) onReorder(index, index - 1) },
                    enabled = index > 0,
                    modifier = Modifier.size(36.dp)
                  ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                  }
                  IconButton(
                    onClick = { if (index < tabs.lastIndex) onReorder(index, index + 1) },
                    enabled = index < tabs.lastIndex,
                    modifier = Modifier.size(36.dp)
                  ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
                  }
                } else {
                  IconButton(
                    onClick = { onCloseTab(tab.id) },
                    modifier = Modifier.size(36.dp)
                  ) {
                    Icon(Icons.Default.Close, contentDescription = "Close tab", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }

        HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          TextButton(onClick = onCloseOtherTabs, enabled = tabs.size > 1) {
            Text("Close others", color = colors.textSecondary, fontSize = 12.sp)
          }
          TextButton(onClick = { onCloseAllTabs(); onDismiss() }) {
            Text("Close all", color = colors.error, fontSize = 12.sp)
          }
        }
      }
    }
  }
}

@Composable
fun RightBrowserMenuOverlay(
  visible: Boolean,
  tab: BrowserTabState,
  globalAdBlock: Boolean,
  blockPopupAds: Boolean,
  siteAdBlockDisabled: Boolean,
  adBlockStatsFlow: StateFlow<AdBlockStats>,
  onDismiss: () -> Unit,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onReload: () -> Unit,
  onSharePage: () -> Unit,
  onCopyLink: () -> Unit,
  onFindInPage: () -> Unit,
  onToggleDesktop: () -> Unit,
  onNewTab: () -> Unit,
  onNewIncognitoTab: () -> Unit,
  onToggleBookmark: () -> Unit,
  onOpenBookmarks: () -> Unit,
  onOpenHistory: () -> Unit,
  onOpenPasswords: () -> Unit,
  onToggleGlobalAdBlock: () -> Unit,
  onToggleBlockPopupAds: () -> Unit,
  onToggleSiteAdBlock: () -> Unit,
  onCaptureMedia: () -> Unit,
  onViewPageResources: () -> Unit,
  onHideElementMode: () -> Unit,
  onOpenInExternalApp: () -> Unit,
  onRememberTabsAndExit: () -> Unit,
  onExitBrowser: () -> Unit
) {
  val colors = LocalUdmColors.current

  Box(modifier = Modifier.fillMaxSize()) {
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(tween(140)),
      exit = fadeOut(tween(140))
    ) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = onDismiss
            )
      )
    }

    AnimatedVisibility(
      visible = visible,
      enter = slideInHorizontally(tween(190)) { it },
      exit = slideOutHorizontally(tween(170)) { it },
      modifier = Modifier.align(Alignment.CenterEnd)
    ) {
      var dragAccum by remember { mutableFloatStateOf(0f) }
      Surface(
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
        modifier =
          Modifier.fillMaxHeight()
            .width(292.dp)
            .pointerInput(Unit) {
              detectHorizontalDragGestures(
                onHorizontalDrag = { _, dragAmount ->
                  dragAccum += dragAmount
                  if (dragAccum > 85f) {
                    dragAccum = 0f
                    onDismiss()
                  }
                },
                onDragEnd = { dragAccum = 0f }
              )
            }
            .testTag("browser_right_menu")
      ) {
        Column(modifier = Modifier.fillMaxSize()) {
          Row(
            modifier = Modifier.fillMaxWidth().background(colors.raised).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
          ) {
            IconButton(onClick = { onBack(); onDismiss() }, enabled = tab.canGoBack) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = if (tab.canGoBack) colors.textPrimary else colors.border)
            }
            IconButton(onClick = { onForward(); onDismiss() }, enabled = tab.canGoForward) {
              Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", tint = if (tab.canGoForward) colors.textPrimary else colors.border)
            }
            IconButton(onClick = { onReload(); onDismiss() }) {
              Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = colors.textPrimary)
            }
            IconButton(onClick = { onToggleBookmark(); onDismiss() }) {
              Icon(Icons.Default.BookmarkBorder, contentDescription = "Bookmark page", tint = colors.accent)
            }
            IconButton(onClick = { onSharePage(); onDismiss() }) {
              Icon(Icons.Default.Share, contentDescription = "Share page", tint = colors.textPrimary)
            }
          }

          ShieldsTelemetryStrip(adBlockStatsFlow = adBlockStatsFlow)
          HorizontalDivider(color = colors.border)

          LazyColumn(
            modifier = Modifier.weight(1f).testTag("browser_right_menu_list"),
            contentPadding = PaddingValues(vertical = 6.dp)
          ) {
            item(key = "new_tab") { MenuRow(Icons.Default.Add, "New Tab") { onNewTab(); onDismiss() } }
            item(key = "incognito") { MenuRow(Icons.Default.VisibilityOff, "Anonymous / Incognito Browsing") { onNewIncognitoTab(); onDismiss() } }
            item(key = "bookmarks") { MenuRow(UdmPixelIcons.Bookmark, "Bookmarks") { onOpenBookmarks(); onDismiss() } }
            item(key = "history") { MenuRow(Icons.Default.History, "History") { onOpenHistory(); onDismiss() } }
            item(key = "passwords") { MenuRow(Icons.Default.Key, "Password Manager") { onOpenPasswords(); onDismiss() } }

            item(key = "div_1") { HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 6.dp)) }

            item(key = "block_ads") {
              MenuToggleRow(
                icon = UdmPixelIcons.Shield,
                label = "Block Ads",
                checked = globalAdBlock,
                onToggle = onToggleGlobalAdBlock
              )
            }
            item(key = "block_popups") {
              MenuToggleRow(
                icon = UdmPixelIcons.Shield,
                label = "Block Pop-up Ads",
                checked = blockPopupAds,
                onToggle = onToggleBlockPopupAds
              )
            }
            item(key = "site_disable") {
              MenuToggleRow(
                icon = Icons.Default.PublicOff,
                label = "Disable Adblocker on This Website",
                checked = siteAdBlockDisabled,
                onToggle = onToggleSiteAdBlock
              )
            }

            item(key = "div_2") { HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 6.dp)) }

            item(key = "capture") { MenuRow(Icons.Default.VideoLibrary, "Capture Audio/Video") { onCaptureMedia(); onDismiss() } }
            item(key = "resources") { MenuRow(UdmPixelIcons.TorrentFile, "View Page Resources") { onViewPageResources(); onDismiss() } }
            item(key = "hide_el") { MenuRow(Icons.Default.VisibilityOff, "Hide Element") { onHideElementMode(); onDismiss() } }
            item(key = "find") { MenuRow(Icons.Default.FindInPage, "Find in Page") { onFindInPage(); onDismiss() } }
            item(key = "desktop") {
              MenuToggleRow(
                icon = Icons.Default.DesktopWindows,
                label = "Desktop Site",
                checked = tab.desktopMode,
                onToggle = onToggleDesktop
              )
            }
            item(key = "copy") { MenuRow(Icons.Default.ContentCopy, "Copy Link") { onCopyLink(); onDismiss() } }
            item(key = "open_app") { MenuRow(Icons.AutoMirrored.Filled.OpenInNew, "Open in App") { onOpenInExternalApp(); onDismiss() } }

            item(key = "div_3") { HorizontalDivider(color = colors.border, modifier = Modifier.padding(vertical = 6.dp)) }

            item(key = "save_exit") { MenuRow(Icons.Default.Save, "Remember Tabs & Exit Browser/App") { onRememberTabsAndExit(); onDismiss() } }
            item(key = "exit") { MenuRow(Icons.Default.ExitToApp, "Exit Browser/App", tint = colors.error) { onExitBrowser(); onDismiss() } }
          }
        }
      }
    }
  }
}

@Composable
private fun ShieldsTelemetryStrip(adBlockStatsFlow: StateFlow<AdBlockStats>) {
  val colors = LocalUdmColors.current
  val adBlockStats by adBlockStatsFlow.collectAsStateWithLifecycle()
  Row(
    modifier = Modifier.fillMaxWidth().background(colors.background).padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Text(
      "Shields: ${adBlockStats.requestsBlocked} blocked",
      style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
      color = colors.downloadActivity
    )
    Text(
      "${adBlockStats.popupsBlocked} popups • ${adBlockStats.trackersBlocked} trackers",
      style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
      color = colors.textSecondary
    )
  }
}

@Composable
private fun MenuRow(
  icon: ImageVector,
  label: String,
  tint: Color? = null,
  onClick: () -> Unit
) {
  val colors = LocalUdmColors.current
  val effectiveTint = tint ?: colors.textPrimary
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, contentDescription = null, tint = tint ?: colors.textSecondary, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(14.dp))
    Text(label, style = MaterialTheme.typography.bodyMedium, color = effectiveTint, fontWeight = FontWeight.Medium)
  }
}

@Composable
private fun MenuToggleRow(
  icon: ImageVector,
  label: String,
  checked: Boolean,
  onToggle: () -> Unit
) {
  val colors = LocalUdmColors.current
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onToggle)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(icon, contentDescription = null, tint = if (checked) colors.accent else colors.textSecondary, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(14.dp))
    Text(
      label,
      style = MaterialTheme.typography.bodyMedium,
      color = colors.textPrimary,
      modifier = Modifier.weight(1f)
    )
    Switch(
      checked = checked,
      onCheckedChange = { onToggle() },
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = colors.onAccent,
          checkedTrackColor = colors.accent,
          uncheckedThumbColor = colors.textSecondary,
          uncheckedTrackColor = colors.raised
        )
    )
  }
}
