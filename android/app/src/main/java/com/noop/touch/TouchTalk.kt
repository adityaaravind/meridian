package com.noop.touch

import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * How the strap says a number, the same way for every answer: a long buzz is five, a short buzz is one. Hours
 * come with quarter hours after a pause. Nothing to say, or nothing yet, is one very long buzz.
 */
object TouchTalk {
    const val SHORT = 1
    const val LONG = 4
    const val NOTHING = 8
    private const val PAUSE = 1_400

    /**
     * How long a buzz of [loops] keeps the strap busy. One that arrives earlier is swallowed, and a lost buzz is a
     * wrong number. By the log of a WHOOP 5.0, one loop has ended after 1.0 s, three after 1.9 s and four after
     * 2.5 s; the rest is room for a slow link.
     */
    fun busyMs(loops: Int) = loops * 500 + 700

    /** The buzzes for [groups], as milliseconds and loops. */
    fun steps(groups: List<Int>): List<Pair<Int, Int>> {
        val said = groups.filter { it > 0 }
        if (said.isEmpty()) return listOf(0 to NOTHING)
        val out = ArrayList<Pair<Int, Int>>()
        var at = 0
        for (n in said) {
            repeat(n / 5) { out += at to LONG; at += busyMs(LONG) }
            repeat(n % 5) { out += at to SHORT; at += busyMs(SHORT) }
            at += PAUSE
        }
        return out
    }

    /** Hours, then the quarter hours past them. */
    fun hours(minutes: Int): List<Int> = (minutes / 15.0).roundToInt().let { q -> listOf(q / 4, q % 4) }

    /** The time on a twelve hour clock, to the nearest quarter. */
    fun clock(minuteOfDay: Int): List<Int> = hours(minuteOfDay).let { (h, q) -> listOf((h % 12).let { if (it == 0) 12 else it }, q) }

    /** A minute of slow breathing: in on a short buzz, out on a long one. */
    val breathe: List<Pair<Int, Int>> = (0 until 6).flatMap { listOf(it * 10_000 to SHORT, it * 10_000 + 4_000 to LONG) }

    /** Three numbers to choose from, [n] among them. */
    fun choices(n: Int, random: Random = Random): List<Int> =
        ((1..10) - n).sortedBy { kotlin.math.abs(it - n) }.take(4).shuffled(random).take(2).plus(n).sorted()
}

/** What the strap heard and said last. [taps] double taps in a row; [groups] is null while it still counts or when the tap started something instead. */
data class Heard(val taps: Int, val action: DoubleTapAction? = null, val groups: List<Int>? = null, val text: String? = null, val at: Long = System.currentTimeMillis())
