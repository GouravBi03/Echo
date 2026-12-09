package com.example.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEngine
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class EchoViewModel(
  private val soundEngine: SoundEngine = SoundEngine(),
) : ViewModel() {

  private class MutableEnemy(
    val id: Int,
    val waypoints: List<GridCell>,
    var position: Vec2,
    var facingAngleRad: Float = 0f,
    var state: EnemyAlertState = EnemyAlertState.PATROL,
    var speedFraction: Float = 0f,
    var waypointIndex: Int = 0,
    var waitTimer: Float = 0f,
    var searchTimer: Float = 0f,
    var loseSightTimer: Float = 0f,
    var echoTagTimer: Float = 0f,
    var path: List<Vec2> = emptyList(),
    var pathIndex: Int = 0,
    var lastKnownTarget: Vec2 = position,
    var pathRepathTimer: Float = 0f,
  )

  private data class MutableShard(
    val id: Int,
    val position: Vec2,
    var collected: Boolean = false,
  )

  private val levels = LevelRepository.levels
  private var currentLevel = levels.first()

  private var status = GameStatus.START
  private var playerPos = currentLevel.playerStart.center()
  private var playerVelocity = Vec2.Zero
  private var playerFacingRad = 0f
  private var playerSpeedFraction = 0f
  private var joystickDir = Vec2.Zero
  private var isSneaking = false
  private var isInWater = false
  private var footstepTimer = 0f
  private var splashCooldownTimer = 0f
  private var splashWarningTimer = 0f
  private var portalHintTimer = 0f
  private var detectionMeter = 0f
  private var noiseLevel = 0f

  private val activeWaves = mutableListOf<PingWave>()
  private val droplets = mutableListOf<SplashDroplet>()
  private val shards = mutableListOf<MutableShard>()
  private var cachedShardsSnapshot: List<ResonanceShardSnapshot> = emptyList()
  private var shardsTotal = 3
  private var nextWaveId = 1L
  private var pingCooldownTimer = 0f
  private var pingsUsed = 0
  private var splashesMade = 0
  private var elapsedSeconds = 0f
  private var hasEmittedFirstPing = false
  private var hudSyncTimer = 0f

  private val enemies = mutableListOf<MutableEnemy>()
  private val particleRng = Random(1337)

  @Volatile
  var renderSnapshot: RenderSnapshot = buildRenderSnapshot()
    private set

  private val _uiState = MutableStateFlow(buildHudSnapshot())
  val uiState: StateFlow<EchoUiState> = _uiState.asStateFlow()

  private var ambientPingTimer = 0.6f

  init {
    loadLevelInternal(0, GameStatus.START)
    startLoop()
  }

  private fun startLoop() {
    viewModelScope.launch {
      var lastNanos = System.nanoTime()
      while (true) {
        delay(FRAME_DELAY_MS)
        val now = System.nanoTime()
        val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNanos = now

        if (status == GameStatus.PLAYING) {
          stepSimulation(dt)
          renderSnapshot = buildRenderSnapshot()

          hudSyncTimer += dt
          if (hudSyncTimer >= HUD_SYNC_INTERVAL_SEC || status != GameStatus.PLAYING) {
            hudSyncTimer = 0f
            publishHudIfChanged()
          }
        } else if (status == GameStatus.START) {
          stepStartBackdrop(dt)
          renderSnapshot = buildRenderSnapshot()
        }
      }
    }
  }

  private fun stepStartBackdrop(dt: Float) {
    updateWaves(dt)
    ambientPingTimer -= dt
    if (ambientPingTimer <= 0f) {
      ambientPingTimer = 2.6f
      val center = Vec2(currentLevel.cols * 0.5f, currentLevel.rows * 0.5f)
      activeWaves.add(
        PingWave(
          id = nextWaveId++,
          origin = center,
          currentRadius = 0f,
          maxRadius = PING_MAX_RADIUS,
          expandSpeed = 9.0f,
          residualDuration = 0.55f,
          kind = WaveKind.SONAR,
        )
      )
    }
  }

  fun onJoystickMoved(direction: Vec2) {
    joystickDir = if (direction.length() > 1f) direction.normalized() else direction
  }

  fun toggleSneak() {
    isSneaking = !isSneaking
    renderSnapshot = buildRenderSnapshot()
    publishHudIfChanged()
  }

  fun selectLevel(index: Int) {
    val targetStatus = if (status == GameStatus.START) GameStatus.START else GameStatus.PLAYING
    loadLevelInternal(index, targetStatus)
  }

  fun emitPing() {
    if (status != GameStatus.PLAYING) return
    if (pingCooldownTimer > 0f) return

    pingCooldownTimer = PING_COOLDOWN_SEC
    pingsUsed++
    hasEmittedFirstPing = true
    noiseLevel = noiseLevel.coerceAtLeast(0.75f)

    val origin = playerPos
    activeWaves.add(
      PingWave(
        id = nextWaveId++,
        origin = origin,
        currentRadius = 0f,
        maxRadius = PING_MAX_RADIUS,
        expandSpeed = PING_EXPAND_SPEED,
        residualDuration = PING_RESIDUAL_DURATION,
        kind = WaveKind.SONAR,
      )
    )

    for (enemy in enemies) {
      if (enemy.position.distanceTo(origin) <= PING_MAX_RADIUS) {
        enemy.echoTagTimer = ECHO_TAG_DURATION_SEC
      }
    }

    soundEngine.playPing()
    notifyEnemiesOfSound(origin, PING_MAX_RADIUS)
    renderSnapshot = buildRenderSnapshot()
    publishHudIfChanged()
  }

  fun startGame() {
    if (status == GameStatus.START) {
      activeWaves.clear()
      status = GameStatus.PLAYING
      renderSnapshot = buildRenderSnapshot()
      publishHudIfChanged()
    }
  }

  fun pauseGame() {
    if (status == GameStatus.PLAYING) {
      status = GameStatus.PAUSED
      joystickDir = Vec2.Zero
      playerVelocity = Vec2.Zero
      playerSpeedFraction = 0f
      renderSnapshot = buildRenderSnapshot()
      publishHudIfChanged()
    }
  }

  fun resumeGame() {
    if (status == GameStatus.PAUSED) {
      status = GameStatus.PLAYING
      publishHudIfChanged()
    }
  }

  fun restartCurrentLevel() {
    loadLevelInternal(currentLevel.index, GameStatus.PLAYING)
  }

  fun advanceToNextLevel() {
    val nextIdx = if (currentLevel.index + 1 < levels.size) currentLevel.index + 1 else 0
    loadLevelInternal(nextIdx, GameStatus.PLAYING)
  }

  fun toggleMute() {
    soundEngine.isMuted = !soundEngine.isMuted
    publishHudIfChanged()
  }

  private fun loadLevelInternal(index: Int, targetStatus: GameStatus) {
    currentLevel = levels[index.coerceIn(0, levels.lastIndex)]
    status = targetStatus
    playerPos = currentLevel.playerStart.center()
    playerVelocity = Vec2.Zero
    playerFacingRad = 0f
    playerSpeedFraction = 0f
    joystickDir = Vec2.Zero
    isSneaking = false
    val startCell = GridPathfinder.toCell(playerPos, currentLevel)
    isInWater = currentLevel.isWater(startCell.col, startCell.row)
    footstepTimer = FOOTSTEP_INTERVAL * 0.6f
    splashCooldownTimer = 0f
    splashWarningTimer = 0f
    portalHintTimer = 0f
    detectionMeter = 0f
    noiseLevel = 0f
    activeWaves.clear()
    droplets.clear()
    pingCooldownTimer = 0f
    pingsUsed = 0
    splashesMade = 0
    elapsedSeconds = 0f
    hudSyncTimer = 0f

    enemies.clear()
    for (spec in currentLevel.enemies) {
      val startPos = spec.waypoints.firstOrNull()?.center() ?: Vec2(8.5f, 6.5f)
      val enemy = MutableEnemy(id = spec.id, waypoints = spec.waypoints, position = startPos)
      assignNextPatrolPath(enemy)
      enemies.add(enemy)
    }

    shards.clear()
    shards.addAll(generateShardsForLevel(currentLevel))
    shardsTotal = shards.size
    rebuildShardsSnapshot()

    renderSnapshot = buildRenderSnapshot()
    _uiState.value = buildHudSnapshot()
  }

  private fun generateShardsForLevel(level: LevelDefinition): List<MutableShard> {
    val startPos = level.playerStart.center()
    val exitPos = level.exitCell.center()
    val enemySpawns = level.enemies.mapNotNull { it.waypoints.firstOrNull() }.toSet()

    val candidates = mutableListOf<GridCell>()
    for (r in 1 until level.rows - 1) {
      for (c in 1 until level.cols - 1) {
        if (level.cellAt(c, r) != CellType.EMPTY) continue
        val cell = GridCell(c, r)
        if (cell == level.playerStart || cell == level.exitCell || cell in enemySpawns) continue
        val center = cell.center()
        if (center.distanceTo(startPos) < 3.0f || center.distanceTo(exitPos) < 2.2f) continue
        if (GridPathfinder.calculatePath(level, startPos, center).reachable) {
          candidates.add(cell)
        }
      }
    }

    if (candidates.isEmpty()) return emptyList()
    // Sort diagonally so picks spread across different regions of the sector
    candidates.sortBy { it.col * 3 + it.row * 2 }

    val targetCount = 3.coerceAtMost(candidates.size)
    val chosen = mutableListOf<GridCell>()
    val stepIndices = listOf(0.24f, 0.54f, 0.84f)
    for (frac in stepIndices) {
      if (chosen.size >= targetCount) break
      val desiredIdx = (candidates.lastIndex * frac).toInt().coerceIn(0, candidates.lastIndex)
      var pick: GridCell? = null
      var bestScore = Float.NEGATIVE_INFINITY
      for (idx in candidates.indices) {
        val cand = candidates[idx]
        if (cand in chosen) continue
        val minSpacing = chosen.minOfOrNull { it.center().distanceTo(cand.center()) } ?: 99f
        if (minSpacing < 3.2f) continue
        val idxPenalty = kotlin.math.abs(idx - desiredIdx) * 0.25f
        val score = minSpacing.coerceAtMost(8f) - idxPenalty
        if (score > bestScore) {
          bestScore = score
          pick = cand
        }
      }
      if (pick == null) {
        pick = candidates.firstOrNull { it !in chosen }
      }
      if (pick != null) chosen.add(pick)
    }

    return chosen.mapIndexed { i, cell -> MutableShard(id = i + 1, position = cell.center()) }
  }

  private fun stepSimulation(dt: Float) {
    elapsedSeconds += dt

    if (pingCooldownTimer > 0f) {
      pingCooldownTimer = (pingCooldownTimer - dt).coerceAtLeast(0f)
    }
    if (splashCooldownTimer > 0f) {
      splashCooldownTimer = (splashCooldownTimer - dt).coerceAtLeast(0f)
    }
    if (splashWarningTimer > 0f) {
      splashWarningTimer = (splashWarningTimer - dt).coerceAtLeast(0f)
    }
    if (portalHintTimer > 0f) {
      portalHintTimer = (portalHintTimer - dt).coerceAtLeast(0f)
    }
    noiseLevel = (noiseLevel - dt * 1.1f).coerceAtLeast(0f)

    updateWaves(dt)
    updateDroplets(dt)
    updatePlayer(dt)
    if (status != GameStatus.PLAYING) return
    updateEnemies(dt)
  }

  private fun updateWaves(dt: Float) {
    val iterator = activeWaves.listIterator()
    while (iterator.hasNext()) {
      val wave = iterator.next()
      val updated = wave.copy(currentRadius = wave.currentRadius + wave.expandSpeed * dt)
      if (updated.isFinished) {
        iterator.remove()
      } else {
        iterator.set(updated)
      }
    }
  }

  private fun updateDroplets(dt: Float) {
    val iterator = droplets.listIterator()
    while (iterator.hasNext()) {
      val d = iterator.next()
      val nextAge = d.age + dt
      if (nextAge >= d.lifetime) {
        iterator.remove()
      } else {
        val nextVy = d.vy - 9.8f * dt
        iterator.set(
          d.copy(
            x = d.x + d.vx * dt,
            y = (d.y + nextVy * dt).coerceAtLeast(0.01f),
            z = d.z + d.vz * dt,
            vy = nextVy,
            age = nextAge,
          )
        )
      }
    }
  }

  private fun updatePlayer(dt: Float) {
    val joyMag = joystickDir.length().coerceIn(0f, 1f)
    val speedScale = if (isSneaking) SNEAK_SPEED_MULTIPLIER else 1f
    val targetVelocity = if (joyMag > 0.03f) joystickDir * (PLAYER_SPEED * speedScale) else Vec2.Zero

    // Smooth acceleration & damping so movement feels fluid and free
    val blend = (dt * PLAYER_ACCEL_RATE).coerceIn(0f, 1f)
    playerVelocity =
      Vec2(
        x = playerVelocity.x + (targetVelocity.x - playerVelocity.x) * blend,
        y = playerVelocity.y + (targetVelocity.y - playerVelocity.y) * blend,
      )

    val currentSpeed = playerVelocity.length()
    playerSpeedFraction = (currentSpeed / PLAYER_SPEED).coerceIn(0f, 1f)

    if (currentSpeed > 0.06f) {
      playerPos = moveWithWallSlide(playerPos, playerVelocity * dt, PLAYER_RADIUS)
      val targetAngle = atan2(playerVelocity.y, playerVelocity.x)
      playerFacingRad = lerpAngle(playerFacingRad, targetAngle, (dt * 15f).coerceIn(0f, 1f))
    }

    val cell = GridPathfinder.toCell(playerPos, currentLevel)
    val prevInWater = isInWater
    isInWater = currentLevel.isWater(cell.col, cell.row)

    if (currentSpeed > 0.25f) {
      if (isInWater) {
        val isLoudSplash = !isSneaking && joyMag > SPLASH_JOYSTICK_THRESHOLD
        if (isLoudSplash) {
          noiseLevel = 1f
          if (splashCooldownTimer <= 0f) {
            triggerWaterSplash(playerPos)
          }
        } else {
          noiseLevel = noiseLevel.coerceAtLeast(0.16f)
          footstepTimer += dt
          if (footstepTimer >= WADE_RIPPLE_INTERVAL) {
            footstepTimer = 0f
            emitQuietRipple(playerPos)
            soundEngine.playGentleWade()
          }
        }
      } else {
        noiseLevel = noiseLevel.coerceAtLeast(if (isSneaking) 0.08f else 0.38f * playerSpeedFraction)
        footstepTimer += dt
        val stepInterval = if (isSneaking) FOOTSTEP_INTERVAL * 1.45f else FOOTSTEP_INTERVAL
        if (footstepTimer >= stepInterval) {
          footstepTimer = 0f
          if (!isSneaking) {
            soundEngine.playFootstep()
          }
        }
      }
    } else {
      footstepTimer = FOOTSTEP_INTERVAL * 0.6f
    }

    // Collect Resonance Shards along the route
    var collectedAny = false
    for (shard in shards) {
      if (!shard.collected && playerPos.distanceTo(shard.position) <= SHARD_PICKUP_RADIUS) {
        shard.collected = true
        collectedAny = true
        emitQuietRipple(shard.position)
      }
    }
    if (collectedAny) {
      rebuildShardsSnapshot()
      if (shards.all { it.collected }) {
        soundEngine.playPortalUnlock()
      } else {
        soundEngine.playShardCollect()
      }
      publishHudIfChanged()
    }

    if (prevInWater != isInWater) {
      publishHudIfChanged()
    }

    val exitCenter = currentLevel.exitCell.center()
    if (playerPos.distanceTo(exitCenter) <= EXIT_TRIGGER_RADIUS) {
      if (shards.all { it.collected }) {
        status = GameStatus.WON
        soundEngine.playWin()
        publishHudIfChanged()
      } else {
        portalHintTimer = 1.6f
      }
    }
  }

  private fun lerpAngle(from: Float, to: Float, t: Float): Float {
    var diff = (to - from) % (2f * PI.toFloat())
    if (diff > PI) diff -= 2f * PI.toFloat()
    if (diff < -PI) diff += 2f * PI.toFloat()
    return from + diff * t
  }

  private fun triggerWaterSplash(origin: Vec2) {
    splashCooldownTimer = SPLASH_INTERVAL_SEC
    splashWarningTimer = 1.25f
    noiseLevel = 1f
    splashesMade++

    activeWaves.add(
      PingWave(
        id = nextWaveId++,
        origin = origin,
        currentRadius = 0f,
        maxRadius = SPLASH_NOISE_RADIUS,
        expandSpeed = 12.5f,
        residualDuration = 0.55f,
        kind = WaveKind.SPLASH,
      )
    )
    spawnSplashDroplets(origin, count = 14, isBright = true)
    soundEngine.playSplash()
    notifyEnemiesOfSound(origin, SPLASH_NOISE_RADIUS)
    publishHudIfChanged()
  }

  private fun emitQuietRipple(origin: Vec2) {
    activeWaves.add(
      PingWave(
        id = nextWaveId++,
        origin = origin,
        currentRadius = 0f,
        maxRadius = 1.55f,
        expandSpeed = 3.2f,
        residualDuration = 0.35f,
        kind = WaveKind.RIPPLE,
      )
    )
    spawnSplashDroplets(origin, count = 4, isBright = false)
  }

  private fun spawnSplashDroplets(origin: Vec2, count: Int, isBright: Boolean) {
    if (droplets.size > 36) return
    for (i in 0 until count) {
      val angle = particleRng.nextFloat() * (2f * PI.toFloat())
      val speed = if (isBright) 1.3f + particleRng.nextFloat() * 1.9f else 0.5f + particleRng.nextFloat() * 0.7f
      val up = if (isBright) 2.2f + particleRng.nextFloat() * 1.6f else 0.9f + particleRng.nextFloat() * 0.6f
      droplets.add(
        SplashDroplet(
          x = origin.x,
          y = 0.05f,
          z = origin.y,
          vx = cos(angle) * speed,
          vy = up,
          vz = sin(angle) * speed,
          age = 0f,
          lifetime = if (isBright) 0.52f else 0.28f,
          isBright = isBright,
        )
      )
    }
  }

  private fun moveWithWallSlide(pos: Vec2, delta: Vec2, radius: Float): Vec2 {
    var nextX = pos.x + delta.x
    if (collidesWithWalls(Vec2(nextX, pos.y), radius)) {
      nextX = pos.x
    }
    var nextY = pos.y + delta.y
    if (collidesWithWalls(Vec2(nextX, nextY), radius)) {
      nextY = pos.y
    }
    return Vec2(nextX, nextY)
  }

  private fun collidesWithWalls(pos: Vec2, radius: Float): Boolean {
    val minCol = floor(pos.x - radius).toInt()
    val maxCol = floor(pos.x + radius).toInt()
    val minRow = floor(pos.y - radius).toInt()
    val maxRow = floor(pos.y + radius).toInt()

    for (r in minRow..maxRow) {
      for (c in minCol..maxCol) {
        if (!currentLevel.isWalkable(c, r)) {
          val closestX = pos.x.coerceIn(c.toFloat(), (c + 1).toFloat())
          val closestY = pos.y.coerceIn(r.toFloat(), (r + 1).toFloat())
          val dx = pos.x - closestX
          val dy = pos.y - closestY
          if (dx * dx + dy * dy < radius * radius) {
            return true
          }
        }
      }
    }
    return false
  }

  private fun notifyEnemiesOfSound(soundOrigin: Vec2, soundRadius: Float) {
    for (enemy in enemies) {
      val effectiveRange = min(ENEMY_HEARING_RANGE, soundRadius)
      if (enemy.position.distanceTo(soundOrigin) > effectiveRange) continue

      val pathResult =
        GridPathfinder.calculatePath(
          level = currentLevel,
          fromPos = enemy.position,
          toPos = soundOrigin,
          maxDistance = effectiveRange,
        )
      if (!pathResult.reachable || pathResult.pathDistance > effectiveRange) continue

      enemy.lastKnownTarget = soundOrigin
      enemy.path = pathResult.waypoints
      enemy.pathIndex = 0

      if (pathResult.pathDistance <= ENEMY_IMMEDIATE_ALERT_RANGE) {
        transitionEnemyState(enemy, EnemyAlertState.ALERTED)
        enemy.loseSightTimer = 0f
      } else if (enemy.state != EnemyAlertState.ALERTED) {
        transitionEnemyState(enemy, EnemyAlertState.SUSPICIOUS)
      }
    }
  }

  private fun updateEnemies(dt: Float) {
    var anySeesPlayer = false

    for (enemy in enemies) {
      if (enemy.echoTagTimer > 0f) {
        enemy.echoTagTimer = (enemy.echoTagTimer - dt).coerceAtLeast(0f)
      }

      val toPlayer = playerPos - enemy.position
      val distToPlayer = toPlayer.length()
      if (distToPlayer <= ENEMY_CATCH_DISTANCE) {
        status = GameStatus.LOST
        soundEngine.playLose()
        publishHudIfChanged()
        return
      }

      // Directional spotlight vision cone (~±45 deg) + close-proximity bump check when not sneaking
      val facingVec = Vec2(cos(enemy.facingAngleRad), sin(enemy.facingAngleRad))
      val dirDot = if (distToPlayer > 0.01f) (toPlayer.x * facingVec.x + toPlayer.y * facingVec.y) / distToPlayer else 1f
      val inSpotlightCone = distToPlayer <= ENEMY_SIGHT_RANGE && dirDot >= SPOTLIGHT_COS_THRESHOLD
      val closeBump = distToPlayer <= (if (isSneaking) 0.85f else 1.25f)
      val seesPlayer =
        (inSpotlightCone || closeBump) &&
          GridPathfinder.hasLineOfSight(currentLevel, enemy.position, playerPos)

      if (seesPlayer) {
        anySeesPlayer = true
        enemy.lastKnownTarget = playerPos
        enemy.loseSightTimer = 0f
        if (enemy.state != EnemyAlertState.ALERTED) {
          transitionEnemyState(enemy, EnemyAlertState.ALERTED)
          recomputeEnemyPath(enemy, playerPos)
        }
      } else if (enemy.state == EnemyAlertState.ALERTED) {
        enemy.loseSightTimer += dt
      }

      when (enemy.state) {
        EnemyAlertState.PATROL -> stepPatrol(enemy, dt)
        EnemyAlertState.SUSPICIOUS -> stepSuspicious(enemy, dt)
        EnemyAlertState.ALERTED -> stepAlerted(enemy, seesPlayer, dt)
        EnemyAlertState.SEARCH -> stepSearch(enemy, dt)
      }
    }

    detectionMeter =
      if (anySeesPlayer) {
        (detectionMeter + dt * 1.45f).coerceAtMost(1f)
      } else {
        (detectionMeter - dt * 0.72f).coerceAtLeast(0f)
      }

    if (detectionMeter >= 1f) {
      status = GameStatus.LOST
      soundEngine.playLose()
      publishHudIfChanged()
    }
  }

  private fun stepPatrol(enemy: MutableEnemy, dt: Float) {
    val arrived = followPath(enemy, ENEMY_PATROL_SPEED, dt)
    enemy.speedFraction = if (arrived) 0f else 0.5f
    if (arrived) {
      enemy.waitTimer += dt
      if (enemy.waitTimer >= ENEMY_WAYPOINT_WAIT_SEC) {
        enemy.waitTimer = 0f
        if (enemy.waypoints.isNotEmpty()) {
          enemy.waypointIndex = (enemy.waypointIndex + 1) % enemy.waypoints.size
          assignNextPatrolPath(enemy)
        }
      }
    }
  }

  private fun stepSuspicious(enemy: MutableEnemy, dt: Float) {
    val arrived = followPath(enemy, ENEMY_SUSPICIOUS_SPEED, dt)
    enemy.speedFraction = if (arrived) 0f else 0.72f
    if (arrived) {
      transitionEnemyState(enemy, EnemyAlertState.SEARCH)
      enemy.searchTimer = ENEMY_SEARCH_DURATION_SEC
    }
  }

  private fun stepAlerted(enemy: MutableEnemy, seesPlayer: Boolean, dt: Float) {
    enemy.pathRepathTimer -= dt
    if (seesPlayer && enemy.pathRepathTimer <= 0f) {
      enemy.pathRepathTimer = 0.25f
      recomputeEnemyPath(enemy, playerPos)
    }

    val arrived = followPath(enemy, ENEMY_CHASE_SPEED, dt)
    enemy.speedFraction = if (arrived) 0f else 1f
    if (!seesPlayer && (enemy.loseSightTimer >= ENEMY_LOSE_SIGHT_SEC || arrived)) {
      transitionEnemyState(enemy, EnemyAlertState.SEARCH)
      enemy.searchTimer = ENEMY_SEARCH_DURATION_SEC
    }
  }

  private fun stepSearch(enemy: MutableEnemy, dt: Float) {
    enemy.speedFraction = 0f
    enemy.facingAngleRad += 2.2f * dt
    enemy.searchTimer -= dt
    if (enemy.searchTimer <= 0f) {
      transitionEnemyState(enemy, EnemyAlertState.PATROL)
      assignNextPatrolPath(enemy)
    }
  }

  private fun followPath(enemy: MutableEnemy, speed: Float, dt: Float): Boolean {
    if (enemy.pathIndex >= enemy.path.size) return true
    var remainingMove = speed * dt

    while (enemy.pathIndex < enemy.path.size && remainingMove > 0f) {
      val target = enemy.path[enemy.pathIndex]
      val toTarget = target - enemy.position
      val dist = toTarget.length()
      if (dist <= 0.05f) {
        enemy.position = target
        enemy.pathIndex++
      } else {
        enemy.facingAngleRad = atan2(toTarget.y, toTarget.x)
        if (dist <= remainingMove) {
          enemy.position = target
          remainingMove -= dist
          enemy.pathIndex++
        } else {
          enemy.position = enemy.position + toTarget.normalized() * remainingMove
          remainingMove = 0f
        }
      }
    }

    return enemy.pathIndex >= enemy.path.size
  }

  private fun assignNextPatrolPath(enemy: MutableEnemy) {
    if (enemy.waypoints.isEmpty()) return
    val wp = enemy.waypoints[enemy.waypointIndex].center()
    recomputeEnemyPath(enemy, wp)
  }

  private fun recomputeEnemyPath(enemy: MutableEnemy, target: Vec2) {
    val result = GridPathfinder.calculatePath(currentLevel, enemy.position, target)
    if (result.reachable) {
      enemy.path = result.waypoints
      enemy.pathIndex = 0
    } else {
      enemy.path = emptyList()
      enemy.pathIndex = 0
    }
  }

  private fun transitionEnemyState(enemy: MutableEnemy, newState: EnemyAlertState) {
    val changed = enemy.state != newState
    enemy.state = newState
    if (!changed) return

    when (newState) {
      EnemyAlertState.SUSPICIOUS -> soundEngine.playSuspicious()
      EnemyAlertState.ALERTED -> soundEngine.playAlert()
      EnemyAlertState.PATROL, EnemyAlertState.SEARCH -> Unit
    }
  }

  private fun publishHudIfChanged() {
    val next = buildHudSnapshot()
    if (next != _uiState.value) {
      _uiState.value = next
    }
  }

  private fun rebuildShardsSnapshot() {
    cachedShardsSnapshot =
      shards.filter { !it.collected }.map { ResonanceShardSnapshot(it.id, it.position) }
  }

  private fun buildRenderSnapshot(): RenderSnapshot =
    RenderSnapshot(
      isStartScreen = status == GameStatus.START,
      levelIndex = currentLevel.index,
      levelCols = currentLevel.cols,
      levelRows = currentLevel.rows,
      cells = currentLevel.cells,
      palette = currentLevel.palette,
      playerPos = playerPos,
      playerFacingRad = playerFacingRad,
      playerSpeedFraction = playerSpeedFraction,
      isSneaking = isSneaking,
      exitPos = currentLevel.exitCell.center(),
      isExitUnlocked = cachedShardsSnapshot.isEmpty(),
      shards = cachedShardsSnapshot,
      enemies =
        if (enemies.isEmpty()) {
          emptyList()
        } else {
          enemies.map { e ->
            EnemySnapshot(
              id = e.id,
              position = e.position,
              facingAngleRad = e.facingAngleRad,
              state = e.state,
              speedFraction = e.speedFraction,
              isEchoTagged = e.echoTagTimer > 0f,
            )
          }
        },
      activeWaves = if (activeWaves.isEmpty()) emptyList() else activeWaves.toList(),
      droplets = if (droplets.isEmpty()) emptyList() else droplets.toList(),
    )

  private fun buildHudSnapshot(): EchoUiState {
    val rawCooldown =
      if (PING_COOLDOWN_SEC > 0f) (pingCooldownTimer / PING_COOLDOWN_SEC).coerceIn(0f, 1f) else 0f
    val quantizedCooldown = (rawCooldown * 20f).toInt() / 20f
    val collectedCount = shards.count { it.collected }
    return EchoUiState(
      status = status,
      levelIndex = currentLevel.index,
      levelCount = levels.size,
      levelCodeName = currentLevel.codeName,
      biomeName = currentLevel.palette.biomeName,
      isSneaking = isSneaking,
      isInWater = isInWater,
      splashWarningActive = splashWarningTimer > 0f || detectionMeter > 0.35f,
      detectionMeter = ((detectionMeter * 20f).toInt() / 20f).coerceIn(0f, 1f),
      noiseLevel = ((noiseLevel * 20f).toInt() / 20f).coerceIn(0f, 1f),
      shardsCollected = collectedCount,
      shardsTotal = shardsTotal,
      isExitUnlocked = shards.all { it.collected },
      portalHintActive = portalHintTimer > 0f,
      pingCooldownFraction = quantizedCooldown,
      pingsUsed = pingsUsed,
      splashesMade = splashesMade,
      elapsedSeconds = elapsedSeconds.toInt(),
      isMuted = soundEngine.isMuted,
      isFirstPingHintVisible = !hasEmittedFirstPing,
    )
  }

  companion object {
    private const val FRAME_DELAY_MS = 14L
    private const val HUD_SYNC_INTERVAL_SEC = 0.08f
    private const val PLAYER_SPEED = 4.2f
    private const val PLAYER_ACCEL_RATE = 14f
    private const val SNEAK_SPEED_MULTIPLIER = 0.45f
    private const val PLAYER_RADIUS = 0.34f
    private const val FOOTSTEP_INTERVAL = 0.38f
    private const val WADE_RIPPLE_INTERVAL = 0.34f
    private const val SPLASH_INTERVAL_SEC = 0.44f
    private const val SPLASH_JOYSTICK_THRESHOLD = 0.55f
    private const val EXIT_TRIGGER_RADIUS = 0.62f
    private const val SHARD_PICKUP_RADIUS = 0.68f

    private const val PING_MAX_RADIUS = 10.5f
    private const val PING_EXPAND_SPEED = 10.5f
    private const val PING_RESIDUAL_DURATION = 0.5f
    private const val PING_COOLDOWN_SEC = 1.45f
    private const val ECHO_TAG_DURATION_SEC = 4.0f
    private const val SPLASH_NOISE_RADIUS = 9.5f

    private const val ENEMY_HEARING_RANGE = 9.0f
    private const val ENEMY_IMMEDIATE_ALERT_RANGE = 3.2f
    private const val ENEMY_SIGHT_RANGE = 5.0f
    private const val SPOTLIGHT_COS_THRESHOLD = 0.72f
    private const val ENEMY_CATCH_DISTANCE = 0.68f

    private const val ENEMY_PATROL_SPEED = 1.75f
    private const val ENEMY_SUSPICIOUS_SPEED = 2.45f
    private const val ENEMY_CHASE_SPEED = 3.35f
    private const val ENEMY_WAYPOINT_WAIT_SEC = 1.0f
    private const val ENEMY_SEARCH_DURATION_SEC = 3.0f
    private const val ENEMY_LOSE_SIGHT_SEC = 1.8f
  }
}
