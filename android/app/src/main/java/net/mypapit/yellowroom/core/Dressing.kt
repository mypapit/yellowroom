package net.mypapit.yellowroom.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Model file names under assets/models. */
enum class Prop(val file: String) {
    OFFICE_DOOR("office_door"), EXIT_DOOR("exit_door"), FIXTURE("fluorescent"), STOP_SIGN("stop_sign"), TRASH("trash_pile"),
    PEEL("peeling_wallpaper"), DESK("desk"), CHAIR("chair"), CABINET("filing_cabinet"), LAMP("lamp"),
    CRT_DESK("crt_desk"), CRT_BSOD("crt_bsod"), CRT_TERM("crt_term"), BASIN("basin"), TOILET("toilet"), PUDDLE("puddle")
}

class Item(val prop: Prop, val x: Float, val y: Float, val z: Float, val yaw: Float, val scale: Float = 1f)

/** Ceiling light. [dead] tubes only spit now and then; [sick] ones stutter. */
class Fixture(val x: Float, val y: Float, val z: Float, val yaw: Float, val phase: Float, val dead: Boolean, val sick: Boolean)

/** Something that makes a continuous or repeating sound at a place. */
class Drip(val x: Float, val y: Float, val z: Float, val period: Float)

class Stencil(val x: Float, val y: Float, val z: Float, val angle: Float, val lines: List<String>)

/** Everything placed in a maze apart from its walls. Uses its own random stream, so it can change without moving a wall. */
class Dressing(private val m: Maze) {
    val items = ArrayList<Item>()
    val fixtures = ArrayList<Fixture>()
    val lamps = ArrayList<Item>()
    val screens = ArrayList<Item>()
    val drips = ArrayList<Drip>()
    val stencils = ArrayList<Stencil>()
    val solids = ArrayList<Box>()
    private val r = Rng(m.spec.seed * 7919 + 13)
    private val half = (PI / 2).toFloat()

    init {
        m.doors.forEach { items += Item(if (it.exit) Prop.EXIT_DOOR else Prop.OFFICE_DOOR, it.x, 0f, it.z, it.angle) }
        halls(); washrooms(); corridors(); fixtures(); stencils()
    }

    private fun put(p: Prop, x: Float, y: Float, z: Float, yaw: Float, s: Float = 1f) = Item(p, x, y, z, yaw, s).also { items += it }
    private fun solid(x: Float, z: Float, hx: Float, hz: Float) { solids += Box(x - hx, x + hx, z - hz, z + hz) }

    private fun screen(x: Float, y: Float, z: Float, yaw: Float) {
        val roll = r.next()
        val p = if (roll < .28) Prop.CRT_BSOD else if (roll < .55) Prop.CRT_TERM else Prop.CRT_DESK
        screens += put(p, x, y, z, yaw)
    }
    private fun lamp(x: Float, z: Float, yaw: Float) { lamps += put(Prop.LAMP, x, 0f, z, yaw) }

    /** A desk faces its own +Z; the monitor sits back from the edge and looks the same way. */
    private fun desk(x: Float, z: Float, yaw: Float, monitor: Boolean) {
        put(Prop.DESK, x, 0f, z, yaw); solid(x, z, .74f, .40f)
        if (monitor) screen(x + cos(yaw) * .15f - sin(yaw) * .12f, .78f, z - sin(yaw) * .15f - cos(yaw) * .12f, yaw + r.range(-.25f, .25f))
    }

    private fun halls() = m.halls.forEach { h ->
        desk(h.cx - 3f, h.cz + 2.4f, .08f, true); desk(h.cx + 3f, h.cz - 2.3f, PI.toFloat() + .06f, r.next() < .75)
        put(Prop.CHAIR, h.cx - 2.3f, 0f, h.cz + 3.4f, .7f); put(Prop.CHAIR, h.cx + 2.6f, 0f, h.cz - 3.3f, 2.3f)
        put(Prop.TRASH, h.cx + .6f, 0f, h.cz + .2f, r.range(0f, 6.28f), 1.2f); put(Prop.TRASH, h.cx - 3.6f, 0f, h.cz - 2.9f, r.range(0f, 6.28f), .9f)
        for (dx in listOf(-4.6f, 4.6f)) for (dz in listOf(-4.6f, 4.6f)) if (r.next() < .6) {
            put(Prop.CABINET, h.cx + dx * 1.18f, 0f, h.cz + dz, if (dx < 0) half else -half); solid(h.cx + dx * 1.18f, h.cz + dz, .39f, .24f)
        }
        if (h.id > 0) put(Prop.STOP_SIGN, h.cx + 1.1f, 0f, h.cz + 2.9f, r.range(0f, 6.28f))
        lamp(h.cx - 1.3f + r.range(-.4f, .4f), h.cz - 1.4f, r.range(0f, 6.28f))
        if (r.next() < .6) screen(h.cx + 2.2f, 0f, h.cz + 1.9f, r.range(0f, 6.28f))
    }

    private fun washrooms() = m.washrooms.forEach { w ->
        val d = w.back; val off = CELL / 2 - WALL_T / 2
        val yaw = Maze.faceAngle(d); val sx = -d.dz.toFloat(); val sz = d.dx.toFloat()      // sideways along the back wall
        fun at(side: Float, out: Float) = floatArrayOf(w.px + d.dx * (off - out) + sx * side, w.pz + d.dz * (off - out) + sz * side)
        for (s in floatArrayOf(-1.15f, -.25f)) { val p = at(s, 0f); put(Prop.BASIN, p[0], 0f, p[1], yaw); val q = at(s, .2f); solid(q[0], q[1], .24f, .24f) }
        val t = at(1.15f, 0f); put(Prop.TOILET, t[0], 0f, t[1], yaw); val q = at(1.15f, .35f); solid(q[0], q[1], .24f, .24f)
        val p1 = at(-.6f, .9f); put(Prop.PUDDLE, p1[0], 0f, p1[1], r.range(0f, 6f), 1.3f); put(Prop.PUDDLE, w.px - d.dx * 1.2f, 0f, w.pz - d.dz * 1.2f, r.range(0f, 6f), .9f)
        val tap = at(-1.15f, .17f); drips += Drip(tap[0], 1.0f, tap[1], r.range(1.1f, 1.7f))
        val leak = at(.5f, 1.4f); drips += Drip(leak[0], .1f, leak[1], r.range(2.3f, 3.7f))
    }

    private fun corridors() {
        val used = HashSet<Int>()
        val area = m.size * m.size
        fun free(x: Int, z: Int) = m.hallAt(x, z) == null && m.washroomAt(x, z) == null
        fun beside(x: Int, z: Int, d: Dir, off: Float, side: Float): FloatArray {
            val k = CELL / 2 - WALL_T / 2 - off
            return floatArrayOf(m.center(x) + d.dx * k + d.dz * side, m.center(z) + d.dz * k - d.dx * side)
        }
        // The first thing seen: a lamp on the floor pointing back at the entrance.
        val first = Dir.entries.firstOrNull { !m.isWall(m.spawnCx, m.spawnCz, it) } ?: Dir.N
        val wall = Dir.entries.firstOrNull { m.isWall(m.spawnCx, m.spawnCz, it) }
        val sideX = if (wall != null && wall.alongX != first.alongX) wall.dx * 1.1f else first.dz * 1.1f
        val sideZ = if (wall != null && wall.alongX != first.alongX) wall.dz * 1.1f else -first.dx * 1.1f
        lamp(m.spawnX + first.dx * 3.1f + sideX, m.spawnZ + first.dz * 3.1f + sideZ, Maze.faceAngle(first) + r.range(-.25f, .25f))
        used += m.spawnCz * m.size + m.spawnCx

        fun scatter(count: Int, f: (Int, Int, Dir) -> Unit) {
            var n = 0; var tries = 0
            while (n < count && tries++ < count * 60) {
                val x = r.int(0, m.size - 1); val z = r.int(0, m.size - 1); val d = r.pick(Dir.entries)
                if (!free(x, z) || !m.isWall(x, z, d) || m.doorAt(x, z, d) != null || !used.add(z * m.size + x)) continue
                f(x, z, d); n++
            }
        }
        scatter((area * .030f).toInt() + 1) { x, z, d ->               // fallen lamps, shining along or across the corridor
            val p = beside(x, z, d, .55f, r.range(-.8f, .8f)); lamp(p[0], p[1], Maze.faceAngle(d) + r.range(-1.1f, 1.1f))
        }
        scatter((area * .022f).toInt() + 1) { x, z, d ->               // monitors dumped on the floor
            val p = beside(x, z, d, .45f, r.range(-1f, 1f)); screen(p[0], 0f, p[1], Maze.faceAngle(d) + r.range(-.7f, .7f)); solid(p[0], p[1], .2f, .2f)
        }
        scatter((area * .010f).toInt()) { x, z, d -> val p = beside(x, z, d, .26f, r.range(-1f, 1f)); put(Prop.CABINET, p[0], 0f, p[1], Maze.faceAngle(d)); solid(p[0], p[1], .3f, .3f) }
        scatter((area * .040f).toInt()) { x, z, d -> val p = beside(x, z, d, .02f, r.range(-1.2f, 1.2f)); put(Prop.PEEL, p[0], 1.1f + r.range(0f, .8f), p[1], Maze.faceAngle(d), r.range(.9f, 1.4f)) }
        scatter((area * .045f).toInt() + 1) { x, z, d -> val p = beside(x, z, d, .8f, r.range(-1f, 1f)); put(Prop.TRASH, p[0], 0f, p[1], r.range(0f, 6.28f), r.range(.6f, 1f)) }
        scatter((area * .018f).toInt()) { x, z, d -> val p = beside(x, z, d, .6f, r.range(-1f, 1f)); put(Prop.CHAIR, p[0], 0f, p[1], r.range(0f, 6.28f)) }
    }

    private fun fixtures() {
        for (z in 0 until m.size) for (x in 0 until m.size) {
            val hall = m.hallAt(x, z) != null
            val entrance = x == m.spawnCx && z == m.spawnCz; val wash = m.washroomAt(x, z) != null
            if (!hall && !entrance && !wash && ((x + z) % (if (m.size < 15) 2 else 3) != 0 || r.next() >= m.spec.lit)) continue
            val dead = !entrance && r.next() < m.spec.dead * if (hall) .5 else 1.0
            fixtures += Fixture(m.center(x), (if (hall) H_HALL else H_CORRIDOR) - .14f, m.center(z), if (m.isWall(x, z, Dir.N)) 0f else half,
                r.range(0f, 100f), dead, !dead && (wash || r.next() < .10 + m.spec.dead * .5))
        }
    }

    private fun stencils() {
        val texts = listOf(listOf("THIS WAY", "->"), listOf("KEEP LEFT", "I I I"), listOf("NO EXIT", "RECEPTION"), listOf("ARCHIVES", "<-"), listOf("STAFF ONLY", "04"),
            listOf("DO NOT", "TURN BACK"), listOf("GREEN", "DOOR"), listOf("SECTOR 04", "???"), listOf("IT LOOPS", "BACK"), listOf("DO NOT", "UNTIE IT")).toMutableList()
        r.shuffle(texts)
        val want = if (m.size < 10) 2 else if (m.size < 15) 4 else 10
        var tries = 0
        while (stencils.size < want && tries++ < 600) {
            val x = r.int(0, m.size - 1); val z = r.int(0, m.size - 1); val d = r.pick(Dir.entries)
            if (m.hallAt(x, z) != null || m.washroomAt(x, z) != null || !m.isWall(x, z, d) || m.doorAt(x, z, d) != null) continue
            val k = CELL / 2 - WALL_T / 2 - .012f
            stencils += Stencil(m.center(x) + d.dx * k, 1.5f + (stencils.size % 3) * .2f, m.center(z) + d.dz * k, Maze.faceAngle(d), texts[stencils.size])
        }
    }
}
