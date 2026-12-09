package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.game.Vec2
import com.example.ui.theme.EchoColors
import kotlin.math.hypot

/**
 * Free-floating dynamic virtual joystick covering the left touch zone.
 * Touching anywhere in the zone anchors the joystick ring right under your thumb
 * so movement feels effortless, responsive, and multi-touch safe.
 */
@Composable
fun VirtualJoystick(
  onDirectionChanged: (Vec2) -> Unit,
  modifier: Modifier = Modifier,
  accentColor: androidx.compose.ui.graphics.Color = EchoColors.SonarCyan,
  deadzone: Float = 0.08f,
) {
  val latestCallback by rememberUpdatedState(onDirectionChanged)
  val density = LocalDensity.current
  val maxRadiusPx = with(density) { 56.dp.toPx() }

  var originPx by remember { mutableStateOf<Offset?>(null) }
  var knobNormalized by remember { mutableStateOf(Vec2.Zero) }
  var activePointerId by remember { mutableStateOf<PointerId?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      activePointerId = null
      originPx = null
      knobNormalized = Vec2.Zero
      latestCallback(Vec2.Zero)
    }
  }

  Box(
    modifier =
      modifier
        .testTag("virtual_joystick")
        .semantics { contentDescription = "Free-floating movement joystick" }
        .pointerInput(deadzone, maxRadiusPx) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              val currentId = activePointerId

              if (currentId == null) {
                val pressed = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                if (pressed != null) {
                  activePointerId = pressed.id
                  originPx = pressed.position
                  knobNormalized = Vec2.Zero
                  pressed.consume()
                }
              } else {
                val tracked = event.changes.firstOrNull { it.id == currentId }
                if (tracked == null || !tracked.pressed) {
                  tracked?.consume()
                  activePointerId = null
                  originPx = null
                  knobNormalized = Vec2.Zero
                  latestCallback(Vec2.Zero)
                } else {
                  tracked.consume()
                  val anchor = originPx ?: tracked.position
                  val mapped = mapOffsetToVector(tracked.position - anchor, maxRadiusPx, deadzone)
                  knobNormalized = mapped
                  latestCallback(mapped)
                }
              }
            }
          }
        }
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val anchor = originPx
      if (anchor != null) {
        val outerRadius = 56.dp.toPx()
        // Outer radial biome-tinted aura
        drawCircle(
          brush =
            androidx.compose.ui.graphics.Brush.radialGradient(
              colors =
                listOf(
                  accentColor.copy(alpha = 0.24f),
                  EchoColors.DeepAbyss.copy(alpha = 0.60f),
                ),
              center = anchor,
              radius = outerRadius,
            ),
          radius = outerRadius,
          center = anchor,
        )
        drawCircle(
          color = accentColor.copy(alpha = 0.88f),
          radius = outerRadius,
          center = anchor,
          style = Stroke(width = 2.dp.toPx()),
        )
        drawCircle(
          color = EchoColors.WavefrontBright.copy(alpha = 0.28f),
          radius = outerRadius * 0.78f,
          center = anchor,
          style = Stroke(width = 1.dp.toPx()),
        )
        drawDirectionalChevrons(anchor, outerRadius * 0.86f, accentColor.copy(alpha = 0.78f))

        val knobCenter =
          Offset(
            x = anchor.x + knobNormalized.x * maxRadiusPx,
            y = anchor.y + knobNormalized.y * maxRadiusPx,
          )
        drawLine(
          color = accentColor.copy(alpha = 0.48f),
          start = anchor,
          end = knobCenter,
          strokeWidth = 2.dp.toPx(),
        )
        drawCircle(
          brush =
            androidx.compose.ui.graphics.Brush.radialGradient(
              colors =
                listOf(
                  EchoColors.WavefrontBright.copy(alpha = 0.58f),
                  accentColor.copy(alpha = 0.18f),
                ),
              center = knobCenter,
              radius = 24.dp.toPx(),
            ),
          radius = 24.dp.toPx(),
          center = knobCenter,
        )
        drawCircle(
          color = EchoColors.WavefrontBright,
          radius = 18.dp.toPx(),
          center = knobCenter,
          style = Stroke(width = 2.2.dp.toPx()),
        )
        drawCircle(
          color = accentColor,
          radius = 5.5.dp.toPx(),
          center = knobCenter,
        )
      } else {
        // Sleek idle tactical pad in bottom-left corner with 4 directional chevrons
        val restCenter = Offset(82.dp.toPx(), size.height - 82.dp.toPx())
        val restRadius = 44.dp.toPx()
        drawCircle(
          brush =
            androidx.compose.ui.graphics.Brush.radialGradient(
              colors =
                listOf(
                  accentColor.copy(alpha = 0.16f),
                  EchoColors.HudGlassFill,
                ),
              center = restCenter,
              radius = restRadius,
            ),
          radius = restRadius,
          center = restCenter,
        )
        drawCircle(
          color = accentColor.copy(alpha = 0.62f),
          radius = restRadius,
          center = restCenter,
          style = Stroke(width = 1.6.dp.toPx()),
        )
        drawDirectionalChevrons(restCenter, restRadius * 0.80f, accentColor.copy(alpha = 0.66f))
        drawCircle(
          color = accentColor.copy(alpha = 0.24f),
          radius = 16.dp.toPx(),
          center = restCenter,
        )
        drawCircle(
          color = EchoColors.WavefrontBright.copy(alpha = 0.68f),
          radius = 16.dp.toPx(),
          center = restCenter,
          style = Stroke(width = 1.6.dp.toPx()),
        )
      }
    }
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDirectionalChevrons(
  center: Offset,
  ringDist: Float,
  color: androidx.compose.ui.graphics.Color,
) {
  val tip = 4.5.dp.toPx()
  val halfW = 3.5.dp.toPx()
  val dirs = arrayOf(
    Offset(0f, -1f),
    Offset(0f, 1f),
    Offset(-1f, 0f),
    Offset(1f, 0f),
  )
  for (d in dirs) {
    val px = -d.y
    val py = d.x
    val base = Offset(center.x + d.x * (ringDist - tip), center.y + d.y * (ringDist - tip))
    val path =
      androidx.compose.ui.graphics.Path().apply {
        moveTo(center.x + d.x * ringDist, center.y + d.y * ringDist)
        lineTo(base.x + px * halfW, base.y + py * halfW)
        lineTo(base.x - px * halfW, base.y - py * halfW)
        close()
      }
    drawPath(path, color = color)
  }
}

private fun mapOffsetToVector(delta: Offset, maxRadius: Float, deadzone: Float): Vec2 {
  if (maxRadius <= 1f) return Vec2.Zero
  val len = hypot(delta.x, delta.y)
  val rawMag = len / maxRadius
  if (rawMag < deadzone || len < 1e-4f) return Vec2.Zero
  val clampedMag = rawMag.coerceAtMost(1f)
  val remapped = ((clampedMag - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
  return Vec2((delta.x / len) * remapped, (delta.y / len) * remapped)
}
