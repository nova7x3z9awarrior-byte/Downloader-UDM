package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.UdmApplication
import com.example.data.TransferKind
import com.example.engine.FormatUtils
import com.example.engine.MediaSniffer
import com.example.engine.VideoExtractorEngine
import com.example.ui.icons.UdmPixelIcons
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily
import com.example.viewmodel.MainTab
import com.example.viewmodel.PendingDownloadConfirm
import com.example.viewmodel.UdmViewModel
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
fun BrowserScreen(
  viewModel: UdmViewModel,
  onNavigateTab: (MainTab) -> Unit,
  onExitApp: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  val context = LocalContext.current
  val density = LocalDensity.current
  val app = context.applicationContext as UdmApplication
  val keyboard = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val addressFocusRequester = remember { FocusRequester() }
  val addressSurfaceInteraction = remember { MutableInteractionSource() }
  var isAddressFocused by remember { mutableStateOf(false) }
  var customVideoView by remember { mutableStateOf<View?>(null) }
  var customVideoCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  val tabs by viewModel.browserTabs.collectAsStateWithLifecycle()
  val activeTabId by viewModel.activeBrowserTabId.collectAsStateWithLifecycle()
  val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
  val pullProgressState = remember(activeTab.id) { mutableFloatStateOf(0f) }
  var isPullRefreshing by remember(activeTab.id) { mutableStateOf(false) }
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val history by viewModel.history.collectAsStateWithLifecycle()
  val credentials by viewModel.savedCredentials.collectAsStateWithLifecycle()
  val siteRules by viewModel.siteRules.collectAsStateWithLifecycle()
  val isScanningMedia by viewModel.isScanningBrowserMedia.collectAsStateWithLifecycle()
  val pendingPopupPrompt by viewModel.pendingPopupPrompt.collectAsStateWithLifecycle()
  val pendingDownloadConfirm by viewModel.pendingDownloadConfirm.collectAsStateWithLifecycle()

  val coroutineScope = rememberCoroutineScope()
  val drawerWidthPx = with(density) { 300.dp.toPx() }
  val tabDrawerFraction = remember { Animatable(0f) }
  val isTabDrawerOpen by remember { derivedStateOf { tabDrawerFraction.value > 0.01f } }
  var isTabReordering by remember { mutableStateOf(false) }

  fun openTabDrawer() {
    coroutineScope.launch { tabDrawerFraction.animateTo(1f, tween(210)) }
  }

  fun closeTabDrawer() {
    isTabReordering = false
    coroutineScope.launch { tabDrawerFraction.animateTo(0f, tween(180)) }
  }

  fun settleTabDrawer(velocityX: Float) {
    coroutineScope.launch {
      val shouldOpen =
        velocityX < -500f || (velocityX <= 500f && tabDrawerFraction.value >= 0.35f)
      if (!shouldOpen) isTabReordering = false
      tabDrawerFraction.animateTo(if (shouldOpen) 1f else 0f, tween(180))
    }
  }

  val currentHost = remember(activeTab.url) { runCatching { Uri.parse(activeTab.url).host.orEmpty() }.getOrDefault("") }
  val siteAdBlockDisabled = remember(siteRules, currentHost) {
    siteRules.firstOrNull { it.host.equals(currentHost, ignoreCase = true) }?.adBlockDisabled == true
  }
  val effectivePopupPolicy =
    remember(siteRules, currentHost, settings.popupPolicy) {
      app.adBlockEngine.getPopupPolicyForHost(currentHost, settings.popupPolicy)
    }
  val frequentSites =
    remember(history, settings.startPageShowFrequent) {
      if (!settings.startPageShowFrequent) emptyList()
      else {
        history
          .asSequence()
          .filter { it.url.startsWith("http://", true) || it.url.startsWith("https://", true) }
          .groupBy { h ->
            runCatching { Uri.parse(h.url).host.orEmpty().removePrefix("www.") }.getOrDefault("").lowercase()
          }
          .filterKeys { it.isNotBlank() }
          .entries
          .sortedByDescending { it.value.size }
          .take(6)
          .map { (host, items) ->
            val latest = items.maxByOrNull { it.visitedAt } ?: items.first()
            Triple(host, latest.title.ifBlank { host }, latest.url)
          }
      }
    }

  LaunchedEffect(activeTab.id, activeTab.isLoading, isPullRefreshing) {
    if (isPullRefreshing) {
      if (!activeTab.isLoading) {
        delay(350)
        isPullRefreshing = false
      } else {
        delay(12_000)
        isPullRefreshing = false
      }
    }
  }

  var showRightMenu by remember { mutableStateOf(false) }
  var showBookmarksDialog by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var showPasswordsDialog by remember { mutableStateOf(false) }
  var showResourcesDialog by remember { mutableStateOf(false) }
  var showDetectedDownloadsDialog by remember { mutableStateOf(false) }
  var showFindBar by remember { mutableStateOf(false) }
  var findQuery by remember { mutableStateOf("") }
  var hideElementMode by remember { mutableStateOf(false) }
  var contextMenuTarget by remember { mutableStateOf<WebViewContextTarget?>(null) }

  var addressInput by remember(activeTab.id) {
    mutableStateOf(TextFieldValue(activeTab.url))
  }
  LaunchedEffect(activeTab.url, isAddressFocused) {
    if (!isAddressFocused && addressInput.text != activeTab.url) {
      addressInput = TextFieldValue(activeTab.url)
    }
  }
  LaunchedEffect(isAddressFocused) {
    if (isAddressFocused) {
      val snapshotText = addressInput.text
      if (snapshotText.isNotEmpty()) {
        addressInput = addressInput.copy(selection = TextRange(0, snapshotText.length))
      }
      keyboard?.show()
      delay(60)
      if (isAddressFocused && addressInput.text == snapshotText && snapshotText.isNotEmpty()) {
        addressInput = addressInput.copy(selection = TextRange(0, snapshotText.length))
      }
      if (isAddressFocused) {
        keyboard?.show()
      }
    }
  }

  // Exact UDM Back Priority (Part 6.5)
  BackHandler(enabled = true) {
    when {
      customVideoView != null -> {
        customVideoCallback?.onCustomViewHidden()
        customVideoView = null
        customVideoCallback = null
      }
      contextMenuTarget != null -> contextMenuTarget = null
      showRightMenu -> showRightMenu = false
      isTabDrawerOpen -> {
        if (isTabReordering) isTabReordering = false else closeTabDrawer()
      }
      pendingDownloadConfirm != null -> viewModel.dismissDownloadConfirm()
      showDetectedDownloadsDialog -> showDetectedDownloadsDialog = false
      showBookmarksDialog -> showBookmarksDialog = false
      showHistoryDialog -> showHistoryDialog = false
      showPasswordsDialog -> showPasswordsDialog = false
      showResourcesDialog -> showResourcesDialog = false
      showFindBar -> {
        showFindBar = false
        viewModel.webViewPool[activeTab.id]?.clearMatches()
      }
      hideElementMode -> hideElementMode = false
      isAddressFocused -> {
        focusManager.clearFocus()
        keyboard?.hide()
      }
      viewModel.webViewPool[activeTab.id]?.canGoBack() == true -> {
        viewModel.webViewPool[activeTab.id]?.goBack()
      }
      else -> onNavigateTab(MainTab.TRANSFERS)
    }
  }

  fun navigateActiveTab(rawInput: String) {
    val resolved = viewModel.resolveSearchEngineUrl(rawInput, settings)
    viewModel.updateTabState(activeTab.id) {
      it.copy(url = resolved, isLoading = true, pageResources = emptyList())
    }
    viewModel.switchDetectionServerSession(
      tabId = activeTab.id,
      serverIdentity = "nav",
      pageUrl = resolved,
      videoPageIdentity = resolved.substringBefore('#')
    )
    val wv = viewModel.webViewPool[activeTab.id]
    val headers = app.adBlockEngine.gpcRequestHeaders(settings.sendGpcSignal)
    if (wv != null) {
      if (headers.isNotEmpty()) wv.loadUrl(resolved, headers) else wv.loadUrl(resolved)
    }
  }

  Box(modifier = modifier.fillMaxSize().background(colors.background)) {
    Column(modifier = Modifier.fillMaxSize()) {
      // Top Address Bar matching Screenshot 1 visual style with UDM Left Tab Button & Right 3-Dot Menu
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // Left-side Tab Drawer Button (UDM-specific Part 6.3)
        Surface(
          color = colors.card,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.5.dp, if (activeTab.isIncognito) colors.downloadActivity else colors.textSecondary),
          modifier =
            Modifier.size(38.dp)
              .clip(RoundedCornerShape(10.dp))
              .clickable { openTabDrawer() }
              .testTag("browser_left_tab_button")
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = tabs.size.toString(),
              color = if (activeTab.isIncognito) colors.downloadActivity else colors.textPrimary,
              fontFamily = SpaceMonoFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 13.sp
            )
          }
        }

        // Center Address Input Box matching Screenshot 1
        Surface(
          color = colors.card,
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, colors.border),
          modifier =
            Modifier.weight(1f)
              .height(46.dp)
              .clickable(
                interactionSource = addressSurfaceInteraction,
                indication = null
              ) {
                if (!isAddressFocused) {
                  addressFocusRequester.requestFocus()
                }
                keyboard?.show()
              }
        ) {
          Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            if (activeTab.url.startsWith("https://")) {
              Icon(
                Icons.Default.Lock,
                contentDescription = "HTTPS secure",
                tint = colors.success,
                modifier = Modifier.size(15.dp)
              )
              Spacer(Modifier.width(6.dp))
            } else if (activeTab.isIncognito) {
              Icon(
                Icons.Default.VisibilityOff,
                contentDescription = "Incognito",
                tint = colors.downloadActivity,
                modifier = Modifier.size(15.dp)
              )
              Spacer(Modifier.width(6.dp))
            }

            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
              if (addressInput.text.isEmpty()) {
                Text(
                  "Search or type an address",
                  color = colors.textSecondary,
                  fontSize = 14.sp,
                  maxLines = 1
                )
              }
              BasicTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions =
                  KeyboardActions(
                    onGo = {
                      focusManager.clearFocus()
                      keyboard?.hide()
                      navigateActiveTab(addressInput.text)
                    }
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .focusRequester(addressFocusRequester)
                    .onFocusChanged { focus ->
                      isAddressFocused = focus.isFocused
                    }
                    .testTag("browser_address_input")
              )
            }

            if (addressInput.text.isNotEmpty()) {
              IconButton(
                onClick = {
                  addressInput = TextFieldValue("")
                  addressFocusRequester.requestFocus()
                  keyboard?.show()
                },
                modifier = Modifier.size(28.dp)
              ) {
                Icon(Icons.Default.Close, contentDescription = "Clear URL", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
              }
            }
          }
        }

        // Right-side Page Downloads Button + Three-Dot Menu Button
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
          IconButton(
            onClick = {
              if (activeTab.url.isNotBlank()) {
                viewModel.webViewPool[activeTab.id]?.evaluateJavascript(MEDIA_SCAN_JS, null)
                viewModel.inspectTabMediaDownloads(activeTab.id)
              }
              showDetectedDownloadsDialog = true
            },
            modifier = Modifier.size(44.dp).testTag("browser_download_media_button")
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp)) {
              Icon(
                imageVector = UdmPixelIcons.DownloadArrow,
                contentDescription = "Detected page downloads",
                tint = if (activeTab.detectedMedia.isNotEmpty()) colors.accent else colors.textPrimary,
                modifier = Modifier.size(21.dp)
              )
              if (activeTab.detectedMedia.isNotEmpty()) {
                Surface(
                  color = colors.accent,
                  shape = CircleShape,
                  modifier = Modifier.align(Alignment.TopEnd).size(15.dp)
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = activeTab.detectedMedia.size.coerceAtMost(99).toString(),
                      color = colors.onAccent,
                      fontFamily = SpaceMonoFontFamily,
                      fontWeight = FontWeight.Bold,
                      fontSize = 9.sp,
                      maxLines = 1
                    )
                  }
                }
              }
            }
          }

          IconButton(
            onClick = { showRightMenu = true },
            modifier = Modifier.size(44.dp).testTag("browser_right_menu_button")
          ) {
            Icon(
              imageVector = UdmPixelIcons.MorePixels,
              contentDescription = "Browser menu",
              tint = colors.textPrimary,
              modifier = Modifier.size(22.dp)
            )
          }
        }
      }

      // Page Load Progress Bar
      if (activeTab.isLoading && activeTab.progress in 1..99) {
        LinearProgressIndicator(
          progress = { activeTab.progress / 100f },
          color = colors.accent,
          trackColor = colors.background,
          modifier = Modifier.fillMaxWidth().height(2.dp)
        )
      }

      // Find in Page Bar
      AnimatedVisibility(visible = showFindBar, enter = expandVertically(), exit = shrinkVertically()) {
        Surface(color = colors.raised, border = BorderStroke(1.dp, colors.border)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
          ) {
            BasicTextField(
              value = findQuery,
              onValueChange = { q ->
                findQuery = q
                viewModel.webViewPool[activeTab.id]?.findAllAsync(q)
              },
              singleLine = true,
              textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
              cursorBrush = SolidColor(colors.accent),
              modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { viewModel.webViewPool[activeTab.id]?.findNext(false) }, modifier = Modifier.size(36.dp)) {
              Icon(Icons.Default.ArrowUpward, contentDescription = "Previous", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { viewModel.webViewPool[activeTab.id]?.findNext(true) }, modifier = Modifier.size(36.dp)) {
              Icon(Icons.Default.ArrowDownward, contentDescription = "Next", tint = colors.textPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(
              onClick = {
                showFindBar = false
                findQuery = ""
                viewModel.webViewPool[activeTab.id]?.clearMatches()
              },
              modifier = Modifier.size(36.dp)
            ) {
              Icon(Icons.Default.Close, contentDescription = "Close find", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
          }
        }
      }

      // Hide Element Mode Banner
      AnimatedVisibility(visible = hideElementMode) {
        Surface(color = colors.accentContainer, modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
          ) {
            Text(
              "Tap any page banner/element to hide it on $currentHost",
              color = colors.accent,
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { hideElementMode = false }) {
              Text("Done", color = colors.accent, fontWeight = FontWeight.Bold)
            }
          }
        }
      }

      // Main Browser Viewport: Start/Bookmarks Page OR Live Pooled Android WebView
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (activeTab.url.isBlank()) {
          val showFrequent = settings.startPageShowFrequent && frequentSites.isNotEmpty()
          val showBookmarks = settings.startPageShowBookmarks && bookmarks.isNotEmpty()
          if (!showFrequent && !showBookmarks) {
            // Exact Screenshot 1 Empty State
            Column(
              modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
              horizontalAlignment = Alignment.CenterHorizontally
            ) {
              Spacer(Modifier.height(48.dp))
              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.size(52.dp)
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = UdmPixelIcons.Bookmark,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(22.dp)
                  )
                }
              }
              Spacer(Modifier.height(18.dp))
              Text(
                "No bookmarks yet",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
              )
              Spacer(Modifier.height(8.dp))
              Text(
                "Open a page, then choose Bookmark from the page menu.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary,
                textAlign = TextAlign.Center
              )
            }
          } else {
            LazyColumn(
              modifier = Modifier.fillMaxSize(),
              contentPadding = PaddingValues(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              if (showFrequent) {
                item {
                  Text(
                    "Often visited",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 2.dp)
                  )
                }
                val pairs = frequentSites.chunked(2)
                items(pairs, key = { pair -> pair.joinToString("|") { it.first } }) { rowItems ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                  ) {
                    rowItems.forEach { (host, _, url) ->
                      Surface(
                        color = colors.card,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier.weight(1f).clickable { navigateActiveTab(url) }
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                          Surface(
                            color = colors.accentContainer,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.4f)),
                            modifier = Modifier.size(28.dp)
                          ) {
                            Box(contentAlignment = Alignment.Center) {
                              Text(
                                text = host.firstOrNull()?.uppercaseChar()?.toString() ?: "W",
                                color = colors.accent,
                                fontFamily = SpaceMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                              )
                            }
                          }
                          Text(
                            text = host,
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                          )
                        }
                      }
                    }
                    if (rowItems.size == 1) {
                      Spacer(Modifier.weight(1f))
                    }
                  }
                }
              }

              if (showBookmarks) {
                item {
                  Text(
                    "Bookmarks",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = if (showFrequent) 6.dp else 0.dp, bottom = 2.dp)
                  )
                }
                items(bookmarks, key = { it.id }) { bm ->
                  Surface(
                    color = colors.card,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth().clickable { navigateActiveTab(bm.url) }
                  ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                      Icon(UdmPixelIcons.Bookmark, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(12.dp))
                      Column(modifier = Modifier.weight(1f)) {
                        Text(bm.title, color = colors.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(bm.url, color = colors.textSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                      }
                    }
                  }
                }
              }
            }
          }
        } else {
          // Keyed by activeTab.id + renderGeneration so each tab retains its live WebView instance and recovers cleanly after renderer crashes
          key(activeTab.id, activeTab.renderGeneration) {
            UdmWebViewContainer(
              tabId = activeTab.id,
              initialUrl = activeTab.url,
              desktopMode = activeTab.desktopMode,
              textZoomPercent = settings.textSizePercent,
              darkPages = settings.darkPagesEnabled && colors.isDark,
              isIncognito = activeTab.isIncognito,
              globalAdBlock = settings.adBlockEnabled,
              cosmeticEnabled = settings.cosmeticFilteringEnabled,
              blockPopupAds = settings.blockPopupAds,
              redirectProtection = settings.redirectProtection,
              popupPolicy = effectivePopupPolicy,
              hideElementMode = hideElementMode,
              pullToRefreshEnabled = settings.pullToRefreshEnabled,
              isPullRefreshing = isPullRefreshing,
              sendGpcSignal = settings.sendGpcSignal,
              stripTrackingParams = settings.stripTrackingParams,
              httpsFirst = settings.httpsFirst,
              softwareLayerFallback = activeTab.softwareLayerFallback,
              webViewPool = viewModel.webViewPool,
              app = app,
              onStateChange = { title, url, loading, progress, canBack, canFwd ->
                viewModel.updateTabState(activeTab.id) {
                  it.copy(
                    title = title.ifBlank { it.title },
                    url = url.ifBlank { it.url },
                    isLoading = loading,
                    progress = progress,
                    canGoBack = canBack,
                    canGoForward = canFwd,
                    isSecure = url.startsWith("https://")
                  )
                }
              },
              onPageFinished = { title, url ->
                isPullRefreshing = false
                viewModel.recordHistoryIfAllowed(activeTab, title, url)
              },
              onPageNavigationReset = { pageUrl ->
                viewModel.switchDetectionServerSession(
                  tabId = activeTab.id,
                  serverIdentity = "page",
                  pageUrl = pageUrl,
                  videoPageIdentity = pageUrl.substringBefore('#')
                )
              },
              onServerSwitched = { serverId, pageUrl ->
                viewModel.switchDetectionServerSession(
                  tabId = activeTab.id,
                  serverIdentity = serverId,
                  pageUrl = pageUrl,
                  videoPageIdentity = pageUrl.substringBefore('#')
                )
                viewModel.webViewPool[activeTab.id]?.postDelayed({
                  viewModel.webViewPool[activeTab.id]?.evaluateJavascript(MEDIA_SCAN_JS, null)
                  viewModel.inspectTabMediaDownloads(activeTab.id)
                }, 420L)
              },
              onBuildUserScriptsJs = { pageUrl -> viewModel.buildUserScriptsJsForUrl(pageUrl) },
              onLongPressContext = { ctxTarget -> contextMenuTarget = ctxTarget },
              onDetectedMedia = { item -> viewModel.recordDetectedMedia(activeTab.id, item) },
              onRecordResource = { url -> viewModel.recordPageResource(activeTab.id, url) },
              onDownloadRequest = { url, mime ->
                if (url.startsWith("magnet:", ignoreCase = true) || settings.addWithoutAsking) {
                  viewModel.addLinkFromInput(url, referer = activeTab.url)
                } else {
                  viewModel.openDownloadConfirm(
                    PendingDownloadConfirm(
                      url = url,
                      title = FormatUtils.guessFileName(url, mimeType = mime),
                      sourcePageUrl = activeTab.url,
                      referer = activeTab.url,
                      mimeType = mime,
                      kind =
                        when {
                          url.contains(".m3u8", true) -> TransferKind.HLS
                          url.contains(".mpd", true) -> TransferKind.DASH
                          mime.startsWith("video/", true) -> TransferKind.VIDEO
                          mime.startsWith("audio/", true) -> TransferKind.AUDIO
                          else -> TransferKind.DIRECT
                        },
                      isStream = url.contains(".m3u8", true) || url.contains(".mpd", true)
                    )
                  )
                }
              },
              onPopupNewTab = { popupUrl -> viewModel.newBrowserTab(popupUrl, activeTab.isIncognito) },
              onAskPopup = { sourceHost, targetUrl ->
                viewModel.showPopupPrompt(activeTab.id, sourceHost, targetUrl)
              },
              onLogBlockedPopup = { sourceHost, targetUrl, reason ->
                viewModel.logBlockedPopup(sourceHost, targetUrl, reason)
              },
              onHideElementPicked = { selector ->
                viewModel.addCustomHideSelector(currentHost, selector)
              },
              onRendererCrash = { didCrash ->
                viewModel.recoverCrashedTabWebView(activeTab.id, didCrash)
              },
              onWebViewTouched = {
                if (isAddressFocused) {
                  focusManager.clearFocus()
                  keyboard?.hide()
                }
              },
              onPullProgress = { p -> pullProgressState.floatValue = p },
              onPullRefresh = {
                pullProgressState.floatValue = 0f
                isPullRefreshing = true
                viewModel.updateTabState(activeTab.id) { it.copy(isLoading = true, progress = 5) }
                viewModel.webViewPool[activeTab.id]?.reload()
              },
              onShowCustomVideo = { view, callback ->
                if (customVideoView != null) {
                  customVideoCallback?.onCustomViewHidden()
                }
                (view.parent as? ViewGroup)?.removeView(view)
                customVideoView = view
                customVideoCallback = callback
              },
              onHideCustomVideo = {
                customVideoView = null
                customVideoCallback = null
              }
            )
          }

          PullToRefreshIndicatorOverlay(
            enabled = settings.pullToRefreshEnabled,
            pullProgressState = pullProgressState,
            isRefreshing = isPullRefreshing,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(10f)
          )
        }
      }
    }

    // 24dp right-edge horizontal swipe handle to open Tab Drawer interactively
    if (!showRightMenu && !isTabDrawerOpen && customVideoView == null) {
      Box(
        modifier =
          Modifier.align(Alignment.CenterEnd)
            .fillMaxHeight()
            .width(24.dp)
            .zIndex(18f)
            .pointerInput(drawerWidthPx) {
              val tracker = VelocityTracker()
              detectHorizontalDragGestures(
                onDragStart = { tracker.resetTracking() },
                onHorizontalDrag = { change, dragAmount ->
                  tracker.addPosition(change.uptimeMillis, change.position)
                  if (dragAmount < 0f || tabDrawerFraction.value > 0f) {
                    val delta = (-dragAmount / drawerWidthPx)
                    coroutineScope.launch {
                      tabDrawerFraction.snapTo((tabDrawerFraction.value + delta).coerceIn(0f, 1f))
                    }
                  }
                },
                onDragEnd = {
                  val vx = runCatching { tracker.calculateVelocity().x }.getOrDefault(0f)
                  settleTabDrawer(vx)
                },
                onDragCancel = { settleTabDrawer(0f) }
              )
            }
            .testTag("browser_right_edge_tab_strip")
      )
    }

    val prompt = pendingPopupPrompt
    if (prompt != null && prompt.tabId == activeTab.id) {
      Surface(
        color = colors.raised,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.55f)),
        shadowElevation = 10.dp,
        modifier =
          Modifier.align(Alignment.BottomCenter)
            .padding(16.dp)
            .fillMaxWidth()
            .zIndex(15f)
            .testTag("popup_permission_card")
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Text(
            text = "Open pop-up from ${prompt.sourceHost.ifBlank { "this site" }}?",
            color = colors.textPrimary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = prompt.targetUrl,
            color = colors.textSecondary,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
          ) {
            TextButton(
              onClick = {
                viewModel.logBlockedPopup(prompt.sourceHost, prompt.targetUrl, "Blocked by user prompt")
                viewModel.dismissPopupPrompt()
              }
            ) {
              Text("Block", color = colors.error)
            }
            TextButton(
              onClick = {
                viewModel.newBrowserTab(prompt.targetUrl, activeTab.isIncognito)
                viewModel.dismissPopupPrompt()
              }
            ) {
              Text("Once", color = colors.textPrimary)
            }
            TextButton(
              onClick = {
                viewModel.setSitePopupPolicy(prompt.sourceHost, "ALLOW")
                viewModel.newBrowserTab(prompt.targetUrl, activeTab.isIncognito)
                viewModel.dismissPopupPrompt()
              }
            ) {
              Text("Always", color = colors.accent, fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }

    // Smooth Right-Edge Sliding Tab Drawer
    LeftTabDrawerOverlay(
      drawerFraction = tabDrawerFraction.value,
      tabs = tabs,
      activeTabId = activeTab.id,
      isReordering = isTabReordering,
      onSetReordering = { isTabReordering = it },
      onDragDelta = { dragAmount ->
        val delta = (-dragAmount / drawerWidthPx)
        coroutineScope.launch {
          tabDrawerFraction.snapTo((tabDrawerFraction.value + delta).coerceIn(0f, 1f))
        }
      },
      onDragRelease = { vx -> settleTabDrawer(vx) },
      onDismiss = { closeTabDrawer() },
      onSelectTab = { viewModel.switchBrowserTab(it) },
      onCloseTab = { viewModel.closeBrowserTab(it) },
      onNewTab = { inc -> viewModel.newBrowserTab("", inc) },
      onCloseOtherTabs = { viewModel.closeOtherTabs(activeTab.id) },
      onCloseAllTabs = { viewModel.closeAllTabs() },
      onReorder = { from, to -> viewModel.reorderBrowserTabs(from, to) }
    )

    // Right-Side Sliding Three-Dot Menu
    RightBrowserMenuOverlay(
      visible = showRightMenu,
      tab = activeTab,
      globalAdBlock = settings.adBlockEnabled,
      blockPopupAds = settings.blockPopupAds,
      siteAdBlockDisabled = siteAdBlockDisabled,
      adBlockStatsFlow = viewModel.adBlockStats,
      onDismiss = { showRightMenu = false },
      onBack = { viewModel.webViewPool[activeTab.id]?.goBack() },
      onForward = { viewModel.webViewPool[activeTab.id]?.goForward() },
      onReload = { viewModel.webViewPool[activeTab.id]?.reload() },
      onSharePage = {
        if (activeTab.url.isNotBlank()) {
          val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, activeTab.url)
          }
          runCatching { context.startActivity(Intent.createChooser(intent, "Share link")) }
        }
      },
      onCopyLink = {
        if (activeTab.url.isNotBlank()) viewModel.copyToClipboard("Page link", activeTab.url)
      },
      onFindInPage = { showFindBar = true },
      onToggleDesktop = {
        val next = !activeTab.desktopMode
        viewModel.updateTabState(activeTab.id) { it.copy(desktopMode = next) }
        viewModel.webViewPool[activeTab.id]?.let { wv ->
          wv.settings.userAgentString =
            if (next) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            else VideoExtractorEngine.DEFAULT_UA
          wv.reload()
        }
      },
      onNewTab = { viewModel.newBrowserTab("", false) },
      onNewIncognitoTab = { viewModel.newBrowserTab("", true) },
      onToggleBookmark = { viewModel.toggleBookmark(activeTab.title, activeTab.url) },
      onOpenBookmarks = { showBookmarksDialog = true },
      onOpenHistory = { showHistoryDialog = true },
      onOpenPasswords = { showPasswordsDialog = true },
      onToggleGlobalAdBlock = {
        viewModel.updateSettings { it.copy(adBlockEnabled = !it.adBlockEnabled) }
        viewModel.webViewPool[activeTab.id]?.reload()
      },
      onToggleBlockPopupAds = {
        val next = !settings.blockPopupAds
        viewModel.updateSettings {
          it.copy(
            blockPopupAds = next,
            popupPolicy = if (next) "BLOCK" else "ALLOW"
          )
        }
        viewModel.webViewPool[activeTab.id]?.reload()
      },
      onToggleSiteAdBlock = {
        viewModel.toggleSiteAdBlock(currentHost)
        viewModel.webViewPool[activeTab.id]?.reload()
      },
      onCaptureMedia = {
        if (activeTab.url.isNotBlank()) {
          viewModel.webViewPool[activeTab.id]?.evaluateJavascript(MEDIA_SCAN_JS, null)
          viewModel.inspectTabMediaDownloads(activeTab.id)
        }
        showDetectedDownloadsDialog = true
      },
      onViewPageResources = { showResourcesDialog = true },
      onHideElementMode = { hideElementMode = !hideElementMode },
      onOpenInExternalApp = {
        if (activeTab.url.isNotBlank()) {
          runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeTab.url)))
          }
        }
      },
      onRememberTabsAndExit = {
        viewModel.updateSettings { it.copy(rememberTabsOnExit = true) }
        viewModel.persistNormalTabs()
        onExitApp()
      },
      onExitBrowser = {
        viewModel.closeAllTabs()
        onExitApp()
      }
    )

    // Fullscreen HTML5 Video Overlay
    if (customVideoView != null) {
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(Color.Black)
            .testTag("browser_fullscreen_video")
      ) {
        AndroidView(
          factory = { customVideoView!! },
          modifier = Modifier.fillMaxSize()
        )
      }
    }
  }

  if (showBookmarksDialog) {
    BookmarksDialog(
      bookmarks = bookmarks,
      currentUrl = activeTab.url,
      currentTitle = activeTab.title,
      onDismiss = { showBookmarksDialog = false },
      onOpenBookmark = { navigateActiveTab(it) },
      onAddCurrent = { viewModel.toggleBookmark(activeTab.title, activeTab.url) },
      onRemove = { viewModel.removeBookmark(it) }
    )
  }

  if (showHistoryDialog) {
    HistoryDialog(
      history = history,
      onDismiss = { showHistoryDialog = false },
      onOpenUrl = { navigateActiveTab(it) },
      onDeleteItem = { viewModel.deleteHistoryItem(it) },
      onClearAll = { viewModel.clearHistory() }
    )
  }

  if (showPasswordsDialog) {
    PasswordManagerDialog(
      credentials = credentials,
      currentHost = currentHost,
      onDismiss = { showPasswordsDialog = false },
      onSaveCredential = { h, u, p -> viewModel.saveCredential(h, u, p) },
      onDeleteCredential = { viewModel.deleteCredential(it) },
      onCopyPassword = { plain -> viewModel.copyToClipboard("Password", plain) }
    )
  }

  if (showDetectedDownloadsDialog) {
    DetectedMediaDownloadsDialog(
      mediaItems = activeTab.detectedMedia,
      defaultFilesFilter = settings.defaultFilesFilter,
      hideSmallFiles = settings.hideSmallDetectedFiles,
      isScanning = isScanningMedia,
      canScan = activeTab.url.isNotBlank(),
      onToggleHideSmallFiles = { next ->
        viewModel.updateSettings { it.copy(hideSmallDetectedFiles = next) }
      },
      onDismissItem = { m -> viewModel.dismissDetectedMedia(activeTab.id, m.url) },
      onClearAll = { viewModel.clearDetectedMedia(activeTab.id) },
      onRescan = {
        if (activeTab.url.isNotBlank()) {
          viewModel.webViewPool[activeTab.id]?.evaluateJavascript(MEDIA_SCAN_JS, null)
          viewModel.inspectTabMediaDownloads(activeTab.id)
        }
      },
      onDismiss = { showDetectedDownloadsDialog = false },
      onDownloadMedia = { m ->
        showDetectedDownloadsDialog = false
        val detectedKind =
          when {
            m.url.contains(".m3u8", true) -> TransferKind.HLS
            m.url.contains(".mpd", true) -> TransferKind.DASH
            m.isAudio -> TransferKind.AUDIO
            m.isImage -> TransferKind.DIRECT
            else -> TransferKind.VIDEO
          }
        viewModel.openDownloadConfirm(
          PendingDownloadConfirm(
            url = m.url,
            title = m.title,
            sourcePageUrl = activeTab.url,
            referer = m.referer.ifBlank { activeTab.url },
            userAgent = m.userAgent,
            mimeType = m.mimeType,
            kind = detectedKind,
            estimatedBytes = m.sizeBytes,
            isStream = m.isStream
          )
        )
      }
    )
  }

  contextMenuTarget?.let { target ->
    WebViewContextMenuDialog(
      target = target,
      onDismiss = { contextMenuTarget = null },
      onOpenNewTab = { raw ->
        val cleaned = viewModel.sanitizeNavigationUrl(raw)
        viewModel.newBrowserTab(cleaned, activeTab.isIncognito, switchToTab = true)
      },
      onOpenBackgroundTab = { raw ->
        val cleaned = viewModel.sanitizeNavigationUrl(raw)
        viewModel.newBrowserTab(cleaned, activeTab.isIncognito, switchToTab = false)
      },
      onCopyLink = { raw ->
        viewModel.copyToClipboard("Link", viewModel.sanitizeNavigationUrl(raw))
      },
      onDownloadUrl = { raw, mime ->
        val cleaned = viewModel.sanitizeNavigationUrl(raw)
        val kind =
          when {
            cleaned.contains(".m3u8", true) -> TransferKind.HLS
            cleaned.contains(".mpd", true) -> TransferKind.DASH
            mime.startsWith("video/", true) -> TransferKind.VIDEO
            mime.startsWith("audio/", true) -> TransferKind.AUDIO
            else -> TransferKind.DIRECT
          }
        viewModel.openDownloadConfirm(
          PendingDownloadConfirm(
            url = cleaned,
            title = FormatUtils.guessFileName(cleaned, mimeType = mime),
            sourcePageUrl = activeTab.url,
            referer = activeTab.url,
            mimeType = mime,
            kind = kind,
            isStream = kind == TransferKind.HLS || kind == TransferKind.DASH
          )
        )
      },
      onShareLink = { raw ->
        val cleaned = viewModel.sanitizeNavigationUrl(raw)
        if (cleaned.isNotBlank()) {
          val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, cleaned)
          }
          runCatching { context.startActivity(Intent.createChooser(intent, "Share link")) }
        }
      }
    )
  }

  if (showResourcesDialog) {
    PageResourcesDialog(
      mediaItems = activeTab.detectedMedia,
      resources = activeTab.pageResources,
      onDismiss = { showResourcesDialog = false },
      onDownloadMedia = { m ->
        showResourcesDialog = false
        val detectedKind =
          when {
            m.url.contains(".m3u8", true) -> TransferKind.HLS
            m.url.contains(".mpd", true) -> TransferKind.DASH
            m.isAudio -> TransferKind.AUDIO
            m.isImage -> TransferKind.DIRECT
            else -> TransferKind.VIDEO
          }
        viewModel.openDownloadConfirm(
          PendingDownloadConfirm(
            url = m.url,
            title = m.title,
            sourcePageUrl = activeTab.url,
            referer = m.referer.ifBlank { activeTab.url },
            userAgent = m.userAgent,
            mimeType = m.mimeType,
            kind = detectedKind,
            estimatedBytes = m.sizeBytes,
            isStream = m.isStream
          )
        )
      },
      onDownloadUrl = { url -> viewModel.addLinkFromInput(url, referer = activeTab.url) }
    )
  }

  val confirmItem = pendingDownloadConfirm
  if (confirmItem != null) {
    val storageStats = remember(confirmItem.url) { viewModel.getStorageStats() }
    val folderPresets = remember(confirmItem.url) { viewModel.getSaveFolderPresets() }
    val defaultFolder = remember(confirmItem.url, settings.storageTreeUri, settings.sortByTypeSubfolders) {
      viewModel.getDefaultDownloadFolderPath(confirmItem.title, confirmItem.mimeType)
    }
    DownloadConfirmDialog(
      pending = confirmItem,
      settings = settings,
      storageStats = storageStats,
      defaultFolderPath = defaultFolder,
      folderPresets = folderPresets,
      onProbeUrl = { u, ref, ua, proxy -> viewModel.probeDownloadConfirmUrl(u, ref, ua, proxy) },
      onCopyLink = { link -> viewModel.copyToClipboard("Download link", link) },
      onDismiss = { viewModel.dismissDownloadConfirm() },
      onConfirm = {
        u,
        stem,
        ext,
        pathOrUri,
        wifiOnly,
        retryEnabled,
        useProxy,
        proxyAddress,
        hiddenFile,
        useAdvancedMethod,
        partsCount,
        useSystemDm,
        ref,
        ua,
        mime,
        totalBytes,
        startImmediately ->
        viewModel.submitConfirmedDownload(
          url = u,
          fileNameStem = stem,
          fileExtension = ext,
          savePathOrTreeUri = pathOrUri,
          wifiOnly = wifiOnly,
          retryEnabled = retryEnabled,
          useProxy = useProxy,
          proxyAddress = proxyAddress,
          hiddenFile = hiddenFile,
          useAdvancedMethod = useAdvancedMethod,
          partsCount = partsCount,
          useSystemDownloadManager = useSystemDm,
          sourcePageUrl = confirmItem.sourcePageUrl,
          referer = ref,
          userAgent = ua,
          mimeType = mime,
          kind = confirmItem.kind,
          totalBytes = totalBytes,
          startImmediately = startImmediately
        )
      }
    )
  }
}

@Composable
private fun PullToRefreshIndicatorOverlay(
  enabled: Boolean,
  pullProgressState: MutableFloatState,
  isRefreshing: Boolean,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  val density = LocalDensity.current
  val isVisible by remember(enabled, pullProgressState, isRefreshing) {
    derivedStateOf { enabled && (isRefreshing || pullProgressState.floatValue > 0.01f) }
  }
  if (!isVisible) return

  val ready by remember(pullProgressState, isRefreshing) {
    derivedStateOf { isRefreshing || pullProgressState.floatValue >= 1f }
  }
  val refreshSettle by animateFloatAsState(
    targetValue = if (isRefreshing) 0.9f else 0f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "ptr_settle"
  )
  val startOffsetPx = with(density) { -46.dp.toPx() }
  val maxOffsetPx = with(density) { 56.dp.toPx() }

  Surface(
    color = colors.raised,
    shape = CircleShape,
    border = BorderStroke(1.5.dp, if (ready) colors.accent else colors.border),
    shadowElevation = 8.dp,
    modifier =
      modifier
        .size(44.dp)
        .graphicsLayer {
          val p = if (isRefreshing) refreshSettle else pullProgressState.floatValue
          val clamped = p.coerceIn(0f, 1.35f)
          translationY = startOffsetPx + (clamped * (maxOffsetPx - startOffsetPx))
          alpha = (clamped * 2f).coerceIn(0f, 1f)
          val s = (0.78f + clamped * 0.22f).coerceIn(0.78f, 1.06f)
          scaleX = s
          scaleY = s
        }
        .testTag("browser_pull_refresh_indicator")
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (isRefreshing) {
        CircularProgressIndicator(
          color = colors.accent,
          strokeWidth = 2.4.dp,
          modifier = Modifier.size(20.dp)
        )
      } else {
        Icon(
          imageVector = Icons.Default.Refresh,
          contentDescription = "Pull to refresh",
          tint = if (ready) colors.accent else colors.textPrimary,
          modifier =
            Modifier.size(21.dp).graphicsLayer {
              rotationZ = pullProgressState.floatValue * 270f
            }
        )
      }
    }
  }
}

private class PullRefreshWebViewHost(context: android.content.Context) : FrameLayout(context) {
  var webView: WebView? = null
  var pullToRefreshEnabled: Boolean = true
  var hideElementMode: Boolean = false
  var isRefreshing: Boolean = false
  var onWebViewTouched: (() -> Unit)? = null
  var onPullProgress: ((Float) -> Unit)? = null
  var onPullRefresh: (() -> Unit)? = null

  private val density = context.resources.displayMetrics.density
  private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceIn(4f * density, 12f * density)
  private val triggerThresholdPx = 44f * density
  private val maxPullPx = 88f * density
  private val damping = 0.72f

  private var downX = 0f
  private var downY = 0f
  private var dragStartY = 0f
  private var armedAtTop = false
  private var isBeingDragged = false
  private var lastPullRatio = 0f

  fun attachWebView(wv: WebView) {
    if (webView === wv && wv.parent === this) return
    (wv.parent as? ViewGroup)?.removeView(wv)
    removeAllViews()
    webView = wv
    addView(wv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
  }

  private fun isAtTop(): Boolean {
    val wv = webView ?: return false
    return wv.scrollY <= 0 && !wv.canScrollVertically(-1)
  }

  override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        onWebViewTouched?.invoke()
        webView?.let { wv ->
          if (!wv.hasFocus()) wv.requestFocusFromTouch()
        }
        downX = ev.x
        downY = ev.y
        dragStartY = ev.y
        isBeingDragged = false
        lastPullRatio = 0f
        armedAtTop = pullToRefreshEnabled && !hideElementMode && !isRefreshing && isAtTop()
        return false
      }
      MotionEvent.ACTION_MOVE -> {
        if (!pullToRefreshEnabled || hideElementMode || isRefreshing || ev.pointerCount > 1) {
          armedAtTop = false
          return false
        }
        if (isBeingDragged) return true
        val dy = ev.y - downY
        val dx = kotlin.math.abs(ev.x - downX)
        if (dy < -touchSlopPx) {
          armedAtTop = false
          return false
        }
        if (armedAtTop && isAtTop() && dy > touchSlopPx && dy > dx * 1.15f) {
          isBeingDragged = true
          dragStartY = ev.y
          lastPullRatio = 0f
          parent?.requestDisallowInterceptTouchEvent(true)
          return true
        }
        return false
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        armedAtTop = false
        isBeingDragged = false
        return false
      }
    }
    return false
  }

  @SuppressLint("ClickableViewAccessibility")
  override fun onTouchEvent(ev: MotionEvent): Boolean {
    if (!pullToRefreshEnabled || hideElementMode || isRefreshing) {
      resetPullVisuals()
      return false
    }
    when (ev.actionMasked) {
      MotionEvent.ACTION_DOWN -> return true
      MotionEvent.ACTION_MOVE -> {
        if (ev.pointerCount > 1) {
          resetPullVisuals()
          return false
        }
        if (!isBeingDragged) {
          val dy = ev.y - downY
          val dx = kotlin.math.abs(ev.x - downX)
          if (armedAtTop && isAtTop() && dy > touchSlopPx && dy > dx * 1.15f) {
            isBeingDragged = true
            dragStartY = ev.y
            parent?.requestDisallowInterceptTouchEvent(true)
          } else {
            return true
          }
        }
        val rawDelta = ev.y - dragStartY
        if (rawDelta <= 0f) {
          lastPullRatio = 0f
          onPullProgress?.invoke(0f)
          webView?.translationY = 0f
          return true
        }
        val damped = (rawDelta * damping).coerceAtMost(maxPullPx)
        val ratio = (damped / triggerThresholdPx).coerceIn(0f, 1.4f)
        if (lastPullRatio < 1f && ratio >= 1f) {
          performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        lastPullRatio = ratio
        onPullProgress?.invoke(ratio)
        webView?.translationY = (rawDelta * 0.2f).coerceAtMost(24f * density)
        return true
      }
      MotionEvent.ACTION_UP -> {
        val shouldRefresh = isBeingDragged && lastPullRatio >= 1f
        resetPullVisuals()
        if (shouldRefresh) {
          onPullRefresh?.invoke()
        }
        return true
      }
      MotionEvent.ACTION_CANCEL -> {
        resetPullVisuals()
        return true
      }
    }
    return super.onTouchEvent(ev)
  }

  private fun resetPullVisuals() {
    armedAtTop = false
    isBeingDragged = false
    lastPullRatio = 0f
    parent?.requestDisallowInterceptTouchEvent(false)
    onPullProgress?.invoke(0f)
    webView?.let { wv ->
      if (wv.translationY != 0f) {
        wv.animate().translationY(0f).setDuration(150).start()
      }
    }
  }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun UdmWebViewContainer(
  tabId: String,
  initialUrl: String,
  desktopMode: Boolean,
  textZoomPercent: Int,
  darkPages: Boolean,
  isIncognito: Boolean,
  globalAdBlock: Boolean,
  cosmeticEnabled: Boolean,
  blockPopupAds: Boolean,
  redirectProtection: Boolean,
  popupPolicy: String,
  hideElementMode: Boolean,
  pullToRefreshEnabled: Boolean,
  isPullRefreshing: Boolean,
  sendGpcSignal: Boolean,
  stripTrackingParams: Boolean,
  httpsFirst: Boolean,
  softwareLayerFallback: Boolean,
  webViewPool: MutableMap<String, WebView>,
  app: UdmApplication,
  onStateChange: (title: String, url: String, loading: Boolean, progress: Int, canBack: Boolean, canFwd: Boolean) -> Unit,
  onPageFinished: (title: String, url: String) -> Unit,
  onPageNavigationReset: (url: String) -> Unit,
  onServerSwitched: (serverIdentity: String, pageUrl: String) -> Unit,
  onBuildUserScriptsJs: (pageUrl: String) -> String,
  onLongPressContext: (WebViewContextTarget) -> Unit,
  onDetectedMedia: (com.example.engine.DetectedMediaItem) -> Unit,
  onRecordResource: (String) -> Unit,
  onDownloadRequest: (url: String, mime: String) -> Unit,
  onPopupNewTab: (String) -> Unit,
  onAskPopup: (sourceHost: String, targetUrl: String) -> Unit,
  onLogBlockedPopup: (sourceHost: String, targetUrl: String, reason: String) -> Unit,
  onHideElementPicked: (selector: String) -> Unit,
  onRendererCrash: (didCrash: Boolean) -> Unit,
  onWebViewTouched: () -> Unit,
  onPullProgress: (Float) -> Unit,
  onPullRefresh: () -> Unit,
  onShowCustomVideo: (View, WebChromeClient.CustomViewCallback?) -> Unit,
  onHideCustomVideo: () -> Unit
) {
  DisposableEffect(tabId, softwareLayerFallback) {
    webViewPool[tabId]?.onResume()
    onDispose {
      webViewPool[tabId]?.onPause()
    }
  }

  AndroidView(
    factory = { ctx ->
      val host = PullRefreshWebViewHost(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        this.pullToRefreshEnabled = pullToRefreshEnabled
        this.hideElementMode = hideElementMode
        this.isRefreshing = isPullRefreshing
        this.onWebViewTouched = onWebViewTouched
        this.onPullProgress = onPullProgress
        this.onPullRefresh = onPullRefresh
      }

      val existing = webViewPool[tabId]
      if (existing != null) {
        (existing.tag as? WebViewThreadSafeState)?.let { holder ->
          holder.adBlockEnabled = globalAdBlock
          holder.cosmeticEnabled = cosmeticEnabled
          holder.blockPopupAds = blockPopupAds
          holder.redirectProtection = redirectProtection
          holder.popupPolicy = popupPolicy
          holder.hideElementMode = hideElementMode
          holder.sendGpcSignal = sendGpcSignal
          holder.stripTrackingParams = stripTrackingParams
          holder.httpsFirst = httpsFirst
          holder.onShowCustomVideo = onShowCustomVideo
          holder.onHideCustomVideo = onHideCustomVideo
          holder.onLongPressContext = onLongPressContext
          holder.onBuildUserScriptsJs = onBuildUserScriptsJs
          holder.onPageNavigationReset = onPageNavigationReset
          holder.onServerSwitched = onServerSwitched
        }
        if (existing.settings.textZoom != textZoomPercent) {
          existing.settings.textZoom = textZoomPercent
        }
        applyDarkPageSetting(existing.settings, darkPages)
        existing.overScrollMode =
          if (pullToRefreshEnabled) View.OVER_SCROLL_NEVER
          else View.OVER_SCROLL_IF_CONTENT_SCROLLS
        existing.onResume()
        host.attachWebView(existing)
        return@AndroidView host
      }

      val holder = WebViewThreadSafeState(
        currentUrl = initialUrl,
        currentTitle = "",
        userAgent =
          if (desktopMode) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
          else VideoExtractorEngine.DEFAULT_UA,
        adBlockEnabled = globalAdBlock,
        cosmeticEnabled = cosmeticEnabled,
        blockPopupAds = blockPopupAds,
        redirectProtection = redirectProtection,
        popupPolicy = popupPolicy,
        hideElementMode = hideElementMode,
        sendGpcSignal = sendGpcSignal,
        stripTrackingParams = stripTrackingParams,
        httpsFirst = httpsFirst,
        onShowCustomVideo = onShowCustomVideo,
        onHideCustomVideo = onHideCustomVideo,
        onLongPressContext = onLongPressContext,
        onBuildUserScriptsJs = onBuildUserScriptsJs,
        onPageNavigationReset = onPageNavigationReset,
        onServerSwitched = onServerSwitched
      )

      val created = WebView(ctx).apply {
        tag = holder
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        isFocusable = true
        isFocusableInTouchMode = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        }
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(this, !isIncognito)
        overScrollMode =
          if (pullToRefreshEnabled) View.OVER_SCROLL_NEVER
          else View.OVER_SCROLL_IF_CONTENT_SCROLLS

        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          databaseEnabled = !isIncognito
          allowFileAccess = true
          allowContentAccess = true
          useWideViewPort = true
          loadWithOverviewMode = true
          builtInZoomControls = true
          displayZoomControls = false
          textZoom = textZoomPercent
          mediaPlaybackRequiresUserGesture = false
          mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
          setSupportMultipleWindows(true)
          javaScriptCanOpenWindowsAutomatically = holder.popupPolicy == "ALLOW" || holder.popupPolicy == "ASK"
          userAgentString = holder.userAgent
          applyDarkPageSetting(this, darkPages)
        }

        setOnTouchListener { _, ev ->
          if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
            holder.lastTouchXPx = ev.x
            holder.lastTouchYPx = ev.y
          }
          false
        }

        setOnLongClickListener { view ->
          val wv = view as? WebView ?: return@setOnLongClickListener false
          val hit = wv.hitTestResult
          val hitType = hit.type
          val hitExtra = hit.extra.orEmpty()
          val xPx = holder.lastTouchXPx
          val yPx = holder.lastTouchYPx
          val js =
            """
            (function(){
              try {
                var dpr = window.devicePixelRatio || 1;
                var el = document.elementFromPoint($xPx / dpr, $yPx / dpr);
                if (!el) return JSON.stringify({linkUrl:'',mediaUrl:'',kind:''});
                var a = el.closest ? el.closest('a[href]') : null;
                var img = el.tagName === 'IMG' ? el : (el.closest ? el.closest('img[src]') : null);
                var vid = el.tagName === 'VIDEO' ? el : (el.closest ? el.closest('video') : null);
                var aud = el.tagName === 'AUDIO' ? el : (el.closest ? el.closest('audio') : null);
                var mediaUrl = '';
                var kind = '';
                if (vid) { mediaUrl = vid.currentSrc || vid.src || ''; kind = 'VIDEO'; }
                else if (aud) { mediaUrl = aud.currentSrc || aud.src || ''; kind = 'AUDIO'; }
                else if (img) { mediaUrl = img.currentSrc || img.src || ''; kind = 'IMAGE'; }
                var linkUrl = a && a.href ? a.href : '';
                return JSON.stringify({linkUrl: linkUrl, mediaUrl: mediaUrl, kind: kind});
              } catch(e) {
                return JSON.stringify({linkUrl:'',mediaUrl:'',kind:''});
              }
            })();
            """.trimIndent()
          wv.evaluateJavascript(js) { rawJson ->
            val target = resolveWebViewContextTarget(hitType, hitExtra, rawJson)
            if (target != null) {
              wv.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
              wv.post { holder.onLongPressContext?.invoke(target) }
            }
          }
          hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
            hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
            hitType == WebView.HitTestResult.IMAGE_TYPE
        }

        addJavascriptInterface(
          object {
            @JavascriptInterface
            fun onDomMediaFound(url: String, mime: String) {
              val candidate =
                MediaSniffer.classifyMediaCandidate(
                  url = url,
                  mimeType = mime,
                  contentLength = -1L,
                  pageTitle = holder.currentTitle,
                  referer = holder.currentUrl,
                  userAgent = holder.userAgent,
                  serverIdentity = holder.currentServerIdentity
                )
              if (candidate != null) post { onDetectedMedia(candidate) }
            }

            @JavascriptInterface
            fun onServerSwitched(serverIdentity: String, pageUrl: String) {
              val cleanedId = serverIdentity.trim().ifBlank { "server_${System.currentTimeMillis()}" }
              holder.currentServerIdentity = cleanedId
              val targetUrl = pageUrl.ifBlank { holder.currentUrl }
              post { holder.onServerSwitched?.invoke(cleanedId, targetUrl) }
            }

            @JavascriptInterface
            fun onElementSelectorPicked(selector: String) {
              post { onHideElementPicked(selector) }
            }

            @JavascriptInterface
            fun onPopupBlocked(url: String) {
              val sourceHost = runCatching { Uri.parse(holder.currentUrl).host.orEmpty() }.getOrDefault("")
              app.adBlockEngine.recordPopupBlocked()
              post { onLogBlockedPopup(sourceHost, url, "Blocked script pop-up") }
            }
          },
          "UdmBridge"
        )

        webViewClient =
          object : WebViewClient() {
            private fun injectPageShields(view: WebView?, url: String?) {
              if (view == null || url.isNullOrBlank()) return
              val host = runCatching { Uri.parse(url).host }.getOrNull()
              if (holder.adBlockEnabled && holder.cosmeticEnabled) {
                val cssScript = app.adBlockEngine.buildCosmeticCssScript(host)
                if (cssScript.isNotBlank()) view.evaluateJavascript(cssScript, null)
              }
              val shieldJs =
                app.adBlockEngine.buildPopupShieldScript(
                  pageHost = host,
                  blockPopupAds = holder.blockPopupAds,
                  globalPopupPolicy = holder.popupPolicy,
                  adBlockEnabled = holder.adBlockEnabled,
                  cosmeticEnabled = holder.cosmeticEnabled
                )
              if (shieldJs.isNotBlank()) view.evaluateJavascript(shieldJs, null)
              val gpcJs = app.adBlockEngine.buildGpcScript(holder.sendGpcSignal)
              if (gpcJs.isNotBlank()) view.evaluateJavascript(gpcJs, null)
              view.evaluateJavascript(SERVER_WATCHER_JS, null)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
              super.onPageStarted(view, url, favicon)
              if (!url.isNullOrBlank()) {
                val base = url.substringBefore('#').trimEnd('/')
                if (holder.lastSessionPageBaseUrl.isNotBlank() &&
                  !holder.lastSessionPageBaseUrl.equals(base, ignoreCase = true)
                ) {
                  holder.currentServerIdentity = "page"
                  holder.onPageNavigationReset?.invoke(url)
                }
                holder.lastSessionPageBaseUrl = base
                holder.currentUrl = url
                holder.userScriptsInjectedThisLoad = false
                holder.notifiedBlockedUrls.clear()
                injectPageShields(view, url)
              }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
              super.onPageCommitVisible(view, url)
              injectPageShields(view, url ?: holder.currentUrl)
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
              val reqUrl = request?.url?.toString() ?: return null
              val pageUrl =
                if (request.isForMainFrame) reqUrl
                else request.requestHeaders["Referer"] ?: holder.currentUrl
              val acceptHeader = request.requestHeaders["Accept"]
              if (
                app.adBlockEngine.shouldBlockRequest(
                  requestUrl = reqUrl,
                  pageUrl = pageUrl,
                  globalAdBlockEnabled = holder.adBlockEnabled,
                  acceptHeader = acceptHeader,
                  isMainFrame = request.isForMainFrame
                )
              ) {
                if (
                  !request.isForMainFrame &&
                  holder.adBlockEnabled &&
                  holder.cosmeticEnabled &&
                  holder.notifiedBlockedUrls.size < 80 &&
                  holder.notifiedBlockedUrls.add(reqUrl)
                ) {
                  val quotedUrl = JSONObject.quote(reqUrl)
                  view?.post {
                    view.evaluateJavascript("window.__udmNotifyBlockedUrl&&window.__udmNotifyBlockedUrl($quotedUrl);", null)
                  }
                }
                return WebResourceResponse(
                  "text/plain",
                  "utf-8",
                  200,
                  "OK",
                  emptyMap(),
                  ByteArrayInputStream(ByteArray(0))
                )
              }
              val media =
                MediaSniffer.classifyMediaCandidate(
                  url = reqUrl,
                  mimeType = acceptHeader,
                  contentLength = -1L,
                  pageTitle = holder.currentTitle,
                  referer = pageUrl,
                  userAgent = holder.userAgent,
                  serverIdentity = holder.currentServerIdentity
                )
              if (media != null) {
                view?.post { onDetectedMedia(media) }
              } else if (shouldRecordNetworkResource(reqUrl)) {
                view?.post { onRecordResource(reqUrl) }
              }
              return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
              val u = request?.url?.toString() ?: return false
              if (u.startsWith("magnet:", true)) {
                onDownloadRequest(u, "application/x-bittorrent")
                return true
              }
              if (request.isRedirect) {
                holder.redirectHopCount += 1
                if (holder.currentUrl.startsWith("https://", true) && u.startsWith("http://", true)) {
                  runCatching { Uri.parse(u).host }.getOrNull()?.let { app.adBlockEngine.markHttpsFailed(it) }
                }
              } else {
                holder.redirectHopCount = 0
              }
              val sourceHost = runCatching { Uri.parse(holder.currentUrl).host.orEmpty() }.getOrDefault("")
              val decision =
                app.adBlockEngine.evaluateNavigation(
                  targetUrl = u,
                  currentPageUrl = holder.currentUrl,
                  blockPopupAds = holder.blockPopupAds,
                  redirectProtection = holder.redirectProtection,
                  globalPopupPolicy = holder.popupPolicy,
                  hasUserGesture = request.hasGesture(),
                  isRedirect = request.isRedirect,
                  isForMainFrame = request.isForMainFrame,
                  isNewWindowRequest = false,
                  redirectHopCount = holder.redirectHopCount
                )
              when (decision.action) {
                com.example.engine.NavigationAction.BLOCK_REDIRECT -> {
                  app.adBlockEngine.recordRedirectBlocked()
                  view?.post { onLogBlockedPopup(sourceHost, u, decision.reason) }
                  return true
                }
                com.example.engine.NavigationAction.BLOCK_POPUP -> {
                  app.adBlockEngine.recordPopupBlocked()
                  view?.post { onLogBlockedPopup(sourceHost, u, decision.reason) }
                  return true
                }
                com.example.engine.NavigationAction.ASK_POPUP -> {
                  view?.post { onAskPopup(sourceHost, u) }
                  return true
                }
                com.example.engine.NavigationAction.ALLOW -> Unit
              }

              if (request.isForMainFrame && !request.isRedirect && u.startsWith("http", true)) {
                var nextUrl =
                  if (holder.stripTrackingParams) app.adBlockEngine.stripTrackingParameters(u, enabled = true)
                  else u
                if (holder.httpsFirst && nextUrl.startsWith("http://", true)) {
                  val upgraded = app.adBlockEngine.upgradeHttpToHttpsIfEligible(nextUrl, httpsFirst = true)
                  if (!upgraded.equals(nextUrl, ignoreCase = true)) {
                    holder.upgradedFromHttpMap[upgraded] = nextUrl
                    nextUrl = upgraded
                  }
                }
                if (!nextUrl.equals(u, ignoreCase = true) && holder.redirectedOnceUrls.add(u)) {
                  val headers = app.adBlockEngine.gpcRequestHeaders(holder.sendGpcSignal)
                  view?.post {
                    if (headers.isNotEmpty()) view.loadUrl(nextUrl, headers)
                    else view.loadUrl(nextUrl)
                  }
                  return true
                }
              }
              return false
            }

            override fun onReceivedSslError(
              view: WebView?,
              handler: SslErrorHandler?,
              error: SslError?
            ) {
              // Strict TLS policy: never ignore or bypass SSL certificate errors.
              handler?.cancel()
              val failingUrl = error?.url.orEmpty()
              val host = runCatching { Uri.parse(failingUrl).host }.getOrNull()
              if (!host.isNullOrBlank()) {
                app.adBlockEngine.markHttpsFailed(host)
              }
              val fallbackHttp = holder.upgradedFromHttpMap.remove(failingUrl)
              if (!fallbackHttp.isNullOrBlank() && view != null) {
                val headers = app.adBlockEngine.gpcRequestHeaders(holder.sendGpcSignal)
                view.post {
                  if (headers.isNotEmpty()) view.loadUrl(fallbackHttp, headers)
                  else view.loadUrl(fallbackHttp)
                }
              }
            }

            override fun onReceivedError(
              view: WebView?,
              request: WebResourceRequest?,
              error: WebResourceError?
            ) {
              super.onReceivedError(view, request, error)
              if (request?.isForMainFrame != true) return
              val failingUrl = request.url?.toString().orEmpty()
              val host = runCatching { Uri.parse(failingUrl).host }.getOrNull()
              val fallbackHttp = holder.upgradedFromHttpMap.remove(failingUrl)
              if (!fallbackHttp.isNullOrBlank() && view != null) {
                if (!host.isNullOrBlank()) app.adBlockEngine.markHttpsFailed(host)
                val headers = app.adBlockEngine.gpcRequestHeaders(holder.sendGpcSignal)
                view.post {
                  if (headers.isNotEmpty()) view.loadUrl(fallbackHttp, headers)
                  else view.loadUrl(fallbackHttp)
                }
              }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              if (view == null || url == null) return
              holder.redirectHopCount = 0
              val pageTitle = view.title.orEmpty()
              holder.currentUrl = url
              holder.currentTitle = pageTitle
              injectPageShields(view, url)
              if (!holder.userScriptsInjectedThisLoad) {
                holder.userScriptsInjectedThisLoad = true
                val userJs = holder.onBuildUserScriptsJs?.invoke(url).orEmpty()
                if (userJs.isNotBlank()) view.evaluateJavascript(userJs, null)
              }
              view.evaluateJavascript(MEDIA_SCAN_JS, null)
              onStateChange(pageTitle, url, false, 100, view.canGoBack(), view.canGoForward())
              onPageFinished(pageTitle, url)
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
              val crashed =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() == true
                else true
              onRendererCrash(crashed)
              return true
            }
          }

        webChromeClient =
          object : WebChromeClient() {
            override fun onReceivedTitle(view: WebView?, title: String?) {
              super.onReceivedTitle(view, title)
              holder.currentTitle = title.orEmpty()
            }

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
              if (view != null) {
                val curUrl = view.url.orEmpty()
                val curTitle = view.title.orEmpty()
                if (curUrl.isNotBlank()) holder.currentUrl = curUrl
                if (curTitle.isNotBlank()) holder.currentTitle = curTitle
                onStateChange(
                  curTitle,
                  curUrl,
                  newProgress < 100,
                  newProgress,
                  view.canGoBack(),
                  view.canGoForward()
                )
              }
            }

            override fun getDefaultVideoPoster(): Bitmap =
              Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
              if (view == null) {
                callback?.onCustomViewHidden()
                return
              }
              holder.onShowCustomVideo?.invoke(view, callback)
            }

            override fun onHideCustomView() {
              holder.onHideCustomVideo?.invoke()
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
              if (request == null) return
              val granted =
                request.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }.toTypedArray()
              if (granted.isNotEmpty()) {
                request.grant(granted)
              } else {
                request.deny()
              }
            }

            override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
              if (holder.blockPopupAds) {
                result?.confirm()
                return true
              }
              return super.onJsBeforeUnload(view, url, message, result)
            }

            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
              val sourceHost = runCatching { Uri.parse(holder.currentUrl).host.orEmpty() }.getOrDefault("")
              val href = view?.hitTestResult?.extra
              if (!href.isNullOrBlank()) {
                val decision =
                  app.adBlockEngine.evaluateNavigation(
                    targetUrl = href,
                    currentPageUrl = holder.currentUrl,
                    blockPopupAds = holder.blockPopupAds,
                    redirectProtection = holder.redirectProtection,
                    globalPopupPolicy = holder.popupPolicy,
                    hasUserGesture = isUserGesture,
                    isRedirect = false,
                    isForMainFrame = true,
                    isNewWindowRequest = true
                  )
                when (decision.action) {
                  com.example.engine.NavigationAction.ALLOW -> onPopupNewTab(href)
                  com.example.engine.NavigationAction.ASK_POPUP -> onAskPopup(sourceHost, href)
                  com.example.engine.NavigationAction.BLOCK_POPUP -> {
                    app.adBlockEngine.recordPopupBlocked()
                    onLogBlockedPopup(sourceHost, href, decision.reason)
                  }
                  com.example.engine.NavigationAction.BLOCK_REDIRECT -> {
                    app.adBlockEngine.recordRedirectBlocked()
                    onLogBlockedPopup(sourceHost, href, decision.reason)
                  }
                }
                return false
              }

              // Capture dynamic JS window.open URL via an ephemeral WebViewTransport
              val transport = resultMsg?.obj as? WebView.WebViewTransport
              if (transport != null && view != null) {
                val probe = WebView(view.context)
                var resolved = false
                fun handleTarget(target: String) {
                  if (resolved) return
                  resolved = true
                  val decision =
                    app.adBlockEngine.evaluateNavigation(
                      targetUrl = target,
                      currentPageUrl = holder.currentUrl,
                      blockPopupAds = holder.blockPopupAds,
                      redirectProtection = holder.redirectProtection,
                      globalPopupPolicy = holder.popupPolicy,
                      hasUserGesture = isUserGesture,
                      isRedirect = false,
                      isForMainFrame = true,
                      isNewWindowRequest = true
                    )
                  when (decision.action) {
                    com.example.engine.NavigationAction.ALLOW -> onPopupNewTab(target)
                    com.example.engine.NavigationAction.ASK_POPUP -> onAskPopup(sourceHost, target)
                    com.example.engine.NavigationAction.BLOCK_POPUP -> {
                      app.adBlockEngine.recordPopupBlocked()
                      onLogBlockedPopup(sourceHost, target, decision.reason)
                    }
                    com.example.engine.NavigationAction.BLOCK_REDIRECT -> {
                      app.adBlockEngine.recordRedirectBlocked()
                      onLogBlockedPopup(sourceHost, target, decision.reason)
                    }
                  }
                  probe.post { runCatching { probe.destroy() } }
                }
                probe.webViewClient =
                  object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                      req?.url?.toString()?.let { handleTarget(it) }
                      return true
                    }

                    override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                      if (!url.isNullOrBlank()) handleTarget(url)
                      v?.stopLoading()
                    }
                  }
                transport.webView = probe
                resultMsg.sendToTarget()
                return true
              }

              app.adBlockEngine.recordPopupBlocked()
              onLogBlockedPopup(sourceHost, "window.open()", "Blocked script pop-up window")
              return false
            }
          }

        setDownloadListener(
          DownloadListener { url, _, _, mimetype, _ ->
            onDownloadRequest(url, mimetype ?: "application/octet-stream")
          }
        )

        webViewPool[tabId] = this
        val headers = app.adBlockEngine.gpcRequestHeaders(holder.sendGpcSignal)
        if (headers.isNotEmpty()) loadUrl(initialUrl, headers) else loadUrl(initialUrl)
      }
      host.attachWebView(created)
      host
    },
    update = { host ->
      host.pullToRefreshEnabled = pullToRefreshEnabled
      host.hideElementMode = hideElementMode
      host.isRefreshing = isPullRefreshing
      host.onWebViewTouched = onWebViewTouched
      host.onPullProgress = onPullProgress
      host.onPullRefresh = onPullRefresh
      val wv = host.webView ?: return@AndroidView
      if (wv.settings.textZoom != textZoomPercent) {
        wv.settings.textZoom = textZoomPercent
        wv.requestLayout()
      }
      applyDarkPageSetting(wv.settings, darkPages)
      val desiredJsPopup = popupPolicy == "ALLOW" || popupPolicy == "ASK"
      if (wv.settings.javaScriptCanOpenWindowsAutomatically != desiredJsPopup) {
        wv.settings.javaScriptCanOpenWindowsAutomatically = desiredJsPopup
      }
      val desiredOverScroll =
        if (pullToRefreshEnabled) View.OVER_SCROLL_NEVER
        else View.OVER_SCROLL_IF_CONTENT_SCROLLS
      if (wv.overScrollMode != desiredOverScroll) {
        wv.overScrollMode = desiredOverScroll
      }
      (wv.tag as? WebViewThreadSafeState)?.let { holder ->
        holder.adBlockEnabled = globalAdBlock
        holder.cosmeticEnabled = cosmeticEnabled
        holder.blockPopupAds = blockPopupAds
        holder.redirectProtection = redirectProtection
        holder.popupPolicy = popupPolicy
        holder.hideElementMode = hideElementMode
        holder.sendGpcSignal = sendGpcSignal
        holder.stripTrackingParams = stripTrackingParams
        holder.httpsFirst = httpsFirst
        holder.userAgent = wv.settings.userAgentString
        holder.onShowCustomVideo = onShowCustomVideo
        holder.onHideCustomVideo = onHideCustomVideo
        holder.onLongPressContext = onLongPressContext
        holder.onBuildUserScriptsJs = onBuildUserScriptsJs
        holder.onPageNavigationReset = onPageNavigationReset
        holder.onServerSwitched = onServerSwitched
      }
      if (hideElementMode) {
        wv.evaluateJavascript(HIDE_PICKER_JS, null)
      }
    },
    modifier = Modifier.fillMaxSize()
  )
}

internal fun resolveWebViewContextTarget(
  hitType: Int,
  hitExtra: String,
  rawJson: String?
): WebViewContextTarget? {
  val parsed =
    runCatching {
      val trimmed = rawJson?.trim().orEmpty()
      if (trimmed.isBlank() || trimmed == "null") null
      else {
        val unquoted =
          if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            JSONObject("{\"v\":$trimmed}").getString("v")
          } else {
            trimmed
          }
        JSONObject(unquoted)
      }
    }.getOrNull()

  val jsLink = parsed?.optString("linkUrl").orEmpty().trim()
  val jsMedia = parsed?.optString("mediaUrl").orEmpty().trim()
  val jsKind = parsed?.optString("kind").orEmpty().trim().uppercase()

  val resolvedLink =
    jsLink.ifBlank {
      if (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
        hitType == WebView.HitTestResult.ANCHOR_TYPE
      ) hitExtra else ""
    }
  val resolvedMedia =
    jsMedia.ifBlank {
      if (hitType == WebView.HitTestResult.IMAGE_TYPE ||
        hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
      ) hitExtra else ""
    }

  return when {
    jsKind == "VIDEO" && resolvedMedia.isNotBlank() ->
      WebViewContextTarget(type = ContextTargetType.VIDEO, linkUrl = resolvedLink, mediaUrl = resolvedMedia)
    jsKind == "AUDIO" && resolvedMedia.isNotBlank() ->
      WebViewContextTarget(type = ContextTargetType.AUDIO, linkUrl = resolvedLink, mediaUrl = resolvedMedia)
    resolvedLink.isNotBlank() && resolvedMedia.isNotBlank() ->
      WebViewContextTarget(type = ContextTargetType.LINK_IMAGE, linkUrl = resolvedLink, mediaUrl = resolvedMedia)
    resolvedLink.isNotBlank() ->
      WebViewContextTarget(type = ContextTargetType.LINK, linkUrl = resolvedLink)
    resolvedMedia.isNotBlank() ->
      WebViewContextTarget(type = ContextTargetType.IMAGE, mediaUrl = resolvedMedia)
    else -> null
  }
}

private fun applyDarkPageSetting(ws: WebSettings, dark: Boolean) {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    if (ws.isAlgorithmicDarkeningAllowed != dark) {
      ws.isAlgorithmicDarkeningAllowed = dark
    }
  } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    @Suppress("DEPRECATION")
    val desired = if (dark) WebSettings.FORCE_DARK_ON else WebSettings.FORCE_DARK_OFF
    @Suppress("DEPRECATION")
    if (ws.forceDark != desired) {
      ws.forceDark = desired
    }
  }
}

private fun shouldRecordNetworkResource(url: String): Boolean {
  if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
  val lower = url.substringBefore('?').substringBefore('#').lowercase()
  val noisyExts = listOf(".css", ".woff", ".woff2", ".ttf", ".otf", ".svg", ".ico", ".png", ".jpg", ".jpeg", ".gif", ".webp")
  return noisyExts.none { lower.endsWith(it) }
}

private class WebViewThreadSafeState(
  @Volatile var currentUrl: String,
  @Volatile var currentTitle: String,
  @Volatile var userAgent: String,
  @Volatile var adBlockEnabled: Boolean,
  @Volatile var cosmeticEnabled: Boolean,
  @Volatile var blockPopupAds: Boolean,
  @Volatile var redirectProtection: Boolean,
  @Volatile var popupPolicy: String,
  @Volatile var redirectHopCount: Int = 0,
  @Volatile var hideElementMode: Boolean = false,
  @Volatile var sendGpcSignal: Boolean = true,
  @Volatile var stripTrackingParams: Boolean = true,
  @Volatile var httpsFirst: Boolean = true,
  @Volatile var lastSessionPageBaseUrl: String = "",
  @Volatile var currentServerIdentity: String = "default",
  @Volatile var userScriptsInjectedThisLoad: Boolean = false,
  @Volatile var lastTouchXPx: Float = 0f,
  @Volatile var lastTouchYPx: Float = 0f,
  val notifiedBlockedUrls: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>()),
  val redirectedOnceUrls: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>()),
  val upgradedFromHttpMap: ConcurrentHashMap<String, String> = ConcurrentHashMap(),
  @Volatile var onShowCustomVideo: ((View, WebChromeClient.CustomViewCallback?) -> Unit)? = null,
  @Volatile var onHideCustomVideo: (() -> Unit)? = null,
  @Volatile var onLongPressContext: ((WebViewContextTarget) -> Unit)? = null,
  @Volatile var onBuildUserScriptsJs: ((String) -> String)? = null,
  @Volatile var onPageNavigationReset: ((String) -> Unit)? = null,
  @Volatile var onServerSwitched: ((String, String) -> Unit)? = null
)

private val MEDIA_SCAN_JS = """
  (function() {
    try {
      var nodes = document.querySelectorAll('video, audio, source');
      for (var i = 0; i < nodes.length; i++) {
        var src = nodes[i].currentSrc || nodes[i].src;
        var type = nodes[i].type || (nodes[i].tagName === 'AUDIO' ? 'audio/mpeg' : 'video/mp4');
        if (src && src.indexOf('http') === 0) {
          window.UdmBridge.onDomMediaFound(src, type);
        }
      }
      var imgs = document.querySelectorAll('img[src]');
      for (var j = 0; j < imgs.length && j < 40; j++) {
        var im = imgs[j];
        var isrc = im.currentSrc || im.src;
        if (isrc && isrc.indexOf('http') === 0 && (im.naturalWidth >= 140 || im.naturalHeight >= 140 || (im.width >= 140 && im.height >= 140))) {
          window.UdmBridge.onDomMediaFound(isrc, 'image/jpeg');
        }
      }
    } catch(e) {}
  })();
""".trimIndent()

private val SERVER_WATCHER_JS = """
  (function() {
    if (window.__udmServerWatcherInstalled) return;
    window.__udmServerWatcherInstalled = true;
    try {
      document.addEventListener('click', function(ev) {
        var el = ev.target && ev.target.closest ? ev.target.closest('[data-server],[data-server-id],[data-embed],[data-source],[data-src],.server-item,.server-btn,.server,.mirror,[aria-label*="Server" i],button,a') : null;
        if (!el) return;
        var idAttr = el.getAttribute('data-server-id') || el.getAttribute('data-server') || el.getAttribute('data-embed') || el.getAttribute('data-source') || '';
        var text = (el.innerText || el.getAttribute('aria-label') || '').trim();
        var looksLikeServer = idAttr.length > 0 || el.matches('.server-item,.server-btn,.server,.mirror') || /\b(server|mirror|source|stream|hd|fhd)\s*\d*\b/i.test(text);
        if (looksLikeServer && text.length <= 60) {
          var serverId = (idAttr || text || 'server').slice(0, 48);
          if (window.__udmLastServerId !== serverId) {
            window.__udmLastServerId = serverId;
            window.UdmBridge && window.UdmBridge.onServerSwitched(serverId, location.href);
          }
        }
      }, true);
    } catch(e) {}
  })();
""".trimIndent()

private val HIDE_PICKER_JS = """
  (function() {
    if (window.__udmPickerInstalled) return;
    window.__udmPickerInstalled = true;
    document.addEventListener('click', function(ev) {
      var el = ev.target;
      if (!el || el === document.body || el === document.documentElement) return;
      ev.preventDefault();
      ev.stopPropagation();
      el.style.setProperty('display', 'none', 'important');
      var sel = el.id ? ('#' + el.id) : (el.className && typeof el.className === 'string' ? ('.' + el.className.trim().split(/\s+/)[0]) : el.tagName.toLowerCase());
      window.UdmBridge.onElementSelectorPicked(sel);
    }, true);
  })();
""".trimIndent()
