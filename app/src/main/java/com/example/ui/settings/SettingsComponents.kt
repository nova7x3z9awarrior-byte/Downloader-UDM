package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalUdmColors

enum class SettingsDest(val title: String) {
  ABOUT("About"),
  UPDATES("Updates"),
  STATS("Stats"),
  TIPS("Tips"),
  APPEARANCE("Appearance"),
  ASSISTANT("Assistant"),
  BROWSER("Browser"),
  BROWSER_GENERAL("General"),
  BROWSER_START_PAGE("Start page"),
  BROWSER_PRIVACY("Privacy and site data"),
  BROWSER_ADS_POPUPS("Ads and pop-ups"),
  BROWSER_FILTER_LISTS("Filter lists"),
  BROWSER_ALLOWED_SITES("Allowed sites"),
  BROWSER_BLOCKED_POPUPS("Blocked pop-ups"),
  BROWSER_MORE("More"),
  BROWSER_BOOKMARKS("Bookmarks"),
  BROWSER_HISTORY("History"),
  BROWSER_USER_SCRIPTS("User scripts"),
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
fun SettingsSubScaffold(
  title: String,
  onBack: () -> Unit,
  itemSpacing: androidx.compose.ui.unit.Dp = 12.dp,
  content: LazyListScope.() -> Unit
) {
  val colors = LocalUdmColors.current
  BackHandler(onBack = onBack)
  Column(modifier = Modifier.fillMaxSize().background(colors.background)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.size(48.dp).testTag("settings_sub_back")
      ) {
        Icon(
          Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = "Back",
          tint = colors.textPrimary
        )
      }
      Spacer(Modifier.width(4.dp))
      Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        color = colors.textPrimary,
        fontWeight = FontWeight.Bold
      )
    }
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(itemSpacing),
      content = content
    )
  }
}

@Composable
fun SettingsSectionHeader(text: String) {
  val colors = LocalUdmColors.current
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    fontWeight = FontWeight.Medium,
    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
  )
}

@Composable
fun SettingsCaption(text: String) {
  val colors = LocalUdmColors.current
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = colors.textSecondary,
    lineHeight = 17.sp,
    modifier = Modifier.padding(horizontal = 4.dp)
  )
}

@Composable
fun SettingsCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  content: @Composable ColumnScope.() -> Unit
) {
  val colors = LocalUdmColors.current
  Surface(
    color = if (highlighted) colors.accentContainer else colors.card,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, if (highlighted) colors.accent else colors.border),
    modifier = modifier.fillMaxWidth(),
    content = { Column(modifier = Modifier.padding(vertical = 4.dp), content = content) }
  )
}

@Composable
fun UdmToggleSwitch(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  val trackColor =
    when {
      checked && enabled -> colors.accent
      checked && !enabled -> colors.accent.copy(alpha = 0.45f)
      else -> colors.raised
    }
  val thumbColor =
    if (checked) colors.onAccent else colors.textSecondary.copy(alpha = 0.75f)
  Box(
    modifier =
      modifier
        .size(width = 48.dp, height = 28.dp)
        .clip(RoundedCornerShape(7.dp))
        .background(trackColor)
        .border(
          1.dp,
          if (checked) trackColor else colors.border,
          RoundedCornerShape(7.dp)
        )
        .clickable(enabled = enabled) { onCheckedChange(!checked) }
        .padding(3.dp),
    contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
  ) {
    Box(
      modifier =
        Modifier.size(width = 20.dp, height = 20.dp)
          .clip(RoundedCornerShape(4.dp))
          .background(thumbColor)
    )
  }
}

@Composable
fun UdmPixelCheckbox(selected: Boolean) {
  val colors = LocalUdmColors.current
  Box(
    modifier =
      Modifier.size(20.dp)
        .border(
          width = 2.dp,
          color = if (selected) colors.accent else colors.textSecondary.copy(alpha = 0.55f),
          shape = RoundedCornerShape(2.dp)
        ),
    contentAlignment = Alignment.Center
  ) {
    if (selected) {
      Box(modifier = Modifier.size(10.dp).background(colors.accent))
    }
  }
}

@Composable
fun UdmOptionPill(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  Surface(
    color = if (selected) colors.accentContainer else colors.raised.copy(alpha = 0.45f),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.2.dp, if (selected) colors.accent else colors.border),
    modifier =
      modifier
        .clip(RoundedCornerShape(22.dp))
        .clickable(onClick = onClick)
  ) {
    Text(
      text = label,
      color = if (selected) colors.accent else colors.textPrimary,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
    )
  }
}

@Composable
fun SettingsToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true
) {
  val colors = LocalUdmColors.current
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(enabled = enabled) { onCheckedChange(!checked) }
        .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.textPrimary,
        fontWeight = FontWeight.Medium
      )
      if (subtitle.isNotBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    Spacer(Modifier.width(12.dp))
    UdmToggleSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
  }
}

@Composable
fun SettingsNavRow(
  icon: ImageVector? = null,
  title: String,
  subtitle: String? = null,
  trailingValue: String? = null,
  onClick: () -> Unit
) {
  val colors = LocalUdmColors.current
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    if (icon != null) {
      Surface(
        color = colors.raised,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(36.dp)
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
      }
      Spacer(Modifier.width(14.dp))
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        color = colors.textPrimary,
        fontWeight = FontWeight.Medium
      )
      if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(2.dp))
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    if (!trailingValue.isNullOrBlank()) {
      Spacer(Modifier.width(8.dp))
      Text(
        trailingValue,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary
      )
    }
    Spacer(Modifier.width(6.dp))
    Icon(
      Icons.AutoMirrored.Filled.KeyboardArrowRight,
      contentDescription = null,
      tint = colors.textSecondary,
      modifier = Modifier.size(18.dp)
    )
  }
}

@Composable
fun CardDivider(startPaddingDp: Int = 16) {
  val colors = LocalUdmColors.current
  HorizontalDivider(
    color = colors.border.copy(alpha = 0.65f),
    modifier = Modifier.padding(horizontal = startPaddingDp.dp)
  )
}

@Composable
fun SegmentedBar(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LocalUdmColors.current
  Surface(
    color = colors.card,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, colors.border),
    modifier = modifier.fillMaxWidth()
  ) {
    Row(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
      options.forEachIndexed { idx, label ->
        val selected = idx == selectedIndex
        Box(
          modifier =
            Modifier.weight(1f)
              .clip(RoundedCornerShape(10.dp))
              .background(if (selected) colors.accent else Color.Transparent)
              .clickable { onSelect(idx) }
              .padding(vertical = 10.dp),
          contentAlignment = Alignment.Center
        ) {
          Text(
            label,
            color = if (selected) colors.onAccent else colors.textSecondary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp
          )
        }
      }
    }
  }
}
