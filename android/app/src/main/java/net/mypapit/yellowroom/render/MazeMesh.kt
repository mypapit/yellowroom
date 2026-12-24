package net.mypapit.yellowroom.render

import net.mypapit.yellowroom.core.*
import java.nio.ByteBuffer

/** Turns a maze into chunks of textured quads. Each wall face takes the material of the cell it looks into. */
object MazeMesh {
    private const val WALL_A = 0; private const val WALL_B = 1; private const val WALL_HALL = 2; private const val TILE = 3
    private const val FLOOR = 4; private const val CEIL = 5; private const val TRIM = 6; private const val FIRST_DECAL = 7
    private const val CHUNK = 5

    /** [decals] are image names for the marks and then the stencils, in order; mark meshes come last so they can be found by index. */
    fun build(m: Maze, d: Dressing, markImages: List<String>, stencilImages: List<String>): ByteBuffer {
        val t = m.spec.tint
        val surfaces = listOf(
            Surface("wall_a_c.jpg", "wall_a_n.jpg", t, .93f), Surface("wall_b_c.jpg", "wall_b_n.jpg", t, .93f), Surface("wall_hall_c.jpg", "wall_hall_n.jpg", t, .93f),
            Surface("tile_c.jpg", "tile_n.jpg", 0xFFFFFF, .32f), Surface("floor_c.jpg", "floor_n.jpg", 0xF0E8D8, .97f), Surface("ceiling_c.jpg", "ceiling_n.jpg", t, .97f),
            Surface("floor_c.jpg", null, 0x9A7A50, .7f),
        ) + (markImages + stencilImages).map { Surface(it, null, 0xFFFFFF, .9f, blend = true) }
        val chunks = m.size / CHUNK + 1
        val parts = ArrayList<Pair<Int, QuadMesh>>()
        val grid = Array(chunks * chunks) { Array(FIRST_DECAL) { i -> QuadMesh().also { parts += i to it } } }
        fun mesh(x: Int, z: Int, mat: Int) = grid[z / CHUNK * chunks + x / CHUNK][mat]
        val rng = Rng(m.spec.seed xor 0x5A5A)
        val variant = BooleanArray(m.size * m.size) { rng.next() < .42 }

        for (z in 0 until m.size) for (x in 0 until m.size) {
            val hall = m.hallAt(x, z) != null; val top = if (hall) H_HALL else H_CORRIDOR
            val x0 = x * CELL; val z0 = z * CELL
            val wash = m.washroomAt(x, z) != null
            shaded(mesh(x, z, if (wash) TILE else FLOOR), m, x, z, 0f, up = true, tile = if (wash) 6.1f else 4f)
            shaded(mesh(x, z, CEIL), m, x, z, top, up = false, tile = 2.4f)
            // Ceiling steps up at hall edges are hidden by the full-height hall wall.
        }
        for (w in m.walls) {
            val a = side(w, true); val b = side(w, false)
            face(m, w, a.first, a.second, true, variant, ::mesh); face(m, w, b.first, b.second, false, variant, ::mesh)
            ends(m, w, ::mesh)
        }
        fun decal(i: Int, x: Float, y: Float, z: Float, ang: Float, wd: Float, ht: Float) {
            val q = QuadMesh(); val rx = kotlin.math.cos(ang); val rz = -kotlin.math.sin(ang)
            q.quad(floatArrayOf(x - rx * wd / 2, y - ht / 2, z - rz * wd / 2), floatArrayOf(rx * wd, 0f, rz * wd), floatArrayOf(0f, ht, 0f), floatArrayOf(0f, 1f, 1f, 0f), floatArrayOf(1f, 1f, 1f, 1f))
            parts += FIRST_DECAL + i to q
        }
        d.stencils.forEachIndexed { i, s -> decal(markImages.size + i, s.x, s.y, s.z, s.angle, 1.15f, .72f) }
        m.marks.forEachIndexed { i, k -> decal(i, k.x, 1.68f, k.z, k.angle, 1.7f, 1.06f) }
        return Glb.build(surfaces, parts)
    }

    /** Cell looked into by one face of the wall, or null outside the maze. */
    private fun side(w: WallPiece, inner: Boolean): Pair<Int, Int> = if (inner) w.x to w.z else w.x + w.dir.dx to w.z + w.dir.dz

    private fun face(m: Maze, w: WallPiece, cx: Int, cz: Int, inner: Boolean, variant: BooleanArray, mesh: (Int, Int, Int) -> QuadMesh) {
        if (!m.inGrid(cx, cz)) return
        val hallCell = m.hallAt(cx, cz) != null
        val y1 = if (hallCell) w.y1 else minOf(w.y1, H_CORRIDOR); if (y1 <= w.y0) return
        val mat = when { m.washroomAt(cx, cz) != null -> TILE; hallCell -> WALL_HALL; variant[cz * m.size + cx] -> WALL_B; else -> WALL_A }
        val out = if (inner) w.dir.opposite else w.dir             // direction the face looks
        val full = if (hallCell) H_HALL else H_CORRIDOR; val span = full * 2
        val len = w.b - w.a; val steps = if (len > 2f) 5 else 2
        val b = w.box
        // Walk along the wall so that (along x up) points out of the face.
        val alongSign = when (out) { Dir.S -> 1f; Dir.N -> -1f; Dir.E -> -1f; Dir.W -> 1f }
        val px = if (w.dir.alongX) (if (alongSign > 0) b.minX else b.maxX) else if (out == Dir.E) b.maxX else b.minX
        val pz = if (w.dir.alongX) (if (out == Dir.S) b.maxZ else b.minZ) else (if (alongSign > 0) b.minZ else b.maxZ)
        val u0 = (if (w.dir.alongX) px else pz) * alongSign / span + (cx * 7 + cz * 13) % 5 * .37f
        val q = mesh(w.x, w.z, mat); val rows = 3
        for (i in 0 until steps) for (j in 0 until rows) {
            val s0 = len * i / steps; val ds = len / steps; val h = y1 - w.y0
            val r0 = ROWS[j]; val r1 = ROWS[j + 1]; val ya = w.y0 + h * r0; val yb = w.y0 + h * r1
            val o = if (w.dir.alongX) floatArrayOf(px + s0 * alongSign, ya, pz) else floatArrayOf(px, ya, pz + s0 * alongSign)
            val a = if (w.dir.alongX) floatArrayOf(ds * alongSign, 0f, 0f) else floatArrayOf(0f, 0f, ds * alongSign)
            fun sh(s: Float, y: Float): Float {
                val edge = minOf(s + w.a, CELL - (s + w.a)); val ex = .55f + .45f * (edge / .7f).coerceIn(0f, 1f)
                val ey = .60f + .40f * (y / .6f).coerceIn(0f, 1f); val et = .70f + .30f * ((full - y) / .5f).coerceIn(0f, 1f)
                return ex * ey * et
            }
            q.quad(o, a, floatArrayOf(0f, yb - ya, 0f), floatArrayOf(u0 + s0 / span, 1 - ya / full, u0 + (s0 + ds) / span, 1 - yb / full),
                floatArrayOf(sh(s0, ya), sh(s0 + ds, ya), sh(s0 + ds, yb), sh(s0, yb)))
        }
        // Skirting board and chair rail
        if (w.y0 == 0f && mat != TILE) { rail(mesh(w.x, w.z, TRIM), b, out, 0f, .16f, .018f); rail(mesh(w.x, w.z, TRIM), b, out, 1.03f, 1.09f, .022f) }
    }
    private val ROWS = floatArrayOf(0f, .18f, .85f, 1f)
    private val FLAT = floatArrayOf(.8f, .8f, .8f, .8f)

    private fun rail(q: QuadMesh, b: Box, out: Dir, y0: Float, y1: Float, t: Float) {
        val u = floatArrayOf(0f, 0f, 1.5f, .05f); val h = floatArrayOf(0f, y1 - y0, 0f)
        when (out) {
            Dir.S -> { q.quad(floatArrayOf(b.minX, y0, b.maxZ + t), floatArrayOf(b.maxX - b.minX, 0f, 0f), h, u, FLAT); q.quad(floatArrayOf(b.minX, y1, b.maxZ + t), floatArrayOf(b.maxX - b.minX, 0f, 0f), floatArrayOf(0f, 0f, -t), u, FLAT) }
            Dir.N -> { q.quad(floatArrayOf(b.maxX, y0, b.minZ - t), floatArrayOf(b.minX - b.maxX, 0f, 0f), h, u, FLAT); q.quad(floatArrayOf(b.maxX, y1, b.minZ - t), floatArrayOf(b.minX - b.maxX, 0f, 0f), floatArrayOf(0f, 0f, t), u, FLAT) }
            Dir.E -> { q.quad(floatArrayOf(b.maxX + t, y0, b.maxZ), floatArrayOf(0f, 0f, b.minZ - b.maxZ), h, u, FLAT); q.quad(floatArrayOf(b.maxX + t, y1, b.maxZ), floatArrayOf(0f, 0f, b.minZ - b.maxZ), floatArrayOf(-t, 0f, 0f), u, FLAT) }
            Dir.W -> { q.quad(floatArrayOf(b.minX - t, y0, b.minZ), floatArrayOf(0f, 0f, b.maxZ - b.minZ), h, u, FLAT); q.quad(floatArrayOf(b.minX - t, y1, b.minZ), floatArrayOf(0f, 0f, b.maxZ - b.minZ), floatArrayOf(t, 0f, 0f), u, FLAT) }
        }
    }

    /** End caps, and the underside of door lintels. */
    private fun ends(m: Maze, w: WallPiece, mesh: (Int, Int, Int) -> QuadMesh) {
        val b = w.box; val q = mesh(w.x, w.z, if (w.hall) WALL_HALL else WALL_A); val h = floatArrayOf(0f, w.y1 - w.y0, 0f)
        val full = if (w.hall) H_HALL else H_CORRIDOR; val uv = floatArrayOf(.31f, 1 - w.y0 / full, .34f, 1 - w.y1 / full)
        if (w.y0 > 0f) { q.quad(floatArrayOf(b.minX, w.y0, b.minZ), floatArrayOf(b.maxX - b.minX, 0f, 0f), floatArrayOf(0f, 0f, b.maxZ - b.minZ), floatArrayOf(.3f, .4f, .5f, .42f), FLAT); return }
        if (w.dir.alongX) {
            q.quad(floatArrayOf(b.maxX, 0f, b.maxZ), floatArrayOf(0f, 0f, b.minZ - b.maxZ), h, uv, FLAT); q.quad(floatArrayOf(b.minX, 0f, b.minZ), floatArrayOf(0f, 0f, b.maxZ - b.minZ), h, uv, FLAT)
        } else {
            q.quad(floatArrayOf(b.minX, 0f, b.maxZ), floatArrayOf(b.maxX - b.minX, 0f, 0f), h, uv, FLAT); q.quad(floatArrayOf(b.maxX, 0f, b.minZ), floatArrayOf(b.minX - b.maxX, 0f, 0f), h, uv, FLAT)
        }
    }

    /** Floor or ceiling of one cell, darkened towards its walls. */
    private fun shaded(q: QuadMesh, m: Maze, x: Int, z: Int, y: Float, up: Boolean, tile: Float) {
        fun sh(fx: Float, fz: Float): Float {
            var s = 1f; val near = .5f
            if (m.isWall(x, z, Dir.W)) s *= .5f + .5f * (fx / near).coerceIn(0f, 1f); if (m.isWall(x, z, Dir.E)) s *= .5f + .5f * ((CELL - fx) / near).coerceIn(0f, 1f)
            if (m.isWall(x, z, Dir.N)) s *= .5f + .5f * (fz / near).coerceIn(0f, 1f); if (m.isWall(x, z, Dir.S)) s *= .5f + .5f * ((CELL - fz) / near).coerceIn(0f, 1f)
            return s
        }
        for (i in 0 until CUTS.size - 1) for (j in 0 until CUTS.size - 1) {
            val a0 = CUTS[i]; val a1 = CUTS[i + 1]; val b0 = CUTS[j]; val b1 = CUTS[j + 1]; val X = x * CELL; val Z = z * CELL
            if (up) q.quad(floatArrayOf(X + a0, y, Z + b1), floatArrayOf(a1 - a0, 0f, 0f), floatArrayOf(0f, 0f, b0 - b1),
                floatArrayOf((X + a0) / tile, (Z + b1) / tile, (X + a1) / tile, (Z + b0) / tile), floatArrayOf(sh(a0, b1), sh(a1, b1), sh(a1, b0), sh(a0, b0)))
            else q.quad(floatArrayOf(X + a0, y, Z + b0), floatArrayOf(a1 - a0, 0f, 0f), floatArrayOf(0f, 0f, b1 - b0),
                floatArrayOf((X + a0) / tile, (Z + b0) / tile, (X + a1) / tile, (Z + b1) / tile), floatArrayOf(sh(a0, b0), sh(a1, b0), sh(a1, b1), sh(a0, b1)))
        }
    }
    private val CUTS = floatArrayOf(0f, .09f, .55f, 3.45f, 3.91f, 4f)
}
