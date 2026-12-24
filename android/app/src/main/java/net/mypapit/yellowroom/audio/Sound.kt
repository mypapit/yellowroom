package net.mypapit.yellowroom.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import net.mypapit.yellowroom.core.*
import kotlin.concurrent.thread
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** A humming light tube near the player, filled in by the renderer so that sound and picture flicker together. */
class Hum { var x = 0f; var z = 0f; var level = 0f; var sick = false; var on = false }

/** Everything the player hears. Call from the UI thread. */
class Sound(context: Context) {
    private val assets = context.assets; private val am = context.getSystemService(AudioManager::class.java)
    private val mixer = Mixer()
    @Volatile private var bank: Map<String, FloatArray> = emptyMap()
    @Volatile private var running = false; private var worker: Thread? = null
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs()).setOnAudioFocusChangeListener { c -> focused = c > 0; volume() }.build()
    private var focused = true
    var on = true; set(v) { field = v; volume() }
    private fun attrs() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private fun volume() { mixer.master = if (on && focused) 1f else 0f }

    init { thread(name = "sounds") { bank = assets.list("audio")!!.associate { f -> f.removeSuffix(".wav") to assets.open("audio/$f").use { Mixer.wav(it.readBytes()) } } } }

    fun resume() {
        if (running) return; running = true; focused = am.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED; volume()
        worker = thread(name = "mixer") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO); val n = 512
            val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(Mixer.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            val size = max(AudioTrack.getMinBufferSize(Mixer.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT), n * 8 * 3)
            val track = AudioTrack.Builder().setAudioAttributes(attrs()).setAudioFormat(fmt).setBufferSizeInBytes(size).build(); val buf = FloatArray(n * 2)
            try { track.play(); while (running) { mixer.render(buf, n); if (track.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING) < 0) break } } finally { track.pause(); track.flush(); track.release() }
        }
    }
    fun pause() { running = false; worker?.join(500); worker = null; am.abandonAudioFocusRequest(focus) }

    // ---- the maze
    private var game: Game? = null
    private var hums = emptyList<Mixer.Voice>(); private var sicks = emptyList<Mixer.Voice>(); private var crts = emptyList<Mixer.Voice>()
    private var drone: Mixer.Voice? = null; private var vent: Mixer.Voice? = null; private var strings: Mixer.Voice? = null; private var breath: Mixer.Voice? = null; private var menu: Mixer.Voice? = null
    private var dripAt = FloatArray(0); private var clock = 0f; private var omen = 9f; private var beat = 0f; private var dread = 0f; private var lastDead = 0f

    /** Quiet hum behind the menus. */
    fun menu() { if (bank.isEmpty()) return; if (menu != null) return; clearAll(); menu = mixer.loop(bank.getValue("drone"), false).also { it.gain = .32f }; mixer.loop(bank.getValue("hum"), false).gain = .02f; mixer.space = .8f }
    private fun clearAll() { mixer.reset(); game = null; menu = null; drone = null; hums = emptyList(); sicks = emptyList(); crts = emptyList() }

    fun enter(g: Game) {
        if (bank.isEmpty()) return
        clearAll(); game = g; clock = 0f; omen = 7f; dread = 0f; dripAt = FloatArray(g.dressing.drips.size) { Random.nextFloat() * 3 }
        hums = List(3) { mixer.loop(bank.getValue("hum"), true, .10f, 1.6f, 13f, it * 61000.0) }; sicks = List(3) { mixer.loop(bank.getValue("sick"), true, .2f, 1.8f, 15f, it * 70000.0) }
        crts = List(2) { mixer.loop(bank.getValue("crt"), true, .1f, .9f, 8f, it * 50000.0) }
        drone = mixer.loop(bank.getValue("drone"), false, 0f); vent = mixer.loop(bank.getValue("vent"), false, .1f)
        strings = mixer.loop(bank.getValue("strings"), false, .3f); breath = mixer.loop(bank.getValue("breath"), true, .2f, 1f, 9f)
    }

    private fun wall(x: Float, z: Float): Float { val g = game ?: return 0f; return if (g.colliders.clear(g.x, g.z, x, z) < .97f) 1f else 0f }
    private fun flat(n: String, gain: Float, rate: Float = 1f, echo: Float = .25f) { bank[n]?.let { mixer.shot(it, gain, rate = rate, echo = echo) } }
    private fun at(n: String, x: Float, z: Float, gain: Float, rate: Float = 1f, echo: Float = .35f, near: Float = 1.5f, reach: Float = 26f) { bank[n]?.let { mixer.shot(it, gain, x, z, true, wall(x, z), rate, echo, near, reach) } }
    private fun vary() = .92f + Random.nextFloat() * .16f

    fun frame(dt: Float, lights: Array<Hum>) {
        val g = game ?: return; clock += dt
        mixer.earX = g.x; mixer.earZ = g.z; mixer.earYaw = g.yaw
        val hall = g.maze.hallAtPos(g.x, g.z) != null; val wet = g.maze.washrooms.any { hypot(it.px - g.x, it.pz - g.z) < 3f }
        mixer.space = if (wet) 1f else if (hall) .85f else .3f
        lights.forEachIndexed { i, l ->
            val h = hums.getOrNull(i) ?: return@forEachIndexed; val s = sicks[i]; val w = if (l.on) wall(l.x, l.z) else 1f
            h.x = l.x; h.z = l.z; s.x = l.x; s.z = l.z; h.wall = w; s.wall = w
            h.gain = if (l.on && !l.sick) .12f * l.level else 0f; s.gain = if (l.on && l.sick) .08f + .17f * l.level else 0f; h.rate = 1f - (1f - l.level.coerceIn(0f, 1f)) * .02f
        }
        val cs = g.dressing.screens.sortedBy { hypot(it.x - g.x, it.z - g.z) }
        crts.forEachIndexed { i, v -> val c = cs.getOrNull(i); if (c == null) v.gain = 0f else { v.x = c.x; v.z = c.z; v.wall = wall(c.x, c.z); v.gain = .34f } }
        g.dressing.drips.forEachIndexed { i, d ->
            dripAt[i] -= dt
            if (dripAt[i] <= 0f) { dripAt[i] = d.period * (.75f + Random.nextFloat() * .7f); if (hypot(d.x - g.x, d.z - g.z) < 20f) at("drip${Random.nextInt(5)}", d.x, d.z, .75f, vary(), .5f, 2.6f, 20f) }
        }
        val near = if (g.pocong.active && g.mode == Mode.PLAY) ((17f - g.threat) / 15f).coerceIn(0f, 1f) else 0f
        dread += (near - dread) * min(1f, dt * if (near > dread) 1.6f else .35f)
        val late = (g.maze.spec.number - 1) / 9f; val swell = min(1f, clock / 6f)
        drone?.gain = (.26f + .12f * late + .28f * dread) * swell; drone?.rate = 1f - .06f * dread
        vent?.gain = .13f * swell; strings?.gain = .30f * dread * dread
        breath?.let { it.x = g.pocong.x; it.z = g.pocong.z; it.wall = if (g.pocong.active) wall(it.x, it.z) else 1f; it.gain = if (g.pocong.active && g.mode == Mode.PLAY) .55f else 0f }
        if (dread > .12f) { beat -= dt; if (beat <= 0f) { beat = 1.15f - .65f * dread; flat("heart", .25f + .6f * dread, echo = 0f) } }
        omen -= dt
        if (omen <= 0f && g.mode == Mode.PLAY) {
            omen = 11f + Random.nextFloat() * (22f - 8f * late); val a = Random.nextFloat() * 6.283f; val d = 9f + Random.nextFloat() * 9f; val x = g.x + kotlin.math.sin(a) * d; val z = g.z + kotlin.math.cos(a) * d; val k = Random.nextInt(3)
            when (Random.nextInt(10)) { in 0..3 -> at("bang$k", x, z, 1f, vary(), .5f, 6f, 40f); in 4..6 -> at("groan$k", x, z, .9f, vary(), .5f, 6f, 40f); 7 -> at("creak", x, z, .6f, .8f, .5f, 4f, 40f)
                else -> bank["whisper$k"]?.let { mixer.shot(it, .34f, g.x + kotlin.math.sin(a) * 1.1f, g.z + kotlin.math.cos(a) * 1.1f, true, 0f, vary(), .3f) } }
        }
    }

    /** A tube striking or failing. */
    fun flicker(x: Float, z: Float) { if (clock - lastDead > .06f) { lastDead = clock; at("tick${Random.nextInt(2)}", x, z, .30f, vary(), .3f, 1.5f, 14f) } }
    fun step(run: Boolean) { val g = game ?: return; val wet = g.maze.washrooms.any { hypot(it.px - g.x, it.pz - g.z) < 2f }; val v = (if (run) .55f else .30f) * vary(); if (wet) flat("tile${Random.nextInt(3)}", v, vary(), .4f) else flat("step${Random.nextInt(4)}", v, vary(), .2f) }
    fun hop(x: Float, z: Float) { at("hop${Random.nextInt(3)}", x, z, 1.25f, vary(), .5f, 3.2f, 34f); at("cloth${Random.nextInt(2)}", x, z, .5f, vary(), .2f, 1.5f, 14f) }
    fun mark() = flat("mark", .7f); fun locked() = flat("locked", .7f); fun exit() = flat("exit", .8f); fun click() = flat("click", .4f, echo = 0f)
    fun creak(x: Float, z: Float) = at("creak", x, z, .55f, vary()); fun sting() = flat("sting", 1f); fun haunt() { flat("groan${Random.nextInt(3)}", .45f, .8f); flat("bang0", .6f, .8f) }
}
