package net.mypapit.yellowroom.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import net.mypapit.yellowroom.R
import net.mypapit.yellowroom.core.*
import net.mypapit.yellowroom.render.Detail

/** Full-screen panels: title, mazes, settings, pause, win and loading. */
@SuppressLint("ViewConstructor", "SetTextI18n")
class Menus(private val c: Context, private val prefs: Prefs, private val act: Actions) : FrameLayout(c) {
    interface Actions { fun play(maze: Int); fun resume(); fun quitToTitle(); fun settingsChanged(); fun click() }
    private val u = resources.displayMetrics.density; private fun dp(v: Int) = (v * u).toInt()
    var showing = ""; private set
    private var back: (() -> Unit)? = null
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private var pad = intArrayOf(0, 0, 0, 0)
    fun insets(l: Int, t: Int, r: Int, b: Int) { pad = intArrayOf(l, t, r, b); setPadding(l, t, r, b) }

    private fun label(s: String, size: Float, color: Int = Hud.PAPER, space: Float = 0f, top: Int = 0) = TextView(c).apply { text = s; textSize = size; setTextColor(color); typeface = mono; letterSpacing = space; layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.topMargin = dp(top) } }
    /** Title screen text, kept clear of the office worker: it breaks at "|" when a line is too long, then shrinks if it still is. */
    private fun prose(s: String, size: Float, color: Int, top: Int) = label("", size, color, 0f, top).apply {
        typeface = Typeface.MONOSPACE; val room = resources.displayMetrics.widthPixels * .585f - dp(30)
        fun widest(t: String) = t.lines().maxOf { paint.measureText(it) }
        val whole = s.replace("|", ""); text = if (widest(whole) <= room) whole else s.replace("| ", "\n")
        val w = widest(text.toString()); if (w > room) textSize = maxOf(size * room / w * .97f, 9f); maxWidth = (room * 1.02f).toInt()
    }
    /** The painted game name, kept clear of the office worker standing on the right. */
    private fun lettering() = ImageView(c).apply { setImageResource(R.drawable.title); contentDescription = c.getString(R.string.app_name); adjustViewBounds = true; val d = drawable; val w = minOf(dp(500), (resources.displayMetrics.widthPixels * .58f).toInt() - dp(30)); layoutParams = LinearLayout.LayoutParams(w, w * d.intrinsicHeight / d.intrinsicWidth).also { it.topMargin = dp(6); it.bottomMargin = dp(2) } }
    private fun box(color: Int, stroke: Int) = GradientDrawable().apply { setColor(color); setStroke(dp(1), stroke) }
    private fun button(s: String, solid: Boolean = false, on: Boolean = true, f: () -> Unit) = TextView(c).apply {
        text = s; typeface = mono; textSize = 14f; gravity = Gravity.CENTER; letterSpacing = .06f; setPadding(dp(18), 0, dp(18), 0); minHeight = dp(46); isEnabled = on; isClickable = on; isFocusable = on
        setTextColor(if (!on) 0x60D8C48A else if (solid) Hud.INK else Hud.PAPER)
        background = StateListDrawable().apply { val hot = box(0xFFF0DFA8.toInt(), 0xFFF0DFA8.toInt()); if (solid) { addState(intArrayOf(android.R.attr.state_pressed), hot); addState(intArrayOf(android.R.attr.state_focused), hot); addState(intArrayOf(), box(Hud.PAPER, Hud.PAPER)) } else { addState(intArrayOf(android.R.attr.state_pressed), box(0x60D8C48A, Hud.PAPER)); addState(intArrayOf(android.R.attr.state_focused), box(0x40D8C48A, Hud.PAPER)); addState(intArrayOf(), box(0x60100D07, if (on) 0x90D8C48A.toInt() else 0x30D8C48A)) } }
        if (on) setOnClickListener { act.click(); f() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).also { it.topMargin = dp(4); it.bottomMargin = dp(4); it.rightMargin = dp(8) }
    }
    private fun col(vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; v.forEach(::addView) }
    private fun row(vararg v: View) = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-2, -2); isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL; v.forEach(::addView) }
    private fun panel(name: String, shade: Int, content: View, at: Int, back: (() -> Unit)?) {
        removeAllViews(); showing = name; this.back = back; visibility = VISIBLE; isClickable = true; setBackgroundColor(shade); content.setPadding(dp(30), dp(18), dp(30), dp(18))
        addView(ScrollView(c).apply { isVerticalScrollBarEnabled = false; isFillViewport = false; addView(content, ViewGroup.LayoutParams(-2, -2)) }, LayoutParams(-2, -2, at))
    }
    fun hide() { removeAllViews(); showing = ""; back = null; visibility = GONE }
    /** Handles the system back gesture; false when there is nowhere to go back to. */
    fun goBack(): Boolean { val b = back ?: return false; b(); return true }

    fun title() {
        val n = prefs.last; val s = Levels.all[n - 1]
        panel("title", 0x50000000, col(
            label("SECTOR 04 / MAINTENANCE WING", 11f, 0xFFA8955F.toInt(), .18f), lettering(),
            prose("Ten mazes. Read every mark, then find the green door.\nIt is tied from head to foot, so it hops.| Listen for the landing.", 13f, 0xFFC9BB90.toInt(), 8),
            row(button("PLAY MAZE $n: ${s.name.uppercase()}", true) { act.play(n) }).apply { setPadding(0, dp(12), 0, 0) },
            row(button("ALL MAZES") { mazes() }, button("SETTINGS") { settings { title() } }),
            prose("Left thumb walks, right thumb looks.| The runner button or two flicks forward to sprint.\nHalls are safe. Headphones advised.", 11f, 0xFFA8955F.toInt(), 14),
            label("© 2026 Mohammad Hafiz bin Ismail  mypapit.net", 11f, 0xFFA8955F.toInt(), 0f, 10).apply { setPadding(0, dp(6), dp(12), dp(6)); setOnClickListener { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://mypapit.net"))) } } }
        ), Gravity.START or Gravity.CENTER_VERTICAL, null)
    }
    fun mazes() {
        val grid = GridLayout(c).apply { columnCount = 5; layoutParams = LinearLayout.LayoutParams(-2, -2) }; val open = prefs.unlocked
        Levels.all.forEach { l ->
            val on = l.number <= open; val best = prefs.best(l.number)
            grid.addView(button(if (on) "${l.number}\n${l.name.uppercase()}\n${if (best > 0) "BEST ${Hud.time(best)}" else "${l.size} x ${l.size}"}" else "${l.number}\n\nLOCKED", on && l.number == open, on) { act.play(l.number) }.apply { textSize = 11f; setPadding(dp(4), dp(8), dp(4), dp(8)); layoutParams = GridLayout.LayoutParams().apply { width = dp(132); height = dp(84); setMargins(0, dp(8), dp(8), 0) }; contentDescription = "Maze ${l.number}, ${l.name}" + if (on) "" else ", locked" })
        }
        panel("mazes", 0xC8000000.toInt(), col(row(label("MAZES", 24f), label("   Each exit unlocks the next.", 12f, 0xFFA8955F.toInt())), grid, button("BACK") { title() }), Gravity.CENTER) { title() }
    }
    fun settings(done: () -> Unit) {
        fun again() { act.settingsChanged(); settings(done) }
        fun line(name: String, hint: String, vararg b: View) = row(col(label(name, 14f), label(hint, 10.5f, 0xFFA8955F.toInt()).apply { typeface = Typeface.MONOSPACE }).apply { layoutParams = LinearLayout.LayoutParams(dp(250), -2) }, *b).apply { b.forEach { (it as TextView).minHeight = dp(40) } }
        fun toggle(v: Boolean, f: (Boolean) -> Unit) = button(if (v) "ON" else "OFF", v) { f(!v); again() }.apply { minWidth = dp(76) }
        val keep = (getChildAt(0) as? ScrollView)?.takeIf { showing == "settings" }?.scrollY ?: 0
        panel("settings", 0xC8000000.toInt(), col(row(label("SETTINGS", 24f).apply { layoutParams = LinearLayout.LayoutParams(dp(250), -2) }, button("BACK", true) { done() }.apply { minHeight = dp(40) }),
            line("DETAIL", prefs.detail.hint, *Detail.entries.map { d -> button(d.name, d == prefs.detail) { prefs.detail = d; again() }.apply { setPadding(dp(12), 0, dp(12), 0) } }.toTypedArray()),
            line("GLOW AND LENS FLARE", "Around lamps, tubes and screens", toggle(prefs.glow) { prefs.glow = it }),
            line("FRAME RATE", "120 is smoother and drains more", button("60", !prefs.fast) { prefs.fast = false; again() }, button("120", prefs.fast) { prefs.fast = true; again() }),
            line("SHOW FRAME RATE", "Use this to pick a detail level", toggle(prefs.showRate) { prefs.showRate = it }),
            line("LOOK SPEED", "How far a swipe turns you", *(1..5).map { k -> button("$k", k == prefs.look) { prefs.look = k; again() } }.toTypedArray()),
            line("SOUND", "Best with headphones", toggle(prefs.sound) { prefs.sound = it }),
            line("LICENCES", "Copyright and open-source parts", button("VIEW") { licences { settings(done) } })), Gravity.CENTER, done)
        (getChildAt(0) as ScrollView).let { s -> s.post { s.scrollTo(0, keep) } }
    }
    private fun licences(done: () -> Unit) {
        fun read(name: String) = c.assets.open("licences/$name.txt").bufferedReader().use { it.readText() }.trimEnd()
        fun text(s: String, size: Float) = label(s, size, 0xFFC9BB90.toInt(), 0f, 10).apply { typeface = Typeface.MONOSPACE }
        panel("licences", 0xE6000000.toInt(), col(row(label("LICENCES", 24f).apply { layoutParams = LinearLayout.LayoutParams(dp(250), -2) }, button("BACK", true) { done() }.apply { minHeight = dp(40) }),
            text(read("notices"), 12f), text(read("apache-2.0").trimIndent(), 9f), button("BACK") { done() }), Gravity.CENTER, done)
        (getChildAt(0) as ScrollView).isVerticalScrollBarEnabled = true
    }
    fun pause(g: Game): Unit = panel("pause", 0xB0000000.toInt(), col(label("PAUSED", 30f), label("The hum continues.", 13f, 0xFFC9BB90.toInt(), 0f, 2), label("MAZE ${g.maze.spec.number}  ${g.maze.spec.name.uppercase()}   MARKS ${g.foundCount}/${g.found.size}   ${Hud.time(g.elapsed)}", 12f, 0xFFA8955F.toInt(), 0f, 8),
        button("RESUME", true) { act.resume() }, row(button("SETTINGS") { settings { pause(g) } }, button("RESTART MAZE") { act.play(g.maze.spec.number) }, button("LEAVE") { act.quitToTitle() })), Gravity.CENTER) { act.resume() }
    fun win(g: Game, record: Boolean) {
        val n = g.maze.spec.number; val more = n < Levels.all.size
        panel("win", 0xC8000000.toInt(), col(label(if (more) "EXIT REACHED" else "TENTH EXIT REACHED", 12f, Hud.GREEN, .18f), label(if (more) "YOU GOT OUT" else "YOU LEFT THE YELLOWROOM", 30f, Hud.PAPER, 0f, 2),
            label("TIME ${Hud.time(g.elapsed)}${if (record) "  NEW BEST" else ""}\nCAUGHT ${g.caughtCount} TIME${if (g.caughtCount == 1) "" else "S"}", 13f, 0xFFC9BB90.toInt(), 0f, 8),
            row(if (more) button("NEXT: ${Levels.all[n].name.uppercase()}", true) { act.play(n + 1) } else button("PLAY AGAIN", true) { act.play(n) }, button("ALL MAZES") { act.quitToTitle(); mazes() })), Gravity.CENTER) { act.quitToTitle() }
    }
    fun loading(n: Int) = panel("loading", 0xFF000000.toInt(), col(label("MAZE $n", 12f, 0xFFA8955F.toInt(), .18f), label(Levels.all[n - 1].name.uppercase(), 26f), label("The lights are warming up. The first time takes longest.", 12f, 0xFFA8955F.toInt(), 0f, 6)), Gravity.CENTER, null)
}
