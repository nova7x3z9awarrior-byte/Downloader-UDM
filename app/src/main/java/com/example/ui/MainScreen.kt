package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.browser.BrowserScreen
import com.example.ui.icons.UdmPixelIcons
import com.example.ui.search.SearchScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.theme.LocalUdmColors
import com.example.ui.transfers.TransfersScreen
import com.example.viewmodel.MainTab
import com.example.viewmodel.UdmViewModel

@Composable
fun MainScreen(
  viewModel: UdmViewModel,
  onExitApp: () -> Unit
) {
  val colors = LocalUdmColors.current
  val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val stateHolder = rememberSaveableStateHolder()

  LaunchedEffect(Unit) {
    viewModel.snackbarMessages.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  Scaffold(
    containerColor = colors.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      UdmBottomBar(
        currentTab = currentTab,
        onSelectTab = { viewModel.selectMainTab(it) }
      )
    }
  ) { innerPadding ->
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(colors.background)
          .statusBarsPadding()
          .padding(innerPadding)
    ) {
      // Preserve UI state of each tab across bottom-nav transitions without destroying WebViews or scroll states
      stateHolder.SaveableStateProvider(key = currentTab.route) {
        when (currentTab) {
          MainTab.TRANSFERS ->
            TransfersScreen(
              viewModel = viewModel,
              onNavigateTab = { viewModel.selectMainTab(it) }
            )
          MainTab.SEARCH ->
            SearchScreen(viewModel = viewModel)
          MainTab.BROWSER ->
            BrowserScreen(
              viewModel = viewModel,
              onNavigateTab = { viewModel.selectMainTab(it) },
              onExitApp = onExitApp
            )
          MainTab.SETTINGS ->
            SettingsScreen(viewModel = viewModel)
        }
      }
    }
  }
}

@Composable
private fun UdmBottomBar(
  currentTab: MainTab,
  onSelectTab: (MainTab) -> Unit
) {
  val colors = LocalUdmColors.current

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(colors.card)
        .navigationBarsPadding()
  ) {
    HorizontalDivider(color = colors.border, thickness = 1.dp)
    Row(
      modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp),
      horizontalArrangement = Arrangement.SpaceAround,
      verticalAlignment = Alignment.CenterVertically
    ) {
      BottomNavItem(
        tab = MainTab.TRANSFERS,
        icon = UdmPixelIcons.Transfers,
        selected = currentTab == MainTab.TRANSFERS,
        onClick = { onSelectTab(MainTab.TRANSFERS) },
        modifier = Modifier.weight(1f)
      )
      BottomNavItem(
        tab = MainTab.SEARCH,
        icon = UdmPixelIcons.Search,
        selected = currentTab == MainTab.SEARCH,
        onClick = { onSelectTab(MainTab.SEARCH) },
        modifier = Modifier.weight(1f)
      )
      BottomNavItem(
        tab = MainTab.BROWSER,
        icon = UdmPixelIcons.Globe,
        selected = currentTab == MainTab.BROWSER,
        onClick = { onSelectTab(MainTab.BROWSER) },
        modifier = Modifier.weight(1f)
      )
      BottomNavItem(
        tab = MainTab.SETTINGS,
        icon = UdmPixelIcons.Settings,
        selected = currentTab == MainTab.SETTINGS,
        onClick = { onSelectTab(MainTab.SETTINGS) },
        modifier = Modifier.weight(1f)
      )
    }
  }
}

@Composable
private fun BottomNavItem(
  tab: MainTab,
  icon: ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  val pillBg by
    animateColorAsState(
      targetValue = if (selected) colors.accentContainer else colors.card.copy(alpha = 0f),
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "nav_pill"
    )
  val contentColor by
    animateColorAsState(
      targetValue = if (selected) colors.accent else colors.textSecondary,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "nav_tint"
    )

  Column(
    modifier =
      modifier
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onClick
        )
        .padding(vertical = 4.dp)
        .testTag("bottom_nav_${tab.route}"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center
  ) {
    Box(
      modifier =
        Modifier.width(58.dp)
          .height(30.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(pillBg),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = tab.label,
        tint = contentColor,
        modifier = Modifier.size(20.dp)
      )
    }
    Spacer(Modifier.height(3.dp))
    Text(
      text = tab.label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) colors.textPrimary else colors.textSecondary,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      fontSize = 11.sp,
      maxLines = 1
    )
  }
}
