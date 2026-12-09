package com.example.gl

import android.opengl.GLES30
import com.example.game.CellType
import com.example.game.RenderSnapshot
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class GlMesh(
  private val vaoId: Int,
  private val vboId: Int,
  val vertexCount: Int,
) {
  fun draw() {
    if (vertexCount <= 0) return
    GLES30.glBindVertexArray(vaoId)
    GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
    GLES30.glBindVertexArray(0)
  }

  fun dispose() {
    GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
    GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
  }
}

data class LevelBatchMeshes(
  val dryFloorMesh: GlMesh,
  val waterMesh: GlMesh,
  val wallsAndPropsMesh: GlMesh,
  val torchPositions: List<FloatArray>,
) {
  fun dispose() {
    dryFloorMesh.dispose()
    waterMesh.dispose()
    wallsAndPropsMesh.dispose()
  }
}

/**
 * Procedural 3D mesh generator with per-vertex color & material type (12 floats per vertex):
 * [pos.xyz, normal.xyz, uv.uv, color.rgb, matType]
 * Batching the entire level into 3 static VBOs reduces per-frame draw calls from ~400 down to 3
 * while adding biome colors, glowing crystals, floor conduits, lantern sconces, and lush water basins.
 */
object MeshFactory {

  private class VertexCollector(initialCapacityFloats: Int = 4096) {
    private var data = FloatArray(initialCapacityFloats)
    private var size = 0

    fun pushVertex(
      x: Float, y: Float, z: Float,
      nx: Float, ny: Float, nz: Float,
      u: Float, v: Float,
      r: Float, g: Float, b: Float,
      matType: Float,
    ) {
      if (size + 12 > data.size) {
        data = data.copyOf(data.size * 2)
      }
      data[size++] = x; data[size++] = y; data[size++] = z
      data[size++] = nx; data[size++] = ny; data[size++] = nz
      data[size++] = u; data[size++] = v
      data[size++] = r; data[size++] = g; data[size++] = b
      data[size++] = matType
    }

    fun addQuadXZ(
      cx: Float, y: Float, cz: Float,
      sx: Float, sz: Float,
      r: Float, g: Float, b: Float,
      matType: Float,
    ) {
      val hx = sx * 0.5f
      val hz = sz * 0.5f
      pushVertex(cx - hx, y, cz + hz, 0f, 1f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(cx + hx, y, cz + hz, 0f, 1f, 0f, 1f, 0f, r, g, b, matType)
      pushVertex(cx + hx, y, cz - hz, 0f, 1f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(cx - hx, y, cz + hz, 0f, 1f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(cx + hx, y, cz - hz, 0f, 1f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(cx - hx, y, cz - hz, 0f, 1f, 0f, 0f, 1f, r, g, b, matType)
    }

    fun addBox(
      cx: Float, cy: Float, cz: Float,
      sx: Float, sy: Float, sz: Float,
      r: Float, g: Float, b: Float,
      matType: Float,
      includeBottom: Boolean = false,
    ) {
      val hx = sx * 0.5f
      val hy = sy * 0.5f
      val hz = sz * 0.5f
      val x0 = cx - hx; val x1 = cx + hx
      val y0 = cy - hy; val y1 = cy + hy
      val z0 = cz - hz; val z1 = cz + hz

      // Front (+Z)
      pushVertex(x0, y0, z1, 0f, 0f, 1f, 0f, 0f, r, g, b, matType)
      pushVertex(x1, y0, z1, 0f, 0f, 1f, 1f, 0f, r, g, b, matType)
      pushVertex(x1, y1, z1, 0f, 0f, 1f, 1f, 1f, r, g, b, matType)
      pushVertex(x0, y0, z1, 0f, 0f, 1f, 0f, 0f, r, g, b, matType)
      pushVertex(x1, y1, z1, 0f, 0f, 1f, 1f, 1f, r, g, b, matType)
      pushVertex(x0, y1, z1, 0f, 0f, 1f, 0f, 1f, r, g, b, matType)

      // Back (-Z)
      pushVertex(x1, y0, z0, 0f, 0f, -1f, 0f, 0f, r, g, b, matType)
      pushVertex(x0, y0, z0, 0f, 0f, -1f, 1f, 0f, r, g, b, matType)
      pushVertex(x0, y1, z0, 0f, 0f, -1f, 1f, 1f, r, g, b, matType)
      pushVertex(x1, y0, z0, 0f, 0f, -1f, 0f, 0f, r, g, b, matType)
      pushVertex(x0, y1, z0, 0f, 0f, -1f, 1f, 1f, r, g, b, matType)
      pushVertex(x1, y1, z0, 0f, 0f, -1f, 0f, 1f, r, g, b, matType)

      // Left (-X)
      pushVertex(x0, y0, z0, -1f, 0f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(x0, y0, z1, -1f, 0f, 0f, 1f, 0f, r, g, b, matType)
      pushVertex(x0, y1, z1, -1f, 0f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(x0, y0, z0, -1f, 0f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(x0, y1, z1, -1f, 0f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(x0, y1, z0, -1f, 0f, 0f, 0f, 1f, r, g, b, matType)

      // Right (+X)
      pushVertex(x1, y0, z1, 1f, 0f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(x1, y0, z0, 1f, 0f, 0f, 1f, 0f, r, g, b, matType)
      pushVertex(x1, y1, z0, 1f, 0f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(x1, y0, z1, 1f, 0f, 0f, 0f, 0f, r, g, b, matType)
      pushVertex(x1, y1, z0, 1f, 0f, 0f, 1f, 1f, r, g, b, matType)
      pushVertex(x1, y1, z1, 1f, 0f, 0f, 0f, 1f, r, g, b, matType)

      // Top (+Y)
      pushVertex(x0, y1, z1, 0f, 1f, 0f, 0f, 0f, r * 1.12f, g * 1.12f, b * 1.12f, matType)
      pushVertex(x1, y1, z1, 0f, 1f, 0f, 1f, 0f, r * 1.12f, g * 1.12f, b * 1.12f, matType)
      pushVertex(x1, y1, z0, 0f, 1f, 0f, 1f, 1f, r * 1.12f, g * 1.12f, b * 1.12f, matType)
      pushVertex(x0, y1, z1, 0f, 1f, 0f, 0f, 0f, r * 1.12f, g * 1.12f, b * 1.12f, matType)
      pushVertex(x1, y1, z0, 0f, 1f, 0f, 1f, 1f, r * 1.12f, g * 1.12f, b * 1.12f, matType)
      pushVertex(x0, y1, z0, 0f, 1f, 0f, 0f, 1f, r * 1.12f, g * 1.12f, b * 1.12f, matType)

      if (includeBottom) {
        pushVertex(x0, y0, z0, 0f, -1f, 0f, 0f, 0f, r, g, b, matType)
        pushVertex(x1, y0, z0, 0f, -1f, 0f, 1f, 0f, r, g, b, matType)
        pushVertex(x1, y0, z1, 0f, -1f, 0f, 1f, 1f, r, g, b, matType)
        pushVertex(x0, y0, z0, 0f, -1f, 0f, 0f, 0f, r, g, b, matType)
        pushVertex(x1, y0, z1, 0f, -1f, 0f, 1f, 1f, r, g, b, matType)
        pushVertex(x0, y0, z1, 0f, -1f, 0f, 0f, 1f, r, g, b, matType)
      }
    }

    fun addCrystalSpire(
      cx: Float,
      baseY: Float,
      cz: Float,
      radius: Float,
      height: Float,
      r: Float,
      g: Float,
      b: Float,
      matType: Float = 2f,
    ) {
      val apexY = baseY + height
      val p0 = floatArrayOf(cx + radius, baseY, cz)
      val p1 = floatArrayOf(cx, baseY, cz + radius)
      val p2 = floatArrayOf(cx - radius, baseY, cz)
      val p3 = floatArrayOf(cx, baseY, cz - radius)
      val apex = floatArrayOf(cx, apexY, cz)

      fun tri(a: FloatArray, bPt: FloatArray, c: FloatArray) {
        val ux = bPt[0] - a[0]; val uy = bPt[1] - a[1]; val uz = bPt[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
        nx /= len; ny /= len; nz /= len
        pushVertex(a[0], a[1], a[2], nx, ny, nz, 0.5f, 1f, r, g, b, matType)
        pushVertex(bPt[0], bPt[1], bPt[2], nx, ny, nz, 0f, 0f, r, g, b, matType)
        pushVertex(c[0], c[1], c[2], nx, ny, nz, 1f, 0f, r, g, b, matType)
      }

      tri(apex, p0, p1)
      tri(apex, p1, p2)
      tri(apex, p2, p3)
      tri(apex, p3, p0)
    }

    fun toMesh(): GlMesh = uploadMesh(data.copyOf(size))
  }

  fun createUnitCube(r: Float = 1f, g: Float = 1f, b: Float = 1f, matType: Float = 0f): GlMesh {
    val vc = VertexCollector(36 * 12)
    vc.addBox(0f, 0f, 0f, 1f, 1f, 1f, r, g, b, matType, includeBottom = true)
    return vc.toMesh()
  }

  /**
   * Low-poly UV sphere used for menacing floating sentinel security orbs.
   */
  fun createUnitSphere(latSegments: Int = 8, lonSegments: Int = 12): GlMesh {
    val vc = VertexCollector(latSegments * lonSegments * 6 * 12)
    val radius = 0.5f
    for (i in 0 until latSegments) {
      val theta0 = (PI * i / latSegments).toFloat()
      val theta1 = (PI * (i + 1) / latSegments).toFloat()
      val y0 = cos(theta0) * radius
      val r0 = sin(theta0) * radius
      val y1 = cos(theta1) * radius
      val r1 = sin(theta1) * radius

      for (j in 0 until lonSegments) {
        val phi0 = (2.0 * PI * j / lonSegments).toFloat()
        val phi1 = (2.0 * PI * (j + 1) / lonSegments).toFloat()

        val x00 = cos(phi0) * r0; val z00 = sin(phi0) * r0
        val x10 = cos(phi1) * r0; val z10 = sin(phi1) * r0
        val x01 = cos(phi0) * r1; val z01 = sin(phi0) * r1
        val x11 = cos(phi1) * r1; val z11 = sin(phi1) * r1

        fun pushSpherePt(px: Float, py: Float, pz: Float, u: Float, v: Float) {
          val len = sqrt(px * px + py * py + pz * pz).coerceAtLeast(1e-4f)
          vc.pushVertex(px, py, pz, px / len, py / len, pz / len, u, v, 1f, 1f, 1f, 0f)
        }

        pushSpherePt(x00, y0, z00, j / lonSegments.toFloat(), i / latSegments.toFloat())
        pushSpherePt(x01, y1, z01, j / lonSegments.toFloat(), (i + 1) / latSegments.toFloat())
        pushSpherePt(x11, y1, z11, (j + 1) / lonSegments.toFloat(), (i + 1) / latSegments.toFloat())

        pushSpherePt(x00, y0, z00, j / lonSegments.toFloat(), i / latSegments.toFloat())
        pushSpherePt(x11, y1, z11, (j + 1) / lonSegments.toFloat(), (i + 1) / latSegments.toFloat())
        pushSpherePt(x10, y0, z10, (j + 1) / lonSegments.toFloat(), i / latSegments.toFloat())
      }
    }
    return vc.toMesh()
  }

  fun createOctahedron(r: Float = 0.25f, g: Float = 1f, b: Float = 0.48f, matType: Float = 2f): GlMesh {
    val top = floatArrayOf(0f, 0.65f, 0f)
    val bot = floatArrayOf(0f, -0.65f, 0f)
    val p0 = floatArrayOf(0.42f, 0f, 0f)
    val p1 = floatArrayOf(0f, 0f, 0.42f)
    val p2 = floatArrayOf(-0.42f, 0f, 0f)
    val p3 = floatArrayOf(0f, 0f, -0.42f)

    val vc = VertexCollector(24 * 12)
    fun addTri(a: FloatArray, bPt: FloatArray, c: FloatArray) {
      val ux = bPt[0] - a[0]; val uy = bPt[1] - a[1]; val uz = bPt[2] - a[2]
      val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
      var nx = uy * vz - uz * vy
      var ny = uz * vx - ux * vz
      var nz = ux * vy - uy * vx
      val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-4f)
      nx /= len; ny /= len; nz /= len
      vc.pushVertex(a[0], a[1], a[2], nx, ny, nz, 0.5f, 1f, r, g, b, matType)
      vc.pushVertex(bPt[0], bPt[1], bPt[2], nx, ny, nz, 0f, 0f, r, g, b, matType)
      vc.pushVertex(c[0], c[1], c[2], nx, ny, nz, 1f, 0f, r, g, b, matType)
    }
    addTri(top, p0, p1); addTri(top, p1, p2); addTri(top, p2, p3); addTri(top, p3, p0)
    addTri(bot, p1, p0); addTri(bot, p2, p1); addTri(bot, p3, p2); addTri(bot, p0, p3)
    return vc.toMesh()
  }

  /**
   * Sculpted octagonal tapered limb/armor segment for sleek cyber-operative silhouettes.
   */
  fun createTaperedLimb(topScale: Float = 1.0f, bottomScale: Float = 0.72f): GlMesh {
    val vc = VertexCollector(8 * 12 * 12)
    val segs = 8
    val hy = 0.5f
    val rx = 0.5f
    for (i in 0 until segs) {
      val a0 = (2.0 * PI * i / segs).toFloat()
      val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
      val c0 = cos(a0); val s0 = sin(a0)
      val c1 = cos(a1); val s1 = sin(a1)
      val nx = cos((a0 + a1) * 0.5f)
      val nz = sin((a0 + a1) * 0.5f)

      val tx0 = c0 * rx * topScale; val tz0 = s0 * rx * topScale
      val tx1 = c1 * rx * topScale; val tz1 = s1 * rx * topScale
      val bx0 = c0 * rx * bottomScale; val bz0 = s0 * rx * bottomScale
      val bx1 = c1 * rx * bottomScale; val bz1 = s1 * rx * bottomScale

      vc.pushVertex(bx0, -hy, bz0, nx, 0f, nz, 0f, 0f, 1f, 1f, 1f, 0f)
      vc.pushVertex(bx1, -hy, bz1, nx, 0f, nz, 1f, 0f, 1f, 1f, 1f, 0f)
      vc.pushVertex(tx1, hy, tz1, nx, 0f, nz, 1f, 1f, 1f, 1f, 1f, 0f)

      vc.pushVertex(bx0, -hy, bz0, nx, 0f, nz, 0f, 0f, 1f, 1f, 1f, 0f)
      vc.pushVertex(tx1, hy, tz1, nx, 0f, nz, 1f, 1f, 1f, 1f, 1f, 0f)
      vc.pushVertex(tx0, hy, tz0, nx, 0f, nz, 0f, 1f, 1f, 1f, 1f, 0f)

      // Top & bottom caps
      vc.pushVertex(0f, hy, 0f, 0f, 1f, 0f, 0.5f, 0.5f, 1f, 1f, 1f, 0f)
      vc.pushVertex(tx0, hy, tz0, 0f, 1f, 0f, 0f, 0f, 1f, 1f, 1f, 0f)
      vc.pushVertex(tx1, hy, tz1, 0f, 1f, 0f, 1f, 0f, 1f, 1f, 1f, 0f)

      vc.pushVertex(0f, -hy, 0f, 0f, -1f, 0f, 0.5f, 0.5f, 1f, 1f, 1f, 0f)
      vc.pushVertex(bx1, -hy, bz1, 0f, -1f, 0f, 1f, 0f, 1f, 1f, 1f, 0f)
      vc.pushVertex(bx0, -hy, bz0, 0f, -1f, 0f, 0f, 0f, 1f, 1f, 1f, 0f)
    }
    return vc.toMesh()
  }

  /**
   * Swept translucent sentinel spotlight wedge projecting forward along +Z (origin at 0,0,0 -> z = length).
   */
  fun createVisionCone(halfAngleRad: Float = 0.68f, length: Float = 4.6f, segments: Int = 14): GlMesh {
    val vc = VertexCollector(segments * 3 * 12)
    for (i in 0 until segments) {
      val t0 = -halfAngleRad + (2f * halfAngleRad * i / segments)
      val t1 = -halfAngleRad + (2f * halfAngleRad * (i + 1) / segments)
      val x0 = sin(t0) * length
      val z0 = cos(t0) * length
      val x1 = sin(t1) * length
      val z1 = cos(t1) * length
      vc.pushVertex(0f, 0.02f, 0f, 0f, 1f, 0f, 0.5f, 0f, 1f, 1f, 1f, 2f)
      vc.pushVertex(x0, 0f, z0, 0f, 1f, 0f, 0f, 1f, 1f, 1f, 1f, 2f)
      vc.pushVertex(x1, 0f, z1, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 1f, 2f)
    }
    return vc.toMesh()
  }

  fun createRing(segments: Int = 48, innerRatio: Float = 0.84f): GlMesh {
    val vc = VertexCollector(segments * 6 * 12)
    for (i in 0 until segments) {
      val a0 = (2.0 * PI * i / segments).toFloat()
      val a1 = (2.0 * PI * (i + 1) / segments).toFloat()
      val c0 = cos(a0); val s0 = sin(a0)
      val c1 = cos(a1); val s1 = sin(a1)

      vc.pushVertex(c0 * innerRatio, 0f, s0 * innerRatio, 0f, 1f, 0f, 0f, 0f, 1f, 1f, 1f, 2f)
      vc.pushVertex(c0, 0f, s0, 0f, 1f, 0f, 1f, 0f, 1f, 1f, 1f, 2f)
      vc.pushVertex(c1, 0f, s1, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 1f, 2f)

      vc.pushVertex(c0 * innerRatio, 0f, s0 * innerRatio, 0f, 1f, 0f, 0f, 0f, 1f, 1f, 1f, 2f)
      vc.pushVertex(c1, 0f, s1, 0f, 1f, 0f, 1f, 1f, 1f, 1f, 1f, 2f)
      vc.pushVertex(c1 * innerRatio, 0f, s1 * innerRatio, 0f, 1f, 0f, 0f, 1f, 1f, 1f, 1f, 2f)
    }
    return vc.toMesh()
  }

  fun buildLevelBatches(state: RenderSnapshot): LevelBatchMeshes {
    val pal = state.palette
    val dryVc = VertexCollector(18000)
    val waterVc = VertexCollector(8000)
    val wallVc = VertexCollector(38000)
    val torches = mutableListOf<FloatArray>()

    fun cellAt(c: Int, r: Int): CellType {
      if (c !in 0 until state.levelCols || r !in 0 until state.levelRows) return CellType.WALL
      return state.cells[r * state.levelCols + c]
    }

    for (r in 0 until state.levelRows) {
      for (c in 0 until state.levelCols) {
        val cell = cellAt(c, r)
        val cx = c + 0.5f
        val cz = r + 0.5f

        when (cell) {
          CellType.WATER -> {
            // Sunken vivid biome water basin + colorful glowing lily-pads, stones & neon puddle curbs
            waterVc.addQuadXZ(cx, -0.055f, cz, 1.0f, 1.0f, pal.waterDeep.r, pal.waterDeep.g, pal.waterDeep.b, 1f)

            val hash = c * 7 + r * 13
            if (hash % 5 == 0) {
              dryVc.addBox(cx + 0.16f, -0.025f, cz - 0.12f, 0.34f, 0.06f, 0.30f, 0.22f, 0.42f, 0.34f, 0f)
            } else if (hash % 6 == 2) {
              dryVc.addBox(
                cx - 0.14f,
                -0.032f,
                cz + 0.14f,
                0.24f,
                0.035f,
                0.24f,
                pal.crystalAccent.r,
                pal.crystalAccent.g,
                pal.crystalAccent.b,
                2f,
              )
            }

            // Crisp neon-rimmed glowing puddle curbs where water meets dry floor
            val curbR = pal.wallCap.r * 0.92f
            val curbG = pal.wallCap.g * 0.92f
            val curbB = pal.wallCap.b * 0.92f
            if (cellAt(c + 1, r) == CellType.EMPTY) {
              dryVc.addBox(cx + 0.48f, -0.01f, cz, 0.06f, 0.07f, 1.0f, curbR, curbG, curbB, 0f)
              dryVc.addQuadXZ(cx + 0.46f, 0.028f, cz, 0.045f, 0.96f, 0.35f, 0.96f, 1.0f, 2f)
            }
            if (cellAt(c - 1, r) == CellType.EMPTY) {
              dryVc.addBox(cx - 0.48f, -0.01f, cz, 0.06f, 0.07f, 1.0f, curbR, curbG, curbB, 0f)
              dryVc.addQuadXZ(cx - 0.46f, 0.028f, cz, 0.045f, 0.96f, 0.35f, 0.96f, 1.0f, 2f)
            }
            if (cellAt(c, r + 1) == CellType.EMPTY) {
              dryVc.addBox(cx, -0.01f, cz + 0.48f, 1.0f, 0.07f, 0.06f, curbR, curbG, curbB, 0f)
              dryVc.addQuadXZ(cx, 0.028f, cz + 0.46f, 0.96f, 0.045f, 0.35f, 0.96f, 1.0f, 2f)
            }
            if (cellAt(c, r - 1) == CellType.EMPTY) {
              dryVc.addBox(cx, -0.01f, cz - 0.48f, 1.0f, 0.07f, 0.06f, curbR, curbG, curbB, 0f)
              dryVc.addQuadXZ(cx, 0.028f, cz - 0.46f, 0.96f, 0.045f, 0.35f, 0.96f, 1.0f, 2f)
            }
          }

          CellType.EMPTY, CellType.EXIT -> {
            val isAlt = ((c + r) and 1) == 0
            val tileCol = if (isAlt) pal.floorEven else pal.floorOdd
            dryVc.addQuadXZ(cx, 0f, cz, 1.0f, 1.0f, tileCol.r, tileCol.g, tileCol.b, 0f)

            // Sleek thin glowing sci-fi circuit traces along corridor tiles
            if (cell == CellType.EMPTY) {
              val alongZ = (c % 3 == 1)
              val alongX = (r % 3 == 1)
              if (alongZ) {
                dryVc.addQuadXZ(cx, 0.004f, cz, 0.048f, 1.0f, pal.conduitGlow.r, pal.conduitGlow.g, pal.conduitGlow.b, 2f)
              }
              if (alongX) {
                dryVc.addQuadXZ(cx, 0.004f, cz, 1.0f, 0.048f, pal.conduitGlow.r, pal.conduitGlow.g, pal.conduitGlow.b, 2f)
              }
              if (alongZ && alongX) {
                dryVc.addQuadXZ(cx, 0.006f, cz, 0.16f, 0.16f, pal.crystalAccent.r, pal.crystalAccent.g, pal.crystalAccent.b, 2f)
              }
            }

            if (cell == CellType.EXIT) {
              // Ornate stone-trimmed radiant emerald portal gateway & swirling vortex core
              dryVc.addQuadXZ(cx, 0.008f, cz, 0.98f, 0.98f, 0.10f, 0.96f, 0.52f, 2f)
              wallVc.addBox(cx, 0.07f, cz, 0.96f, 0.14f, 0.96f, 0.08f, 0.24f, 0.18f, 3f)
              wallVc.addBox(cx - 0.41f, 0.96f, cz, 0.20f, 1.88f, 0.26f, 0.10f, 0.22f, 0.18f, 3f)
              wallVc.addBox(cx + 0.41f, 0.96f, cz, 0.20f, 1.88f, 0.26f, 0.10f, 0.22f, 0.18f, 3f)
              wallVc.addBox(cx - 0.33f, 0.96f, cz, 0.06f, 1.72f, 0.28f, 0.16f, 1.00f, 0.54f, 2f)
              wallVc.addBox(cx + 0.33f, 0.96f, cz, 0.06f, 1.72f, 0.28f, 0.16f, 1.00f, 0.54f, 2f)
              wallVc.addBox(cx, 1.94f, cz, 1.04f, 0.22f, 0.30f, 0.10f, 0.24f, 0.19f, 3f)
              wallVc.addBox(cx, 1.86f, cz, 0.92f, 0.08f, 0.32f, 0.24f, 1.00f, 0.60f, 2f)
              // Inner luminous emerald plasma barrier
              wallVc.addBox(cx, 0.96f, cz, 0.58f, 1.66f, 0.07f, 0.12f, 0.98f, 0.56f, 2f)
            }
          }

          CellType.WALL -> {
            // Sculpted armored dungeon wall: plinth + recessed core + corner pilasters + top rail + bright neon bands
            wallVc.addBox(cx, 0.09f, cz, 1.02f, 0.18f, 1.02f, pal.wallPlinth.r, pal.wallPlinth.g, pal.wallPlinth.b, 3f)
            wallVc.addBox(cx, 0.98f, cz, 0.92f, 1.60f, 0.92f, pal.wallBody.r, pal.wallBody.g, pal.wallBody.b, 3f)
            wallVc.addBox(cx, 1.00f, cz, 0.98f, 1.48f, 0.24f, pal.wallCap.r * 0.85f, pal.wallCap.g * 0.85f, pal.wallCap.b * 0.85f, 3f)
            wallVc.addBox(cx, 1.00f, cz, 0.24f, 1.48f, 0.98f, pal.wallCap.r * 0.85f, pal.wallCap.g * 0.85f, pal.wallCap.b * 0.85f, 3f)
            wallVc.addBox(cx, 0.68f, cz, 0.97f, 0.045f, 0.97f, pal.conduitGlow.r, pal.conduitGlow.g, pal.conduitGlow.b, 2f)
            wallVc.addBox(cx, 1.82f, cz, 1.01f, 0.085f, 1.01f, pal.neonTrim.r, pal.neonTrim.g, pal.neonTrim.b, 2f)
            wallVc.addBox(cx, 1.92f, cz, 0.98f, 0.10f, 0.98f, pal.wallCap.r, pal.wallCap.g, pal.wallCap.b, 3f)

            // Raised corner pillar cap + 3-spire glowing crystal clusters on select interior blocks
            val isInterior = c > 0 && c < state.levelCols - 1 && r > 0 && r < state.levelRows - 1
            val isCorner = ((c + r) % 3 == 0) && isInterior
            if (isCorner) {
              wallVc.addBox(cx, 2.08f, cz, 0.56f, 0.24f, 0.56f, pal.wallCap.r, pal.wallCap.g, pal.wallCap.b, 3f)
              if ((c * 3 + r) % 2 == 0) {
                wallVc.addCrystalSpire(cx, 2.20f, cz, 0.16f, 0.56f, pal.crystalAccent.r, pal.crystalAccent.g, pal.crystalAccent.b)
                wallVc.addCrystalSpire(cx + 0.14f, 2.20f, cz - 0.10f, 0.09f, 0.36f, pal.neonTrim.r, pal.neonTrim.g, pal.neonTrim.b)
                wallVc.addCrystalSpire(cx - 0.13f, 2.20f, cz + 0.11f, 0.08f, 0.30f, pal.crystalAccent.r, pal.crystalAccent.g, pal.crystalAccent.b)
              }
            }

            // Place glowing floor-edge crystal clusters nestled flush against select corridor walls (matches screenshots!)
            val hasSouthCorridor = cellAt(c, r + 1) != CellType.WALL
            val hasEastCorridor = cellAt(c + 1, r) != CellType.WALL
            if ((c * 5 + r * 7) % 11 == 0 && (hasSouthCorridor || hasEastCorridor) && isInterior) {
              val fx = if (hasSouthCorridor) cx + 0.22f else cx + 0.62f
              val fz = if (hasSouthCorridor) cz + 0.62f else cz + 0.22f
              wallVc.addCrystalSpire(fx, 0f, fz, 0.14f, 0.66f, pal.crystalAccent.r, pal.crystalAccent.g, pal.crystalAccent.b)
              wallVc.addCrystalSpire(fx - 0.10f, 0f, fz + 0.06f, 0.09f, 0.42f, pal.neonTrim.r, pal.neonTrim.g, pal.neonTrim.b)
              wallVc.addCrystalSpire(fx + 0.10f, 0f, fz - 0.05f, 0.08f, 0.34f, pal.crystalAccent.r, pal.crystalAccent.g, pal.crystalAccent.b)
            }

            // Place biome-colored wall sconces/torches with bright diamond flame spires
            if ((c + r * 3) % 6 == 0 && (hasSouthCorridor || hasEastCorridor) && c > 0 && r > 0 && r < state.levelRows - 1) {
              val tx = if (hasSouthCorridor) cx else cx + 0.56f
              val tz = if (hasSouthCorridor) cz + 0.56f else cz
              wallVc.addBox(tx, 1.14f, tz, 0.10f, 0.20f, 0.10f, 0.22f, 0.18f, 0.16f, 0f)
              wallVc.addCrystalSpire(
                cx = tx,
                baseY = 1.24f,
                cz = tz,
                radius = 0.09f,
                height = 0.24f,
                r = pal.torchGlow.r.coerceAtMost(1.0f),
                g = pal.torchGlow.g.coerceAtMost(1.0f),
                b = pal.torchGlow.b.coerceAtMost(1.0f),
              )
              torches.add(floatArrayOf(tx, 1.35f, tz))
            }
          }
        }
      }
    }

    // Clean dark recessed canal border & pitch-dark void perimeter so the illuminated labyrinth pops
    val pad = 3
    for (r in -pad until state.levelRows + pad) {
      for (c in -pad until state.levelCols + pad) {
        if (c in 0 until state.levelCols && r in 0 until state.levelRows) continue
        val cx = c + 0.5f
        val cz = r + 0.5f
        val isCanalRim = (c in -1..state.levelCols) && (r in -1..state.levelRows)
        if (isCanalRim) {
          waterVc.addQuadXZ(
            cx,
            -0.22f,
            cz,
            1.0f,
            1.0f,
            pal.waterDeep.r * 0.52f,
            pal.waterDeep.g * 0.52f,
            pal.waterDeep.b * 0.58f,
            1f,
          )
        } else {
          val isAlt = ((c + r) and 1) == 0
          val deck = if (isAlt) pal.outerDeckEven else pal.outerDeckOdd
          dryVc.addQuadXZ(cx, -0.30f, cz, 1.0f, 1.0f, deck.r, deck.g, deck.b, 0f)
        }
      }
    }

    return LevelBatchMeshes(
      dryFloorMesh = dryVc.toMesh(),
      waterMesh = waterVc.toMesh(),
      wallsAndPropsMesh = wallVc.toMesh(),
      torchPositions = torches,
    )
  }

  private fun uploadMesh(vertices: FloatArray): GlMesh {
    if (vertices.isEmpty()) return GlMesh(0, 0, 0)
    val vao = IntArray(1)
    val vbo = IntArray(1)
    GLES30.glGenVertexArrays(1, vao, 0)
    GLES30.glGenBuffers(1, vbo, 0)

    val buffer: FloatBuffer =
      ByteBuffer.allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(vertices)
    buffer.position(0)

    GLES30.glBindVertexArray(vao[0])
    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
    GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, buffer, GLES30.GL_STATIC_DRAW)

    val stride = 12 * 4
    GLES30.glEnableVertexAttribArray(0)
    GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
    GLES30.glEnableVertexAttribArray(1)
    GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
    GLES30.glEnableVertexAttribArray(2)
    GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
    GLES30.glEnableVertexAttribArray(3)
    GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)
    GLES30.glEnableVertexAttribArray(4)
    GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, stride, 11 * 4)

    GLES30.glBindVertexArray(0)
    return GlMesh(vao[0], vbo[0], vertices.size / 12)
  }
}
