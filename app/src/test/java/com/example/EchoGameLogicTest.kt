package com.example

import com.example.audio.SoundEngine
import com.example.game.CellType
import com.example.game.EchoViewModel
import com.example.game.EnemySpec
import com.example.game.GridCell
import com.example.game.GridPathfinder
import com.example.game.LevelDefinition
import com.example.game.LevelRepository
import com.example.game.Vec2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EchoGameLogicTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `all 24 levels have reachable exit and walkable sentinel waypoints`() {
    assertTrue("Expected more than 20 levels", LevelRepository.levels.size > 20)
    assertEquals(24, LevelRepository.levels.size)
    for (level in LevelRepository.levels) {
      assertEquals(level.cols * level.rows, level.cells.size)
      val path = GridPathfinder.calculatePath(level, level.playerStart.center(), level.exitCell.center())
      assertTrue("${level.codeName} should have a reachable exit", path.reachable)
      for (enemy in level.enemies) {
        assertTrue("${level.codeName} enemy ${enemy.id} needs waypoints", enemy.waypoints.isNotEmpty())
        val firstSpawnDist = enemy.waypoints.first().center().distanceTo(level.playerStart.center())
        assertTrue(
          "${level.codeName} enemy ${enemy.id} spawns too close to player ($firstSpawnDist)",
          firstSpawnDist >= 4.0f,
        )
        for (wp in enemy.waypoints) {
          assertTrue("${level.codeName} waypoint $wp must be walkable", level.isWalkable(wp.col, wp.row))
        }
      }
    }
  }

  @Test
  fun `walls force longer acoustic path than straight-line distance`() {
    val level = LevelRepository.levels.first()
    val leftOfWall = Vec2(5.5f, 1.5f)
    val rightOfWall = Vec2(8.5f, 1.5f)

    val straightDistance = leftOfWall.distanceTo(rightOfWall)
    val pathResult = GridPathfinder.calculatePath(level, leftOfWall, rightOfWall)

    assertTrue(pathResult.reachable)
    assertTrue(
      "Path distance (${pathResult.pathDistance}) should exceed straight distance ($straightDistance)",
      pathResult.pathDistance > straightDistance + 2f,
    )
    assertFalse(GridPathfinder.hasLineOfSight(level, leftOfWall, rightOfWall))
  }

  @Test
  fun `sealed room blocks sound completely`() {
    val sealed =
      LevelDefinition(
        index = 0,
        codeName = "SEALED",
        cols = 5,
        rows = 5,
        cells =
          listOf(
            CellType.WALL, CellType.WALL, CellType.WALL, CellType.WALL, CellType.WALL,
            CellType.WALL, CellType.EMPTY, CellType.WALL, CellType.EMPTY, CellType.WALL,
            CellType.WALL, CellType.EMPTY, CellType.WALL, CellType.EMPTY, CellType.WALL,
            CellType.WALL, CellType.EMPTY, CellType.WALL, CellType.EXIT, CellType.WALL,
            CellType.WALL, CellType.WALL, CellType.WALL, CellType.WALL, CellType.WALL,
          ),
        playerStart = GridCell(1, 1),
        exitCell = GridCell(3, 3),
        enemies = listOf(EnemySpec(1, listOf(GridCell(3, 1)))),
      )

    val result = GridPathfinder.calculatePath(sealed, Vec2(1.5f, 1.5f), Vec2(3.5f, 1.5f))
    assertFalse(result.reachable)
    assertEquals(Float.POSITIVE_INFINITY, result.pathDistance, 0.001f)
  }

  @Test
  fun `sneaking prevents loud splashes in water puddles`() = runTest(testDispatcher) {
    val sound = SoundEngine().apply { isMuted = true }
    val vm = EchoViewModel(sound)
    vm.startGame()
    vm.toggleSneak()
    assertTrue(vm.uiState.value.isSneaking)

    vm.onJoystickMoved(Vec2(1f, 0.4f).normalized())
    advanceTimeBy(1200)

    assertEquals(0, vm.uiState.value.splashesMade)
    assertFalse(vm.uiState.value.splashWarningActive)
  }

  @Test
  fun `each sector spawns 3 Resonance Shards and locks exit until collected`() = runTest(testDispatcher) {
    val sound = SoundEngine().apply { isMuted = true }
    val vm = EchoViewModel(sound)
    for (idx in LevelRepository.levels.indices) {
      vm.selectLevel(idx)
      assertEquals(3, vm.uiState.value.shardsTotal)
      assertEquals(0, vm.uiState.value.shardsCollected)
      assertFalse(vm.uiState.value.isExitUnlocked)
      assertEquals(3, vm.renderSnapshot.shards.size)
    }
  }
}
