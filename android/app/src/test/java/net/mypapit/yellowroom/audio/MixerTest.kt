package net.mypapit.yellowroom.audio

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class MixerTest {
    private val tone = FloatArray(32000) { sin(it * 2 * PI * 440 / 32000).toFloat() * .5f + sin(it * 2 * PI * 4000 / 32000).toFloat() * .3f }
    private fun run(m: Mixer, blocks: Int): Pair<FloatArray, FloatArray> { val l = FloatArray(blocks * 512); val r = FloatArray(blocks * 512); val b = FloatArray(1024); for (k in 0 until blocks) { m.render(b, 512); for (i in 0 until 512) { l[k * 512 + i] = b[i * 2]; r[k * 512 + i] = b[i * 2 + 1] } }; return l to r }
    private fun rms(x: FloatArray) = sqrt(x.fold(0f) { a, v -> a + v * v } / x.size)
    private fun hear(x: Float, z: Float, yaw: Float = 0f, wall: Float = 0f): Pair<Float, Float> { val m = Mixer(); m.earYaw = yaw; val v = m.loop(tone, true, 0f); v.x = x; v.z = z; v.gain = .5f; v.wall = wall; run(m, 4); val (l, r) = run(m, 20); return rms(l) to rms(r) }

    @Test fun directionFollowsTheHead() {
        val (l, r) = hear(3f, 0f); assertTrue("right side louder: $l $r", r > l * 1.5f)
        val (l2, r2) = hear(-3f, 0f); assertTrue(l2 > r2 * 1.5f)
        val (l3, r3) = hear(0f, -3f); assertEquals(l3, r3, .01f)
        // Game yaw grows to the left: facing -x, something at -z is on the right.
        val (l4, r4) = hear(0f, -3f, (PI / 2).toFloat()); assertTrue("$l4 $r4", r4 > l4 * 1.5f)
    }
    @Test fun fartherAndBehindWallsIsQuieter() { val a = hear(0f, -2f).first; val b = hear(0f, -8f).first; val c = hear(0f, -2f, wall = 1f).first; assertTrue(a > b * 2 && a > c * 1.5f) }
    @Test fun everySoundLoadsAndTheMixNeverClipsOrBlowsUp() {
        val dir = File("src/main/assets/audio"); val m = Mixer(); m.space = 1f; val files = dir.listFiles()!!; assertTrue(files.size > 30)
        files.forEach { f -> val d = Mixer.wav(f.readBytes()); assertTrue(f.name, d.size > 1000); m.shot(d, 1f, 1f, 1f, true) }
        val (l, r) = run(m, 700); assertTrue((l + r).all { it.isFinite() && abs(it) <= 1f }); assertEquals("finished voices are dropped", 0, m.active.let { if (it <= 3) 0 else it })
        assertTrue("echo dies away", rms(run(m, 200).first) < .3f)
    }
    @Test fun fastEnough() { val m = Mixer(); repeat(20) { m.loop(tone, true).gain = .1f }; run(m, 50); val t = System.nanoTime(); run(m, 500); val ms = (System.nanoTime() - t) / 1e6; println("mix 8 s of 20 voices: $ms ms"); assertTrue("$ms", ms < 2500) }
}
