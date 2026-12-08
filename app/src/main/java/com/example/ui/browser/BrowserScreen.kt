package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.viewmodel.UdmViewModel
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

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
  var pullProgress by remember(activeTab.id) { mutableFloatStateOf(0f) }
  var isPullRefreshing by remember(activeTab.id) { mutableStateOf(false) }
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
  val history by viewModel.history.collectAsStateWithLifecycle()
  val credentials by viewModel.savedCredentials.collectAsStateWithLifecycle()
  val siteRules by viewModel.siteRules.collectAsStateWithLifecycle()
  val adBlockStats by viewModel.adBlockStats.collectAsStateWithLifecycle()
  val isScanningMedia by viewModel.isScanningBrowserMedia.collectAsStateWithLifecycle()

  val currentHost = remember(activeTab.url) { runCatching { Uri.parse(activeTab.url).host.orEmpty() }.getOrDefault("") }
  val siteAdBlockDisabled = remember(siteRules, currentHost) {
    siteRules.firstOrNull { it.host.equals(currentHost, ignoreCase = true) }?.adBlockDisabled == true
  }

  LaunchedEffect(activeTab.isLoading, isPullRefreshing) {
    if (isPullRefreshing && !activeTab.isLoading) {
      delay(220)
      isPullRefreshing = false
    }
  }

  var showLeftTabDrawer by remember { mutableStateOf(false) }
  var showRightMenu by remember { mutableStateOf(false) }
  var isTabReordering by remember { mutableStateOf(false) }
  var showBookmarksDialog by remember { mutableStateOf(false) }
  var showHistoryDialog by remember { mutableStateOf(false) }
  var showPasswordsDialog by remember { mutableStateOf(false) }
  var showResourcesDialog by remember { mutableStateOf(false) }
  var showDetectedDownloadsDialog by remember { mutableStateOf(false) }
  var showFindBar by remember { mutableStateOf(false) }
  var findQuery by remember { mutableStateOf("") }
  var hideElementMode by remember { mutableStateOf(false) }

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
      showRightMenu -> showRightMenu = false
      showLeftTabDrawer -> {
        if (isTabReordering) isTabReordering = false else showLeftTabDrawer = false
      }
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
      it.copy(url = resolved, isLoading = true, detectedMedia = emptyList(), pageResources = emptyList())
    }
    viewModel.webViewPool[activeTab.id]?.loadUrl(resolved)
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
              .clickable { showLeftTabDrawer = true }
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
          if (bookmarks.isEmpty()) {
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
              verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              item {
                Text(
                  "Bookmarks",
                  style = MaterialTheme.typography.titleMedium,
                  color = colors.textPrimary,
                  fontWeight = FontWeight.SemiBold,
                  modifier = Modifier.padding(bottom = 4.dp)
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
        } else {
          // Keyed by activeTab.id + renderGeneration so each tab retains its live WebView instance and recovers cleanly after renderer crashes
          key(activeTab.id, activeTab.renderGeneration) {
            UdmWebViewContainer(
              tabId = activeTab.id,
              initialUrl = activeTab.url,
              desktopMode = activeTab.desktopMode,
              textZoomPercent = settings.textSizePercent,
              isIncognito = activeTab.isIncognito,
              globalAdBlock = settings.adBlockEnabled,
              cosmeticEnabled = settings.cosmeticFilteringEnabled,
              blockPopupAds = settings.blockPopupAds,
              redirectProtection = settings.redirectProtection,
              popupPolicy =
                app.adBlockEngine.getPopupPolicyForHost(
                  currentHost,
                  if (settings.blockPopupAds) "BLOCK" else settings.popupPolicy
                ),
              hideElementMode = hideElementMode,
              pullToRefreshEnabled = settings.pullToRefreshEnabled,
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
              onDetectedMedia = { item -> viewModel.recordDetectedMedia(activeTab.id, item) },
              onRecordResource = { url -> viewModel.recordPageResource(activeTab.id, url) },
              onDownloadRequest = { url, mime ->
                viewModel.enqueueDirectDownload(
                  title = FormatUtils.guessFileName(url, mimeType = mime),
                  url = url,
                  sourcePageUrl = activeTab.url,
                  referer = activeTab.url,
                  mimeType = mime
                )
              },
              onPopupNewTab = { popupUrl -> viewModel.newBrowserTab(popupUrl, activeTab.isIncognito) },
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
              onPullProgress = { p -> pullProgress = p },
              onPullRefresh = {
                pullProgress = 0f
                isPullRefreshing = true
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

          // Hardware-accelerated Pull-to-Refresh indicator (low-end friendly graphicsLayer transform)
          if (settings.pullToRefreshEnabled && (pullProgress > 0.01f || isPullRefreshing)) {
            val animatedPull by animateFloatAsState(
              targetValue = if (isPullRefreshing) 0.85f else pullProgress,
              animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
              label = "ptr_pull"
            )
            val startOffsetPx = with(density) { -48.dp.toPx() }
            val maxOffsetPx = with(density) { 58.dp.toPx() }
            val ready = pullProgress >= 1f || isPullRefreshing
            Surface(
              color = colors.raised,
              shape = CircleShape,
              border = BorderStroke(1.5.dp, if (ready) colors.accent else colors.border),
              shadowElevation = 6.dp,
              modifier =
                Modifier.align(Alignment.TopCenter)
                  .size(42.dp)
                  .graphicsLayer {
                    val clamped = animatedPull.coerceIn(0f, 1.3f)
                    translationY = startOffsetPx + (clamped * (maxOffsetPx - startOffsetPx))
                    alpha = (clamped * 1.6f).coerceIn(0f, 1f)
                    val s = (0.76f + clamped * 0.24f).coerceIn(0.76f, 1.05f)
                    scaleX = s
                    scaleY = s
                  }
                  .testTag("browser_pull_refresh_indicator")
            ) {
              Box(contentAlignment = Alignment.Center) {
                if (isPullRefreshing) {
                  CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.2.dp,
                    modifier = Modifier.size(20.dp)
                  )
                } else {
                  Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Pull to refresh",
                    tint = if (ready) colors.accent else colors.textPrimary,
                    modifier =
                      Modifier.size(20.dp).graphicsLayer {
                        rotationZ = animatedPull * 270f
                      }
                  )
                }
              }
            }
          }
        }
      }
    }

    // Left-Side Sliding Tab Drawer
    LeftTabDrawerOverlay(
      visible = showLeftTabDrawer,
      tabs = tabs,
      activeTabId = activeTab.id,
      isReordering = isTabReordering,
      onSetReordering = { isTabReordering = it },
      onDismiss = { showLeftTabDrawer = false; isTabReordering = false },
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
      adBlockStats = adBlockStats,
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
      isScanning = isScanningMedia,
      canScan = activeTab.url.isNotBlank(),
      onRescan = {
        if (activeTab.url.isNotBlank()) {
          viewModel.webViewPool[activeTab.id]?.evaluateJavascript(MEDIA_SCAN_JS, null)
          viewModel.inspectTabMediaDownloads(activeTab.id)
        }
      },
      onDismiss = { showDetectedDownloadsDialog = false },
      onDownloadMedia = { m ->
        viewModel.enqueueDirectDownload(
          title = m.title,
          url = m.url,
          kind =
            when {
              m.url.contains(".m3u8", true) -> TransferKind.HLS
              m.url.contains(".mpd", true) -> TransferKind.DASH
              m.isAudio -> TransferKind.AUDIO
              else -> TransferKind.VIDEO
            },
          sourcePageUrl = activeTab.url,
          referer = activeTab.url,
          userAgent = m.userAgent,
          mimeType = m.mimeType
        )
      }
    )
  }

  if (showResourcesDialog) {
    PageResourcesDialog(
      mediaItems = activeTab.detectedMedia,
      resources = activeTab.pageResources,
      onDismiss = { showResourcesDialog = false },
      onDownloadMedia = { m ->
        viewModel.enqueueDirectDownload(
          title = m.title,
          url = m.url,
          kind =
            when {
              m.url.contains(".m3u8", true) -> TransferKind.HLS
              m.url.contains(".mpd", true) -> TransferKind.DASH
              m.isAudio -> TransferKind.AUDIO
              else -> TransferKind.VIDEO
            },
          sourcePageUrl = activeTab.url,
          referer = activeTab.url,
          userAgent = m.userAgent,
          mimeType = m.mimeType
        )
      },
      onDownloadUrl = { url -> viewModel.addLinkFromInput(url, referer = activeTab.url) }
    )
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun UdmWebViewContainer(
  tabId: String,
  initialUrl: String,
  desktopMode: Boolean,
  textZoomPercent: Int,
  isIncognito: Boolean,
  globalAdBlock: Boolean,
  cosmeticEnabled: Boolean,
  blockPopupAds: Boolean,
  redirectProtection: Boolean,
  popupPolicy: String,
  hideElementMode: Boolean,
  pullToRefreshEnabled: Boolean,
  softwareLayerFallback: Boolean,
  webViewPool: MutableMap<String, WebView>,
  app: UdmApplication,
  onStateChange: (title: String, url: String, loading: Boolean, progress: Int, canBack: Boolean, canFwd: Boolean) -> Unit,
  onPageFinished: (title: String, url: String) -> Unit,
  onDetectedMedia: (com.example.engine.DetectedMediaItem) -> Unit,
  onRecordResource: (String) -> Unit,
  onDownloadRequest: (url: String, mime: String) -> Unit,
  onPopupNewTab: (String) -> Unit,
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
      val existing = webViewPool[tabId]
      if (existing != null) {
        (existing.parent as? ViewGroup)?.removeView(existing)
        (existing.tag as? WebViewThreadSafeState)?.let { holder ->
          holder.pullToRefreshEnabled = pullToRefreshEnabled
          holder.hideElementMode = hideElementMode
          holder.onWebViewTouched = onWebViewTouched
          holder.onPullProgress = onPullProgress
          holder.onPullRefresh = onPullRefresh
          holder.onShowCustomVideo = onShowCustomVideo
          holder.onHideCustomVideo = onHideCustomVideo
        }
        existing.onResume()
        return@AndroidView existing
      }

      val holder = WebViewThreadSafeState(
        currentUrl = initialUrl,
        currentTitle = "",
        userAgent =
          if (desktopMode) "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
          else VideoExtractorEngine.DEFAULT_UA,
        adBlockEnabled = globalAdBlock,
        blockPopupAds = blockPopupAds,
        redirectProtection = redirectProtection,
        popupPolicy = popupPolicy,
        pullToRefreshEnabled = pullToRefreshEnabled,
        hideElementMode = hideElementMode,
        onWebViewTouched = onWebViewTouched,
        onPullProgress = onPullProgress,
        onPullRefresh = onPullRefresh,
        onShowCustomVideo = onShowCustomVideo,
        onHideCustomVideo = onHideCustomVideo
      )

      WebView(ctx).apply {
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
          if (holder.pullToRefreshEnabled) View.OVER_SCROLL_NEVER
          else View.OVER_SCROLL_IF_CONTENT_SCROLLS

        val density = ctx.resources.displayMetrics.density
        val triggerThresholdPx = 56f * density
        val maxPullPx = 92f * density
        val touchSlopPx = 8f * density
        var downX = 0f
        var downY = 0f
        var pullStartY = 0f
        var armedAtTop = false
        var isPulling = false
        var lastPullRatio = 0f

        setOnTouchListener { v, event ->
          when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
              holder.onWebViewTouched?.invoke()
              if (!v.hasFocus()) v.requestFocusFromTouch()
              downX = event.x
              downY = event.y
              pullStartY = event.y
              armedAtTop = holder.pullToRefreshEnabled && !holder.hideElementMode && !v.canScrollVertically(-1)
              isPulling = false
              lastPullRatio = 0f
              false
            }
            MotionEvent.ACTION_MOVE -> {
              if (!holder.pullToRefreshEnabled || holder.hideElementMode || event.pointerCount > 1) {
                if (isPulling) {
                  isPulling = false
                  lastPullRatio = 0f
                  holder.onPullProgress?.invoke(0f)
                }
                return@setOnTouchListener false
              }
              if (!isPulling) {
                if (armedAtTop && !v.canScrollVertically(-1)) {
                  val dy = event.y - downY
                  val dx = kotlin.math.abs(event.x - downX)
                  if (dy > touchSlopPx && dy > dx * 1.25f) {
                    isPulling = true
                    pullStartY = event.y
                    v.cancelLongPress()
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                  }
                } else {
                  armedAtTop = false
                }
              }
              if (isPulling) {
                val rawDelta = event.y - pullStartY
                if (rawDelta <= 0f) {
                  isPulling = false
                  lastPullRatio = 0f
                  holder.onPullProgress?.invoke(0f)
                  false
                } else {
                  val damped = (rawDelta * 0.62f).coerceAtMost(maxPullPx)
                  lastPullRatio = (damped / triggerThresholdPx).coerceIn(0f, 1.35f)
                  holder.onPullProgress?.invoke(lastPullRatio)
                  true
                }
              } else {
                false
              }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
              armedAtTop = false
              v.parent?.requestDisallowInterceptTouchEvent(false)
              if (isPulling) {
                isPulling = false
                val shouldRefresh = event.actionMasked == MotionEvent.ACTION_UP && lastPullRatio >= 1f
                lastPullRatio = 0f
                if (shouldRefresh) {
                  holder.onPullRefresh?.invoke()
                } else {
                  holder.onPullProgress?.invoke(0f)
                }
                true
              } else {
                false
              }
            }
            else -> false
          }
        }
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
          javaScriptCanOpenWindowsAutomatically = holder.popupPolicy == "ALLOW"
          userAgentString = holder.userAgent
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
                  userAgent = holder.userAgent
                )
              if (candidate != null) post { onDetectedMedia(candidate) }
            }

            @JavascriptInterface
            fun onElementSelectorPicked(selector: String) {
              post { onHideElementPicked(selector) }
            }

            @JavascriptInterface
            fun onPopupBlocked(url: String) {
              app.adBlockEngine.recordPopupBlocked()
            }
          },
          "UdmBridge"
        )

        webViewClient =
          object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
              super.onPageStarted(view, url, favicon)
              if (!url.isNullOrBlank()) {
                holder.currentUrl = url
                val host = runCatching { Uri.parse(url).host }.getOrNull()
                val shieldJs = app.adBlockEngine.buildPopupShieldScript(host, holder.blockPopupAds)
                if (shieldJs.isNotBlank()) view?.evaluateJavascript(shieldJs, null)
              }
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
              val reqUrl = request?.url?.toString() ?: return null
              val pageUrl =
                if (request.isForMainFrame) reqUrl
                else request.requestHeaders["Referer"] ?: holder.currentUrl
              if (app.adBlockEngine.shouldBlockRequest(reqUrl, pageUrl, holder.adBlockEnabled)) {
                return WebResourceResponse(
                  "text/plain",
                  "utf-8",
                  200,
                  "OK",
                  emptyMap(),
                  ByteArrayInputStream(ByteArray(0))
                )
              }
              val mimeHint = request.requestHeaders["Accept"]
              val media =
                MediaSniffer.classifyMediaCandidate(
                  url = reqUrl,
                  mimeType = mimeHint,
                  contentLength = -1L,
                  pageTitle = holder.currentTitle,
                  referer = pageUrl,
                  userAgent = holder.userAgent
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
              val blockedPopup =
                app.adBlockEngine.isPopupOrAdRedirect(
                  targetUrl = u,
                  currentPageUrl = holder.currentUrl,
                  blockPopupAds = holder.blockPopupAds,
                  redirectProtection = holder.redirectProtection,
                  hasUserGesture = request.hasGesture(),
                  isRedirect = request.isRedirect,
                  isForMainFrame = request.isForMainFrame
                )
              if (blockedPopup) {
                app.adBlockEngine.recordPopupBlocked()
                return true
              }
              return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              if (view == null || url == null) return
              val pageTitle = view.title.orEmpty()
              holder.currentUrl = url
              holder.currentTitle = pageTitle
              val host = runCatching { Uri.parse(url).host }.getOrNull()
              val shieldJs = app.adBlockEngine.buildPopupShieldScript(host, holder.blockPopupAds)
              if (shieldJs.isNotBlank()) view.evaluateJavascript(shieldJs, null)
              if (holder.adBlockEnabled && cosmeticEnabled) {
                val cssScript = app.adBlockEngine.buildCosmeticCssScript(host)
                if (cssScript.isNotBlank()) view.evaluateJavascript(cssScript, null)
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
              if (holder.blockPopupAds || holder.popupPolicy != "ALLOW") {
                app.adBlockEngine.recordPopupBlocked()
                return false
              }
              val href = view?.hitTestResult?.extra
              if (!href.isNullOrBlank()) {
                onPopupNewTab(href)
              }
              // Returning false since we handle the new tab URL directly without attaching a WebViewTransport target
              return false
            }
          }

        setDownloadListener(
          DownloadListener { url, _, _, mimetype, _ ->
            onDownloadRequest(url, mimetype ?: "application/octet-stream")
          }
        )

        webViewPool[tabId] = this
        loadUrl(initialUrl)
      }
    },
    update = { wv ->
      wv.settings.textZoom = textZoomPercent
      wv.settings.domStorageEnabled = true
      wv.settings.javaScriptCanOpenWindowsAutomatically = popupPolicy == "ALLOW" && !blockPopupAds
      wv.overScrollMode =
        if (pullToRefreshEnabled) View.OVER_SCROLL_NEVER
        else View.OVER_SCROLL_IF_CONTENT_SCROLLS
      CookieManager.getInstance().setAcceptThirdPartyCookies(wv, !isIncognito)
      (wv.tag as? WebViewThreadSafeState)?.let { holder ->
        holder.adBlockEnabled = globalAdBlock
        holder.blockPopupAds = blockPopupAds
        holder.redirectProtection = redirectProtection
        holder.popupPolicy = popupPolicy
        holder.pullToRefreshEnabled = pullToRefreshEnabled
        holder.hideElementMode = hideElementMode
        holder.userAgent = wv.settings.userAgentString
        holder.onWebViewTouched = onWebViewTouched
        holder.onPullProgress = onPullProgress
        holder.onPullRefresh = onPullRefresh
        holder.onShowCustomVideo = onShowCustomVideo
        holder.onHideCustomVideo = onHideCustomVideo
      }
      if (hideElementMode) {
        wv.evaluateJavascript(HIDE_PICKER_JS, null)
      }
    },
    modifier = Modifier.fillMaxSize()
  )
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
  @Volatile var blockPopupAds: Boolean,
  @Volatile var redirectProtection: Boolean,
  @Volatile var popupPolicy: String,
  @Volatile var pullToRefreshEnabled: Boolean = true,
  @Volatile var hideElementMode: Boolean = false,
  @Volatile var onWebViewTouched: (() -> Unit)? = null,
  @Volatile var onPullProgress: ((Float) -> Unit)? = null,
  @Volatile var onPullRefresh: (() -> Unit)? = null,
  @Volatile var onShowCustomVideo: ((View, WebChromeClient.CustomViewCallback?) -> Unit)? = null,
  @Volatile var onHideCustomVideo: (() -> Unit)? = null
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
