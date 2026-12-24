package net.mypapit.yellowroom.core

/** Same mulberry32 as the web version, so a seed gives the same sequence. */
class Rng(seed: Int) {
    private var a = seed
    fun next(): Double {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
    fun float() = next().toFloat()
    fun int(from: Int, to: Int) = from + (next() * (to - from + 1)).toInt()
    fun range(a: Float, b: Float) = a + (b - a) * float()
    fun <T> pick(l: List<T>): T = l[(next() * l.size).toInt()]
    fun <T> shuffle(l: MutableList<T>) {
        for (i in l.size - 1 downTo 1) { val j = (next() * (i + 1)).toInt(); val t = l[i]; l[i] = l[j]; l[j] = t }
    }
}
