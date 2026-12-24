package net.mypapit.yellowroom

import net.mypapit.yellowroom.core.*
import net.mypapit.yellowroom.render.Stage
import kotlin.math.cos
import kotlin.math.sin

/** Debug builds only: jumps to a thing in the maze so that it can be photographed. "what:index[:metres[:side]]" */
object Tour {
    /** Debug: how many game steps per picture the autopilot takes; 0 = a person plays. */
    var auto = 0
    /** Debug: the game stands still for a posed picture, without the controls. */
    var still = false

    /** Plays by itself with the same inputs a thumb gives. */
    fun steer(g: Game, i: Input) {
        val m = g.maze; val k = g.found.indexOfFirst { !it }; val e = g.exit.door
        var tx: Float; var tz: Float
        if (k >= 0) { tx = m.marks[k].x; tz = m.marks[k].z; if (Maze.dist(g.x, g.z, tx, tz) < 1.6f) i.use = true }
        else if (g.exit.target > 1f) { tx = e.x + e.dir.dx * .5f; tz = e.z + e.dir.dz * .5f }
        else { tx = e.x - e.dir.dx * 1.3f; tz = e.z - e.dir.dz * 1.3f; if (Maze.dist(g.x, g.z, tx, tz) < .5f) i.use = true }
        val path = if (g.exit.target > 1f) IntArray(0) else m.path(m.cell(g.x), m.cell(g.z), m.cell(tx), m.cell(tz))
        if (path.size > 1) {
            val hx = m.center(path[0] % m.size); val hz = m.center(path[0] / m.size); tx = m.center(path[1] % m.size); tz = m.center(path[1] / m.size)
            val off = if (tx == hx) g.x - hx else g.z - hz
            if (kotlin.math.abs(off) > .25f && Maze.dist(g.x, g.z, tx, tz) > CELL * .55f) { if (tx == hx) tz = g.z + (tz - g.z) * .15f else tx = g.x + (tx - g.x) * .15f }
        }
        val want = kotlin.math.atan2(-(tx - g.x), -(tz - g.z)); val turn = Game.turn(g.yaw, want)
        i.lookX = -turn * .25f; val a = Game.turn(g.yaw + turn * .25f, want); i.x = -sin(a); i.y = cos(a); i.run = g.stamina > .3f
    }

    fun go(cmd: String, g: Game, d: Dressing, stage: Stage) {
        val p = cmd.split(":"); val i = p.getOrNull(1)?.toIntOrNull() ?: 0; val m = p.getOrNull(2)?.toFloatOrNull() ?: 2.2f; val side = p.getOrNull(3)?.toFloatOrNull() ?: 0f
        fun front(x: Float, y: Float, z: Float, yaw: Float, h: Float = 1.5f) {
            val sx = sin(yaw); val cz = cos(yaw); g.stand(x + sx * m, z + cz * m)
            stage.eye = floatArrayOf(x + sx * m + cz * side, h, z + cz * m - sx * side, x, y, z)
        }
        fun item(vararg k: Prop) = d.items.filter { it.prop in k }.let { it[i % it.size] }
        g.pocong.active = false; MainActivity.freeze = 0f; still = false
        when (p[0]) {
            "auto" -> { stage.eye = null; auto = i }
            "play" -> stage.eye = null
            "lamp" -> item(Prop.LAMP).let { front(it.x, .5f, it.z, it.yaw, 1.3f) }
            // The player in the beam, seen from beside the lamp.
            "face" -> item(Prop.LAMP).let { front(it.x, 1.2f, it.z, it.yaw); g.yaw = it.yaw; g.bodyYaw = it.yaw; stage.eye = floatArrayOf(it.x + cos(it.yaw) * .5f, .5f, it.z - sin(it.yaw) * .5f, g.x, 1.35f, g.z, 1f) }
            "crt" -> item(Prop.CRT_DESK, Prop.CRT_BSOD, Prop.CRT_TERM).let { front(it.x, it.y + .2f, it.z, it.yaw) }
            "bsod" -> item(Prop.CRT_BSOD).let { front(it.x, it.y + .2f, it.z, it.yaw) }
            "prop" -> { val k = d.items[i % d.items.size]; android.util.Log.i("YR", "${k.prop}"); front(k.x, k.y + .4f, k.z, k.yaw) }
            "wash" -> item(Prop.BASIN, Prop.TOILET).let { front(it.x, .8f, it.z, it.yaw) }
            "mark" -> g.maze.marks[i].let { front(it.x, 1.45f, it.z, it.angle) }
            "stencil" -> d.stencils[i % d.stencils.size].let { front(it.x, it.y, it.z, it.angle) }
            "door" -> g.doors[i % g.doors.size].door.let { front(it.x, 1.2f, it.z, Maze.faceAngle(it.dir)) }
            "exit" -> g.exit.door.let { front(it.x, 1.3f, it.z, Maze.faceAngle(it.dir) + Math.PI.toFloat()) }
            "unlocked" -> { g.maze.marks.forEach { g.stand(it.x, it.z); g.update(.01f, Input().apply { use = true }) }; g.exit.door.let { front(it.x, 1.3f, it.z, Maze.faceAngle(it.dir) + Math.PI.toFloat()) } }
            "ghost" -> { stage.eye = null; val s = -sin(g.yaw); val c = -cos(g.yaw); g.place(g.x + s * m, g.z + c * m) }
            // Posed: percent through the hop, camera metres, degrees round from its face, camera height, height looked at, metres from the player.
            "pocong" -> { val far = p.getOrNull(6)?.toFloatOrNull() ?: 4f; g.place(g.x - sin(g.yaw) * far, g.z - cos(g.yaw) * far); g.pocong.hop = i / 100f; still = true
                val q = g.pocong; val a = q.yaw + Math.toRadians(side.toDouble()).toFloat(); stage.eye = floatArrayOf(q.x + sin(a) * m, p.getOrNull(4)?.toFloatOrNull() ?: 1.5f, q.z + cos(a) * m, q.x, p.getOrNull(5)?.toFloatOrNull() ?: 1f, q.z) }
            // Half a second (or index / 1000) into being caught, then frozen.
            "caught" -> { stage.eye = null; g.place(g.x - sin(g.yaw) * .9f, g.z - cos(g.yaw) * .9f); MainActivity.freeze = if (i == 0) .5f else i / 1000f }
            "at" -> { stage.eye = null; g.stand(p[1].toFloat(), p[2].toFloat()); g.yaw = p[3].toFloat() }
        }
    }
}
