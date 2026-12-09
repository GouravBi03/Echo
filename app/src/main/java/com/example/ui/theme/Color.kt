package com.example.ui.theme

import androidx.compose.ui.graphics.Color

data class BiomeUiPalette(
  val accent: Color,
  val secondaryAccent: Color,
  val pingAccent: Color,
  val panelTint: Color,
)

object EchoColors {
  val PitchBlack = Color(0xFF010409)
  val DeepAbyss = Color(0xFF040D18)
  val PanelSurface = Color(0xEB071422)
  val SonarCyan = Color(0xFF00F2FF)
  val SonarCyanDim = Color(0xFF084256)
  val WavefrontBright = Color(0xFFC4FFFF)
  val WallFillDark = Color(0xFF07111C)
  val ExitGreen = Color(0xFF20FF7E)
  val AlertCrimson = Color(0xFFFF2448)
  val SuspiciousAmber = Color(0xFFFFC826)
  val TextPrimary = Color(0xFFEAFDFF)
  val TextMuted = Color(0xFF8EC2D2)
  val BorderSubtle = Color(0xFF1A4356)
  val HudGlassFill = Color(0xBF071626)
  val HudGlassDeep = Color(0xE0040E1A)
  val HudCyanGlow = Color(0x6600F2FF)

  fun forBiome(biomeName: String): BiomeUiPalette =
    when (biomeName) {
      "BIO-SANCTUM" ->
        BiomeUiPalette(
          accent = Color(0xFF20FF7E),
          secondaryAccent = Color(0xFF00E5FF),
          pingAccent = Color(0xFFFFD43B),
          panelTint = Color(0xDE041811),
        )
      "SYNTH VAULT" ->
        BiomeUiPalette(
          accent = Color(0xFFFF2EE6),
          secondaryAccent = Color(0xFF00E5FF),
          pingAccent = Color(0xFFFF4AF0),
          panelTint = Color(0xDE130624),
        )
      "SOLAR FOUNDRY" ->
        BiomeUiPalette(
          accent = Color(0xFFFF9E1B),
          secondaryAccent = Color(0xFFFFD447),
          pingAccent = Color(0xFFFFB72B),
          panelTint = Color(0xDE1A0B04),
        )
      "CRIMSON CORE" ->
        BiomeUiPalette(
          accent = Color(0xFFFF2A4F),
          secondaryAccent = Color(0xFFFF8D29),
          pingAccent = Color(0xFFFF4D6E),
          panelTint = Color(0xDE1A060E),
        )
      "PRISMATIC ABYSS" ->
        BiomeUiPalette(
          accent = Color(0xFF2BE4FF),
          secondaryAccent = Color(0xFF24FF9E),
          pingAccent = Color(0xFF38E8FF),
          panelTint = Color(0xDE050F22),
        )
      else ->
        BiomeUiPalette(
          accent = SonarCyan,
          secondaryAccent = Color(0xFF42C8FF),
          pingAccent = SonarCyan,
          panelTint = Color(0xDE051220),
        )
    }
}
