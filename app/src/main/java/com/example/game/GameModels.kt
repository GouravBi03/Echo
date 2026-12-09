package com.example.game

import kotlin.math.hypot

data class Vec2(val x: Float, val y: Float) {
  operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)

  operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)

  operator fun times(scalar: Float) = Vec2(x * scalar, y * scalar)

  fun length(): Float = hypot(x, y)

  fun normalized(): Vec2 {
    val len = length()
    return if (len > 1e-5f) Vec2(x / len, y / len) else Zero
  }

  fun distanceTo(other: Vec2): Float = hypot(x - other.x, y - other.y)

  companion object {
    val Zero = Vec2(0f, 0f)
  }
}

data class GridCell(val col: Int, val row: Int) {
  fun center(): Vec2 = Vec2(col + 0.5f, row + 0.5f)
}

enum class CellType {
  EMPTY,
  WALL,
  WATER,
  EXIT,
}

enum class WaveKind {
  SONAR,
  SPLASH,
  RIPPLE,
}

enum class EnemyAlertState {
  PATROL,
  SUSPICIOUS,
  ALERTED,
  SEARCH,
}

enum class GameStatus {
  START,
  PLAYING,
  PAUSED,
  WON,
  LOST,
}

data class RgbColor(val r: Float, val g: Float, val b: Float)

data class SectorPalette(
  val biomeName: String,
  val floorEven: RgbColor,
  val floorOdd: RgbColor,
  val wallPlinth: RgbColor,
  val wallBody: RgbColor,
  val wallCap: RgbColor,
  val neonTrim: RgbColor,
  val waterDeep: RgbColor,
  val conduitGlow: RgbColor,
  val crystalAccent: RgbColor,
  val torchGlow: RgbColor,
  val outerDeckEven: RgbColor,
  val outerDeckOdd: RgbColor,
  val fogColor: RgbColor,
)

object SectorPalettes {
  private val palettes =
    listOf(
      // 0: Cyber Cistern (Deep Slate & Electric Cyan — Screenshot 1)
      SectorPalette(
        biomeName = "CYBER CISTERN",
        floorEven = RgbColor(0.065f, 0.135f, 0.210f),
        floorOdd = RgbColor(0.095f, 0.195f, 0.295f),
        wallPlinth = RgbColor(0.045f, 0.085f, 0.135f),
        wallBody = RgbColor(0.085f, 0.145f, 0.220f),
        wallCap = RgbColor(0.125f, 0.210f, 0.305f),
        neonTrim = RgbColor(0.00f, 0.98f, 1.00f),
        waterDeep = RgbColor(0.04f, 0.68f, 1.00f),
        conduitGlow = RgbColor(0.04f, 0.92f, 1.00f),
        crystalAccent = RgbColor(0.32f, 0.95f, 1.00f),
        torchGlow = RgbColor(1.55f, 0.72f, 0.18f),
        outerDeckEven = RgbColor(0.020f, 0.038f, 0.068f),
        outerDeckOdd = RgbColor(0.028f, 0.052f, 0.092f),
        fogColor = RgbColor(0.014f, 0.028f, 0.055f),
      ),
      // 1: Bio-Sanctum (Dark Mossy Jade & Neon Emerald — Screenshot 3)
      SectorPalette(
        biomeName = "BIO-SANCTUM",
        floorEven = RgbColor(0.055f, 0.135f, 0.105f),
        floorOdd = RgbColor(0.088f, 0.195f, 0.155f),
        wallPlinth = RgbColor(0.038f, 0.095f, 0.075f),
        wallBody = RgbColor(0.075f, 0.160f, 0.128f),
        wallCap = RgbColor(0.115f, 0.230f, 0.185f),
        neonTrim = RgbColor(0.10f, 1.00f, 0.50f),
        waterDeep = RgbColor(0.04f, 0.80f, 0.78f),
        conduitGlow = RgbColor(0.14f, 0.98f, 0.48f),
        crystalAccent = RgbColor(0.36f, 1.00f, 0.52f),
        torchGlow = RgbColor(1.50f, 0.78f, 0.20f),
        outerDeckEven = RgbColor(0.018f, 0.048f, 0.040f),
        outerDeckOdd = RgbColor(0.026f, 0.068f, 0.055f),
        fogColor = RgbColor(0.012f, 0.036f, 0.030f),
      ),
      // 2: Synth Vault (Midnight Indigo & Neon Magenta — Screenshot 2)
      SectorPalette(
        biomeName = "SYNTH VAULT",
        floorEven = RgbColor(0.085f, 0.068f, 0.185f),
        floorOdd = RgbColor(0.128f, 0.098f, 0.258f),
        wallPlinth = RgbColor(0.055f, 0.040f, 0.125f),
        wallBody = RgbColor(0.105f, 0.078f, 0.215f),
        wallCap = RgbColor(0.155f, 0.118f, 0.300f),
        neonTrim = RgbColor(1.00f, 0.18f, 0.88f),
        waterDeep = RgbColor(0.04f, 0.66f, 1.00f),
        conduitGlow = RgbColor(0.88f, 0.22f, 1.00f),
        crystalAccent = RgbColor(1.00f, 0.34f, 0.88f),
        torchGlow = RgbColor(1.45f, 0.48f, 0.52f),
        outerDeckEven = RgbColor(0.025f, 0.018f, 0.060f),
        outerDeckOdd = RgbColor(0.036f, 0.025f, 0.084f),
        fogColor = RgbColor(0.018f, 0.012f, 0.048f),
      ),
      // 3: Solar Foundry (Obsidian Bronze & Molten Gold — Screenshot 4)
      SectorPalette(
        biomeName = "SOLAR FOUNDRY",
        floorEven = RgbColor(0.110f, 0.082f, 0.068f),
        floorOdd = RgbColor(0.158f, 0.118f, 0.095f),
        wallPlinth = RgbColor(0.068f, 0.048f, 0.040f),
        wallBody = RgbColor(0.128f, 0.092f, 0.076f),
        wallCap = RgbColor(0.190f, 0.138f, 0.110f),
        neonTrim = RgbColor(1.00f, 0.68f, 0.08f),
        waterDeep = RgbColor(0.04f, 0.64f, 0.82f),
        conduitGlow = RgbColor(1.00f, 0.58f, 0.10f),
        crystalAccent = RgbColor(1.00f, 0.84f, 0.22f),
        torchGlow = RgbColor(1.55f, 0.66f, 0.16f),
        outerDeckEven = RgbColor(0.038f, 0.024f, 0.020f),
        outerDeckOdd = RgbColor(0.052f, 0.034f, 0.028f),
        fogColor = RgbColor(0.028f, 0.016f, 0.014f),
      ),
      // 4: Crimson Core (Charred Obsidian & Crimson Laser)
      SectorPalette(
        biomeName = "CRIMSON CORE",
        floorEven = RgbColor(0.105f, 0.065f, 0.108f),
        floorOdd = RgbColor(0.148f, 0.092f, 0.148f),
        wallPlinth = RgbColor(0.068f, 0.038f, 0.068f),
        wallBody = RgbColor(0.125f, 0.070f, 0.115f),
        wallCap = RgbColor(0.185f, 0.105f, 0.165f),
        neonTrim = RgbColor(1.00f, 0.22f, 0.40f),
        waterDeep = RgbColor(0.04f, 0.70f, 0.96f),
        conduitGlow = RgbColor(1.00f, 0.34f, 0.28f),
        crystalAccent = RgbColor(1.00f, 0.38f, 0.56f),
        torchGlow = RgbColor(1.50f, 0.68f, 0.20f),
        outerDeckEven = RgbColor(0.035f, 0.018f, 0.038f),
        outerDeckOdd = RgbColor(0.048f, 0.026f, 0.052f),
        fogColor = RgbColor(0.025f, 0.012f, 0.028f),
      ),
      // 5: Prismatic Abyss (Abyssal Cobalt & Aurora Cyan)
      SectorPalette(
        biomeName = "PRISMATIC ABYSS",
        floorEven = RgbColor(0.062f, 0.102f, 0.205f),
        floorOdd = RgbColor(0.092f, 0.148f, 0.285f),
        wallPlinth = RgbColor(0.042f, 0.068f, 0.145f),
        wallBody = RgbColor(0.082f, 0.125f, 0.245f),
        wallCap = RgbColor(0.125f, 0.185f, 0.345f),
        neonTrim = RgbColor(0.10f, 0.92f, 1.00f),
        waterDeep = RgbColor(0.06f, 0.76f, 0.86f),
        conduitGlow = RgbColor(0.18f, 0.98f, 0.72f),
        crystalAccent = RgbColor(0.42f, 0.82f, 1.00f),
        torchGlow = RgbColor(1.45f, 0.64f, 0.38f),
        outerDeckEven = RgbColor(0.020f, 0.032f, 0.072f),
        outerDeckOdd = RgbColor(0.028f, 0.046f, 0.098f),
        fogColor = RgbColor(0.014f, 0.022f, 0.056f),
      ),
    )

  fun forLevel(index: Int): SectorPalette = palettes[index.mod(palettes.size)]
}

data class PingWave(
  val id: Long,
  val origin: Vec2,
  val currentRadius: Float,
  val maxRadius: Float,
  val expandSpeed: Float,
  val residualDuration: Float,
  val kind: WaveKind = WaveKind.SONAR,
) {
  val trailLength: Float
    get() = expandSpeed * residualDuration

  val endRadius: Float
    get() = maxRadius + trailLength

  val isFinished: Boolean
    get() = currentRadius >= endRadius
}

data class SplashDroplet(
  val x: Float,
  val y: Float,
  val z: Float,
  val vx: Float,
  val vy: Float,
  val vz: Float,
  val age: Float,
  val lifetime: Float,
  val isBright: Boolean,
)

data class ResonanceShardSnapshot(
  val id: Int,
  val position: Vec2,
)

data class EnemySnapshot(
  val id: Int,
  val position: Vec2,
  val facingAngleRad: Float,
  val state: EnemyAlertState,
  val speedFraction: Float,
  val isEchoTagged: Boolean = false,
)

data class EnemySpec(
  val id: Int,
  val waypoints: List<GridCell>,
)

data class LevelDefinition(
  val index: Int,
  val codeName: String,
  val cols: Int,
  val rows: Int,
  val cells: List<CellType>,
  val playerStart: GridCell,
  val exitCell: GridCell,
  val enemies: List<EnemySpec>,
  val palette: SectorPalette = SectorPalettes.forLevel(index),
) {
  fun cellAt(col: Int, row: Int): CellType {
    if (col !in 0 until cols || row !in 0 until rows) return CellType.WALL
    return cells[row * cols + col]
  }

  fun isWalkable(col: Int, row: Int): Boolean = cellAt(col, row) != CellType.WALL

  fun isWater(col: Int, row: Int): Boolean = cellAt(col, row) == CellType.WATER
}

/**
 * Lock-free 60fps snapshot consumed directly by OpenGL EchoRenderer without triggering Compose recomposition.
 */
data class RenderSnapshot(
  val isStartScreen: Boolean = false,
  val levelIndex: Int = 0,
  val levelCols: Int = 18,
  val levelRows: Int = 13,
  val cells: List<CellType> = emptyList(),
  val palette: SectorPalette = SectorPalettes.forLevel(0),
  val playerPos: Vec2 = Vec2(1.5f, 1.5f),
  val playerFacingRad: Float = 0f,
  val playerSpeedFraction: Float = 0f,
  val isSneaking: Boolean = false,
  val exitPos: Vec2 = Vec2(16.5f, 1.5f),
  val isExitUnlocked: Boolean = true,
  val shards: List<ResonanceShardSnapshot> = emptyList(),
  val enemies: List<EnemySnapshot> = emptyList(),
  val activeWaves: List<PingWave> = emptyList(),
  val droplets: List<SplashDroplet> = emptyList(),
)

/**
 * Discrete HUD state collected by Compose UI at low frequency to keep the UI thread idle during 3D rendering.
 */
data class EchoUiState(
  val status: GameStatus = GameStatus.START,
  val levelIndex: Int = 0,
  val levelCount: Int = 24,
  val levelCodeName: String = "SECTOR 01 // FLOODED THRESHOLD",
  val biomeName: String = "CYBER CISTERN",
  val isSneaking: Boolean = false,
  val isInWater: Boolean = false,
  val splashWarningActive: Boolean = false,
  val detectionMeter: Float = 0f,
  val noiseLevel: Float = 0f,
  val shardsCollected: Int = 0,
  val shardsTotal: Int = 3,
  val isExitUnlocked: Boolean = false,
  val portalHintActive: Boolean = false,
  val pingCooldownFraction: Float = 0f,
  val pingsUsed: Int = 0,
  val splashesMade: Int = 0,
  val elapsedSeconds: Int = 0,
  val isMuted: Boolean = false,
  val isFirstPingHintVisible: Boolean = true,
)
