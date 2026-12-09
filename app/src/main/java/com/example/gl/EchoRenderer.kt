package com.example.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.EnemyAlertState
import com.example.game.EnemySnapshot
import com.example.game.RenderSnapshot
import com.example.game.WaveKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * High-performance 2-pass OpenGL ES 3.0 renderer for Echo:
 * - Static batched level geometry (3 draw calls for the entire maze, water puddles, walls & torches)
 * - Cached uniform locations + zero per-frame array allocations for locked 60fps
 * - 256x256 5-tap PCF depth shadow map + warm amber torches + neon cyan/emerald/crimson accents
 * - 3D splash water droplets + animated articulated characters with smooth frame interpolation
 */
class EchoRenderer(
  private val stateProvider: () -> RenderSnapshot,
) : GLSurfaceView.Renderer {

  private lateinit var shadowShader: ShaderProgram
  private lateinit var mainShader: ShaderProgram
  private lateinit var unlitShader: ShaderProgram

  private lateinit var cubeMesh: GlMesh
  private lateinit var sphereMesh: GlMesh
  private lateinit var limbMesh: GlMesh
  private lateinit var crystalMesh: GlMesh
  private lateinit var ringMesh: GlMesh
  private lateinit var visionConeMesh: GlMesh

  private var levelBatches: LevelBatchMeshes? = null
  private var builtLevelIndex = -1

  // Cached uniform locations
  private var uShadowLightMvp = -1
  private var uMainModel = -1
  private var uMainNormalMat = -1
  private var uMainVp = -1
  private var uMainLightSpace = -1
  private var uMainShadowMap = -1
  private var uMainShadowTexel = -1
  private var uMainColorTint = -1
  private var uMainEmissive = -1
  private var uMainTime = -1
  private var uMainCameraPos = -1
  private var uMainLightDir = -1
  private var uMainLightColor = -1
  private var uMainFogColor = -1
  private var uMainTorchColor = -1
  private var uMainPlayerPos = -1
  private var uMainExitPos = -1
  private var uMainWaves = -1
  private var uMainWaveMeta = -1
  private var uMainEnemySpots = -1
  private var uMainTorches = -1
  private var uUnlitMvp = -1
  private var uUnlitColor = -1

  private var shadowFbo = 0
  private var shadowDepthTex = 0

  private var screenWidth = 1
  private var screenHeight = 1
  private var elapsedTime = 0f
  private var lastFrameNanos = System.nanoTime()

  private var camTargetX = 1.5f
  private var camTargetZ = 1.5f
  private var renderPlayerX = 1.5f
  private var renderPlayerZ = 1.5f
  private var playerWalkPhase = 0f
  private var enemyWalkPhase = 0f

  // Pre-allocated matrices & uniform buffers (zero runtime allocations in onDrawFrame)
  private val identityMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
  private val identityNormalMat = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
  private val projMatrix = FloatArray(16)
  private val viewMatrix = FloatArray(16)
  private val vpMatrix = FloatArray(16)
  private val lightProjMatrix = FloatArray(16)
  private val lightViewMatrix = FloatArray(16)
  private val lightSpaceMatrix = FloatArray(16)
  private val lightMvpMatrix = FloatArray(16)
  private val modelMatrix = FloatArray(16)
  private val invMatrix = FloatArray(16)
  private val mvpMatrix = FloatArray(16)
  private val normalMat3 = FloatArray(9)

  private val wavesBuf = FloatArray(16)
  private val waveMetaBuf = FloatArray(16)
  private val enemySpotBuf = FloatArray(16)
  private val torchesBuf = FloatArray(16)

  private val lightDir = floatArrayOf(0.45f, 0.84f, 0.30f)

  override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
    GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    GLES30.glEnable(GLES30.GL_CULL_FACE)
    GLES30.glClearColor(0.035f, 0.068f, 0.125f, 1f)

    shadowShader = ShaderProgram(ShaderProgram.SHADOW_VERTEX_SHADER, ShaderProgram.SHADOW_FRAGMENT_SHADER)
    mainShader = ShaderProgram(ShaderProgram.MAIN_VERTEX_SHADER, ShaderProgram.MAIN_FRAGMENT_SHADER)
    unlitShader = ShaderProgram(ShaderProgram.UNLIT_VERTEX_SHADER, ShaderProgram.UNLIT_FRAGMENT_SHADER)

    cacheUniformLocations()

    cubeMesh = MeshFactory.createUnitCube(1f, 1f, 1f, 0f)
    sphereMesh = MeshFactory.createUnitSphere(latSegments = 8, lonSegments = 12)
    limbMesh = MeshFactory.createTaperedLimb(topScale = 1.06f, bottomScale = 0.70f)
    crystalMesh = MeshFactory.createOctahedron(0.24f, 1f, 0.50f, 2f)
    ringMesh = MeshFactory.createRing()
    visionConeMesh = MeshFactory.createVisionCone(halfAngleRad = 0.68f, length = 4.65f)

    builtLevelIndex = -1
    levelBatches = null

    initShadowFramebuffer()
    lastFrameNanos = System.nanoTime()
  }

  override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
    screenWidth = width.coerceAtLeast(1)
    screenHeight = height.coerceAtLeast(1)
    val aspect = screenWidth.toFloat() / screenHeight.toFloat()
    val fov = if (aspect < 1f) 46f else 44f
    Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.4f, 60f)
  }

  override fun onDrawFrame(gl: GL10?) {
    val now = System.nanoTime()
    val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
    lastFrameNanos = now
    elapsedTime += dt

    val state = stateProvider()
    if (state.cells.isEmpty()) return

    if (state.levelIndex != builtLevelIndex || levelBatches == null) {
      levelBatches?.dispose()
      levelBatches = MeshFactory.buildLevelBatches(state)
      builtLevelIndex = state.levelIndex
      renderPlayerX = state.playerPos.x
      renderPlayerZ = state.playerPos.y
      camTargetX = renderPlayerX
      camTargetZ = renderPlayerZ
    }
    val batches = levelBatches ?: return

    val pDx = state.playerPos.x - renderPlayerX
    val pDz = state.playerPos.y - renderPlayerZ
    if (pDx * pDx + pDz * pDz > 3.24f) {
      renderPlayerX = state.playerPos.x
      renderPlayerZ = state.playerPos.y
    } else {
      val playerFollow = 1f - exp(-dt * 26f)
      renderPlayerX += pDx * playerFollow
      renderPlayerZ += pDz * playerFollow
    }

    val targetX: Float
    val targetZ: Float
    if (state.isStartScreen) {
      targetX = state.levelCols * 0.5f + kotlin.math.cos(elapsedTime * 0.35f) * 2.2f
      targetZ = state.levelRows * 0.5f + sin(elapsedTime * 0.28f) * 1.4f
    } else {
      targetX = renderPlayerX
      targetZ = renderPlayerZ
    }

    val followSpeed = 1f - exp(-dt * 14f)
    camTargetX += (targetX - camTargetX) * followSpeed
    camTargetZ += (targetZ - camTargetZ) * followSpeed

    if (state.playerSpeedFraction > 0.05f) {
      playerWalkPhase += dt * (5.0f + state.playerSpeedFraction * 7.5f)
    }
    enemyWalkPhase += dt * 7.5f

    updateLightMatrices()

    // --- PASS 1: SHADOW DEPTH MAP ---
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
    GLES30.glViewport(0, 0, SHADOW_MAP_SIZE, SHADOW_MAP_SIZE)
    GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
    GLES30.glCullFace(GLES30.GL_FRONT)
    renderShadowPass(state, batches)
    GLES30.glCullFace(GLES30.GL_BACK)

    // --- PASS 2: MAIN 3D LIT & SHADOWED SCENE ---
    val fog = state.palette.fogColor
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    GLES30.glViewport(0, 0, screenWidth, screenHeight)
    GLES30.glClearColor(fog.r, fog.g, fog.b, 1f)
    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
    renderMainPass(state, batches)
  }

  private fun updateLightMatrices() {
    Matrix.orthoM(lightProjMatrix, 0, -11f, 11f, -11f, 11f, 1f, 34f)
    val lx = camTargetX + lightDir[0] * 15f
    val ly = lightDir[1] * 15f
    val lz = camTargetZ + lightDir[2] * 15f
    Matrix.setLookAtM(lightViewMatrix, 0, lx, ly, lz, camTargetX, 0f, camTargetZ, 0f, 1f, 0f)
    Matrix.multiplyMM(lightSpaceMatrix, 0, lightProjMatrix, 0, lightViewMatrix, 0)
  }

  private fun renderShadowPass(state: RenderSnapshot, batches: LevelBatchMeshes) {
    shadowShader.use()

    // 1 single draw call for ALL level walls, pillars & exit archway!
    GLES30.glUniformMatrix4fv(uShadowLightMvp, 1, false, lightSpaceMatrix, 0)
    batches.wallsAndPropsMesh.draw()

    // Player articulated stealth operative casts animated 3D shadow
    val playerBob = if (state.playerSpeedFraction > 0.05f) abs(sin(playerWalkPhase)) * 0.045f else 0f
    val crouchY = if (state.isSneaking) 0.78f else 1f
    val leanDeg = if (state.isSneaking) 16f else 4f
    drawCharacterShadow(
      wx = renderPlayerX,
      wz = renderPlayerZ,
      facingRad = state.playerFacingRad,
      walkPhase = playerWalkPhase,
      moving = state.playerSpeedFraction > 0.05f,
      scaleY = crouchY,
      leanDeg = leanDeg,
      bob = playerBob,
    )

    // Floating sentinel orbs cast crisp hovering shadows
    for (enemy in state.enemies) {
      if (abs(enemy.position.x - camTargetX) > 12f || abs(enemy.position.y - camTargetZ) > 12f) continue
      val hoverY = 0.86f + sin(elapsedTime * 3.2f + enemy.id * 1.3f) * 0.07f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, enemy.position.x, hoverY, enemy.position.y)
      Matrix.scaleM(modelMatrix, 0, 0.66f, 0.66f, 0.66f)
      Matrix.multiplyMM(lightMvpMatrix, 0, lightSpaceMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(uShadowLightMvp, 1, false, lightMvpMatrix, 0)
      sphereMesh.draw()
    }
  }

  private fun renderMainPass(state: RenderSnapshot, batches: LevelBatchMeshes) {
    val isLandscape = screenWidth >= screenHeight
    val camX = camTargetX - (if (isLandscape) 2.95f else 2.25f)
    val camY = if (isLandscape) 4.95f else 5.45f
    val camZ = camTargetZ + (if (isLandscape) 3.95f else 3.65f)
    Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, camTargetX, 0.45f, camTargetZ, 0f, 1f, 0f)
    Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

    mainShader.use()

    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
    GLES30.glUniform1i(uMainShadowMap, 0)
    GLES30.glUniform2f(uMainShadowTexel, 1f / SHADOW_MAP_SIZE, 1f / SHADOW_MAP_SIZE)

    GLES30.glUniformMatrix4fv(uMainVp, 1, false, vpMatrix, 0)
    GLES30.glUniformMatrix4fv(uMainLightSpace, 1, false, lightSpaceMatrix, 0)
    GLES30.glUniform1f(uMainTime, elapsedTime)
    GLES30.glUniform3f(uMainCameraPos, camX, camY, camZ)
    GLES30.glUniform3f(uMainLightDir, lightDir[0], lightDir[1], lightDir[2])
    val neon = state.palette.neonTrim
    GLES30.glUniform3f(
      uMainLightColor,
      0.58f + neon.r * 0.40f,
      0.60f + neon.g * 0.38f,
      0.66f + neon.b * 0.36f,
    )
    val fog = state.palette.fogColor
    val torch = state.palette.torchGlow
    GLES30.glUniform3f(uMainFogColor, fog.r, fog.g, fog.b)
    GLES30.glUniform3f(uMainTorchColor, torch.r, torch.g, torch.b)
    GLES30.glUniform3f(uMainPlayerPos, renderPlayerX, 0f, renderPlayerZ)
    GLES30.glUniform3f(uMainExitPos, state.exitPos.x, 0f, state.exitPos.y)

    uploadDynamicUniforms(state, batches.torchPositions)

    // --- 3 SINGLE DRAW CALLS FOR THE ENTIRE STATIC 3D ENVIRONMENT ---
    GLES30.glUniformMatrix4fv(uMainModel, 1, false, identityMatrix, 0)
    GLES30.glUniformMatrix3fv(uMainNormalMat, 1, false, identityNormalMat, 0)
    GLES30.glUniform3f(uMainColorTint, 1f, 1f, 1f)
    GLES30.glUniform3f(uMainEmissive, 0f, 0f, 0f)

    batches.dryFloorMesh.draw()
    batches.waterMesh.draw()
    batches.wallsAndPropsMesh.draw()

    // --- EXIT ROTATING PORTAL CRYSTAL (AZURE WHEN CHARGING, BLAZING EMERALD WHEN UNLOCKED) ---
    val crystalFloatY = 0.92f + sin(elapsedTime * 2.6f) * 0.12f
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, state.exitPos.x, crystalFloatY, state.exitPos.y)
    Matrix.rotateM(modelMatrix, 0, elapsedTime * 60f, 0f, 1f, 0f)
    Matrix.scaleM(modelMatrix, 0, 0.65f, 0.85f, 0.65f)
    uploadModelAndNormal()
    if (state.isExitUnlocked) {
      GLES30.glUniform3f(uMainColorTint, 0.25f, 1.0f, 0.56f)
      GLES30.glUniform3f(uMainEmissive, 0.14f, 0.85f, 0.38f)
    } else {
      GLES30.glUniform3f(uMainColorTint, 0.22f, 0.68f, 1.0f)
      GLES30.glUniform3f(uMainEmissive, 0.08f, 0.28f, 0.55f)
    }
    crystalMesh.draw()

    // --- COLLECTIBLE FLOATING RESONANCE SHARDS ---
    for (shard in state.shards) {
      val sBob = 0.64f + sin(elapsedTime * 3.4f + shard.id * 1.5f) * 0.11f
      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, shard.position.x, sBob, shard.position.y)
      Matrix.rotateM(modelMatrix, 0, elapsedTime * 95f + shard.id * 45f, 0f, 1f, 0f)
      Matrix.scaleM(modelMatrix, 0, 0.44f, 0.58f, 0.44f)
      uploadModelAndNormal()
      GLES30.glUniform3f(uMainColorTint, 0.20f, 0.98f, 1.0f)
      GLES30.glUniform3f(uMainEmissive, 0.36f, 0.86f, 0.98f)
      crystalMesh.draw()
    }

    // --- SLEEK DARK OBSIDIAN STEALTH OPERATIVE WITH CYAN VISOR & CHEST CORE ---
    val playerBob = if (state.playerSpeedFraction > 0.05f) abs(sin(playerWalkPhase)) * 0.045f else 0f
    val crouchY = if (state.isSneaking) 0.78f else 1f
    val leanDeg = if (state.isSneaking) 16f else 4f
    drawStealthOperative(
      wx = renderPlayerX,
      wz = renderPlayerZ,
      facingRad = state.playerFacingRad,
      walkPhase = playerWalkPhase,
      moving = state.playerSpeedFraction > 0.05f,
      scaleY = crouchY,
      leanDeg = leanDeg,
      bob = playerBob,
      isSneaking = state.isSneaking,
    )

    // --- HOVERING 3D SENTINEL SECURITY ORBS ---
    for (enemy in state.enemies) {
      val vr: Float
      val vg: Float
      val vb: Float
      when (enemy.state) {
        EnemyAlertState.ALERTED -> {
          vr = 1.0f; vg = 0.12f; vb = 0.24f
        }
        EnemyAlertState.SUSPICIOUS, EnemyAlertState.SEARCH -> {
          vr = 1.0f; vg = 0.84f; vb = 0.12f
        }
        EnemyAlertState.PATROL -> {
          vr = 1.0f; vg = 0.22f; vb = 0.20f
        }
      }
      drawSentinelOrb(
        id = enemy.id,
        wx = enemy.position.x,
        wz = enemy.position.y,
        facingRad = enemy.facingAngleRad,
        eyeR = vr,
        eyeG = vg,
        eyeB = vb,
      )
    }

    // --- PASS 3: UNLIT EXPANDING RINGS, SPLASH DROPLETS & ? / ! BADGES ---
    renderUnlitOverlays(state)
  }

  private fun renderUnlitOverlays(state: RenderSnapshot) {
    unlitShader.use()

    GLES30.glEnable(GLES30.GL_BLEND)
    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

    // Dual pulsing exit portal halo rings (emerald when unlocked, azure when locked)
    val exitPulse = 0.78f + 0.22f * sin(elapsedTime * 3.2f)
    if (state.isExitUnlocked) {
      drawFloorRing(state.exitPos.x, 0.055f, state.exitPos.y, exitPulse, 0.16f, 1.0f, 0.56f, 0.86f)
      drawFloorRing(state.exitPos.x, 0.058f, state.exitPos.y, exitPulse * 0.68f, 0.40f, 1.0f, 0.70f, 0.65f)
    } else {
      drawFloorRing(state.exitPos.x, 0.055f, state.exitPos.y, exitPulse * 0.85f, 0.22f, 0.62f, 0.98f, 0.55f)
    }

    // Pulsing floor halos beneath uncollected Resonance Shards
    for (shard in state.shards) {
      val sp = 0.40f + 0.09f * sin(elapsedTime * 4.2f + shard.id)
      drawFloorRing(shard.position.x, 0.042f, shard.position.y, sp, 0.18f, 0.96f, 1.0f, 0.78f)
    }

    // Player stealth aura ring (emerald when sneaking, cyan-aqua normally)
    if (!state.isStartScreen) {
      val pr = if (state.isSneaking) 0.44f else 0.52f
      if (state.isSneaking) {
        drawFloorRing(renderPlayerX, 0.032f, renderPlayerZ, pr, 0.20f, 0.98f, 0.56f, 0.72f)
      } else {
        drawFloorRing(renderPlayerX, 0.032f, renderPlayerZ, pr, 0.05f, 0.94f, 0.96f, 0.62f)
      }
    }

    // Expanding multi-ring 3D sonar & crimson/cyan water splash rings
    for (wave in state.activeWaves) {
      if (wave.currentRadius > wave.maxRadius) continue
      val alpha = (1f - wave.currentRadius / wave.maxRadius).coerceIn(0f, 1f)
      val r = wave.currentRadius.coerceAtLeast(0.06f)

      when (wave.kind) {
        WaveKind.SONAR -> {
          drawFloorRing(wave.origin.x, 0.042f, wave.origin.y, r, 0.0f, 0.98f, 0.92f, alpha * 0.92f)
          if (r > 0.35f) {
            drawFloorRing(wave.origin.x, 0.040f, wave.origin.y, r * 0.72f, 0.16f, 0.96f, 1.0f, alpha * 0.55f)
          }
          if (r > 0.75f) {
            drawFloorRing(wave.origin.x, 0.038f, wave.origin.y, r * 0.44f, 0.35f, 0.96f, 1.0f, alpha * 0.30f)
          }
        }
        WaveKind.SPLASH -> {
          drawFloorRing(wave.origin.x, 0.046f, wave.origin.y, r, 1.0f, 0.18f, 0.30f, alpha * 0.96f)
          if (r > 0.22f) {
            drawFloorRing(wave.origin.x, 0.044f, wave.origin.y, r * 0.76f, 0.16f, 0.94f, 1.0f, alpha * 0.85f)
          }
        }
        WaveKind.RIPPLE -> {
          drawFloorRing(wave.origin.x, 0.038f, wave.origin.y, r, 0.30f, 0.92f, 1.0f, alpha * 0.68f)
        }
      }
    }

    // 3D Splash water droplets arcing in air
    for (drop in state.droplets) {
      val life = (1f - drop.age / drop.lifetime).coerceIn(0f, 1f)
      val size = if (drop.isBright) 0.09f * life + 0.02f else 0.05f * life + 0.015f
      if (drop.isBright) {
        GLES30.glUniform4f(uUnlitColor, 0.72f, 0.98f, 1.0f, life)
      } else {
        GLES30.glUniform4f(uUnlitColor, 0.25f, 0.82f, 0.96f, life * 0.8f)
      }
      drawUnlitPart(drop.x, drop.y, drop.z, size, size, size)
    }

    // Sentinel volumetric laser spotlight cones + ground rings + floating 3D '?' / '!' icons
    GLES30.glDepthMask(false)
    for (enemy in state.enemies) {
      val isAlert = enemy.state == EnemyAlertState.ALERTED
      val isSuspicious = enemy.state == EnemyAlertState.SUSPICIOUS || enemy.state == EnemyAlertState.SEARCH
      val yawDeg = 90f - Math.toDegrees(enemy.facingAngleRad.toDouble()).toFloat()

      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, enemy.position.x, 0.048f, enemy.position.y)
      Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(uUnlitMvp, 1, false, mvpMatrix, 0)
      when {
        isAlert -> GLES30.glUniform4f(uUnlitColor, 1.0f, 0.14f, 0.24f, 0.36f)
        isSuspicious -> GLES30.glUniform4f(uUnlitColor, 1.0f, 0.78f, 0.14f, 0.30f)
        else -> GLES30.glUniform4f(uUnlitColor, 1.0f, 0.18f, 0.22f, 0.26f)
      }
      visionConeMesh.draw()
    }
    GLES30.glDepthMask(true)

    for (enemy in state.enemies) {
      val isAlert = enemy.state == EnemyAlertState.ALERTED
      val isSuspicious = enemy.state == EnemyAlertState.SUSPICIOUS || enemy.state == EnemyAlertState.SEARCH

      Matrix.setIdentityM(modelMatrix, 0)
      Matrix.translateM(modelMatrix, 0, enemy.position.x, 0.035f, enemy.position.y)
      val er = if (isAlert) 0.64f else 0.52f
      Matrix.scaleM(modelMatrix, 0, er, 1f, er)
      Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
      GLES30.glUniformMatrix4fv(uUnlitMvp, 1, false, mvpMatrix, 0)
      when {
        isAlert -> GLES30.glUniform4f(uUnlitColor, 1.0f, 0.16f, 0.28f, 0.85f)
        isSuspicious -> GLES30.glUniform4f(uUnlitColor, 1.0f, 0.82f, 0.14f, 0.75f)
        else -> GLES30.glUniform4f(uUnlitColor, 0.96f, 0.34f, 0.22f, 0.45f)
      }
      ringMesh.draw()

      if (enemy.isEchoTagged) {
        drawFloorRing(enemy.position.x, 0.038f, enemy.position.y, er * 1.42f, 0.0f, 0.96f, 0.92f, 0.75f)
      }

      if (enemy.state == EnemyAlertState.PATROL) continue
      val bob = sin(elapsedTime * 6f) * 0.08f
      val baseY = 1.98f + bob

      if (isAlert) {
        GLES30.glUniform4f(uUnlitColor, 1.0f, 0.16f, 0.28f, 1f)
        drawUnlitPart(enemy.position.x, baseY + 0.24f, enemy.position.y, 0.11f, 0.34f, 0.11f)
        drawUnlitPart(enemy.position.x, baseY - 0.04f, enemy.position.y, 0.11f, 0.11f, 0.11f)
      } else {
        GLES30.glUniform4f(uUnlitColor, 1.0f, 0.84f, 0.14f, 1f)
        drawUnlitPart(enemy.position.x, baseY + 0.34f, enemy.position.y, 0.24f, 0.09f, 0.09f)
        drawUnlitPart(enemy.position.x + 0.08f, baseY + 0.22f, enemy.position.y, 0.09f, 0.18f, 0.09f)
        drawUnlitPart(enemy.position.x, baseY + 0.14f, enemy.position.y, 0.14f, 0.09f, 0.09f)
        drawUnlitPart(enemy.position.x, baseY - 0.03f, enemy.position.y, 0.10f, 0.10f, 0.10f)
      }
    }

    GLES30.glDisable(GLES30.GL_BLEND)
  }

  private fun drawFloorRing(x: Float, y: Float, z: Float, radius: Float, r: Float, g: Float, b: Float, a: Float) {
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, x, y, z)
    Matrix.scaleM(modelMatrix, 0, radius, 1f, radius)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
    GLES30.glUniformMatrix4fv(uUnlitMvp, 1, false, mvpMatrix, 0)
    GLES30.glUniform4f(uUnlitColor, r, g, b, a)
    ringMesh.draw()
  }

  private fun drawSentinelOrb(
    id: Int,
    wx: Float,
    wz: Float,
    facingRad: Float,
    eyeR: Float,
    eyeG: Float,
    eyeB: Float,
  ) {
    val yawDeg = 90f - Math.toDegrees(facingRad.toDouble()).toFloat()
    val hoverY = 0.86f + sin(elapsedTime * 3.2f + id * 1.3f) * 0.07f

    // Dark obsidian-chrome armored security sphere
    GLES30.glUniform3f(uMainColorTint, 0.08f, 0.09f, 0.13f)
    GLES30.glUniform3f(uMainEmissive, 0.02f, 0.02f, 0.03f)
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, hoverY, 0f, 0f, 0.66f, 0.66f, 0.66f)
    uploadModelAndNormal()
    sphereMesh.draw()

    // Sleek dark gunmetal orbital collar & twin side pods
    GLES30.glUniform3f(uMainColorTint, 0.16f, 0.18f, 0.25f)
    GLES30.glUniform3f(uMainEmissive, 0.02f, 0.02f, 0.04f)
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, hoverY, 0f, 0f, 0.72f, 0.10f, 0.72f)
    uploadModelAndNormal()
    sphereMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, -0.35f, hoverY, -0.02f, 0f, 0.11f, 0.26f, 0.28f)
    uploadModelAndNormal()
    limbMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.35f, hoverY, -0.02f, 0f, 0.11f, 0.26f, 0.28f)
    uploadModelAndNormal()
    limbMesh.draw()

    // Glowing crimson/amber rim arcs on pods & equatorial trim
    GLES30.glUniform3f(uMainColorTint, eyeR, eyeG, eyeB)
    GLES30.glUniform3f(uMainEmissive, eyeR * 0.95f, eyeG * 0.95f, eyeB * 0.95f)
    setCharacterPartMatrix(wx, wz, yawDeg, -0.40f, hoverY, 0.02f, 0f, 0.035f, 0.16f, 0.20f)
    uploadModelAndNormal()
    cubeMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.40f, hoverY, 0.02f, 0f, 0.035f, 0.16f, 0.20f)
    uploadModelAndNormal()
    cubeMesh.draw()

    // Dark recessed eye housing + blazing crimson/amber cyclops scanner eye
    GLES30.glUniform3f(uMainColorTint, 0.04f, 0.05f, 0.08f)
    GLES30.glUniform3f(uMainEmissive, 0f, 0f, 0f)
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, hoverY, 0.26f, 0f, 0.32f, 0.32f, 0.11f)
    uploadModelAndNormal()
    sphereMesh.draw()

    GLES30.glUniform3f(uMainColorTint, eyeR, eyeG, eyeB)
    GLES30.glUniform3f(uMainEmissive, eyeR * 1.45f, eyeG * 1.45f, eyeB * 1.45f)
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, hoverY, 0.30f, 0f, 0.21f, 0.21f, 0.12f)
    uploadModelAndNormal()
    sphereMesh.draw()
  }

  private fun drawUnlitPart(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float) {
    setBoxTransform(x, y, z, sx, sy, sz)
    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
    GLES30.glUniformMatrix4fv(uUnlitMvp, 1, false, mvpMatrix, 0)
    cubeMesh.draw()
  }

  private fun drawCharacterShadow(
    wx: Float,
    wz: Float,
    facingRad: Float,
    walkPhase: Float,
    moving: Boolean,
    scaleY: Float,
    leanDeg: Float,
    bob: Float,
  ) {
    val yawDeg = 90f - Math.toDegrees(facingRad.toDouble()).toFloat()
    val swing = if (moving) sin(walkPhase) * 32f else 0f

    drawCharacterPartShadow(wx, wz, yawDeg, 0f, (0.76f + bob) * scaleY, 0.02f, leanDeg, 0.34f, 0.48f * scaleY, 0.22f)
    drawCharacterPartShadow(wx, wz, yawDeg, 0f, (1.18f + bob) * scaleY, 0.05f, 0f, 0.30f, 0.29f * scaleY, 0.30f)
    drawCharacterPartShadow(wx, wz, yawDeg, -0.10f, 0.26f * scaleY, 0f, swing, 0.12f, 0.50f * scaleY, 0.13f)
    drawCharacterPartShadow(wx, wz, yawDeg, 0.10f, 0.26f * scaleY, 0f, -swing, 0.12f, 0.50f * scaleY, 0.13f)
    drawCharacterPartShadow(wx, wz, yawDeg, -0.24f, (0.72f + bob) * scaleY, 0.02f, -swing * 0.85f + leanDeg, 0.10f, 0.42f * scaleY, 0.11f)
    drawCharacterPartShadow(wx, wz, yawDeg, 0.24f, (0.72f + bob) * scaleY, 0.02f, swing * 0.85f + leanDeg, 0.10f, 0.42f * scaleY, 0.11f)
  }

  private fun drawCharacterPartShadow(
    wx: Float, wz: Float, yawDeg: Float,
    lx: Float, ly: Float, lz: Float, pitchDeg: Float,
    sx: Float, sy: Float, sz: Float,
  ) {
    setCharacterPartMatrix(wx, wz, yawDeg, lx, ly, lz, pitchDeg, sx, sy, sz)
    Matrix.multiplyMM(lightMvpMatrix, 0, lightSpaceMatrix, 0, modelMatrix, 0)
    GLES30.glUniformMatrix4fv(uShadowLightMvp, 1, false, lightMvpMatrix, 0)
    cubeMesh.draw()
  }

  private fun drawStealthOperative(
    wx: Float,
    wz: Float,
    facingRad: Float,
    walkPhase: Float,
    moving: Boolean,
    scaleY: Float,
    leanDeg: Float,
    bob: Float,
    isSneaking: Boolean,
  ) {
    val yawDeg = 90f - Math.toDegrees(facingRad.toDouble()).toFloat()
    val swing = if (moving) sin(walkPhase) * 32f else 0f
    val accentR = if (isSneaking) 0.14f else 0.0f
    val accentG = if (isSneaking) 1.0f else 0.96f
    val accentB = if (isSneaking) 0.54f else 1.0f

    // Sculpted dark titanium-obsidian tactical chestplate & rounded stealth helmet
    GLES30.glUniform3f(uMainColorTint, 0.14f, 0.17f, 0.24f)
    GLES30.glUniform3f(uMainEmissive, 0.03f, 0.05f, 0.08f)
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, (0.76f + bob) * scaleY, 0.02f, leanDeg, 0.36f, 0.48f * scaleY, 0.24f)
    uploadModelAndNormal()
    limbMesh.draw()

    // Sleek rounded cyber helmet
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, (1.18f + bob) * scaleY, 0.05f, 0f, 0.30f, 0.29f * scaleY, 0.30f)
    uploadModelAndNormal()
    sphereMesh.draw()

    // Gunmetal sculpted shoulders, tapered legs & tapered arms
    GLES30.glUniform3f(uMainColorTint, 0.09f, 0.12f, 0.17f)
    GLES30.glUniform3f(uMainEmissive, 0.01f, 0.02f, 0.03f)
    setCharacterPartMatrix(wx, wz, yawDeg, -0.21f, (0.94f + bob) * scaleY, 0.02f, leanDeg, 0.15f, 0.12f * scaleY, 0.18f)
    uploadModelAndNormal()
    sphereMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.21f, (0.94f + bob) * scaleY, 0.02f, leanDeg, 0.15f, 0.12f * scaleY, 0.18f)
    uploadModelAndNormal()
    sphereMesh.draw()

    // Legs (tapered stride)
    setCharacterPartMatrix(wx, wz, yawDeg, -0.10f, 0.26f * scaleY, 0f, swing, 0.12f, 0.50f * scaleY, 0.13f)
    uploadModelAndNormal()
    limbMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.10f, 0.26f * scaleY, 0f, -swing, 0.12f, 0.50f * scaleY, 0.13f)
    uploadModelAndNormal()
    limbMesh.draw()

    // Arms (tapered athletic arms)
    setCharacterPartMatrix(wx, wz, yawDeg, -0.24f, (0.72f + bob) * scaleY, 0.02f, -swing * 0.85f + leanDeg, 0.10f, 0.42f * scaleY, 0.11f)
    uploadModelAndNormal()
    limbMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.24f, (0.72f + bob) * scaleY, 0.02f, swing * 0.85f + leanDeg, 0.10f, 0.42f * scaleY, 0.11f)
    uploadModelAndNormal()
    limbMesh.draw()

    // High-contrast glowing cyber-suit accents (curved visor, chest core, spine conduit, forearm & leg strips)
    GLES30.glUniform3f(uMainColorTint, accentR, accentG, accentB)
    GLES30.glUniform3f(uMainEmissive, accentR * 1.25f, accentG * 1.25f, accentB * 1.25f)

    // Wrap-around glowing helmet visor
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, (1.19f + bob) * scaleY, 0.155f, 0f, 0.24f, 0.085f * scaleY, 0.10f)
    uploadModelAndNormal()
    sphereMesh.draw()

    // Chest reactor core & shoulder cyber arcs
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, (0.82f + bob) * scaleY, 0.13f, leanDeg, 0.10f, 0.10f * scaleY, 0.04f)
    uploadModelAndNormal()
    sphereMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0f, (0.79f + bob) * scaleY, -0.095f, leanDeg, 0.055f, 0.32f * scaleY, 0.03f)
    uploadModelAndNormal()
    cubeMesh.draw()

    // Glowing forearm & shin trim lines so cyber-operative pops unmistakably against dark tiles
    setCharacterPartMatrix(wx, wz, yawDeg, -0.26f, (0.64f + bob) * scaleY, 0.05f, -swing * 0.85f + leanDeg, 0.03f, 0.20f * scaleY, 0.04f)
    uploadModelAndNormal()
    cubeMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.26f, (0.64f + bob) * scaleY, 0.05f, swing * 0.85f + leanDeg, 0.03f, 0.20f * scaleY, 0.04f)
    uploadModelAndNormal()
    cubeMesh.draw()

    setCharacterPartMatrix(wx, wz, yawDeg, -0.10f, 0.20f * scaleY, 0.055f, swing, 0.035f, 0.22f * scaleY, 0.035f)
    uploadModelAndNormal()
    cubeMesh.draw()
    setCharacterPartMatrix(wx, wz, yawDeg, 0.10f, 0.20f * scaleY, 0.055f, -swing, 0.035f, 0.22f * scaleY, 0.035f)
    uploadModelAndNormal()
    cubeMesh.draw()
  }

  private fun setCharacterPartMatrix(
    wx: Float, wz: Float, yawDeg: Float,
    lx: Float, ly: Float, lz: Float, pitchDeg: Float,
    sx: Float, sy: Float, sz: Float,
  ) {
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, wx, 0f, wz)
    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
    Matrix.translateM(modelMatrix, 0, lx, ly, lz)
    if (pitchDeg != 0f) {
      Matrix.rotateM(modelMatrix, 0, pitchDeg, 1f, 0f, 0f)
    }
    Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
  }

  private fun setBoxTransform(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float) {
    Matrix.setIdentityM(modelMatrix, 0)
    Matrix.translateM(modelMatrix, 0, x, y, z)
    Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
  }

  private fun uploadModelAndNormal() {
    GLES30.glUniformMatrix4fv(uMainModel, 1, false, modelMatrix, 0)
    if (Matrix.invertM(invMatrix, 0, modelMatrix, 0)) {
      normalMat3[0] = invMatrix[0]; normalMat3[1] = invMatrix[4]; normalMat3[2] = invMatrix[8]
      normalMat3[3] = invMatrix[1]; normalMat3[4] = invMatrix[5]; normalMat3[5] = invMatrix[9]
      normalMat3[6] = invMatrix[2]; normalMat3[7] = invMatrix[6]; normalMat3[8] = invMatrix[10]
    } else {
      System.arraycopy(identityNormalMat, 0, normalMat3, 0, 9)
    }
    GLES30.glUniformMatrix3fv(uMainNormalMat, 1, false, normalMat3, 0)
  }

  private fun uploadDynamicUniforms(state: RenderSnapshot, torches: List<FloatArray>) {
    for (k in 0 until 4) {
      val base = k * 4
      if (k < state.activeWaves.size) {
        val w = state.activeWaves[k]
        wavesBuf[base] = w.origin.x
        wavesBuf[base + 1] = w.origin.y
        wavesBuf[base + 2] = w.currentRadius
        wavesBuf[base + 3] = w.maxRadius

        waveMetaBuf[base] = w.trailLength
        waveMetaBuf[base + 1] =
          when (w.kind) {
            WaveKind.SONAR -> 0f
            WaveKind.SPLASH -> 1f
            WaveKind.RIPPLE -> 2f
          }
        waveMetaBuf[base + 2] = 1f
        waveMetaBuf[base + 3] = 0f
      } else {
        waveMetaBuf[base + 2] = 0f
      }

      if (k < state.enemies.size) {
        val e: EnemySnapshot = state.enemies[k]
        enemySpotBuf[base] = e.position.x
        enemySpotBuf[base + 1] = e.position.y
        enemySpotBuf[base + 2] = e.facingAngleRad
        enemySpotBuf[base + 3] =
          when (e.state) {
            EnemyAlertState.ALERTED -> 2f
            EnemyAlertState.SUSPICIOUS, EnemyAlertState.SEARCH -> 1f
            EnemyAlertState.PATROL -> 0f
          }
      } else {
        enemySpotBuf[base + 3] = -1f
      }
    }

    // Select up to 4 nearest amber torches around camera focus
    var torchCount = 0
    for (i in 0 until 4) {
      torchesBuf[i * 4 + 3] = 0f
    }
    for (t in torches) {
      val dx = t[0] - camTargetX
      val dz = t[2] - camTargetZ
      if (dx * dx + dz * dz < 64f && torchCount < 4) {
        val b = torchCount * 4
        torchesBuf[b] = t[0]
        torchesBuf[b + 1] = t[1]
        torchesBuf[b + 2] = t[2]
        torchesBuf[b + 3] = 1f
        torchCount++
      }
    }

    GLES30.glUniform4fv(uMainWaves, 4, wavesBuf, 0)
    GLES30.glUniform4fv(uMainWaveMeta, 4, waveMetaBuf, 0)
    GLES30.glUniform4fv(uMainEnemySpots, 4, enemySpotBuf, 0)
    GLES30.glUniform4fv(uMainTorches, 4, torchesBuf, 0)
  }

  private fun cacheUniformLocations() {
    uShadowLightMvp = shadowShader.uniformLocation("uLightMVP")

    uMainModel = mainShader.uniformLocation("uModel")
    uMainNormalMat = mainShader.uniformLocation("uNormalMat")
    uMainVp = mainShader.uniformLocation("uVP")
    uMainLightSpace = mainShader.uniformLocation("uLightSpace")
    uMainShadowMap = mainShader.uniformLocation("uShadowMap")
    uMainShadowTexel = mainShader.uniformLocation("uShadowTexelSize")
    uMainColorTint = mainShader.uniformLocation("uColorTint")
    uMainEmissive = mainShader.uniformLocation("uEmissive")
    uMainTime = mainShader.uniformLocation("uTime")
    uMainCameraPos = mainShader.uniformLocation("uCameraPos")
    uMainLightDir = mainShader.uniformLocation("uLightDir")
    uMainLightColor = mainShader.uniformLocation("uLightColor")
    uMainFogColor = mainShader.uniformLocation("uFogColor")
    uMainTorchColor = mainShader.uniformLocation("uTorchColor")
    uMainPlayerPos = mainShader.uniformLocation("uPlayerPos")
    uMainExitPos = mainShader.uniformLocation("uExitPos")
    uMainWaves = mainShader.uniformLocation("uWaves")
    uMainWaveMeta = mainShader.uniformLocation("uWaveMeta")
    uMainEnemySpots = mainShader.uniformLocation("uEnemySpots")
    uMainTorches = mainShader.uniformLocation("uTorches")

    uUnlitMvp = unlitShader.uniformLocation("uMVP")
    uUnlitColor = unlitShader.uniformLocation("uColor")
  }

  private fun initShadowFramebuffer() {
    val fbos = IntArray(1)
    val texs = IntArray(1)
    GLES30.glGenFramebuffers(1, fbos, 0)
    GLES30.glGenTextures(1, texs, 0)
    shadowFbo = fbos[0]
    shadowDepthTex = texs[0]

    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
    GLES30.glTexImage2D(
      GLES30.GL_TEXTURE_2D,
      0,
      GLES30.GL_DEPTH_COMPONENT24,
      SHADOW_MAP_SIZE,
      SHADOW_MAP_SIZE,
      0,
      GLES30.GL_DEPTH_COMPONENT,
      GLES30.GL_UNSIGNED_INT,
      null as ByteBuffer?,
    )
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
    GLES30.glFramebufferTexture2D(
      GLES30.GL_FRAMEBUFFER,
      GLES30.GL_DEPTH_ATTACHMENT,
      GLES30.GL_TEXTURE_2D,
      shadowDepthTex,
      0,
    )
    val none = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer()
    none.put(GLES30.GL_NONE)
    none.position(0)
    GLES30.glDrawBuffers(1, none)
    GLES30.glReadBuffer(GLES30.GL_NONE)
    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
  }

  private companion object {
    const val SHADOW_MAP_SIZE = 256
  }
}
