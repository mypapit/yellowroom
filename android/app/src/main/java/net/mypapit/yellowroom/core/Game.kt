package net.mypapit.yellowroom.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class Input { var x = 0f; var y = 0f; var run = false; var lookX = 0f; var lookY = 0f; var use = false }

enum class Mode { PLAY, CAUGHT, WON }
enum class Gait { IDLE, WALK, RUN }

interface GameEvents {
    fun step(run: Boolean) {}
    fun markFound(index: Int, total: Int) {}
    fun hallEntered(hall: Hall) {}
    fun doorOpened(d: Doorway) {}
    fun exitLocked() {}
    fun exitOpened() {}
    fun hauntStarted() {}
    fun hauntEnded() {}
    fun hopLanded(x: Float, z: Float) {}
    fun caught() {}
    fun respawned() {}
    fun won() {}
}

class DoorState(val door: Doorway) { var open = if (door.exit) 0f else .30f; var target = open; var used = false }

class Pocong {
    var active = false; var x = 0f; var z = 0f; var yaw = 0f
    var hop = 0f                      // 0..1 through the hop clip
    var period = .8f
    internal var path = IntArray(0); internal var repath = 0f
    companion object { const val LIFT = 5f / 24f; const val LAND = 20f / 24f }     // airborne part of the Hop clip
}

/** Rules of one maze. No Android types, so tests can play it. */
class Game(val maze: Maze, val dressing: Dressing, private val ev: GameEvents, seed: Int = maze.spec.seed) {
    val colliders = Colliders(maze).also { c -> dressing.solids.forEach(c::add) }
    /** What hides the player from the camera: walls and doors, not desks and chairs, which it looks over. */
    private val sight = Colliders(maze)
    private val rng = Rng(seed * 17 + 3)
    private val p = floatArrayOf(maze.spawnX, maze.spawnZ)
    var mode = Mode.PLAY; private set
    var x get() = p[0]; set(v) { p[0] = v }
    var z get() = p[1]; set(v) { p[1] = v }
    var yaw = startYaw(); var pitch = -.08f
    var bodyYaw = yaw
    var gait = Gait.IDLE; private set
    var speed = 0f; private set
    var stamina = 1f; private set
    var elapsed = 0f; private set
    var caughtCount = 0; private set
    var modeTime = 0f; private set
    val found = BooleanArray(maze.marks.size)
    val foundCount get() = found.count { it }
    val visited = BooleanArray(maze.halls.size)
    val doors = maze.doors.map(::DoorState)
    val exit = doors.first { it.door.exit }
    var exitUnlocked = false; private set
    val pocong = Pocong()
    var threat = 99f; private set
    private var nextHaunt = maze.spec.firstHaunt
    private var stride = 0f
    val cam = FloatArray(3); val look = FloatArray(3)
    private val d0 = exit.door
    private val exitBox = if (d0.dir.alongX) Box(d0.x - DOOR_GAP / 2, d0.x + DOOR_GAP / 2, d0.z - .06f, d0.z + .06f) else Box(d0.x - .06f, d0.x + .06f, d0.z - DOOR_GAP / 2, d0.z + DOOR_GAP / 2)

    init { colliders.extra = listOf(exitBox); sight.extra = colliders.extra; camera(1f) }

    /** Face the way out of the first cell. yaw 0 looks along -Z. */
    private fun startYaw(): Float {
        val d = Dir.entries.firstOrNull { !maze.isWall(maze.spawnCx, maze.spawnCz, it) } ?: Dir.N
        return atan2(-d.dx.toFloat(), -d.dz.toFloat())
    }

    fun nearestMark() = maze.marks.indices.firstOrNull { !found[it] && Maze.dist(maze.marks[it].x, maze.marks[it].z, x, z) < 2f }
    fun atExit() = Maze.dist(exit.door.x, exit.door.z, x, z) < 2.4f && exit.target < 1f

    fun update(dt: Float, i: Input) {
        modeTime += dt
        when (mode) {
            Mode.PLAY -> play(dt, i)
            Mode.CAUGHT -> if (modeTime > 1.9f) respawn()
            Mode.WON -> {}
        }
        i.use = false; i.lookX = 0f; i.lookY = 0f
        camera(min(1f, dt * 14))
    }

    private fun play(dt: Float, i: Input) {
        elapsed += dt
        yaw -= i.lookX; pitch = (pitch - i.lookY).coerceIn(-.62f, .42f)
        val push = min(1f, hypot(i.x, i.y))
        val run = i.run && push > .3f && stamina > .02f
        stamina = if (run) max(0f, stamina - dt * .20f) else min(1f, stamina + dt * .14f)
        val goal = if (push < .05f) 0f else (if (run) RUN else WALK * push)
        speed += (goal - speed) * min(1f, dt * 10)
        if (push >= .05f) {
            val fx = -sin(yaw); val fz = -cos(yaw); val rx = cos(yaw); val rz = -sin(yaw)
            val mx = (rx * i.x + fx * i.y) / push; val mz = (rz * i.x + fz * i.y) / push
            p[0] += mx * speed * dt; p[1] += mz * speed * dt
            colliders.push(p, RADIUS)
            bodyYaw += turn(bodyYaw, atan2(-mx, -mz)) * min(1f, dt * 10)
            stride += speed * dt
            if (stride > if (run) 1.15f else .78f) { stride = 0f; ev.step(run) }
        }
        gait = if (speed < .15f) Gait.IDLE else if (speed > WALK * 1.15f) Gait.RUN else Gait.WALK
        updateDoors(dt)
        maze.hallAtPos(x, z)?.let { if (!visited[it.id]) { visited[it.id] = true; ev.hallEntered(it) } }
        if (i.use) use()
        if (exit.open > .8f && Maze.dist(exit.door.x, exit.door.z, x, z) < 1.0f) { mode = Mode.WON; modeTime = 0f; endHaunt(); ev.won(); return }
        updatePocong(dt)
    }

    private fun use() {
        nearestMark()?.let { k ->
            found[k] = true; ev.markFound(k, foundCount)
            if (foundCount == found.size) exitUnlocked = true
            return
        }
        if (atExit()) if (exitUnlocked) { exit.target = 1.05f; colliders.extra = emptyList(); sight.extra = colliders.extra; ev.exitOpened() } else ev.exitLocked()
    }

    private fun updateDoors(dt: Float) = doors.forEach { d ->
        if (!d.door.exit) {
            val near = Maze.dist(d.door.x, d.door.z, x, z) < 1.9f || pocong.active && Maze.dist(d.door.x, d.door.z, pocong.x, pocong.z) < 1.6f
            if (near && d.target < 1f) { d.target = 1.05f; if (!d.used) { d.used = true; ev.doorOpened(d.door) } }
        }
        d.open += (d.target - d.open) * min(1f, dt * 3.2f)
    }

    private fun updatePocong(dt: Float) {
        val hall = maze.hallAtPos(x, z) != null
        if (!pocong.active) {
            threat = 99f; nextHaunt -= dt
            if (nextHaunt <= 0 && !hall) { if (spawnPocong()) ev.hauntStarted(); nextHaunt = maze.spec.hauntGap * (1f + rng.float() * .5f) }
            return
        }
        if (hall) { endHaunt(); return }                       // halls are safe ground
        val q = pocong; val before = q.hop
        q.period = .8f * sqrt(1.45f / maze.spec.hopSpeed)
        q.hop += dt / q.period
        if (before < Pocong.LAND && q.hop >= Pocong.LAND) ev.hopLanded(q.x, q.z)
        if (q.hop >= 1f) q.hop -= 1f
        q.repath -= dt
        if (q.repath <= 0f) { q.path = maze.path(maze.cell(q.x), maze.cell(q.z), maze.cell(x), maze.cell(z)); q.repath = .4f }
        while (q.path.size > 1 && maze.cell(q.x) + maze.cell(q.z) * maze.size == q.path[1] && near(q, q.path[1])) q.path = q.path.copyOfRange(1, q.path.size)
        val direct = q.path.size <= 1 || colliders.clear(q.x, q.z, x, z, .28f) == 1f
        val tx = if (direct) x else maze.center(q.path[1] % maze.size); val tz = if (direct) z else maze.center(q.path[1] / maze.size)
        val dx = tx - q.x; val dz = tz - q.z; val d = hypot(dx, dz)
        if (d > .02f) q.yaw += turn(q.yaw, atan2(dx, dz)) * min(1f, dt * 7)
        if (q.hop > Pocong.LIFT && q.hop < Pocong.LAND && d > .02f) {      // it only travels while off the ground
            val s = min(d, maze.spec.hopSpeed / (Pocong.LAND - Pocong.LIFT) * dt); q.x += dx / d * s; q.z += dz / d * s
        }
        threat = Maze.dist(q.x, q.z, x, z)
        if (threat < 1.05f) { mode = Mode.CAUGHT; modeTime = 0f; caughtCount++; speed = 0f; gait = Gait.IDLE; q.yaw = atan2(x - q.x, z - q.z); ev.caught() }
    }
    private fun near(q: Pocong, c: Int) = Maze.dist(q.x, q.z, maze.center(c % maze.size), maze.center(c / maze.size)) < .5f

    /** Starts somewhere out of sight, a fair walk away. */
    private fun spawnPocong(): Boolean {
        val lo = min(24f, maze.size * CELL * .40f); val hi = max(46f, lo * 2)
        repeat(80) {
            val cx = rng.int(0, maze.size - 1); val cz = rng.int(0, maze.size - 1)
            if (maze.hallAt(cx, cz) != null) return@repeat
            val wx = maze.center(cx); val wz = maze.center(cz); val d = Maze.dist(wx, wz, x, z)
            if (d < lo || d > hi || colliders.clear(wx, wz, x, z) == 1f) return@repeat
            place(wx, wz); return true
        }
        return false
    }
    fun place(wx: Float, wz: Float) { pocong.run { active = true; x = wx; z = wz; hop = 0f; repath = 0f; yaw = atan2(this@Game.x - wx, this@Game.z - wz) } }
    /** Breathing and camera only, behind the title. */
    fun idle(dt: Float) { pitch = -.08f; camera(min(1f, dt * 6)) }
    /** Moves the player; for screenshots. */
    fun stand(wx: Float, wz: Float) { p[0] = wx; p[1] = wz; camera(1f) }
    private fun endHaunt() { if (pocong.active) { pocong.active = false; threat = 99f; ev.hauntEnded() } }

    private fun respawn() {
        p[0] = maze.spawnX; p[1] = maze.spawnZ; yaw = startYaw(); bodyYaw = yaw; pitch = -.08f; stamina = 1f
        mode = Mode.PLAY; modeTime = 0f; nextHaunt = maze.spec.hauntGap; endHaunt(); camera(1f); ev.respawned()
    }

    private fun camera(k: Float) {
        val tx: Float; val ty: Float; val tz: Float; val lx: Float; val ly: Float; val lz: Float
        if (mode == Mode.CAUGHT) {                              // from the player's eyes, straight into its face
            val sx = sin(pocong.yaw); val sz = cos(pocong.yaw); val shake = max(0f, 1f - modeTime) * .025f
            tx = pocong.x + sx * 1.18f + sin(modeTime * 71) * shake; ty = 1.56f + sin(modeTime * 57) * shake; tz = pocong.z + sz * 1.18f
            lx = pocong.x + sx * .45f; ly = 1.52f; lz = pocong.z + sz * .45f
        } else {
            val cp = cos(pitch); val fx = -sin(yaw) * cp; val fy = sin(pitch); val fz = -cos(yaw) * cp; val rx = cos(yaw); val rz = -sin(yaw)
            val side = .46f
            // Swing out to the shoulder first, then back, each stopped by walls.
            val s = side * sight.clear(x, z, x + rx * side, z + rz * side, .16f); val hx = x + rx * s; val hz = z + rz * s
            val back = 2.0f; val c = sight.clear(hx, hz, hx - fx * back, hz - fz * back, .16f)
            tx = hx - fx * back * c; tz = hz - fz * back * c; ty = (1.60f - fy * back * c).coerceIn(.35f, 2.85f)
            lx = hx + fx * 4; ly = 1.52f + fy * 4; lz = hz + fz * 4
        }
        val q = if (mode == Mode.CAUGHT) 1f else k
        cam[0] += (tx - cam[0]) * q; cam[1] += (ty - cam[1]) * q; cam[2] += (tz - cam[2]) * q
        if (mode != Mode.CAUGHT) {                              // easing can cut a corner, so pull back inside the walls
            val c = sight.clear(x, z, cam[0], cam[2], .10f); if (c < 1f) { cam[0] = x + (cam[0] - x) * c; cam[2] = z + (cam[2] - z) * c }
        }
        look[0] = lx; look[1] = ly; look[2] = lz
    }

    companion object {
        const val WALK = 2.55f; const val RUN = 4.15f; const val RADIUS = .30f
        fun turn(from: Float, to: Float): Float { var d = (to - from) % (2 * PI).toFloat(); if (d > PI) d -= (2 * PI).toFloat(); if (d < -PI) d += (2 * PI).toFloat(); return d }
    }
}
