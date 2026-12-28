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
    /** The longest there is: one more and the strap buzzes on without end ([com.noop.ble.WhoopBleClient.maverickHapticBody]). */
    const val NOTHING = 7
    private const val PAUSE = 1_400

    /**
     * How long a buzz of [loops] keeps the strap busy. One that arrives earlier is swallowed, and a lost buzz is a
     * wrong number. By the log of a WHOOP 5.0, one loop has ended after 1.0 s, three after 1.9 s and four after
     * 2.5 s; the rest is room for a slow link.
     */
    fun busyMs(loops: Int) = loops * 500 + 700

    /** The strap feels its own motor and can report it as a double tap, up to this long after the buzz. */
    const val ECHO_MS = 2_000L

    /** Putting the strap on or taking it off shakes it like double taps do, for about this long. */
    const val SETTLE_MS = 5_000L

    /**
     * Whether a double tap heard at [now] was a person. Without this an answer could trigger the next one, and the
     * strap never fell silent. [quietAt] is when its last buzz ends, [movedAt] when it was last put on or taken off.
     */
    fun meant(now: Long, quietAt: Long, movedAt: Long, worn: Boolean): Boolean =
        worn && now >= quietAt + ECHO_MS && (movedAt == 0L || now >= movedAt + SETTLE_MS)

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

/**
 * Which double taps get an answer. A wrist that washes a car or turns over in bed makes double taps too, one after
 * the other. So after [ANSWERS] answers within [WITHIN_MS] the strap goes silent, until no double tap came for
 * [CALM_MS]. The window is longer than that many of the longest answers, or they would run on without end.
 */
class TapGuard {
    private var answered = emptyList<Long>()
    private var silentUntil = 0L

    fun silent(now: Long) = now < silentUntil

    /** Call for every double tap. False when it gets no answer. */
    fun answers(now: Long): Boolean {
        answered = answered.filter { now - it < WITHIN_MS }
        if (silent(now) || answered.size >= ANSWERS) {
            hush(now)
            return false
        }
        answered = answered + now
        return true
    }

    fun hush(now: Long) { silentUntil = now + CALM_MS }

    fun listenAgain() {
        silentUntil = 0L
        answered = emptyList()
    }

    companion object {
        const val ANSWERS = 3
        const val WITHIN_MS = 120_000L
        const val CALM_MS = 600_000L
    }
}

/**
 * The last guard against a strap that never falls silent: whatever asks for a buzz, only so many loops play in a while.
 * The most this app means to send is a wake alarm, with 7 loops every 6 seconds.
 */
class BuzzLimit {
    private val sent = ArrayDeque<Pair<Long, Int>>()

    /** Whether [loops] more may start at [now]. Counts them if so. */
    @Synchronized
    fun allows(now: Long, loops: Int): Boolean {
        while (sent.isNotEmpty() && now - sent.first().first >= WINDOW_MS) sent.removeFirst()
        if (sent.sumOf { it.second } + loops > MOST) return false
        sent.addLast(now to loops)
        return true
    }

    companion object {
        const val WINDOW_MS = 20_000L
        const val MOST = 32
    }
}
