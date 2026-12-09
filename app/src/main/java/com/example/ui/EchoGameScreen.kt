package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.game.EchoUiState
import com.example.game.EchoViewModel
import com.example.game.GameStatus
import com.example.game.Vec2
import com.example.ui.components.EchoViewport3D
import com.example.ui.components.VirtualJoystick
import com.example.ui.theme.BiomeUiPalette
import com.example.ui.theme.EchoColors

private data class ThemeShowcaseItem(
  val levelIndex: Int,
  val title: String,
  val tag: String,
  val accent: Color,
  @DrawableRes val previewRes: Int,
)

private val ShowcaseThemes =
  listOf(
    ThemeShowcaseItem(
      levelIndex = 0,
      title = "CYBER CISTERN",
      tag = "S01 • ELECTRIC CYAN",
      accent = Color(0xFF00F2FF),
      previewRes = R.drawable.screenshot_sonar_ping_1796828513235,
    ),
    ThemeShowcaseItem(
      levelIndex = 1,
      title = "BIO-SANCTUM",
      tag = "S02 • NEON EMERALD",
      accent = Color(0xFF20FF7E),
      previewRes = R.drawable.screenshot_bio_portal_1796828515810,
    ),
    ThemeShowcaseItem(
      levelIndex = 2,
      title = "SYNTH VAULT",
      tag = "S03 • LASER MAGENTA",
      accent = Color(0xFFFF2EE6),
      previewRes = R.drawable.screenshot_water_splash_1796828516393,
    ),
    ThemeShowcaseItem(
      levelIndex = 3,
      title = "SOLAR FOUNDRY",
      tag = "S04 • MOLTEN AMBER",
      accent = Color(0xFFFF9E1B),
      previewRes = R.drawable.screenshot_solar_gauntlet_1796828517935,
    ),
  )

@Composable
fun EchoGameScreen(
  viewModel: EchoViewModel = viewModel(),
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val biomeTheme = EchoColors.forBiome(state.biomeName)

  BackHandler(enabled = state.status == GameStatus.PLAYING) {
    viewModel.pauseGame()
  }

  BackHandler(enabled = state.status == GameStatus.PAUSED) {
    viewModel.resumeGame()
  }

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().background(EchoColors.PitchBlack),
  ) {
    val isLandscape = maxWidth >= maxHeight
    val isCompact = maxWidth < 520.dp

    // Full-screen edge-to-edge 3D OpenGL viewport
    EchoViewport3D(
      stateProvider = { viewModel.renderSnapshot },
      modifier = Modifier.fillMaxSize(),
    )

    // Crimson edge alert vignette when splashing or caught in sentinel spotlight
    if (state.status == GameStatus.PLAYING && state.splashWarningActive) {
      SplashAlertVignette(modifier = Modifier.fillMaxSize())
    }

    if (state.status == GameStatus.PLAYING) {
      // Dynamic isometric joystick on left 52% of screen
      VirtualJoystick(
        onDirectionChanged = { dir ->
          val mapped =
            if (isLandscape) {
              Vec2(dir.x * 0.8f - dir.y * 0.6f, dir.x * 0.6f + dir.y * 0.8f)
            } else {
              Vec2(dir.x * 0.86f - dir.y * 0.51f, dir.x * 0.51f + dir.y * 0.86f)
            }
          viewModel.onJoystickMoved(mapped)
        },
        accentColor = biomeTheme.accent,
        modifier =
          Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth(0.52f)
            .fillMaxHeight(),
      )

      // Top-Left Tactical Status Pill themed to active biome
      TacticalStatusPill(
        state = state,
        biomeTheme = biomeTheme,
        modifier =
          Modifier
            .align(Alignment.TopStart)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 12.dp, start = 16.dp),
      )

      // Contextual Bottom-Center Micro Alert
      val contextAlert: Pair<String, Color>? =
        when {
          state.detectionMeter > 0.15f -> "IN SENTINEL SPOTLIGHT!" to EchoColors.AlertCrimson
          state.portalHintActive -> "COLLECT ${state.shardsTotal} SHARDS TO UNLOCK EXIT" to EchoColors.SuspiciousAmber
          state.isInWater && !state.isSneaking -> "WATER PUDDLE — TAP SNEAK" to EchoColors.SuspiciousAmber
          else -> null
        }
      if (contextAlert != null) {
        Text(
          text = contextAlert.first,
          style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
          color = contextAlert.second,
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .windowInsetsPadding(WindowInsets.safeDrawing)
              .padding(bottom = 22.dp)
              .background(biomeTheme.panelTint, RoundedCornerShape(999.dp))
              .border(1.2.dp, contextAlert.second.copy(alpha = 0.78f), RoundedCornerShape(999.dp))
              .padding(horizontal = 14.dp, vertical = 6.dp),
        )
      }

      // Top-Right Sleek Glass Utility Circles with micro-labels (matching screenshots)
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
          Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = 12.dp, end = 16.dp),
      ) {
        val muteTint = if (state.isMuted) EchoColors.TextMuted else biomeTheme.accent
        val muteRim = if (state.isMuted) EchoColors.BorderSubtle else biomeTheme.accent.copy(alpha = 0.78f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          IconButton(
            onClick = viewModel::toggleMute,
            modifier =
              Modifier
                .size(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("mute_button")
                .clip(CircleShape)
                .background(
                  Brush.radialGradient(
                    colors =
                      listOf(
                        if (state.isMuted) biomeTheme.panelTint else biomeTheme.accent.copy(alpha = 0.24f),
                        EchoColors.HudGlassDeep,
                      ),
                  ),
                  CircleShape,
                )
                .border(1.5.dp, muteRim, CircleShape),
          ) {
            Icon(
              imageVector =
                if (state.isMuted) Icons.AutoMirrored.Filled.VolumeOff
                else Icons.AutoMirrored.Filled.VolumeUp,
              contentDescription = stringResource(R.string.cd_mute_audio),
              tint = muteTint,
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = if (state.isMuted) "Muted" else "Audio",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = EchoColors.TextPrimary.copy(alpha = 0.78f),
          )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          IconButton(
            onClick = viewModel::pauseGame,
            modifier =
              Modifier
                .size(48.dp)
                .minimumInteractiveComponentSize()
                .testTag("pause_button")
                .clip(CircleShape)
                .background(
                  Brush.radialGradient(
                    colors = listOf(biomeTheme.accent.copy(alpha = 0.24f), EchoColors.HudGlassDeep),
                  ),
                  CircleShape,
                )
                .border(1.5.dp, biomeTheme.accent.copy(alpha = 0.78f), CircleShape),
          ) {
            Icon(
              imageVector = Icons.Default.Pause,
              contentDescription = stringResource(R.string.cd_pause_button),
              tint = EchoColors.TextPrimary,
            )
          }
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "Pause",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = EchoColors.TextPrimary.copy(alpha = 0.78f),
          )
        }
      }

      // Bottom-Right Circular Glass SNEAK & PING Action Controls
      val pingSize = if (isCompact) 84.dp else 92.dp
      Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
          Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(end = 18.dp, bottom = 18.dp),
      ) {
        SneakToggleButton(
          isSneaking = state.isSneaking,
          isInWater = state.isInWater,
          defaultAccent = biomeTheme.secondaryAccent,
          onClick = viewModel::toggleSneak,
        )

        PingButton(
          cooldownFraction = state.pingCooldownFraction,
          accentColor = biomeTheme.pingAccent,
          onClick = viewModel::emitPing,
          modifier = Modifier.size(pingSize),
        )
      }
    }

    when (state.status) {
      GameStatus.START ->
        StartOnboardingScreen(
          selectedLevelIndex = state.levelIndex,
          biomeTheme = biomeTheme,
          onSelectTheme = viewModel::selectLevel,
          onStart = viewModel::startGame,
        )
      GameStatus.PAUSED ->
        PauseOverlay(
          levelIndex = state.levelIndex,
          levelCount = state.levelCount,
          levelName = state.levelCodeName,
          biomeName = state.biomeName,
          biomeTheme = biomeTheme,
          onSelectSector = viewModel::selectLevel,
          onResume = viewModel::resumeGame,
          onRestart = viewModel::restartCurrentLevel,
        )
      GameStatus.WON ->
        EndOverlay(
          isWin = true,
          state = state,
          biomeTheme = biomeTheme,
          onPrimaryAction = viewModel::advanceToNextLevel,
          onSecondaryAction = viewModel::restartCurrentLevel,
        )
      GameStatus.LOST ->
        EndOverlay(
          isWin = false,
          state = state,
          biomeTheme = biomeTheme,
          onPrimaryAction = viewModel::restartCurrentLevel,
          onSecondaryAction = null,
        )
      GameStatus.PLAYING -> Unit
    }
  }
}

@Composable
private fun TacticalStatusPill(
  state: EchoUiState,
  biomeTheme: BiomeUiPalette,
  modifier: Modifier = Modifier,
) {
  val rimColor =
    when {
      state.detectionMeter > 0.15f -> EchoColors.AlertCrimson
      state.isExitUnlocked -> EchoColors.ExitGreen
      else -> biomeTheme.accent.copy(alpha = 0.72f)
    }

  Surface(
    color = Color.Transparent,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.2.dp, rimColor),
    modifier =
      modifier
        .testTag("tactical_status_pill")
        .clip(RoundedCornerShape(14.dp))
        .background(
          Brush.horizontalGradient(
            colors = listOf(EchoColors.PitchBlack.copy(alpha = 0.84f), biomeTheme.panelTint),
          ),
        ),
  ) {
    Column(
      verticalArrangement = Arrangement.spacedBy(5.dp),
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "S${(state.levelIndex + 1).toString().padStart(2, '0')}/${state.levelCount} • ${state.biomeName}",
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
          color = biomeTheme.accent,
        )

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          for (i in 0 until state.shardsTotal) {
            val collected = i < state.shardsCollected
            Canvas(modifier = Modifier.size(12.dp)) {
              val cx = size.width * 0.5f
              val cy = size.height * 0.5f
              val r = size.minDimension * 0.44f
              val diamond =
                Path().apply {
                  moveTo(cx, cy - r)
                  lineTo(cx + r, cy)
                  lineTo(cx, cy + r)
                  lineTo(cx - r, cy)
                  close()
                }
              if (collected) {
                drawPath(
                  diamond,
                  color = if (state.isExitUnlocked) EchoColors.ExitGreen else biomeTheme.secondaryAccent,
                )
              } else {
                drawPath(diamond, color = biomeTheme.accent.copy(alpha = 0.35f), style = Stroke(width = 1.5.dp.toPx()))
              }
            }
          }
          if (state.isExitUnlocked) {
            Text(
              text = "EXIT OPEN",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
              color = EchoColors.ExitGreen,
            )
          }
        }
      }

      val barLevel = maxOf(state.noiseLevel, state.detectionMeter)
      val barColor =
        when {
          state.detectionMeter > 0.15f -> EchoColors.AlertCrimson
          state.noiseLevel > 0.70f -> EchoColors.SuspiciousAmber
          state.isSneaking -> EchoColors.ExitGreen
          else -> biomeTheme.accent
        }
      val statusWord =
        when {
          state.detectionMeter > 0.15f -> "ALERT"
          state.isSneaking -> "SILENT"
          state.noiseLevel > 0.70f -> "LOUD"
          else -> "STEALTH"
        }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = statusWord,
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp),
          color = barColor,
        )
        Box(
          modifier =
            Modifier
              .size(width = 88.dp, height = 5.dp)
              .clip(RoundedCornerShape(999.dp))
              .background(EchoColors.PitchBlack.copy(alpha = 0.75f)),
        ) {
          Box(
            modifier =
              Modifier
                .fillMaxHeight()
                .fillMaxWidth(barLevel.coerceIn(0.08f, 1f))
                .background(barColor, RoundedCornerShape(999.dp)),
          )
        }
      }
    }
  }
}

@Composable
private fun StartOnboardingScreen(
  selectedLevelIndex: Int,
  biomeTheme: BiomeUiPalette,
  onSelectTheme: (Int) -> Unit,
  onStart: () -> Unit,
) {
  val activeThemeIndex = selectedLevelIndex.mod(4)

  BoxWithConstraints(
    modifier =
      Modifier
        .fillMaxSize()
        .background(
          Brush.horizontalGradient(
            colors =
              listOf(
                EchoColors.PitchBlack.copy(alpha = 0.82f),
                biomeTheme.panelTint.copy(alpha = 0.56f),
                EchoColors.PitchBlack.copy(alpha = 0.82f),
              ),
          ),
        )
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(horizontal = 20.dp, vertical = 12.dp),
  ) {
    val useTwoColumn = maxWidth >= 540.dp

    if (useTwoColumn) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize().widthIn(max = 940.dp).align(Alignment.Center),
      ) {
        // Left Hero Column: Cover Artwork Card + ECHO Title + Enter Corridors CTA
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(0.44f),
        ) {
          Surface(
            color = EchoColors.PitchBlack,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.6.dp, biomeTheme.accent.copy(alpha = 0.78f)),
            modifier = Modifier.fillMaxWidth().height(174.dp),
          ) {
            Box(modifier = Modifier.fillMaxSize()) {
              Image(
                painter = painterResource(id = R.drawable.echo_cover_image_1796827980733),
                contentDescription = stringResource(R.string.title_echo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
              Box(
                modifier =
                  Modifier
                    .fillMaxSize()
                    .background(
                      Brush.verticalGradient(
                        colors = listOf(Color.Transparent, EchoColors.PitchBlack.copy(alpha = 0.88f)),
                      ),
                    ),
              )
              Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(14.dp),
              ) {
                Text(
                  text = stringResource(R.string.title_echo),
                  style = MaterialTheme.typography.displayLarge.copy(fontSize = 36.sp, letterSpacing = 8.sp),
                  color = biomeTheme.accent,
                )
                Text(
                  text = stringResource(R.string.subtitle_sonar_stealth),
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                  color = EchoColors.TextPrimary.copy(alpha = 0.90f),
                )
              }
            }
          }

          Button(
            onClick = onStart,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = biomeTheme.accent,
                contentColor = EchoColors.PitchBlack,
              ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("start_button"),
          ) {
            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text(
              text = stringResource(R.string.action_enter_darkness),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
          }
        }

        // Right Column: 2x2 Visual Theme / Sector Launcher + Quick Briefing Strip
        Surface(
          color = biomeTheme.panelTint.copy(alpha = 0.92f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.3.dp, biomeTheme.accent.copy(alpha = 0.65f)),
          modifier = Modifier.weight(0.56f),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "SELECT BIOME THEME",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 1.4.sp),
                color = biomeTheme.accent,
              )
              Text(
                text = "24 STEALTH SECTORS",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = EchoColors.TextMuted,
              )
            }

            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              ThemePreviewCard(
                item = ShowcaseThemes[0],
                selected = activeThemeIndex == 0,
                onClick = { onSelectTheme(0) },
                modifier = Modifier.weight(1f),
              )
              ThemePreviewCard(
                item = ShowcaseThemes[1],
                selected = activeThemeIndex == 1,
                onClick = { onSelectTheme(1) },
                modifier = Modifier.weight(1f),
              )
            }
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              ThemePreviewCard(
                item = ShowcaseThemes[2],
                selected = activeThemeIndex == 2,
                onClick = { onSelectTheme(2) },
                modifier = Modifier.weight(1f),
              )
              ThemePreviewCard(
                item = ShowcaseThemes[3],
                selected = activeThemeIndex == 3,
                onClick = { onSelectTheme(3) },
                modifier = Modifier.weight(1f),
              )
            }

            // Compact 3-chip tactical rules footer
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              BriefingChip("PING TO SCAN", biomeTheme.pingAccent, Modifier.weight(1f))
              BriefingChip("SNEAK IN WATER", EchoColors.SuspiciousAmber, Modifier.weight(1f))
              BriefingChip("3 SHARDS = EXIT", EchoColors.ExitGreen, Modifier.weight(1f))
            }
          }
        }
      }
    } else {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
          Modifier
            .align(Alignment.Center)
            .widthIn(max = 460.dp)
            .verticalScroll(rememberScrollState()),
      ) {
        Surface(
          color = EchoColors.PitchBlack,
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.4.dp, biomeTheme.accent.copy(alpha = 0.72f)),
          modifier = Modifier.fillMaxWidth().height(160.dp),
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            Image(
              painter = painterResource(id = R.drawable.echo_cover_image_1796827980733),
              contentDescription = stringResource(R.string.title_echo),
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            Box(
              modifier =
                Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      colors = listOf(Color.Transparent, EchoColors.PitchBlack.copy(alpha = 0.88f)),
                    ),
                  ),
            )
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
              Text(
                text = stringResource(R.string.title_echo),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = 34.sp, letterSpacing = 8.sp),
                color = biomeTheme.accent,
              )
              Text(
                text = stringResource(R.string.subtitle_sonar_stealth),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = EchoColors.TextPrimary,
              )
            }
          }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          ThemePreviewCard(ShowcaseThemes[0], activeThemeIndex == 0, { onSelectTheme(0) }, Modifier.weight(1f))
          ThemePreviewCard(ShowcaseThemes[2], activeThemeIndex == 2, { onSelectTheme(2) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          ThemePreviewCard(ShowcaseThemes[1], activeThemeIndex == 1, { onSelectTheme(1) }, Modifier.weight(1f))
          ThemePreviewCard(ShowcaseThemes[3], activeThemeIndex == 3, { onSelectTheme(3) }, Modifier.weight(1f))
        }

        Button(
          onClick = onStart,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = biomeTheme.accent,
              contentColor = EchoColors.PitchBlack,
            ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().height(52.dp).testTag("start_button"),
        ) {
          Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text(text = stringResource(R.string.action_enter_darkness), style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
private fun ThemePreviewCard(
  item: ThemeShowcaseItem,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val borderCol = if (selected) item.accent else item.accent.copy(alpha = 0.28f)
  Box(
    modifier =
      modifier
        .height(74.dp)
        .clip(RoundedCornerShape(12.dp))
        .border(if (selected) 2.dp else 1.dp, borderCol, RoundedCornerShape(12.dp))
        .testTag("theme_card_${item.levelIndex}")
        .clickable(onClick = onClick),
  ) {
    Image(
      painter = painterResource(id = item.previewRes),
      contentDescription = item.title,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors =
                listOf(
                  EchoColors.PitchBlack.copy(alpha = if (selected) 0.16f else 0.42f),
                  EchoColors.PitchBlack.copy(alpha = 0.88f),
                ),
            ),
          ),
    )
    Column(
      modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
        color = item.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = item.tag,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
        color = EchoColors.TextPrimary.copy(alpha = 0.80f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun BriefingChip(
  label: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .height(26.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(accent.copy(alpha = 0.12f))
        .border(1.dp, accent.copy(alpha = 0.48f), RoundedCornerShape(8.dp))
        .padding(horizontal = 6.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, letterSpacing = 0.6.sp),
      color = accent,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SplashAlertVignette(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val edgeDepth = (size.minDimension * 0.14f).coerceAtLeast(36.dp.toPx())
    val crimson = EchoColors.AlertCrimson

    drawRect(
      brush = Brush.verticalGradient(listOf(crimson.copy(alpha = 0.56f), Color.Transparent), 0f, edgeDepth),
      size = androidx.compose.ui.geometry.Size(w, edgeDepth),
    )
    drawRect(
      brush = Brush.verticalGradient(listOf(Color.Transparent, crimson.copy(alpha = 0.56f)), h - edgeDepth, h),
      topLeft = Offset(0f, h - edgeDepth),
      size = androidx.compose.ui.geometry.Size(w, edgeDepth),
    )
    drawRect(
      brush = Brush.horizontalGradient(listOf(crimson.copy(alpha = 0.52f), Color.Transparent), 0f, edgeDepth),
      size = androidx.compose.ui.geometry.Size(edgeDepth, h),
    )
    drawRect(
      brush = Brush.horizontalGradient(listOf(Color.Transparent, crimson.copy(alpha = 0.52f)), w - edgeDepth, w),
      topLeft = Offset(w - edgeDepth, 0f),
      size = androidx.compose.ui.geometry.Size(edgeDepth, h),
    )
    drawRect(color = crimson.copy(alpha = 0.78f), style = Stroke(width = 2.5.dp.toPx()))
  }
}

@Composable
private fun SneakToggleButton(
  isSneaking: Boolean,
  isInWater: Boolean,
  defaultAccent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accentColor =
    when {
      isSneaking -> EchoColors.ExitGreen
      isInWater -> EchoColors.SuspiciousAmber
      else -> defaultAccent
    }
  val labelColor =
    when {
      isSneaking -> EchoColors.ExitGreen
      isInWater -> EchoColors.SuspiciousAmber
      else -> EchoColors.TextPrimary
    }
  val cd = stringResource(R.string.cd_sneak_button)

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(76.dp)
        .minimumInteractiveComponentSize()
        .testTag("sneak_button")
        .clip(CircleShape)
        .background(
          Brush.radialGradient(
            colors =
              listOf(
                accentColor.copy(alpha = if (isSneaking || isInWater) 0.36f else 0.18f),
                EchoColors.HudGlassDeep,
              ),
          ),
          CircleShape,
        )
        .border(2.dp, accentColor.copy(alpha = if (isSneaking) 1f else 0.78f), CircleShape)
        .semantics { contentDescription = cd }
        .clickable(role = Role.Button, onClick = onClick),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Canvas(modifier = Modifier.size(22.dp)) {
        val cx = size.width * 0.5f
        drawCircle(
          color = labelColor,
          radius = 3.6.dp.toPx(),
          center = Offset(cx, size.height * 0.28f),
        )
        val shoulders =
          Path().apply {
            moveTo(cx - 7.5.dp.toPx(), size.height * 0.90f)
            quadraticTo(cx - 7.dp.toPx(), size.height * 0.50f, cx, size.height * 0.50f)
            quadraticTo(cx + 7.dp.toPx(), size.height * 0.50f, cx + 7.5.dp.toPx(), size.height * 0.90f)
            close()
          }
        drawPath(shoulders, color = labelColor)
      }
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = stringResource(R.string.action_sneak),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
        color = labelColor,
      )
    }
  }
}

@Composable
private fun PingButton(
  cooldownFraction: Float,
  accentColor: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isReady = cooldownFraction <= 0f
  val pingCd = stringResource(R.string.cd_ping_button)

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .testTag("ping_button")
        .clip(CircleShape)
        .semantics { contentDescription = pingCd }
        .clickable(enabled = isReady, role = Role.Button, onClick = onClick),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val center = Offset(size.width / 2f, size.height / 2f)
      val radius = size.minDimension / 2f - 4.dp.toPx()

      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              if (isReady) {
                listOf(accentColor.copy(alpha = 0.36f), EchoColors.HudGlassDeep)
              } else {
                listOf(EchoColors.DeepAbyss.copy(alpha = 0.72f), EchoColors.HudGlassDeep)
              },
            center = center,
            radius = radius,
          ),
        radius = radius,
        center = center,
      )
      drawCircle(
        color = if (isReady) accentColor else EchoColors.BorderSubtle,
        radius = radius,
        center = center,
        style = Stroke(width = 2.4.dp.toPx()),
      )
      drawCircle(
        color = if (isReady) accentColor.copy(alpha = 0.42f) else EchoColors.BorderSubtle.copy(alpha = 0.5f),
        radius = radius * 0.76f,
        center = center,
        style = Stroke(width = 1.dp.toPx()),
      )

      if (!isReady) {
        drawArc(
          color = accentColor.copy(alpha = 0.90f),
          startAngle = -90f,
          sweepAngle = 360f * (1f - cooldownFraction),
          useCenter = false,
          style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
        )
      }
    }

    val fgTint = if (isReady) accentColor else EchoColors.TextMuted
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Canvas(modifier = Modifier.size(26.dp)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.70f
        drawCircle(color = fgTint, radius = 3.2.dp.toPx(), center = Offset(cx, cy))
        drawOval(
          color = fgTint.copy(alpha = 0.85f),
          topLeft = Offset(cx - 6.5.dp.toPx(), cy - 3.dp.toPx()),
          size = androidx.compose.ui.geometry.Size(13.dp.toPx(), 6.dp.toPx()),
          style = Stroke(width = 1.6.dp.toPx()),
        )
        drawOval(
          color = fgTint.copy(alpha = 0.55f),
          topLeft = Offset(cx - 11.dp.toPx(), cy - 5.2.dp.toPx()),
          size = androidx.compose.ui.geometry.Size(22.dp.toPx(), 10.4.dp.toPx()),
          style = Stroke(width = 1.4.dp.toPx()),
        )
      }
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = stringResource(R.string.action_ping),
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp, letterSpacing = 1.5.sp),
        color = fgTint,
      )
    }
  }
}

@Composable
private fun PauseOverlay(
  levelIndex: Int,
  levelCount: Int,
  levelName: String,
  biomeName: String,
  biomeTheme: BiomeUiPalette,
  onSelectSector: (Int) -> Unit,
  onResume: () -> Unit,
  onRestart: () -> Unit,
) {
  ModalCardOverlay(accentColor = biomeTheme.accent) {
    Text(
      text = stringResource(R.string.status_paused),
      style = MaterialTheme.typography.headlineMedium,
      color = biomeTheme.accent,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = "$biomeName // $levelName",
      style = MaterialTheme.typography.labelSmall,
      color = EchoColors.TextMuted,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(14.dp))

    // Quick biome theme / sector switcher in Pause menu
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      ShowcaseThemes.forEach { themeItem ->
        val selected = levelIndex.mod(4) == themeItem.levelIndex
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier
              .weight(1f)
              .height(34.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(if (selected) themeItem.accent.copy(alpha = 0.24f) else EchoColors.PitchBlack.copy(alpha = 0.55f))
              .border(1.2.dp, if (selected) themeItem.accent else themeItem.accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
              .clickable { onSelectSector(themeItem.levelIndex) },
        ) {
          Text(
            text = themeItem.title.substringBefore(" "),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (selected) themeItem.accent else EchoColors.TextMuted,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))
    Button(
      onClick = onResume,
      colors = ButtonDefaults.buttonColors(containerColor = biomeTheme.accent, contentColor = EchoColors.PitchBlack),
      shape = RoundedCornerShape(8.dp),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("resume_button"),
    ) {
      Text(text = stringResource(R.string.action_resume), style = MaterialTheme.typography.labelLarge)
    }
    Spacer(modifier = Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
      OutlinedButton(
        onClick = onRestart,
        border = BorderStroke(1.dp, biomeTheme.accent),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.weight(1f).height(48.dp).testTag("pause_restart_button"),
      ) {
        Text(
          text = stringResource(R.string.action_restart),
          style = MaterialTheme.typography.labelSmall,
          color = biomeTheme.accent,
        )
      }
      OutlinedButton(
        onClick = { onSelectSector((levelIndex + 1) % levelCount) },
        border = BorderStroke(1.dp, biomeTheme.secondaryAccent),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.weight(1f).height(48.dp),
      ) {
        Text(
          text = stringResource(R.string.action_next_sector),
          style = MaterialTheme.typography.labelSmall,
          color = biomeTheme.secondaryAccent,
        )
      }
    }
  }
}

@Composable
private fun EndOverlay(
  isWin: Boolean,
  state: EchoUiState,
  biomeTheme: BiomeUiPalette,
  onPrimaryAction: () -> Unit,
  onSecondaryAction: (() -> Unit)?,
) {
  val accent = if (isWin) EchoColors.ExitGreen else EchoColors.AlertCrimson
  val isFinalLevel = state.levelIndex >= state.levelCount - 1

  ModalCardOverlay(accentColor = accent) {
    Text(
      text = stringResource(if (isWin) R.string.status_won else R.string.status_lost),
      style = MaterialTheme.typography.headlineMedium,
      color = accent,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = "${state.biomeName} // ${state.levelCodeName}",
      style = MaterialTheme.typography.labelSmall,
      color = biomeTheme.accent,
    )
    Spacer(modifier = Modifier.height(14.dp))
    Text(
      text = "SHARDS: ${state.shardsCollected}/${state.shardsTotal}  //  PINGS: ${state.pingsUsed}  //  SPLASHES: ${state.splashesMade}  //  TIME: ${formatSeconds(state.elapsedSeconds)}",
      style = MaterialTheme.typography.bodyMedium,
      color = EchoColors.TextPrimary,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(22.dp))

    val primaryText =
      when {
        !isWin -> stringResource(R.string.action_restart)
        isFinalLevel -> stringResource(R.string.action_replay_all)
        else -> stringResource(R.string.action_next_sector)
      }

    Button(
      onClick = onPrimaryAction,
      colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = EchoColors.PitchBlack),
      shape = RoundedCornerShape(8.dp),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("end_primary_button"),
    ) {
      Text(text = primaryText, style = MaterialTheme.typography.labelLarge)
    }

    if (onSecondaryAction != null) {
      Spacer(modifier = Modifier.height(10.dp))
      OutlinedButton(
        onClick = onSecondaryAction,
        border = BorderStroke(1.dp, EchoColors.BorderSubtle),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("end_secondary_button"),
      ) {
        Text(
          text = stringResource(R.string.action_restart),
          style = MaterialTheme.typography.labelLarge,
          color = EchoColors.TextPrimary,
        )
      }
    }
  }
}

@Composable
private fun ModalCardOverlay(
  accentColor: Color,
  content: @Composable () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier
        .fillMaxSize()
        .background(EchoColors.PitchBlack.copy(alpha = 0.78f))
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(20.dp),
  ) {
    Surface(
      color = Color.Transparent,
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.82f)),
      modifier =
        Modifier
          .fillMaxWidth()
          .widthIn(max = 460.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(
            Brush.verticalGradient(
              colors =
                listOf(
                  accentColor.copy(alpha = 0.16f),
                  EchoColors.HudGlassDeep,
                  EchoColors.PanelSurface,
                ),
            ),
          ),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
      ) {
        content()
      }
    }
  }
}

private fun formatSeconds(seconds: Int): String {
  val total = seconds.coerceAtLeast(0)
  val mins = total / 60
  val secs = total % 60
  return "%02d:%02d".format(mins, secs)
}
