package net.mypapit.yellowroom.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

const val CELL = 4f
const val H_CORRIDOR = 3.05f
const val H_HALL = 4.55f
const val WALL_T = 0.18f
const val DOOR_GAP = 1.24f
const val DOOR_H = 2.44f

enum class Dir(val dx: Int, val dz: Int) {
    N(0, -1), E(1, 0), S(0, 1), W(-1, 0);
    val opposite: Dir get() = entries[(ordinal + 2) % 4]
    val alongX get() = dx == 0
}

class Hall(val id: Int, val x0: Int, val z0: Int, val name: String) {
    val x1 = x0 + 3; val z1 = z0 + 3
    val cx = (x0 + x1) * CELL / 2; val cz = (z0 + z1) * CELL / 2
    fun has(x: Int, z: Int) = x in x0 until x1 && z in z0 until z1
}

/** A doorway on the edge of hall cell (cx, cz) facing [dir]. */
class Doorway(val hall: Hall, val cx: Int, val cz: Int, val dir: Dir, val exit: Boolean) {
    val x = (cx + .5f + dir.dx * .5f) * CELL
    val z = (cz + .5f + dir.dz * .5f) * CELL
    val angle = if (dir.alongX) 0f else (PI / 2).toFloat()
}

class Mark(val x: Float, val z: Float, val angle: Float, val hall: Hall)

/** A tiled dead end with a basin; [back] is the wall opposite the way in. */
class Washroom(val x: Int, val z: Int, val back: Dir) { val px = (x + .5f) * CELL; val pz = (z + .5f) * CELL }

class Box(val minX: Float, val maxX: Float, val minZ: Float, val maxZ: Float)

/** Wall run in one cell edge, between [a] and [b] metres along it. */
class WallPiece(val x: Int, val z: Int, val dir: Dir, val a: Float, val b: Float, val y0: Float, val y1: Float, val hall: Boolean) {
    private val fixed = if (dir.alongX) (z + if (dir == Dir.S) 1 else 0) * CELL else (x + if (dir == Dir.E) 1 else 0) * CELL
    private val start = (if (dir.alongX) x else z) * CELL
    val box = if (dir.alongX) Box(start + a, start + b, fixed - WALL_T / 2, fixed + WALL_T / 2)
              else Box(fixed - WALL_T / 2, fixed + WALL_T / 2, start + a, start + b)
}

class Maze(val spec: LevelSpec) {
    val size = spec.size
    private val open = Array(size * size) { BooleanArray(4) }
    private val rng = Rng(spec.seed)
    val halls = ArrayList<Hall>()
    val doors = ArrayList<Doorway>()
    val marks = ArrayList<Mark>()
    val walls = ArrayList<WallPiece>()
    val spawnCx = spec.spawnX; val spawnCz = spec.spawnZ
    val spawnX = center(spawnCx); val spawnZ = center(spawnCz)
    val washrooms = ArrayList<Washroom>()
    val exit: Doorway

    init {
        placeHalls()
        carve()
        sealHalls()
        reconnectCorridors()
        exit = cutDoors()
        placeMarks()
        placeWashrooms()
        emitWalls()
    }

    fun inGrid(x: Int, z: Int) = x in 0 until size && z in 0 until size
    fun hallAt(x: Int, z: Int) = halls.firstOrNull { it.has(x, z) }
    fun hallAtPos(x: Float, z: Float) = hallAt(cell(x), cell(z))
    fun cell(v: Float) = floor(v / CELL).toInt().coerceIn(0, size - 1)
    fun center(c: Int) = (c + .5f) * CELL
    fun isWall(x: Int, z: Int, d: Dir) = !open[z * size + x][d.ordinal]
    fun doorAt(x: Int, z: Int, d: Dir) = doors.firstOrNull {
        (it.cx == x && it.cz == z && it.dir == d) || (it.cx + it.dir.dx == x && it.cz + it.dir.dz == z && it.dir.opposite == d)
    }
    /** Passable for walking: an opening, or a doorway (the exit only counts when asked for). */
    fun canPass(x: Int, z: Int, d: Dir, throughExit: Boolean = false): Boolean {
        if (!inGrid(x + d.dx, z + d.dz)) return false
        if (!isWall(x, z, d)) return true
        val door = doorAt(x, z, d) ?: return false
        return !door.exit || throughExit
    }

    private fun set(x: Int, z: Int, d: Dir, isOpen: Boolean) {
        open[z * size + x][d.ordinal] = isOpen
        if (inGrid(x + d.dx, z + d.dz)) open[(z + d.dz) * size + x + d.dx][d.opposite.ordinal] = isOpen
    }

    private fun placeHalls() {
        if (spec.seed == 2080) {                      // same draws as the web version
            val regions = listOf(intArrayOf(3, 8, 3, 8), intArrayOf(14, 20, 3, 8), intArrayOf(8, 16, 15, 21))
            regions.forEachIndexed { i, r -> halls += Hall(i, rng.int(r[0], r[1] - 2), rng.int(r[2], r[3] - 2), spec.hallNames[i]) }
            return
        }
        var gap = size / 3 + 1; val margin = if (size < 15) 1 else 2; val clear = if (size < 15) 3 else 5
        while (halls.size < spec.marks) {
            halls.clear()
            for (attempt in 0 until 400) {
                if (halls.size == spec.marks) break
                val x = rng.int(margin, size - 3 - margin); val z = rng.int(margin, size - 3 - margin)
                if (max(abs(x + 1 - spawnCx), abs(z + 1 - spawnCz)) < clear) continue
                if (halls.any { max(abs(it.x0 - x), abs(it.z0 - z)) < gap }) continue
                halls += Hall(halls.size, x, z, spec.hallNames[halls.size])
            }
            gap--
        }
    }

    private fun carve() {
        val seen = BooleanArray(size * size)
        val stack = ArrayList<IntArray>()                       // x, z, direction we arrived by
        stack += intArrayOf(spawnCx, spawnCz, -1); seen[spawnCz * size + spawnCx] = true
        while (stack.isNotEmpty()) {
            val (x, z, from) = stack.last()
            val opts = Dir.entries.filter { inGrid(x + it.dx, z + it.dz) && !seen[(z + it.dz) * size + x + it.dx] }
            if (opts.isEmpty()) { stack.removeAt(stack.size - 1); continue }
            val keep = opts.firstOrNull { it.ordinal == from }
            val d = if (spec.straight > 0 && keep != null && rng.next() < spec.straight) keep else rng.pick(opts)
            set(x, z, d, true)
            seen[(z + d.dz) * size + x + d.dx] = true
            stack += intArrayOf(x + d.dx, z + d.dz, d.ordinal)
        }
        for (z in 1 until size) for (x in 1 until size) for (d in listOf(Dir.E, Dir.S))
            if (inGrid(x + d.dx, z + d.dz) && isWall(x, z, d) && rng.next() < spec.braid) set(x, z, d, true)
    }

    /** Clear each hall's interior and wall in its whole perimeter; doorways are the only way through. */
    private fun sealHalls() {
        for (h in halls) for (z in h.z0 until h.z1) for (x in h.x0 until h.x1) for (d in Dir.entries)
            set(x, z, d, h.has(x + d.dx, z + d.dz))
    }

    /** Sealing halls can cut corridors off, so join every stranded pocket back on. */
    private fun reconnectCorridors() {
        while (true) {
            val reached = flood(spawnCx, spawnCz) { x, z, d -> !isWall(x, z, d) }
            val joins = ArrayList<Triple<Int, Int, Dir>>()
            for (z in 0 until size) for (x in 0 until size) if (reached[z * size + x]) for (d in Dir.entries) {
                val nx = x + d.dx; val nz = z + d.dz
                if (inGrid(nx, nz) && !reached[nz * size + nx] && hallAt(nx, nz) == null) joins += Triple(x, z, d)
            }
            if (joins.isEmpty()) return
            val (x, z, d) = rng.pick(joins); set(x, z, d, true)
        }
    }

    private fun cutDoors(): Doorway {
        var exitDoor: Doorway? = null
        for (h in halls) {
            val edges = ArrayList<Triple<Int, Int, Dir>>()
            for (x in h.x0 until h.x1) { edges += Triple(x, h.z0, Dir.N); edges += Triple(x, h.z1 - 1, Dir.S) }
            for (z in h.z0 until h.z1) { edges += Triple(h.x0, z, Dir.W); edges += Triple(h.x1 - 1, z, Dir.E) }
            rng.shuffle(edges)
            val last = h.id == halls.size - 1
            val chosen = ArrayList<Triple<Int, Int, Dir>>()
            for (e in edges) {
                if (chosen.size >= if (last) 2 else 3) break
                if (chosen.none { abs(it.first - e.first) + abs(it.second - e.second) < 2 }) chosen += e
            }
            chosen.forEach { doors += Doorway(h, it.first, it.second, it.third, false) }
            if (last) {
                val free = edges.filter { it !in chosen }
                val e = rng.pick(free.filter { f -> chosen.none { it.third == f.third } }.ifEmpty { free })
                exitDoor = Doorway(h, e.first, e.second, e.third, true)
            }
        }
        doors += exitDoor!!
        return exitDoor
    }

    /** One mark per hall, on the inside of a stretch of wall without a door. */
    private fun placeMarks() {
        for (h in halls) {
            val spots = ArrayList<Triple<Int, Int, Dir>>()
            for (x in h.x0 until h.x1) { spots += Triple(x, h.z0, Dir.N); spots += Triple(x, h.z1 - 1, Dir.S) }
            for (z in h.z0 until h.z1) { spots += Triple(h.x0, z, Dir.W); spots += Triple(h.x1 - 1, z, Dir.E) }
            val (x, z, d) = spots.filter { doorAt(it.first, it.second, it.third) == null }.let { free -> free.firstOrNull { it.first == h.x0 + 1 || it.second == h.z0 + 1 } ?: free.first() }
            val off = .5f - (WALL_T / 2 + .012f) / CELL
            marks += Mark((x + .5f + d.dx * off) * CELL, (z + .5f + d.dz * off) * CELL, faceAngle(d), h)
        }
    }

    private fun placeWashrooms() {
        val r = Rng(spec.seed * 31 + 5)                         // own stream: the layout must not depend on it
        val ends = ArrayList<Washroom>()
        for (z in 0 until size) for (x in 0 until size) {
            if (hallAt(x, z) != null || max(abs(x - spawnCx), abs(z - spawnCz)) < 2) continue
            if (Dir.entries.any { doorAt(x, z, it) != null }) continue
            val ways = Dir.entries.filter { !isWall(x, z, it) }
            if (ways.size == 1) ends += Washroom(x, z, ways[0].opposite)
        }
        r.shuffle(ends)
        var gap = size / 2
        while (washrooms.size < spec.washrooms && gap >= 0) {
            for (e in ends) if (washrooms.size < spec.washrooms && washrooms.none { max(abs(it.x - e.x), abs(it.z - e.z)) < gap }) washrooms += e
            gap--
        }
    }

    fun washroomAt(x: Int, z: Int) = washrooms.firstOrNull { it.x == x && it.z == z }

    private fun emitWalls() {
        for (z in 0 until size) for (x in 0 until size) for (d in Dir.entries) {
            if (!isWall(x, z, d)) continue
            if (d == Dir.S && z < size - 1 || d == Dir.E && x < size - 1) continue     // the neighbour emits it
            val hall = hallAt(x, z) != null || inGrid(x + d.dx, z + d.dz) && hallAt(x + d.dx, z + d.dz) != null
            val top = if (hall) H_HALL else H_CORRIDOR
            if (doorAt(x, z, d) != null) {
                val stub = (CELL - DOOR_GAP) / 2
                walls += WallPiece(x, z, d, 0f, stub, 0f, top, hall)
                walls += WallPiece(x, z, d, stub + DOOR_GAP, CELL, 0f, top, hall)
                walls += WallPiece(x, z, d, stub, stub + DOOR_GAP, DOOR_H, top, hall)
            } else walls += WallPiece(x, z, d, 0f, CELL, 0f, top, hall)
        }
    }

    inline fun flood(sx: Int, sz: Int, pass: (Int, Int, Dir) -> Boolean): BooleanArray {
        val seen = BooleanArray(size * size); val q = IntArray(size * size); var head = 0; var tail = 0
        q[tail++] = sz * size + sx; seen[sz * size + sx] = true
        while (head < tail) {
            val c = q[head++]; val x = c % size; val z = c / size
            for (d in Dir.entries) {
                val nx = x + d.dx; val nz = z + d.dz
                if (!inGrid(nx, nz) || seen[nz * size + nx] || !pass(x, z, d)) continue
                seen[nz * size + nx] = true; q[tail++] = nz * size + nx
            }
        }
        return seen
    }

    /** Shortest walkable cell path, both ends included; empty when there is none. */
    fun path(fromX: Int, fromZ: Int, toX: Int, toZ: Int): IntArray {
        val prev = IntArray(size * size) { -2 }; val q = IntArray(size * size); var head = 0; var tail = 0
        val goal = toZ * size + toX
        q[tail++] = fromZ * size + fromX; prev[fromZ * size + fromX] = -1
        while (head < tail && prev[goal] == -2) {
            val c = q[head++]; val x = c % size; val z = c / size
            for (d in Dir.entries) {
                if (!canPass(x, z, d)) continue
                val n = (z + d.dz) * size + x + d.dx
                if (prev[n] == -2) { prev[n] = c; q[tail++] = n }
            }
        }
        if (prev[goal] == -2) return IntArray(0)
        val out = ArrayList<Int>(); var c = goal
        while (c >= 0) { out += c; c = prev[c] }
        return out.reversed().toIntArray()
    }

    companion object {
        /** Y rotation for something on wall [d] of a cell, facing into that cell. */
        fun faceAngle(d: Dir) = when (d) { Dir.N -> 0f; Dir.S -> PI.toFloat(); Dir.W -> (PI / 2).toFloat(); Dir.E -> (-PI / 2).toFloat() }
        fun dist(ax: Float, az: Float, bx: Float, bz: Float) = hypot(ax - bx, az - bz)
    }
}

/** Static wall boxes in a coarse grid, plus circle push-out and line-of-sight tests. */
class Colliders(maze: Maze) {
    private val n = maze.size * 2 + 2
    private val grid = arrayOfNulls<ArrayList<Box>>(n * n)
    /** Closed doors block too. */
    var extra: List<Box> = emptyList()

    init { for (w in maze.walls) if (w.y0 < 1f) add(w.box) }
    private fun b(v: Float) = (floor(v / 2f).toInt() + 1).coerceIn(0, n - 1)
    fun add(c: Box) { for (x in b(c.minX)..b(c.maxX)) for (z in b(c.minZ)..b(c.maxZ)) (grid[z * n + x] ?: ArrayList<Box>().also { grid[z * n + x] = it }) += c }

    private inline fun near(x: Float, z: Float, r: Float, f: (Box) -> Unit) {
        for (bx in b(x - r)..b(x + r)) for (bz in b(z - r)..b(z + r)) grid[bz * n + bx]?.forEach(f)
        extra.forEach(f)
    }

    /** Moves the point in [p] (x, z) out of any wall closer than [r]. */
    fun push(p: FloatArray, r: Float) {
        repeat(3) {
            var moved = false
            near(p[0], p[1], r + .15f) { c ->
                val dx = p[0] - p[0].coerceIn(c.minX, c.maxX); val dz = p[1] - p[1].coerceIn(c.minZ, c.maxZ)
                val d = hypot(dx, dz)
                if (d < r - 1e-4f) {
                    if (d > 1e-4f) { p[0] += dx / d * (r - d); p[1] += dz / d * (r - d) } else {
                        val l = p[0] - c.minX; val rr = c.maxX - p[0]; val t = p[1] - c.minZ; val bb = c.maxZ - p[1]
                        when (minOf(l, rr, minOf(t, bb))) { l -> p[0] = c.minX - r; rr -> p[0] = c.maxX + r; t -> p[1] = c.minZ - r; else -> p[1] = c.maxZ + r }
                    }
                    moved = true
                }
            }
            if (!moved) return
        }
    }

    /** Fraction of the segment that is clear of walls grown by [pad] (1 = all of it). */
    fun clear(ax: Float, az: Float, bx: Float, bz: Float, pad: Float = 0f): Float {
        var best = 1f
        val len = hypot(bx - ax, bz - az)
        near((ax + bx) / 2, (az + bz) / 2, len / 2 + pad) { c ->
            var t0 = 0f; var t1 = 1f
            for (axis in 0..1) {
                val o = if (axis == 0) ax else az; val d = if (axis == 0) bx - ax else bz - az
                val lo = (if (axis == 0) c.minX else c.minZ) - pad; val hi = (if (axis == 0) c.maxX else c.maxZ) + pad
                if (abs(d) < 1e-6f) { if (o < lo || o > hi) t0 = 2f } else {
                    val a = (lo - o) / d; val e = (hi - o) / d
                    t0 = max(t0, minOf(a, e)); t1 = minOf(t1, max(a, e))
                }
            }
            if (t0 <= t1 && t0 < best) best = t0
        }
        return best
    }
}
