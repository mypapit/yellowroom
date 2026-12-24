package net.mypapit.yellowroom.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Small binaural mixer. Each placed sound gets a time difference between the ears, a head shadow, distance fall-off,
 * muffling through walls and a share of the corridor echo. Setters may be called from any thread; [render] from one.
 */
class Mixer {
    companion object {
        const val RATE = 32000
        /** Reads a 16-bit mono WAV written by tools/audio/sounds.py. */
        fun wav(b: ByteArray): FloatArray { val s = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); return FloatArray(s.remaining()) { s.get(it) / 32768f } }
        private const val EAR = .00033f * RATE                  // half of the largest delay between the ears, in samples
    }

    inner class Voice(internal val data: FloatArray, internal val loop: Boolean, private val placed: Boolean, internal val echo: Float, private val near: Float, private val reach: Float) {
        @Volatile var x = 0f; @Volatile var z = 0f
        @Volatile var gain = 0f
        @Volatile var rate = 1f
        /** 0 in plain sight, 1 behind walls. */
        @Volatile var wall = 0f
        internal var at = 0.0; internal var done = false
        private var gl = 0f; private var gr = 0f; private var dl = 0f; private var dr = 0f; private var cut = 1f; private var fl = 0f; private var fr = 0f; private var cl = 1f; private var cr = 1f; private var fresh = true
        private fun sample(p: Double): Float { val n = data.size; var i = kotlin.math.floor(p).toInt(); val f = (p - i).toFloat(); if (loop) { i %= n; if (i < 0) i += n; val j = if (i + 1 == n) 0 else i + 1; return data[i] + (data[j] - data[i]) * f }; if (i < 0 || i + 1 >= n) return 0f; return data[i] + (data[i + 1] - data[i]) * f }

        internal fun mix(l: FloatArray, r: FloatArray, send: FloatArray, n: Int) {
            var tl = gain; var tr = gain; var pan = 0f; var back = 0f
            if (placed) {
                val dx = x - earX; val dz = z - earZ; val d = hypot(dx, dz)
                val s = sin(earYaw); val c = cos(earYaw)                        // yaw 0 looks along -z
                val right = dx * c - dz * s; val front = -dx * s - dz * c
                val k = if (d < .01f) 0f else 1f / d; val close = (d / .6f).coerceAtMost(1f); pan = right * k * close; back = max(0f, -front * k) * close
                val fall = near / max(near, d) * (1f - (d / reach).coerceAtMost(1f)).let { it * it * (3 - 2 * it) }.let { sqrt(it) } * (1f - .55f * wall)
                val a = (pan + 1) * PI.toFloat() / 4
                tl = gain * fall * (.16f + .84f * cos(a)) * 1.2f; tr = gain * fall * (.16f + .84f * sin(a)) * 1.2f
            }
            val wantL = max(0f, pan) * 2 * EAR; val wantR = max(0f, -pan) * 2 * EAR
            val open = (1f - .80f * wall) * (1f - .35f * back)                   // low-pass openness, before the head shadow
            val wl = open * (1f - .72f * max(0f, pan)); val wr = open * (1f - .72f * max(0f, -pan))
            if (fresh) { fresh = false; if (!loop) { gl = tl; gr = tr }; dl = wantL; dr = wantR; cl = wl; cr = wr }
            if (tl < 1e-4f && tr < 1e-4f && gl < 1e-4f && gr < 1e-4f) { gl = tl; gr = tr; at += n * rate.toDouble(); if (loop) at %= data.size.toDouble() else if (at > data.size + 64) done = true; return }
            val k = 1f / n; val sl = (tl - gl) * k; val sr = (tr - gr) * k; val el = (wantL - dl) * k; val er = (wantR - dr) * k; val hl = (wl - cl) * k; val hr = (wr - cr) * k; val q = rate
            for (i in 0 until n) {
                gl += sl; gr += sr; dl += el; dr += er; cl += hl; cr += hr
                val a = cl * cl; val b = cr * cr
                val vl = sample(at - dl); val vr = if (placed) sample(at - dr) else vl
                fl += (vl - fl) * a.coerceIn(.02f, 1f); fr += (vr - fr) * b.coerceIn(.02f, 1f)
                l[i] += fl * gl; r[i] += fr * gr; send[i] += (fl * gl + fr * gr) * .5f * echo; at += q
            }
            if (loop) at %= data.size.toDouble() else if (at > data.size + 64) done = true
        }
    }

    @Volatile var earX = 0f; @Volatile var earZ = 0f; @Volatile var earYaw = 0f
    @Volatile var master = 1f; private var m = 0f
    /** 0 = dry corridor, 1 = large hall or tiled room. */
    @Volatile var space = .3f; private var sp = .3f
    private val lock = Any(); private val incoming = ArrayList<Voice>(); private var clear = false
    private val voices = ArrayList<Voice>()
    val active get() = voices.size

    fun loop(d: FloatArray, placed: Boolean, echo: Float = .15f, near: Float = 1.2f, reach: Float = 16f, start: Double = 0.0) = Voice(d, true, placed, echo, near, reach).also { it.at = start; synchronized(lock) { incoming += it } }
    fun shot(d: FloatArray, gain: Float, x: Float = 0f, z: Float = 0f, placed: Boolean = false, wall: Float = 0f, rate: Float = 1f, echo: Float = .25f, near: Float = 1.5f, reach: Float = 30f): Voice =
        Voice(d, false, placed, echo, near, reach).also { it.gain = gain; it.x = x; it.z = z; it.wall = wall; it.rate = rate; synchronized(lock) { if (incoming.size < 32) incoming += it } }
    /** Drops every voice, for a new maze. */
    fun reset() = synchronized(lock) { incoming.clear(); clear = true }

    // Echo: eight damped delay lines mixed by a Householder matrix, alternately heard left and right.
    private val lens = intArrayOf(907, 1151, 1409, 1693, 1999, 2281, 2593, 2939); private val lines = lens.map { FloatArray(it) }; private val pos = IntArray(8); private val damp = FloatArray(8); private val o = FloatArray(8)
    private val send = FloatArray(1024); private val l = FloatArray(1024); private val r = FloatArray(1024)
    private var hpL = 0f; private var hpR = 0f

    /** Fills [out] with interleaved left and right samples. */
    fun render(out: FloatArray, frames: Int) {
        synchronized(lock) { if (clear) { voices.clear(); clear = false }; voices += incoming; incoming.clear() }
        l.fill(0f, 0, frames); r.fill(0f, 0, frames); send.fill(0f, 0, frames)
        var i = 0; while (i < voices.size) { val v = voices[i]; v.mix(l, r, send, frames); if (v.done) { voices[i] = voices.last(); voices.removeAt(voices.size - 1) } else i++ }
        val ds = (space - sp) / frames; val dm = (master - m) / frames
        for (n in 0 until frames) {
            sp += ds; m += dm; var sum = 0f; val fb = .72f + .20f * sp
            for (k in 0 until 8) { val v = lines[k][pos[k]]; damp[k] += (v - damp[k]) * .42f; o[k] = damp[k]; sum += o[k] }
            sum *= .25f
            for (k in 0 until 8) { val w = (o[k] - sum) * fb + send[n]; lines[k][pos[k]] = if (abs(w) < 1e-12f) 0f else w; if (++pos[k] == lens[k]) pos[k] = 0 }
            val wet = .22f + .38f * sp
            var a = l[n] + (o[0] + o[2] - o[4] + o[6]) * wet; var b = r[n] + (o[1] - o[3] + o[5] + o[7]) * wet
            hpL += (a - hpL) * .004f; hpR += (b - hpR) * .004f; a -= hpL; b -= hpR
            out[n * 2] = tanh(a * m * 1.15f); out[n * 2 + 1] = tanh(b * m * 1.15f)
        }
    }
}
