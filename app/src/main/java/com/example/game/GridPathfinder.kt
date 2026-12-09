package com.example.game

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sqrt

data class NavPathResult(
  val reachable: Boolean,
  val pathDistance: Float,
  val waypoints: List<Vec2>,
)

/**
 * Grid-based navigation solver replicating NavMesh path distance:
 * - Walls completely block sound and movement; sound must travel around doorways.
 * - Uses 8-directional Dijkstra with corner-cutting prevention so diagonal movement never clips walls.
 */
object GridPathfinder {
  private val directions = arrayOf(
    intArrayOf(1, 0),
    intArrayOf(-1, 0),
    intArrayOf(0, 1),
    intArrayOf(0, -1),
    intArrayOf(1, 1),
    intArrayOf(1, -1),
    intArrayOf(-1, 1),
    intArrayOf(-1, -1),
  )

  fun toCell(pos: Vec2, level: LevelDefinition): GridCell {
    val col = floor(pos.x).toInt().coerceIn(0, level.cols - 1)
    val row = floor(pos.y).toInt().coerceIn(0, level.rows - 1)
    return GridCell(col, row)
  }

  fun calculatePath(
    level: LevelDefinition,
    fromPos: Vec2,
    toPos: Vec2,
    maxDistance: Float = Float.POSITIVE_INFINITY,
  ): NavPathResult {
    val start = toCell(fromPos, level)
    val goal = toCell(toPos, level)
    if (!level.isWalkable(start.col, start.row) || !level.isWalkable(goal.col, goal.row)) {
      return NavPathResult(reachable = false, pathDistance = Float.POSITIVE_INFINITY, waypoints = emptyList())
    }
    if (start == goal) {
      return NavPathResult(
        reachable = true,
        pathDistance = fromPos.distanceTo(toPos),
        waypoints = listOf(toPos),
      )
    }

    val total = level.cols * level.rows
    val dist = FloatArray(total) { Float.POSITIVE_INFINITY }
    val parent = IntArray(total) { -1 }
    val visited = BooleanArray(total)

    val startIdx = start.row * level.cols + start.col
    val goalIdx = goal.row * level.cols + goal.col
    dist[startIdx] = 0f

    val queue = PriorityQueue<Pair<Int, Float>>(compareBy { it.second })
    queue.add(startIdx to 0f)

    while (queue.isNotEmpty()) {
      val (currentIdx, currentDist) = queue.poll() ?: break
      if (visited[currentIdx]) continue
      visited[currentIdx] = true

      if (currentDist > maxDistance) {
        return NavPathResult(reachable = false, pathDistance = Float.POSITIVE_INFINITY, waypoints = emptyList())
      }
      if (currentIdx == goalIdx) {
        val points = reconstructWaypoints(level, parent, startIdx, goalIdx, toPos)
        return NavPathResult(reachable = true, pathDistance = currentDist, waypoints = points)
      }

      val cCol = currentIdx % level.cols
      val cRow = currentIdx / level.cols

      for (dir in directions) {
        val dx = dir[0]
        val dy = dir[1]
        val nCol = cCol + dx
        val nRow = cRow + dy
        if (!level.isWalkable(nCol, nRow)) continue

        // Prevent corner cutting across diagonal wall edges.
        if (dx != 0 && dy != 0) {
          if (!level.isWalkable(cCol + dx, cRow) || !level.isWalkable(cCol, cRow + dy)) {
            continue
          }
        }

        val stepCost = if (dx != 0 && dy != 0) SQRT_2 else 1f
        val nextDist = currentDist + stepCost
        if (nextDist > maxDistance) continue

        val nIdx = nRow * level.cols + nCol
        if (nextDist < dist[nIdx]) {
          dist[nIdx] = nextDist
          parent[nIdx] = currentIdx
          queue.add(nIdx to nextDist)
        }
      }
    }

    return NavPathResult(reachable = false, pathDistance = Float.POSITIVE_INFINITY, waypoints = emptyList())
  }

  /**
   * Line-of-sight check between two world positions using fine ray marching against WALL cells.
   */
  fun hasLineOfSight(level: LevelDefinition, from: Vec2, to: Vec2): Boolean {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val totalDist = hypot(dx, dy)
    if (totalDist < 0.05f) return true

    val steps = (totalDist / 0.15f).toInt().coerceAtLeast(1)
    for (i in 1 until steps) {
      val t = i.toFloat() / steps
      val px = from.x + dx * t
      val py = from.y + dy * t
      val col = floor(px).toInt()
      val row = floor(py).toInt()
      if (!level.isWalkable(col, row)) {
        return false
      }
    }
    return true
  }

  private fun reconstructWaypoints(
    level: LevelDefinition,
    parent: IntArray,
    startIdx: Int,
    goalIdx: Int,
    exactGoal: Vec2,
  ): List<Vec2> {
    val indices = mutableListOf<Int>()
    var cur = goalIdx
    while (cur != -1 && cur != startIdx) {
      indices.add(cur)
      cur = parent[cur]
    }
    indices.reverse()

    if (indices.isEmpty()) return listOf(exactGoal)
    val result = indices.mapIndexed { idx, cellIdx ->
      if (idx == indices.lastIndex) {
        exactGoal
      } else {
        val c = cellIdx % level.cols
        val r = cellIdx / level.cols
        Vec2(c + 0.5f, r + 0.5f)
      }
    }
    // Trim redundant collinear steps cleanly for smoother steering.
    return if (result.size <= 2) result else simplifyCollinear(result)
  }

  private fun simplifyCollinear(points: List<Vec2>): List<Vec2> {
    if (points.size <= 2) return points
    val simplified = mutableListOf(points.first())
    for (i in 1 until points.lastIndex) {
      val prev = simplified.last()
      val curr = points[i]
      val next = points[i + 1]
      val cross = abs((curr.x - prev.x) * (next.y - curr.y) - (curr.y - prev.y) * (next.x - curr.x))
      if (cross > 0.02f) {
        simplified.add(curr)
      }
    }
    simplified.add(points.last())
    return simplified
  }

  private val SQRT_2 = sqrt(2f)
}
