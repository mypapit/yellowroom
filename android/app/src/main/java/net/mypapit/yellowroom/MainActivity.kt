package net.mypapit.yellowroom

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.*
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import net.mypapit.yellowroom.audio.Hum
import net.mypapit.yellowroom.audio.Sound
import net.mypapit.yellowroom.core.*
import net.mypapit.yellowroom.render.*
import net.mypapit.yellowroom.ui.*
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : Activity(), Choreographer.FrameCallback, Menus.Actions, GameEvents {
    private enum class State { TITLE, LOADING, PLAY, PAUSED, WON }
    private lateinit var stage: Stage; private lateinit var sound: Sound; private lateinit var prefs: Prefs; private lateinit var hud: Hud; private lateinit var menus: Menus; private lateinit var surface: SurfaceView
    private val input = Input(); private var data: LevelData? = null; private var game: Game? = null; private var state = State.TITLE
    private var last = 0L; private var clock = 0f; private var job = 0; private var warm = 0; private var playWhenReady = false; private var rate = 60f; private var titleYaw = 0f

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this); sound = Sound(this); surface = SurfaceView(this)
        hud = Hud(this, input, { pauseGame() }) { prefs.sound = !prefs.sound; settingsChanged(); prefs.sound }
        menus = Menus(this, prefs, this)
        setContentView(FrameLayout(this).apply { addView(surface); addView(hud); addView(menus)
            setOnApplyWindowInsetsListener { _, i -> val c = i.displayCutout; val l = c?.safeInsetLeft ?: 0; val t = c?.safeInsetTop ?: 0; val r = c?.safeInsetRight ?: 0; val bt = c?.safeInsetBottom ?: 0; hud.insets(l, t, r, bt); menus.insets(l, t, r, bt); i } })
        stage = Stage(surface, assets); stage.onFlicker = { x, _, z -> if (state == State.PLAY) sound.flicker(x, z) }
        settingsChanged(); immersive(); menus.loading(prefs.last); load(prefs.last, false)
        if (Build.VERSION.SDK_INT >= 33) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
    }

    // ---- mazes
    private fun load(n: Int, play: Boolean) {
        state = State.LOADING; playWhenReady = play; game = null; hud.game = null; warm = Int.MAX_VALUE; val id = ++job
        thread(name = "maze") {
            val d = LevelData(Maze(Levels.all[n - 1]), assets)
            runOnUiThread { if (id == job && !isDestroyed) stage.load(d) { data = d; fresh(); stage.warmUp(true); warm = stage.drawn } }
        }
    }
    private fun fresh() { val d = data!!; val g = Game(d.maze, d.dressing, this); game = g; stage.bind(g); titleYaw = g.yaw }
    private fun begin() { fresh(); stage.eye = null; state = State.PLAY; prefs.last = data!!.maze.spec.number; input.x = 0f; input.y = 0f; hud.game = game; menus.hide(); sound.enter(game!!); val s = data!!.maze.spec; hud.say("MAZE ${s.number}: ${s.name.uppercase()}\nREAD ${s.marks} MARK${if (s.marks == 1) "" else "S"}, THEN THE GREEN DOOR") }
    private fun showTitle() { state = State.TITLE; hud.game = null; menus.title(); sound.menu() }

    override fun play(maze: Int) { if (data?.maze?.spec?.number == maze && state != State.LOADING) begin() else { menus.loading(maze); load(maze, true) } }
    override fun resume() { if (state == State.PAUSED) { state = State.PLAY; hud.release(); menus.hide() } }
    override fun quitToTitle() { fresh(); showTitle() }
    override fun click() = sound.click()
    override fun settingsChanged() { stage.quality(prefs.detail, prefs.glow); hud.lookSpeed = .4f + .2f * prefs.look; hud.showRate = prefs.showRate; hud.soundOn = prefs.sound; sound.on = prefs.sound; stage.targetRate = if (prefs.fast) 120f else 60f }
    private fun pauseGame() { if (state == State.PLAY) { state = State.PAUSED; hud.release(); menus.pause(game!!) } }

    private fun back() { when (state) { State.PLAY -> pauseGame(); State.LOADING -> moveTaskToBack(true); else -> if (!menus.goBack()) moveTaskToBack(true) } }
    @Deprecated("Android 12 and older") @Suppress("DEPRECATION") @android.annotation.SuppressLint("GestureBackNavigation") override fun onBackPressed() = back()

    // ---- what happens in the maze
    override fun step(run: Boolean) = sound.step(run)
    override fun markFound(index: Int, total: Int) { if (state != State.PLAY) return; sound.mark(); val n = game!!.found.size; val t = Decals.markText(index, n); hud.say(if (total == n) "ALL $n MARK${if (n == 1) "" else "S"} FOUND.\nTHE GREEN DOOR UNLOCKS." else "MARK $total / $n FOUND\n${t[1]} ${t[2]}", if (total == n) Hud.GREEN else Hud.PAPER, 5f) }
    override fun doorOpened(d: Doorway) = sound.creak(d.x, d.z)
    override fun exitLocked() { sound.locked(); hud.say("LOCKED. EVERY MARK MUST BE READ FIRST.", Hud.RED) }
    override fun exitOpened() = sound.exit()
    override fun hauntStarted() { if (state == State.PLAY) { sound.haunt(); hud.say("SOMETHING IS HOPPING.", Hud.RED, 2.6f) } }
    override fun hopLanded(x: Float, z: Float) = sound.hop(x, z)
    override fun caught() { sound.sting(); hud.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
    override fun respawned() { if (state == State.PLAY) hud.say("IT FOUND YOU.\nBACK TO THE ENTRANCE. YOUR MARKS REMAIN.", Hud.RED, 4.5f) }
    override fun won() { val g = game!!; val r = prefs.finished(g.maze.spec.number, g.elapsed); if (g.maze.spec.number < Levels.all.size) prefs.last = g.maze.spec.number + 1; sound.mark(); state = State.WON; hud.release(); menus.win(g, r)
        if (Tour.auto > 0) { Log.i("YR", "autopilot left maze ${g.maze.spec.number} after ${g.elapsed.toInt()} s, caught ${g.caughtCount}, ${rate.toInt()} fps"); if (g.maze.spec.number < 10) hud.postDelayed({ play(g.maze.spec.number + 1) }, 1500) } }

    override fun doFrame(t: Long) {
        Choreographer.getInstance().postFrameCallback(this)
        if (last != 0L && (t - last) / 1e9f < 1f / stage.targetRate - .0025f) return
        val real = if (last == 0L) .016f else (t - last) / 1e9f; val dt = real.coerceAtMost(.05f); last = t; clock += dt
        val g = game
        when (state) {
            State.PLAY -> if (Tour.still) hud.alpha = 0f else if (hud.alpha == 0f) hud.alpha = 1f else if (freeze > 0 && g!!.mode == Mode.CAUGHT && g.modeTime >= freeze) hud.tick(0f) else { repeat(maxOf(1, Tour.auto)) { if (state == State.PLAY) { if (Tour.auto > 0) Tour.steer(g!!, input); g!!.update(dt, input) } }; if (state == State.PLAY) sound.frame(dt, stage.hums); hud.rate = rate; hud.tick(dt) }
            State.TITLE -> g?.let { it.idle(dt); titleView(it) }
            State.LOADING -> if (stage.ready && !warmStep(stage.drawn - warm)) { stage.warmUp(false); if (playWhenReady) begin() else showTitle(); Log.i("YR", "ready ${data!!.maze.spec.number}"); intent.getStringExtra("go")?.let { c -> intent.removeExtra("go"); tour(c) } }
            else -> {}
        }
        val t0 = System.nanoTime()
        if (BuildConfig.DEBUG && !watching) { watching = true; val m = Thread.currentThread(); thread(isDaemon = true) { while (true) { val b = beat; Thread.sleep(2500); if (b == beat && b > 0) Log.i("YR", "STUCK " + m.stackTrace.take(9).joinToString(" < ") { it.className.substringAfterLast('.') + "." + it.methodName }) } } }; beat++
        val before = stage.drawn; stage.frame(t, if (state == State.PAUSED) 0f else dt, g)
        (System.nanoTime() - t0).let { if (BuildConfig.DEBUG && it > 300_000_000) Log.i("YR", "main thread held for ${it / 1_000_000} ms") }
        if (stage.drawn > before) { if (BuildConfig.DEBUG && drawnAt != 0L && t - drawnAt > 400_000_000) Log.i("YR", "picture stood still for ${(t - drawnAt) / 1_000_000} ms"); drawnAt.let { if (it != 0L) rate += (1e9f / (t - it).coerceAtLeast(1) - rate) * .05f }; drawnAt = t }
    }
    private var drawnAt = 0L; private var warmSeen = -1; private var watching = false; @Volatile private var beat = 0

    /** Behind the loading screen, looks at one of everything for two pictures each. Returns false when done. */
    private fun warmStep(shown: Int): Boolean {
        if (shown < 0) return true
        val d = data!!; val g = game!!; val k = shown / 2; val stops = d.dressing.items.distinctBy { it.prop }
        if (k >= stops.size) { stage.eye = null; return false }
        if (BuildConfig.DEBUG && shown != warmSeen) { warmSeen = shown; Log.i("YR", "warm $shown ${stops[k].prop}") }
        val p = stops[k]; val x = p.x + sin(p.yaw) * 1.6f; val z = p.z + cos(p.yaw) * 1.6f
        g.pocong.x = p.x; g.pocong.z = p.z; g.stand(x, z); stage.eye = floatArrayOf(x, 1.5f, z, p.x, p.y + .3f, p.z, 1f); return true
    }

    /** Low, in front of the player, so that the fallen lamp lights the face; the player stands right of the text. */
    private fun titleView(g: Game) {
        val fx = -sin(titleYaw); val fz = -cos(titleYaw); val rx = -fz; val rz = fx; val s = sin(clock * .21f) * .10f
        val d = 1.75f; val ex = g.x + fx * d + rx * (.25f + s); val ez = g.z + fz * d + rz * (.25f + s)
        // Aim to the player's left as seen from here, which puts them on the right of the picture.
        stage.eye = floatArrayOf(ex, .95f + sin(clock * .13f) * .05f, ez, g.x + rx * .62f, 1.28f, g.z + rz * .62f, 1f)
    }

    private fun tour(cmd: String) {
        if (!BuildConfig.DEBUG) return
        if (cmd.startsWith("maze:")) { play(cmd.substring(5).toInt()); return }
        if (state != State.PLAY) begin(); Tour.go(cmd, game!!, data!!.dressing, stage)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); i.getStringExtra("go")?.let(::tour) }

    companion object { /** Debug: stops the clock this long into being caught. */ var freeze = 0f }

    // ---- window
    private fun immersive() {
        if (Build.VERSION.SDK_INT >= 30) { window.setDecorFitsSystemWindows(false); window.decorView.windowInsetsController?.run { hide(WindowInsets.Type.systemBars()); systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE } }
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }
    }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) immersive() }
    override fun onResume() { super.onResume(); last = 0L; drawnAt = 0L; sound.resume(); Choreographer.getInstance().postFrameCallback(this) }
    override fun onPause() { pauseGame(); Choreographer.getInstance().removeFrameCallback(this); sound.pause(); super.onPause() }
    override fun onDestroy() { job++; stage.destroy(); super.onDestroy() }
}
