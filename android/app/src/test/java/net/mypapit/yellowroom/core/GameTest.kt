package net.mypapit.yellowroom.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class GameTest {
    private class Log : GameEvents { var won = 0; var caught = 0; var respawned = 0; var locked = 0; var lands = 0; var haunts = 0
        override fun won() { won++ } override fun caught() { caught++ } override fun respawned() { respawned++ }
        override fun exitLocked() { locked++ } override fun hopLanded(x: Float, z: Float) { lands++ } override fun hauntStarted() { haunts++ } }

    /** Steers with the same inputs a thumb gives, along the cell path, then to the exact spot. */
    private fun walkTo(g: Game, tx: Float, tz: Float, stop: Float, limit: Float, run: Boolean = false): Boolean {
        val i = Input(); val dt = 1 / 30f; var t = 0f
        while (t < limit && g.mode != Mode.WON) {
            if (Maze.dist(g.x, g.z, tx, tz) < stop) return true
            val m = g.maze; val path = m.path(m.cell(g.x), m.cell(g.z), m.cell(tx), m.cell(tz))
            var ax = tx; var az = tz
            if (path.size > 1) {
                ax = m.center(path[1] % m.size); az = m.center(path[1] / m.size)
                val hx = m.center(path[0] % m.size); val hz = m.center(path[0] / m.size)
                val off = if (ax == hx) g.x - hx else g.z - hz                    // line up with the opening first
                if (kotlin.math.abs(off) > .25f && Maze.dist(g.x, g.z, ax, az) > CELL * .55f) { if (ax == hx) az = g.z + (az - g.z) * .15f else ax = g.x + (ax - g.x) * .15f }
            }
            g.yaw = atan2(-(ax - g.x), -(az - g.z)); i.y = 1f; i.run = run
            g.update(dt, i); t += dt
        }
        return g.mode == Mode.WON
    }

    @Test fun everyMazeCanBePlayedToTheEnd() = Levels.all.forEach { spec ->
        val log = Log(); val m = Maze(spec); val g = Game(m, Dressing(m), log); val at = "maze ${spec.number}"
        m.marks.forEachIndexed { k, mark ->
            var tries = 0
            while (!walkTo(g, mark.x, mark.z, 1.6f, 400f)) assertTrue("$at: stuck on mark $k at ${g.x},${g.z}", tries++ < 3)
            g.update(.03f, Input().apply { use = true }); assertTrue("$at mark $k", g.found[k])
        }
        val e = m.exit; val ix = e.x - e.dir.dx * 1.3f; val iz = e.z - e.dir.dz * 1.3f
        assertTrue("$at: cannot reach exit", walkTo(g, ix, iz, .5f, 400f))
        g.update(.03f, Input().apply { use = true }); repeat(60) { g.update(.03f, Input()) }
        g.yaw = atan2(-(e.x - g.x), -(e.z - g.z)); repeat(60) { g.update(.03f, Input().apply { y = 1f }) }
        assertEquals("$at pos ${g.x},${g.z} exit ${e.x},${e.z} ${e.dir} open ${g.exit.open} unlocked ${g.exitUnlocked} mode ${g.mode} locked ${log.locked}", 1, log.won)
        println("$at finished in ${g.elapsed.toInt()} s walking, caught ${log.caught}, haunts ${log.haunts}, lamps ${Dressing(m).lamps.size}, screens ${Dressing(m).screens.size}")
    }

    @Test fun exitStaysShutWithoutMarks() {
        val m = Maze(Levels.all[0]); val log = Log(); val g = Game(m, Dressing(m), log); val e = m.exit
        g.x = e.x - e.dir.dx * 1.2f; g.z = e.z - e.dir.dz * 1.2f
        g.update(.03f, Input().apply { use = true }); assertEquals(1, log.locked)
        g.yaw = atan2(-e.dir.dx.toFloat(), -e.dir.dz.toFloat()); repeat(200) { g.update(.03f, Input().apply { y = 1f }) }
        assertEquals(0, log.won); assertTrue(m.hallAtPos(g.x, g.z) != null)
    }

    @Test fun pocongCatchesAPlayerWhoStandsStillAndKeepsMarks() = Levels.all.forEach { spec ->
        val m = Maze(spec); val log = Log(); val g = Game(m, Dressing(m), log); g.found[0] = true
        var t = 0f; while (t < 400f && log.respawned == 0) { g.update(1 / 30f, Input()); t += 1 / 30f }
        assertEquals("maze ${spec.number}", 1, log.caught); assertTrue(log.lands > 3); assertTrue(g.found[0]); assertEquals(m.spawnX, g.x, 0f)
    }

    @Test fun pocongMovesAtItsRatedSpeedAndNeverThroughWalls() {
        val m = Maze(Levels.all[2]); val g = Game(m, Dressing(m), Log()); val bare = Colliders(m)
        g.place(m.center(0), m.center(0)); var dist = 0f; var t = 0f
        while (t < 8f) { val ox = g.pocong.x; val oz = g.pocong.z; g.update(1 / 60f, Input()); t += 1 / 60f
            dist += hypot(g.pocong.x - ox, g.pocong.z - oz); assertEquals(1f, bare.clear(ox, oz, g.pocong.x, g.pocong.z), 0f) }
        assertEquals(m.spec.hopSpeed, dist / t, .2f)
    }

    @Test fun cameraNeverLeavesTheCorridor() = Levels.all.take(4).forEach { spec ->
        val m = Maze(spec); val g = Game(m, Dressing(m), Log()); val bare = Colliders(m); val r = Rng(5)
        repeat(3000) { g.update(1 / 30f, Input().apply { y = 1f; x = r.range(-1f, 1f); lookX = r.range(-.2f, .25f) })
            if (g.mode == Mode.PLAY && g.modeTime > .5f) assertTrue("maze ${spec.number}", bare.clear(g.x, g.z, g.cam[0], g.cam[2]) == 1f || Maze.dist(g.x, g.z, g.cam[0], g.cam[2]) < 1f) }
    }

    @Test fun nothingSolidBlocksACorridor() = Levels.all.forEach { spec ->
        val m = Maze(spec); val g = Game(m, Dressing(m), Log())
        assertEquals("maze ${spec.number} spawn", 1f, g.colliders.clear(m.spawnX, m.spawnZ, m.spawnX + .01f, m.spawnZ, .3f), 0f)
        for (z in 0 until m.size) for (x in 0 until m.size) for (d in listOf(Dir.E, Dir.S)) if (m.canPass(x, z, d) && m.hallAt(x, z) == null && m.hallAt(x + d.dx, z + d.dz) == null)
            assertEquals("maze ${spec.number} $x,$z", 1f, g.colliders.clear(m.center(x), m.center(z), m.center(x + d.dx), m.center(z + d.dz), .3f), 0f)
    }
}
