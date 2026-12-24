package net.mypapit.yellowroom.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import net.mypapit.yellowroom.core.*
import kotlin.math.*

/** Heads-up display and touch controls: floating stick on the left, drag to look on the right. */
@SuppressLint("ViewConstructor")
class Hud(c: Context, private val input: Input, private val onPause: () -> Unit, private val onSound: () -> Boolean) : View(c) {
    companion object { const val PAPER = 0xFFD8C48A.toInt(); const val INK = 0xFF1C170E.toInt(); const val PANEL = 0xE018150D.toInt(); const val GREEN = 0xFF63D47A.toInt(); const val RED = 0xFFB53C2E.toInt()
        fun time(s: Float) = "%02d:%02d".format((s / 60).toInt(), (s % 60).toInt()) }
    private val u = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG); private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * u }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    var game: Game? = null; set(v) { field = v; release(); toast = ""; dark = 1f; invalidate() }
    var lookSpeed = 1f; var rate = 0f; var showRate = false; var soundOn = true
    private var toast = ""; private var toastLeft = 0f; private var toastColor = PAPER; private var dark = 0f; private var flash = 0f
    private var inL = 0f; private var inT = 0f; private var inR = 0f; private var inB = 0f
    private class Btn(val id: Int) { var x = 0f; var y = 0f; var r = 0f; var pointer = -1 }
    private val run = Btn(0); private val use = Btn(1); private val mute = Btn(2); private val pause = Btn(3); private val buttons = listOf(run, use, mute, pause)
    private var runOn = false; private var stick = -1; private var sx = 0f; private var sy = 0f; private var kx = 0f; private var ky = 0f; private var looker = -1; private var lx = 0f; private var ly = 0f
    private var lastTap = 0L; private var pushed = 0L; private var sprint = false
    private val reach get() = 58 * u

    fun say(s: String, color: Int = PAPER, secs: Float = 3.4f) { toast = s; toastColor = color; toastLeft = secs; announceForAccessibility(s) }
    fun insets(l: Int, t: Int, r: Int, b: Int) { inL = l.toFloat(); inT = t.toFloat(); inR = r.toFloat(); inB = b.toFloat(); place() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = place()
    private fun place() {
        val w = width - inR - 22 * u; val h = height - inB - 20 * u
        use.r = 40 * u; use.x = w - use.r; use.y = h - use.r; run.r = 32 * u; run.x = use.x - use.r - run.r - 16 * u; run.y = h - run.r
        pause.r = 21 * u; pause.x = w - pause.r; pause.y = inT + 14 * u + pause.r; mute.r = 21 * u; mute.x = pause.x - 56 * u; mute.y = pause.y
    }
    fun release() { stick = -1; looker = -1; buttons.forEach { it.pointer = -1 }; runOn = false; sprint = false; input.x = 0f; input.y = 0f; input.run = false; input.use = false }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex; val id = e.getPointerId(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(i); val y = e.getY(i); val b = buttons.firstOrNull { hypot(x - it.x, y - it.y) < it.r + 9 * u }
                when {
                    b != null -> { b.pointer = id; when (b) { run -> runOn = !runOn; use -> input.use = true; mute -> soundOn = onSound(); pause -> onPause() } }
                    x < width * .45f && stick < 0 -> { stick = id; sx = x; sy = y; kx = x; ky = y; pushed = e.eventTime }
                    looker < 0 -> { looker = id; lx = x; ly = y }
                }
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) when (e.getPointerId(k)) {
                stick -> { kx = e.getX(k); ky = e.getY(k); val d = hypot(kx - sx, ky - sy); if (d > reach) { sx = kx - (kx - sx) / d * reach; sy = ky - (ky - sy) / d * reach } }
                looker -> { val x = e.getX(k); val y = e.getY(k); input.lookX += (x - lx) / u * .0062f * lookSpeed; input.lookY += (y - ly) / u * .0048f * lookSpeed; lx = x; ly = y }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (id == stick) { stick = -1; sprint = false; if (e.eventTime - pushed < 220 && sy - ky > 14 * u) lastTap = e.eventTime }
                if (id == looker) looker = -1; buttons.forEach { if (it.pointer == id) it.pointer = -1 }
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        if (stick >= 0) {
            val dx = (kx - sx) / reach; val dy = -(ky - sy) / reach; val d = hypot(dx, dy); val dead = .12f
            if (d < dead) { input.x = 0f; input.y = 0f } else { val s = min(1f, (d - dead) / (1 - dead)) / d; input.x = dx * s; input.y = dy * s }
            if (dy > .4f && pushed - lastTap < 350 && lastTap > 0) sprint = true                       // flick forward twice to sprint
        } else { input.x = 0f; input.y = 0f }
        input.run = runOn || sprint; return true
    }

    fun tick(dt: Float) {
        val g = game ?: return
        toastLeft -= dt; pop = max(0f, pop - dt * 4); val c = g.mode == Mode.CAUGHT
        dark = if (c) ((g.modeTime - 1.45f) / .4f).coerceIn(0f, 1f) else max(0f, dark - dt * .8f)
        flash = if (c) max(0f, .55f - g.modeTime * 3) else 0f
        if (g.stamina <= .02f) { runOn = false; sprint = false; input.run = false }
        invalidate()
    }
    /** What the use button would do right now. */
    private class Act(val label: String?, val icon: Icon, val ready: Boolean)
    private val nothing = Act(null, Icon.HAND, false); private var shown = Icon.HAND; private var pop = 0f
    private fun act(g: Game): Act {
        val left = g.found.size - g.foundCount
        return when {
            g.mode != Mode.PLAY -> nothing
            g.nearestMark() != null -> Act("READ THE MARK", Icon.EYE, true)
            g.atExit() -> if (g.exitUnlocked) Act("OPEN THE GREEN DOOR", Icon.DOOR, true) else Act("LOCKED: $left MARK${if (left == 1) "" else "S"} MISSING", Icon.LOCK, false)
            else -> nothing
        }
    }

    private var gradient: Shader? = null; private var gw = 0
    private fun chip(cv: Canvas, s: String, x: Float, right: Boolean, y: Float = inT + 14 * u): Float {
        text.textSize = 13 * u; text.textAlign = Paint.Align.LEFT; val w = text.measureText(s) + 22 * u; val l = if (right) x - w else x
        fill.color = PANEL; cv.drawRect(l, y, l + w, y + 30 * u, fill); fill.color = PAPER; cv.drawRect(l, y, l + 2.5f * u, y + 30 * u, fill); text.color = PAPER; cv.drawText(s, l + 12 * u, y + 20 * u, text); return w
    }
    /** Icons on a 24 by 24 grid, centred on 12,12. Drawn here so that they stay sharp and need no files. */
    private enum class Icon { RUN, HAND, EYE, DOOR, LOCK, SOUND, MUTED, PAUSE }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun lines(vararg v: Float) = Path().apply { moveTo(v[0], v[1]); for (i in 2 until v.size step 2) lineTo(v[i], v[i + 1]) }
    private val torso = lines(14.2f, 8f, 11.2f, 13.6f)
    private val limbs = Path().apply { addPath(lines(13.6f, 8.2f, 9.6f, 7.6f, 7.4f, 10.6f)); addPath(lines(14.2f, 8.4f, 16.2f, 11.4f, 19.4f, 11f)); addPath(lines(11.4f, 13.4f, 15f, 16f, 13.6f, 21f)); addPath(lines(11f, 13.6f, 9f, 17.6f, 4.4f, 17.8f)) }
    private val speaker = Path().apply { moveTo(3f, 9f); lineTo(6.5f, 9f); lineTo(11.5f, 4.8f); lineTo(11.5f, 19.2f); lineTo(6.5f, 15f); lineTo(3f, 15f); close() }
    private val palm = Path().apply { moveTo(9f, 11f); lineTo(18.6f, 11f); lineTo(18.6f, 16f); quadTo(18.6f, 21.6f, 13.6f, 21.6f); quadTo(10.4f, 21.6f, 8.8f, 19f); lineTo(5f, 13.8f); quadTo(5.4f, 11.6f, 7.4f, 12.8f); lineTo(9f, 14.4f); close() }
    private val lids = Path().apply { moveTo(1.8f, 12f); quadTo(12f, 1.6f, 22.2f, 12f); quadTo(12f, 22.4f, 1.8f, 12f); close() }
    private val leaf = Path().apply { fillType = Path.FillType.EVEN_ODD; moveTo(6.6f, 3.2f); lineTo(14.6f, 5.6f); lineTo(14.6f, 22.4f); lineTo(6.6f, 20f); close(); addCircle(12.6f, 13.6f, 1.15f, Path.Direction.CW) }
    private val frame = lines(6.6f, 20f, 6.6f, 3f, 18.4f, 3f, 18.4f, 20f, 21.4f, 20f)
    private val body = Path().apply { fillType = Path.FillType.EVEN_ODD; addRoundRect(4.8f, 10.4f, 19.2f, 21.4f, 1.6f, 1.6f, Path.Direction.CW); addCircle(12f, 14.8f, 1.6f, Path.Direction.CW); addRect(11.2f, 15.6f, 12.8f, 18.6f, Path.Direction.CW) }
    private val shackle = Path().apply { moveTo(7.8f, 10.4f); lineTo(7.8f, 7.4f); arcTo(7.8f, 3f, 16.2f, 11.4f, 180f, 180f, false); lineTo(16.2f, 10.4f) }
    private fun icon(cv: Canvas, i: Icon, x: Float, y: Float, size: Float, color: Int) {
        cv.save(); cv.translate(x - size / 2, y - size / 2); cv.scale(size / 24, size / 24); pen.color = color; ink.color = color
        when (i) {
            Icon.RUN -> { cv.drawCircle(16.4f, 4.2f, 2.2f, ink); pen.strokeWidth = 3.4f; cv.drawPath(torso, pen); pen.strokeWidth = 2.1f; cv.drawPath(limbs, pen) }
            Icon.HAND -> { cv.drawPath(palm, ink); cv.drawRoundRect(9f, 2.4f, 11.6f, 15f, 1.3f, 1.3f, ink); cv.drawRoundRect(12.1f, 8.4f, 14f, 15f, .95f, .95f, ink); cv.drawRoundRect(14.4f, 8.9f, 16.3f, 15f, .95f, .95f, ink); cv.drawRoundRect(16.7f, 9.6f, 18.6f, 15f, .95f, .95f, ink) }
            Icon.EYE -> { pen.strokeWidth = 1.9f; cv.drawPath(lids, pen); cv.drawCircle(12f, 12f, 3.3f, ink) }
            Icon.DOOR -> { pen.strokeWidth = 1.7f; cv.drawPath(frame, pen); cv.drawPath(leaf, ink); cv.drawLine(2.6f, 20f, 6.6f, 20f, pen) }
            Icon.LOCK -> { cv.drawPath(body, ink); pen.strokeWidth = 2.2f; cv.drawPath(shackle, pen) }
            Icon.SOUND -> { cv.drawPath(speaker, ink); pen.strokeWidth = 1.9f; cv.drawArc(10f, 8f, 17f, 16f, -52f, 104f, false, pen); cv.drawArc(8f, 4.4f, 21f, 19.6f, -52f, 104f, false, pen) }
            Icon.MUTED -> { cv.drawPath(speaker, ink); pen.strokeWidth = 1.9f; cv.drawLine(15f, 9f, 21f, 15f, pen); cv.drawLine(21f, 9f, 15f, 15f, pen) }
            Icon.PAUSE -> { cv.drawRoundRect(6.4f, 4.6f, 10.4f, 19.4f, 1f, 1f, ink); cv.drawRoundRect(13.6f, 4.6f, 17.6f, 19.4f, 1f, 1f, ink) }
        }
        cv.restore()
    }
    private fun button(cv: Canvas, b: Btn, i: Icon, on: Boolean, hot: Boolean = false, idle: Boolean = false, grow: Float = 1f) {
        fill.color = if (hot) 0xE0D8C48A.toInt() else if (on || b.pointer >= 0) 0xA0D8C48A.toInt() else 0x7018150D; cv.drawCircle(b.x, b.y, b.r, fill)
        line.color = if (idle) 0x60D8C48A else 0xA0D8C48A.toInt(); cv.drawCircle(b.x, b.y, b.r, line)
        icon(cv, i, b.x, b.y, b.r * 1.08f * grow, if (hot || on || b.pointer >= 0) INK else if (idle) 0xFF7E7352.toInt() else PAPER)
    }

    override fun onDraw(cv: Canvas) {
        val g = game ?: return; val w = width.toFloat(); val h = height.toFloat()
        val near = if (g.pocong.active && g.mode == Mode.PLAY) ((12f - g.threat) / 11f).coerceIn(0f, 1f) else 0f
        if (near > 0f) { if (gradient == null || gw != width) { gw = width; gradient = RadialGradient(w / 2, h / 2, w * .60f, intArrayOf(0, 0, 0xFF6A120A.toInt()), floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP) }
            fill.shader = gradient; fill.alpha = (near * 190 * (.75f + .25f * sin(g.elapsed * (3 + 5 * near)))).toInt(); cv.drawRect(0f, 0f, w, h, fill); fill.shader = null; fill.alpha = 255 }
        if (g.mode == Mode.PLAY) {
            val left = inL + 18 * u; val a = chip(cv, "MARKS ${g.foundCount}/${g.found.size}", left, false); chip(cv, time(g.elapsed), left + a + 8 * u, false)
            g.maze.hallAtPos(g.x, g.z)?.let { chip(cv, it.name.uppercase(), left, false, inT + 50 * u) }
            if (showRate) chip(cv, "${rate.roundToInt()} FPS", mute.x - 34 * u, true)
            if (g.stamina < .995f) { val bw = 150 * u; val y = h - inB - 16 * u; fill.color = 0x90000000.toInt(); cv.drawRect(w / 2 - bw / 2, y, w / 2 + bw / 2, y + 5 * u, fill); fill.color = if (g.stamina < .25f) RED else PAPER; cv.drawRect(w / 2 - bw / 2, y, w / 2 - bw / 2 + bw * g.stamina, y + 5 * u, fill) }
            val now = act(g); if (now.icon != shown) { shown = now.icon; pop = 1f }; val p = now.label; if (p != null) { text.textSize = 15 * u; val hand = 24 * u; val pw = text.measureText(p) + 30 * u + hand; val y = h * .72f; fill.color = PANEL; cv.drawRect(w / 2 - pw / 2, y - 20 * u, w / 2 + pw / 2, y + 12 * u, fill); text.color = PAPER; text.textAlign = Paint.Align.CENTER; cv.drawText(p, w / 2 + hand / 2, y + 1.5f * u, text); icon(cv, now.icon, w / 2 - pw / 2 + 24 * u, y - 4 * u, 19 * u, PAPER) }
            if (stick >= 0) { fill.color = 0x3018150D; cv.drawCircle(sx, sy, reach, fill); line.color = 0x90D8C48A.toInt(); cv.drawCircle(sx, sy, reach, line); fill.color = 0xB0D8C48A.toInt(); val d = max(1f, hypot(kx - sx, ky - sy) / reach); cv.drawCircle(sx + (kx - sx) / d, sy + (ky - sy) / d, 24 * u, fill) }
            else { line.color = 0x48D8C48A; val x = inL + 104 * u; val y = h - inB - 96 * u; cv.drawCircle(x, y, reach * .8f, line); cv.drawCircle(x, y, 20 * u, line) }
            button(cv, run, Icon.RUN, runOn || sprint); button(cv, use, now.icon, false, now.ready, p == null, 1f + .35f * pop * pop); button(cv, mute, if (soundOn) Icon.SOUND else Icon.MUTED, !soundOn); button(cv, pause, Icon.PAUSE, false)
        }
        if (toastLeft > 0 && toast.isNotEmpty() && g.mode != Mode.CAUGHT) {
            val a = min(1f, toastLeft / .5f); text.textSize = 15 * u; text.textAlign = Paint.Align.CENTER; val ls = toast.split("\n"); val tw = ls.maxOf { text.measureText(it) } + 40 * u; val y = h * .20f; val lh = 21 * u
            fill.color = PANEL; fill.alpha = (224 * a).toInt(); cv.drawRect(w / 2 - tw / 2, y - 26 * u, w / 2 + tw / 2, y - 10 * u + lh * ls.size, fill); fill.color = toastColor; fill.alpha = (255 * a).toInt(); cv.drawRect(w / 2 - tw / 2, y - 26 * u, w / 2 + tw / 2, y - 24 * u, fill)
            text.color = toastColor; text.alpha = (255 * a).toInt(); ls.forEachIndexed { i, s -> cv.drawText(s, w / 2, y + i * lh, text) }; text.alpha = 255; fill.alpha = 255
        }
        if (flash > 0) cv.drawColor(Color.argb((flash * 255).toInt(), 230, 220, 190)); if (dark > 0) cv.drawColor(Color.argb((dark * 255).toInt(), 0, 0, 0))
    }
}
