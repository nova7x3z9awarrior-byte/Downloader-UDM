package com.example.ui.theme

import androidx.compose.ui.graphics.Color

enum class ThemeMode(val label: String) {
  OLED("OLED"),
  DIM("Dim"),
  LIGHT("Light")
}

enum class AccentPreset(val label: String, val color: Color, val onColor: Color) {
  LIME("Lime", Color(0xFFCCFF00), Color(0xFF05070A)),
  CYAN("Cyan", Color(0xFF00E5FF), Color(0xFF05070A)),
  EMERALD("Emerald", Color(0xFF3DDC84), Color(0xFF05070A)),
  AMBER("Amber", Color(0xFFFFB020), Color(0xFF05070A)),
  PINK("Pink", Color(0xFFFF4D79), Color(0xFFFFFFFF))
}

enum class FontStylePreset(val label: String) {
  DEFAULT("Inter + Space Mono"),
  COMPACT("Compact Mono"),
  SYSTEM("System Sans")
}

enum class DensityPreset(val label: String) {
  COMFORTABLE("Comfortable"),
  COMPACT("Compact")
}

data class UdmColors(
  val background: Color,
  val card: Color,
  val raised: Color,
  val border: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val accent: Color,
  val onAccent: Color,
  val accentContainer: Color,
  val downloadActivity: Color,
  val error: Color,
  val warning: Color,
  val warningSurface: Color,
  val warningBorder: Color,
  val success: Color,
  val isDark: Boolean
)

fun buildUdmColors(mode: ThemeMode, accentPreset: AccentPreset): UdmColors {
  val accent = accentPreset.color
  val onAccent = accentPreset.onColor
  return when (mode) {
    ThemeMode.OLED ->
      UdmColors(
        background = Color(0xFF05070A),
        card = Color(0xFF0D1117),
        raised = Color(0xFF161B22),
        border = Color(0xFF1F2937),
        textPrimary = Color(0xFFF3F4F6),
        textSecondary = Color(0xFF9CA3AF),
        accent = accent,
        onAccent = onAccent,
        accentContainer = accent.copy(alpha = 0.18f),
        downloadActivity = Color(0xFF00E5FF),
        error = Color(0xFFFF4D79),
        warning = Color(0xFFFFB020),
        warningSurface = Color(0xFF1E1605),
        warningBorder = Color(0xFF523808),
        success = Color(0xFF3DDC84),
        isDark = true
      )
    ThemeMode.DIM ->
      UdmColors(
        background = Color(0xFF0F141B),
        card = Color(0xFF161D26),
        raised = Color(0xFF1F2834),
        border = Color(0xFF2B3748),
        textPrimary = Color(0xFFF3F4F6),
        textSecondary = Color(0xFFA0AEC0),
        accent = accent,
        onAccent = onAccent,
        accentContainer = accent.copy(alpha = 0.20f),
        downloadActivity = Color(0xFF00E5FF),
        error = Color(0xFFFF4D79),
        warning = Color(0xFFFFB020),
        warningSurface = Color(0xFF281E0A),
        warningBorder = Color(0xFF6B490B),
        success = Color(0xFF3DDC84),
        isDark = true
      )
    ThemeMode.LIGHT ->
      UdmColors(
        background = Color(0xFFF4F6F9),
        card = Color(0xFFFFFFFF),
        raised = Color(0xFFEFF3F8),
        border = Color(0xFFD5DCE6),
        textPrimary = Color(0xFF0F172A),
        textSecondary = Color(0xFF64748B),
        accent = if (accentPreset == AccentPreset.LIME) Color(0xFF65A30D) else accent,
        onAccent = Color.White,
        accentContainer =
          (if (accentPreset == AccentPreset.LIME) Color(0xFF65A30D) else accent).copy(alpha = 0.14f),
        downloadActivity = Color(0xFF0284C7),
        error = Color(0xFFE11D48),
        warning = Color(0xFFD97706),
        warningSurface = Color(0xFFFEF3C7),
        warningBorder = Color(0xFFF59E0B),
        success = Color(0xFF16A34A),
        isDark = false
      )
  }
}
