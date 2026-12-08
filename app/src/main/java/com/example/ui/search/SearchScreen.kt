package com.example.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.FormatUtils
import com.example.engine.ProviderSearchStatus
import com.example.engine.SearchResultItem
import com.example.ui.icons.UdmPixelIcons
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.SpaceMonoFontFamily
import com.example.viewmodel.UdmViewModel

private val SEARCH_CATEGORIES = listOf("All", "Movies", "TV", "Anime", "Music", "Books")

@Composable
fun SearchScreen(
  viewModel: UdmViewModel,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  val keyboard = LocalSoftwareKeyboardController.current
  val searchState by viewModel.searchState.collectAsStateWithLifecycle()
  val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
  val sources by viewModel.searchSources.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()

  var isBoxFocused by remember { mutableStateOf(false) }
  var showFilterDialog by remember { mutableStateOf(false) }
  val enabledSourceCount = remember(sources) { sources.count { it.enabled }.coerceAtLeast(1) }

  val filteredResults by
    remember(searchState.results, searchState.sortBy, searchState.minSeeders) {
      derivedStateOf {
        val base = searchState.results.filter { it.seeders >= searchState.minSeeders }
        when (searchState.sortBy) {
          "Size" -> base.sortedByDescending { it.sizeBytes }
          "Title" -> base.sortedBy { it.title.lowercase() }
          else -> base.sortedByDescending { it.seeders }
        }
      }
    }

  Column(modifier = modifier.fillMaxSize().background(colors.background)) {
    // Top Header matching Screenshot 4
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text(
        "Search",
        style = MaterialTheme.typography.headlineSmall,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
      )
      IconButton(
        onClick = { showFilterDialog = true },
        modifier = Modifier.testTag("search_filter_button")
      ) {
        Icon(
          imageVector = UdmPixelIcons.FilterFunnel,
          contentDescription = "Search filters",
          tint = colors.textPrimary,
          modifier = Modifier.size(22.dp)
        )
      }
    }

    // Search Input matching Screenshot 4
    OutlinedTextField(
      value = searchState.query,
      onValueChange = { viewModel.updateSearchQuery(it) },
      placeholder = {
        Text("Name, show, file...", color = colors.textSecondary, fontSize = 15.sp)
      },
      leadingIcon = {
        Icon(
          imageVector = UdmPixelIcons.Search,
          contentDescription = null,
          tint = colors.textSecondary,
          modifier = Modifier.size(20.dp)
        )
      },
      trailingIcon = {
        if (searchState.query.isNotEmpty()) {
          IconButton(onClick = { viewModel.updateSearchQuery("") }) {
            Icon(Icons.Default.Close, contentDescription = "Clear", tint = colors.textSecondary)
          }
        }
      },
      singleLine = true,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions =
        KeyboardActions(
          onSearch = {
            keyboard?.hide()
            viewModel.runSearch()
          }
        ),
      colors =
        OutlinedTextFieldDefaults.colors(
          focusedContainerColor = colors.card,
          unfocusedContainerColor = colors.card,
          focusedBorderColor = colors.accent,
          unfocusedBorderColor = colors.border,
          focusedTextColor = colors.textPrimary,
          unfocusedTextColor = colors.textPrimary,
          cursorColor = colors.accent
        ),
      shape = RoundedCornerShape(14.dp),
      modifier =
        Modifier.fillMaxWidth()
          .padding(horizontal = 16.dp)
          .onFocusChanged { isBoxFocused = it.isFocused }
          .testTag("search_query_input")
    )

    Spacer(Modifier.height(12.dp))

    // Category Chips matching Screenshot 4
    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      items(SEARCH_CATEGORIES, key = { it }) { cat ->
        val selected = searchState.selectedCategory == cat
        Surface(
          color = if (selected) colors.raised else colors.card,
          shape = RoundedCornerShape(22.dp),
          border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) colors.accent else colors.border),
          modifier =
            Modifier.clip(RoundedCornerShape(22.dp))
              .clickable { viewModel.selectSearchCategory(cat) }
              .testTag("search_category_$cat")
        ) {
          Text(
            cat,
            color = if (selected) colors.accent else colors.textPrimary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
          )
        }
      }
    }

    Spacer(Modifier.height(14.dp))

    if (searchState.isSearching) {
      LinearProgressIndicator(
        color = colors.accent,
        trackColor = colors.raised,
        modifier = Modifier.fillMaxWidth().height(2.dp)
      )
    }

    // Per-provider status chips when searching or results present
    if (searchState.providerStatuses.isNotEmpty()) {
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        items(searchState.providerStatuses, key = { it.sourceId }) { p ->
          val statusTint =
            when (p.status) {
              ProviderSearchStatus.DONE -> colors.success
              ProviderSearchStatus.SEARCHING -> colors.downloadActivity
              ProviderSearchStatus.EMPTY -> colors.textSecondary
              ProviderSearchStatus.TIMED_OUT, ProviderSearchStatus.ERROR -> colors.warning
            }
          val badgeText =
            when (p.status) {
              ProviderSearchStatus.DONE -> "${p.sourceName} (${p.resultCount})"
              ProviderSearchStatus.SEARCHING -> "${p.sourceName}..."
              ProviderSearchStatus.EMPTY -> "${p.sourceName} (0)"
              ProviderSearchStatus.TIMED_OUT -> "${p.sourceName} timeout"
              ProviderSearchStatus.ERROR -> "${p.sourceName} err"
            }
          Surface(
            color = colors.card,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, colors.border)
          ) {
            Text(
              badgeText,
              color = statusTint,
              style = MaterialTheme.typography.labelMedium,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
          }
        }
      }
    }

    if (!searchState.isSearching && searchState.results.isEmpty() && searchState.providerStatuses.isEmpty()) {
      // Empty State matching Screenshot 4
      Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        if (isBoxFocused && recentSearches.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text("Recent searches", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            TextButton(onClick = { viewModel.clearRecentSearches() }) {
              Text("Clear", color = colors.accent, fontSize = 12.sp)
            }
          }
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(recentSearches, key = { it.id }) { recent ->
              Surface(
                color = colors.raised,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier =
                  Modifier.clickable {
                    keyboard?.hide()
                    viewModel.runSearch(recent.query)
                  }
              ) {
                Text(
                  recent.query,
                  color = colors.textPrimary,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
              }
            }
          }
        }

        Spacer(Modifier.height(48.dp))
        Surface(
          color = colors.raised,
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, colors.border),
          modifier = Modifier.size(52.dp)
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = UdmPixelIcons.Search,
              contentDescription = null,
              tint = colors.textSecondary,
              modifier = Modifier.size(24.dp)
            )
          }
        }
        Spacer(Modifier.height(18.dp))
        Text(
          "Search $enabledSourceCount sources at once",
          style = MaterialTheme.typography.headlineSmall,
          color = colors.textPrimary,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
          "Tap the box to see your recent searches.",
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
          textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(26.dp))
        HorizontalDivider(color = colors.border)
        Spacer(Modifier.height(16.dp))
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
          verticalAlignment = Alignment.Top
        ) {
          Icon(
            imageVector = UdmPixelIcons.Shield,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(20.dp).padding(top = 2.dp)
          )
          Spacer(Modifier.width(12.dp))
          Text(
            "UDM doesn't host or index anything. You're responsible for what you download.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            lineHeight = 18.sp
          )
        }
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        items(filteredResults, key = { it.id }, contentType = { "search_result" }) { item ->
          SearchResultCard(
            item = item,
            maxLines = if (settings.searchResultNameLines >= 100) Int.MAX_VALUE else settings.searchResultNameLines.coerceIn(1, 3),
            warnRisky = settings.warnRiskySources,
            onAdd = { viewModel.addSearchResult(item) }
          )
        }
      }
    }
  }

  if (showFilterDialog) {
    var selectedSort by remember { mutableStateOf(searchState.sortBy) }
    var minSeedsText by remember { mutableStateOf(searchState.minSeeders.toString()) }
    AlertDialog(
      onDismissRequest = { showFilterDialog = false },
      containerColor = colors.card,
      title = { Text("Sort & Filter", color = colors.textPrimary) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Sort order", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Seeders", "Size", "Title").forEach { opt ->
              val sel = selectedSort == opt
              Surface(
                color = if (sel) colors.accentContainer else colors.raised,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (sel) colors.accent else colors.border),
                modifier = Modifier.clickable { selectedSort = opt }
              ) {
                Text(
                  opt,
                  color = if (sel) colors.accent else colors.textPrimary,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                  fontSize = 13.sp
                )
              }
            }
          }
          OutlinedTextField(
            value = minSeedsText,
            onValueChange = { minSeedsText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Minimum seeders", color = colors.textSecondary) },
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
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.updateSearchSort(selectedSort, minSeedsText.toIntOrNull() ?: 0)
            showFilterDialog = false
          }
        ) {
          Text("Apply", color = colors.accent)
        }
      },
      dismissButton = {
        TextButton(onClick = { showFilterDialog = false }) {
          Text("Cancel", color = colors.textSecondary)
        }
      }
    )
  }
}

@Composable
private fun SearchResultCard(
  item: SearchResultItem,
  maxLines: Int,
  warnRisky: Boolean,
  onAdd: () -> Unit
) {
  val colors = LocalUdmColors.current
  Surface(
    color = colors.card,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, colors.border),
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onAdd)
  ) {
    Row(
      modifier = Modifier.padding(14.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          item.title,
          style = MaterialTheme.typography.titleSmall,
          color = colors.textPrimary,
          fontWeight = FontWeight.SemiBold,
          maxLines = maxLines,
          overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(6.dp))
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Surface(color = colors.raised, shape = RoundedCornerShape(6.dp)) {
            Text(
              item.sourceName,
              style = MaterialTheme.typography.labelMedium,
              color = colors.downloadActivity,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
          }
          if (item.isUnsafeSource && warnRisky) {
            Surface(
              color = colors.warningSurface,
              shape = RoundedCornerShape(6.dp),
              border = BorderStroke(1.dp, colors.warningBorder)
            ) {
              Text(
                "Unsafe",
                style = MaterialTheme.typography.labelMedium,
                color = colors.warning,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
              )
            }
          }
          Text(
            FormatUtils.formatBytes(item.sizeBytes),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
            color = colors.textSecondary
          )
          Text(
            "S:${item.seeders}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
            color = colors.success
          )
          Text(
            "L:${item.leechers}",
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = SpaceMonoFontFamily),
            color = colors.textSecondary
          )
        }
      }
      Spacer(Modifier.width(10.dp))
      Surface(
        color = colors.accent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onAdd)
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            Icons.Default.Download,
            contentDescription = "Download ${item.title}",
            tint = colors.onAccent,
            modifier = Modifier.size(20.dp)
          )
        }
      }
    }
  }
}
