package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val EchoDarkColorScheme = darkColorScheme(
  primary = EchoColors.SonarCyan,
  onPrimary = EchoColors.PitchBlack,
  primaryContainer = EchoColors.SonarCyanDim,
  onPrimaryContainer = EchoColors.WavefrontBright,
  secondary = EchoColors.ExitGreen,
  onSecondary = EchoColors.PitchBlack,
  tertiary = EchoColors.SuspiciousAmber,
  onTertiary = EchoColors.PitchBlack,
  error = EchoColors.AlertCrimson,
  onError = EchoColors.TextPrimary,
  background = EchoColors.PitchBlack,
  onBackground = EchoColors.TextPrimary,
  surface = EchoColors.DeepAbyss,
  onSurface = EchoColors.TextPrimary,
  surfaceVariant = EchoColors.PanelSurface,
  onSurfaceVariant = EchoColors.TextMuted,
  outline = EchoColors.BorderSubtle,
)

@Composable
fun EchoTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = EchoDarkColorScheme,
    typography = EchoTypography,
    content = content,
  )
}
