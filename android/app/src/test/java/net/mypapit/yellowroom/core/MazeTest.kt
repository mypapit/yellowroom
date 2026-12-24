package net.mypapit.yellowroom.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class MazeTest {
    private val mazes = Levels.all.map { Maze(it) }

    @Test fun sizesFollowTheBrief() {
        val s = mazes.map { it.size }
        assertTrue(s[0] < s[1] && s[1] <= 11)
        assertEquals(2080, mazes[2].spec.seed); assertEquals(listOf(25, 25, 25, 25), s.subList(2, 6))
        for (i in 6..9) assertTrue(s[i] > s[i - 1])
        for (i in 1..9) assertTrue(mazes[i].spec.hopSpeed > mazes[i - 1].spec.hopSpeed)
        mazes.forEach { assertEquals("maze ${it.spec.number}", it.spec.washrooms, it.washrooms.size) }
    }
    @Test fun rngMatchesWebVersion() {       // first values of mulberry32(2080) from Node
        val r = Rng(2080); EXPECTED.forEach { assertEquals(it, r.next(), 1e-12) }
    }
    @Test fun tenDistinctMazes() {
        assertEquals(10, mazes.size)
        assertEquals((1..10).toList(), mazes.map { it.spec.number })
        assertEquals(10, mazes.map { m -> m.walls.map { listOf(it.x, it.z, it.dir) }.hashCode() }.toSet().size)
    }
    @Test fun everyMazeCanBeFinished() = mazes.forEach { m ->
        val at = "maze ${m.spec.number}"
        val reach = m.flood(m.spawnCx, m.spawnCz) { x, z, d -> m.canPass(x, z, d) }
        assertTrue("$at has unreachable cells", reach.all { it })
        assertEquals(at, m.spec.marks, m.marks.size)
        assertTrue(at, m.exit.exit && m.inGrid(m.exit.cx + m.exit.dir.dx, m.exit.cz + m.exit.dir.dz))
    }
    @Test fun doorsSitInWallsAndHallsAreSealed() = mazes.forEach { m ->
        m.doors.forEach { assertTrue("maze ${m.spec.number} door in open gap", m.isWall(it.cx, it.cz, it.dir)) }
        m.halls.forEach { h -> for (z in h.z0 until h.z1) for (x in h.x0 until h.x1) for (d in Dir.entries)
            if (!h.has(x + d.dx, z + d.dz)) assertTrue("maze ${m.spec.number} hall leaks", m.isWall(x, z, d)) }
    }
    /** Walks the real collision boxes, not just the grid: the bug in the web version was that the two disagreed. */
    @Test fun doorwaysAreWalkableAndWallsAreSolid() = mazes.forEach { m ->
        val c = Colliders(m)
        m.doors.forEach { d ->
            val s = 1.2f
            val clear = c.clear(d.x - d.dir.dx * s, d.z - d.dir.dz * s, d.x + d.dir.dx * s, d.z + d.dir.dz * s, .30f)
            assertEquals("maze ${m.spec.number} door blocked", 1f, clear, 0f)
        }
        for (z in 0 until m.size) for (x in 0 until m.size) for (d in Dir.entries) {
            val cl = c.clear(m.center(x), m.center(z), m.center(x) + d.dx * CELL, m.center(z) + d.dz * CELL)
            val passable = !m.isWall(x, z, d) || m.doorAt(x, z, d) != null
            assertEquals("maze ${m.spec.number} $x,$z $d", passable, cl == 1f)
        }
    }
    @Test fun marksHangOnSolidWall() = mazes.forEach { m -> val c = Colliders(m)
        m.marks.forEach { k ->
            val nx = sin(k.angle); val nz = cos(k.angle)
            assertTrue("maze ${m.spec.number} mark floats", c.clear(k.x, k.z, k.x - nx * .2f, k.z - nz * .2f) < 1f)
            assertEquals("maze ${m.spec.number} mark buried", 1f, c.clear(k.x + nx * .02f, k.z + nz * .02f, k.x + nx, k.z + nz), 0f)
        } }
    @Test fun pocongCanReachEveryCorridor() = mazes.forEach { m ->
        assertTrue(m.path(m.spawnCx, m.spawnCz, m.size - 1, 0).size > 1)
        assertTrue(m.path(0, m.size - 1, m.size - 1, 0).size > 1)
    }
}
private val EXPECTED = listOf(0.323646099306643, 0.2234070017002523, 0.2670946726575494, 0.3981036434415728, 0.8674080669879913)
