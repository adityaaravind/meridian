package com.noop.mind

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** Background sounds, evened out by [gain] so that changing one for another is not a jump in loudness. All are made on the phone while they play, so they need no files and never loop. */
enum class Bed(val label: String, val sleep: Boolean, val focus: Boolean, val gain: Float = 1f) {
    None("None", false, false),
    Rain("Rain", true, true, 0.75f),
    Waves("Waves", true, false, 0.85f),
    Stream("Stream", true, true, 1.3f),
    Wind("Wind", true, false, 1.5f),
    Fire("Fire", true, false),
    Night("Night", true, false, 3.2f),
    Train("Train", true, true, 0.75f),
    Brown("Brown noise", true, true, 0.55f),
    White("White noise", true, true),
    Bowls("Bowls", false, false, 1.9f),
    Drift("Drift", true, true, 0.8f),
    Focus("Deep focus", false, true);

    companion object {
        fun named(label: String): Bed = entries.first { it.label == label }
    }
}

/** xorshift: cheap enough for several noise sources at once, and repeatable in tests. */
private class Noise(private var s: Int) {
    fun next(): Float {
        s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5)
        return s / 2147483648f
    }
    fun chance(perSecond: Float): Boolean = abs(next()) < perSecond / RATE
}

/** A two-pole resonant filter: a soft band around [hz], or everything below it. */
private class Filter(hz: Float, private var q: Float) {
    private var f = 0f
    private var low = 0f
    private var band = 0f
    init { tune(hz) }
    fun tune(hz: Float) { f = (2 * sin(PI * hz / RATE)).toFloat().coerceAtMost(0.9f) }
    fun low(x: Float): Float { step(x); return low }
    fun band(x: Float): Float { step(x); return band }
    private fun step(x: Float) { low += f * band; band += f * (x - low - q * band) }
}

/** A tone that is struck once and rings out. */
private class Ring(hz: Double, private var level: Float, seconds: Float) {
    private val step = 2 * PI * hz / RATE
    private val decay = exp(-6.9f / (seconds * RATE))
    private var phase = 0.0
    private var rise = 0f
    val over get() = level < 0.0002f
    fun next(): Float {
        phase += step
        level *= decay
        if (rise < 1f) rise += 1f / (0.012f * RATE)
        return (sin(phase)).toFloat() * level * rise.coerceAtMost(1f)
    }
}

const val RATE = 24_000

/** Fills stereo buffers with one [bed]. Not thread safe: the player's own thread is the only caller. */
class SoundBed(private val bed: Bed, seed: Int = 0x2F6E2B1) {
    private val n = Array(4) { Noise(seed + it * 7919) }
    private val fl = Array(4) { Filter(400f, 0.9f) }
    private val fr = Array(4) { Filter(400f, 0.9f) }
    private val brown = FloatArray(2)
    private val rings = ArrayList<Pair<Ring, Float>>()
    private var t = 0L
    private var hit = 0f
    private var nextRing = 0L
    private val phases = DoubleArray(16)

    /** A slow wave between 0 and 1. */
    private fun sway(seconds: Double, shift: Double = 0.0) = (0.5 + 0.5 * sin(2 * PI * (t / (seconds * RATE) + shift))).toFloat()
    private fun brown(i: Int): Float { brown[i] = brown[i] * 0.996f + n[i].next() * 0.06f; return brown[i] }
    private fun osc(i: Int, hz: Double): Float { phases[i] = (phases[i] + hz / RATE) % 1.0; return sin(2 * PI * phases[i]).toFloat() }
    private fun strike(hz: Double, level: Float, seconds: Float, pan: Float) { if (rings.size < 40) rings += Ring(hz, level, seconds) to pan }

    fun fill(out: FloatArray, frames: Int) {
        if (bed == Bed.None) return out.fill(0f, 0, frames * 2)
        tune()
        for (i in 0 until frames) {
            var l = 0f
            var r = 0f
            when (bed) {
                Bed.None -> Unit
                Bed.Rain -> {
                    l = fl[0].band(n[0].next()) * 0.32f + fl[1].low(n[2].next()) * 0.10f
                    r = fr[0].band(n[1].next()) * 0.32f + fr[1].low(n[3].next()) * 0.10f
                    if (n[2].chance(14f)) strike(1400.0 + 1800 * abs(n[2].next()), 0.05f * abs(n[3].next()), 0.05f, n[3].next())
                }
                Bed.Waves -> {
                    val a = swell(0.0)
                    val b = swell(0.09)
                    l = fl[0].low(n[0].next()) * a * 0.75f + brown(0) * 0.12f
                    r = fr[0].low(n[1].next()) * b * 0.75f + brown(1) * 0.12f
                }
                Bed.Stream -> {
                    l = fl[0].band(n[0].next()) * 0.20f + fl[1].band(n[2].next()) * 0.16f
                    r = fr[0].band(n[1].next()) * 0.20f + fr[1].band(n[3].next()) * 0.16f
                    if (n[2].chance(22f)) strike(420.0 + 900 * abs(n[2].next()), 0.05f * abs(n[3].next()), 0.09f, n[3].next())
                }
                Bed.Wind -> {
                    l = fl[0].low(n[0].next()) * (0.25f + 0.45f * sway(17.0)) * 0.8f + fl[1].band(n[0].next()) * 0.05f * sway(9.0)
                    r = fr[0].low(n[1].next()) * (0.25f + 0.45f * sway(17.0, 0.1)) * 0.8f + fr[1].band(n[1].next()) * 0.05f * sway(11.0)
                }
                Bed.Fire -> {
                    if (n[2].chance(7f)) hit = 0.25f + 0.6f * abs(n[2].next()).pow(3)
                    hit *= 0.9965f
                    val snap = fl[1].band(n[3].next()) * hit
                    l = brown(0) * 0.34f * (0.7f + 0.3f * sway(3.1)) + snap * 0.8f
                    r = brown(1) * 0.34f * (0.7f + 0.3f * sway(3.7)) + snap * 0.6f
                }
                Bed.Night -> {
                    l = fl[0].low(n[0].next()) * 0.14f + cricket(0, 4180.0, 1.9, 0.0) * 0.030f + cricket(2, 3650.0, 2.6, 0.4) * 0.012f
                    r = fr[0].low(n[1].next()) * 0.14f + cricket(4, 3890.0, 2.3, 0.2) * 0.026f + cricket(6, 4420.0, 3.1, 0.7) * 0.010f
                }
                Bed.Train -> {
                    clack()
                    val knock = fl[1].low(n[2].next()) * hit * 1.7f
                    l = brown(0) * 0.32f + fl[0].band(n[0].next()) * 0.05f + knock
                    r = brown(1) * 0.32f + fr[0].band(n[1].next()) * 0.05f + knock
                }
                Bed.Brown -> { l = brown(0) * 0.62f; r = brown(1) * 0.62f }
                Bed.White -> { l = fl[0].low(n[0].next()) * 0.16f; r = fr[0].low(n[1].next()) * 0.16f }
                Bed.Bowls -> {
                    if (t >= nextRing) { bowl(); nextRing = t + (RATE * (13 + 7 * abs(n[0].next()))).toLong() }
                    l = brown(0) * 0.03f
                    r = brown(1) * 0.03f
                }
                Bed.Drift -> chord(DRIFT, 24.0, 0.0).let { l = it; r = chord2(DRIFT, 24.0) }
                Bed.Focus -> {
                    val pulse = 0.72f + 0.28f * sin(2 * PI * t * 10 / RATE).toFloat()
                    l = chord(FOCUS, 16.0, 0.0) * pulse + brown(0) * 0.10f
                    r = chord2(FOCUS, 16.0) * pulse + brown(1) * 0.10f
                }
            }
            if (rings.isNotEmpty()) {
                var gone = false
                for (k in rings.indices) {
                    val (ring, pan) = rings[k]
                    val v = ring.next()
                    l += v * (1 - pan * 0.6f)
                    r += v * (1 + pan * 0.6f)
                    if (ring.over) gone = true
                }
                if (gone) rings.removeAll { it.first.over }
            }
            out[2 * i] = l * bed.gain
            out[2 * i + 1] = r * bed.gain
            t++
        }
    }

    /** Filters move slowly, so once per buffer is enough. */
    private fun tune() {
        fun both(i: Int, left: Float, right: Float = left) { fl[i].tune(left); fr[i].tune(right) }
        when (bed) {
            Bed.Rain -> { both(0, 2600f + 500 * sway(21.0)); both(1, 420f) }
            Bed.Waves -> both(0, 260f + 1500 * swell(0.0), 260f + 1500 * swell(0.09))
            Bed.Stream -> { both(0, 900f + 260 * sway(5.0), 1000f + 260 * sway(6.1)); both(1, 2100f + 500 * sway(3.7)) }
            Bed.Wind -> { both(0, 220f + 420 * sway(17.0), 220f + 420 * sway(17.0, 0.1)); both(1, 700f + 500 * sway(9.0)) }
            Bed.Fire -> both(1, 2300f)
            Bed.Night -> both(0, 380f)
            Bed.Train -> { both(0, 620f); both(1, 520f) }
            Bed.White -> both(0, 7200f)
            else -> Unit
        }
    }

    /** A wave comes in faster than it goes out, about every eleven seconds. */
    private fun swell(shift: Double): Float {
        val p = ((t / (11.0 * RATE) + shift) % 1.0)
        val x = if (p < 0.35) p / 0.35 else 1 - (p - 0.35) / 0.65
        return (0.10 + 0.90 * x * x * (3 - 2 * x)).toFloat()
    }

    /** Two wheel sets over a rail joint: knock-knock, then a gap. */
    private fun clack() {
        val beat = (t % (1.9 * RATE).toLong()).toInt()
        if (beat == 0 || beat == (0.22 * RATE).toInt()) hit = 0.85f
        if (beat == (0.95 * RATE).toInt() || beat == (1.17 * RATE).toInt()) hit = 0.5f
        hit *= 0.9992f
    }

    private fun cricket(i: Int, hz: Double, every: Double, shift: Double): Float {
        val p = (t / (every * RATE) + shift) % 1.0
        if (p > 0.34) return 0f
        val chirp = sin(PI * ((p * every * 26) % 1.0)).toFloat()
        return osc(i, hz) * chirp * chirp * sin(PI * p / 0.34).toFloat()
    }

    private fun bowl() {
        val base = BOWLS[(abs(n[1].next()) * BOWLS.size).toInt().coerceAtMost(BOWLS.size - 1)]
        val pan = n[1].next() * 0.7f
        strike(base, 0.17f, 15f, pan)
        strike(base * 1.004, 0.10f, 13f, -pan)
        strike(base * 2.76, 0.06f, 7f, pan)
        strike(base * 5.40, 0.018f, 3f, -pan)
    }

    /** Two chords overlap at any time, each fading through the other, so there is no beat to follow. */
    private fun chord(set: Array<DoubleArray>, seconds: Double, detune: Double): Float = voices(set, seconds, 0, detune)
    private fun chord2(set: Array<DoubleArray>, seconds: Double): Float = voices(set, seconds, 8, 0.35)
    private fun voices(set: Array<DoubleArray>, seconds: Double, at: Int, detune: Double): Float {
        val pos = t / (seconds * RATE)
        val a = pos.toInt()
        val mix = ((pos - a) * 2 - 1).coerceAtLeast(0.0).let { it * it * (3 - 2 * it) }
        val from = set[a % set.size]
        val to = set[(a + 1) % set.size]
        var v = 0f
        for (k in 0 until 4) {
            // Even and odd chords keep their own oscillators, so a chord never jumps in pitch while it sounds.
            val even = if (a % 2 == 0) from else to
            val odd = if (a % 2 == 0) to else from
            val evenLevel = (if (a % 2 == 0) 1 - mix else mix).toFloat()
            v += osc(at + k, even[k] + detune) * evenLevel * VOICE[k] + osc(at + 4 + k, odd[k] + detune) * (1 - evenLevel) * VOICE[k]
        }
        return v
    }

    companion object {
        private val VOICE = floatArrayOf(0.15f, 0.10f, 0.075f, 0.05f)
        private val BOWLS = doubleArrayOf(196.0, 220.0, 261.63, 293.66, 329.63)
        private val DRIFT = arrayOf(
            doubleArrayOf(110.0, 164.81, 220.0, 329.63), doubleArrayOf(87.31, 130.81, 220.0, 349.23),
            doubleArrayOf(98.0, 146.83, 246.94, 293.66), doubleArrayOf(82.41, 123.47, 196.0, 329.63),
        )
        private val FOCUS = arrayOf(
            doubleArrayOf(73.42, 146.83, 220.0, 293.66), doubleArrayOf(65.41, 130.81, 196.0, 329.63),
            doubleArrayOf(87.31, 130.81, 220.0, 261.63),
        )

        /** One strike of the session bell, as stereo samples. */
        fun bell(seconds: Float = 7f): FloatArray {
            val parts = listOf(528.0 to 0.20f, 530.6 to 0.10f, 1457.0 to 0.07f, 2851.0 to 0.02f)
            val rings = parts.mapIndexed { i, (hz, level) -> Ring(hz, level, seconds / (1 + i * 0.55f)) }
            val out = FloatArray((seconds * RATE).toInt() * 2)
            for (i in 0 until out.size / 2) {
                val v = rings.sumOf { it.next().toDouble() }.toFloat()
                out[2 * i] = v
                out[2 * i + 1] = v
            }
            return out
        }
    }
}
