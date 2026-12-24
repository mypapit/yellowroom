package net.mypapit.yellowroom.ui

import android.content.Context
import net.mypapit.yellowroom.core.Levels
import net.mypapit.yellowroom.render.Detail

/** Saved settings and progress. */
class Prefs(c: Context) {
    private val p = c.getSharedPreferences("game", Context.MODE_PRIVATE)
    /** Highest maze that may be played. */
    var unlocked: Int get() = p.getInt("unlocked", 1).coerceIn(1, Levels.all.size); set(v) = p.edit().putInt("unlocked", v).apply()
    var last: Int get() = p.getInt("last", 1).coerceIn(1, unlocked); set(v) = p.edit().putInt("last", v).apply()
    var detail: Detail get() = Detail.entries.getOrElse(p.getInt("detail", Detail.HIGH.ordinal)) { Detail.HIGH }; set(v) = p.edit().putInt("detail", v.ordinal).apply()
    var glow: Boolean get() = p.getBoolean("glow", true); set(v) = p.edit().putBoolean("glow", v).apply()
    var fast: Boolean get() = p.getBoolean("fast", false); set(v) = p.edit().putBoolean("fast", v).apply()
    var showRate: Boolean get() = p.getBoolean("rate", false); set(v) = p.edit().putBoolean("rate", v).apply()
    var sound: Boolean get() = p.getBoolean("sound", true); set(v) = p.edit().putBoolean("sound", v).apply()
    var look: Int get() = p.getInt("look", 3); set(v) = p.edit().putInt("look", v).apply()
    fun best(n: Int) = p.getFloat("best$n", 0f)
    /** Returns true for a new record. */
    fun finished(n: Int, secs: Float): Boolean {
        if (n < Levels.all.size && n >= unlocked) unlocked = n + 1
        val b = best(n); if (b == 0f || secs < b) { p.edit().putFloat("best$n", secs).apply(); return b != 0f }; return false
    }
}
