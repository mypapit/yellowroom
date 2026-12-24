package net.mypapit.yellowroom.render

import android.graphics.*
import net.mypapit.yellowroom.core.Rng
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Paints the wall notes and stencils. */
object Decals {
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val roman = listOf("I", "II", "III", "IV", "V", "VI")

    fun markText(i: Int, total: Int): List<String> {
        val head = "MARK ${roman[i]} / ${roman[total - 1]}"
        return when {
            i == total - 1 -> listOf(head, if (total == 1) "THE MARK IS READ." else "ALL MARKS GATHERED.", "OPEN THE GREEN DOOR.")
            i == 0 -> listOf(head, "NOT EVERY DOOR LEAVES.", "SEEK THE OTHER HALLS.")
            i == 1 -> listOf(head, "IT CANNOT WALK.", "LISTEN FOR THE LANDING.")
            i == 2 -> listOf(head, "THE LAST HALL.", "THE GREEN DOOR.")
            else -> listOf(head, "DO NOT UNTIE", "WHAT IS TIED.")
        }
    }

    fun paint(lines: List<String>, paper: Boolean, seed: Int): ByteBuffer {
        val r = Rng(seed); val w = 512; val h = 320
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (paper) {
            val torn = Path().apply {
                moveTo(12f, 14f); for (i in 1..16) lineTo(12f + i * 30.5f, 12f + r.range(-3f, 3f)); for (i in 1..12) lineTo(500f + r.range(-4f, 3f), 12f + i * 24f)
                for (i in 1..24) lineTo(500f - i * 20.3f, 304f + r.range(-11f, 6f)); close()
            }
            p.color = 0x70000000; c.save(); c.translate(6f, 7f); c.drawPath(torn, p); c.restore()
            c.save(); c.clipPath(torn); c.drawColor(0xFFC3B48A.toInt())
            repeat(46) { p.color = Color.argb((8 + r.float() * 26).toInt(), 84, 60, 28); val x = r.range(0f, 512f); val y = r.range(0f, 320f); val s = r.range(8f, 60f); c.drawOval(x - s, y - s * .7f, x + s, y + s * .7f, p) }
            p.style = Paint.Style.STROKE; p.strokeWidth = 7f; p.color = 0x50452A10; c.drawCircle(420f, 70f, 46f, p); p.style = Paint.Style.FILL
            p.color = 0x30201408; c.drawRect(0f, 158f, 512f, 161f, p); c.drawRect(254f, 0f, 257f, 320f, p); c.restore()
            p.color = 0xB0B8A36C.toInt(); c.drawRect(40f, 0f, 124f, 30f, p); c.drawRect(388f, 2f, 470f, 31f, p)
        } else {
            p.shader = RadialGradient(256f, 160f, 250f, 0xB8181208.toInt(), 0x00181208, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 512f, 320f, p); p.shader = null
        }
        p.typeface = mono; p.textAlign = Paint.Align.CENTER; val widest = lines.maxOf { it.length }
        p.textSize = minOf(if (paper) 36f else 74f, 470f / (widest * .60f)); val step = p.textSize * 1.5f
        lines.forEachIndexed { i, s ->
            c.save(); c.translate(256f + r.range(-3f, 3f), 160f + (i - (lines.size - 1) / 2f) * step + p.textSize * .35f); c.rotate(r.range(-1.6f, 1.6f))
            if (paper) { p.color = 0xE0140E06.toInt(); c.drawText(s, 0f, 0f, p) } else { p.color = 0xD8DACFA0.toInt(); c.drawText(s, 0f, 0f, p) }
            c.restore()
        }
        if (!paper) { p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); repeat(260) { p.color = Color.argb((r.float() * 200).toInt(), 0, 0, 0); c.drawCircle(r.range(0f, 512f), r.range(0f, 320f), r.range(.5f, 5f), p) } }
        val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.PNG, 100, out); bmp.recycle()
        return ByteBuffer.allocateDirect(out.size()).apply { put(out.toByteArray()); flip() }
    }
}
