package com.noop.analytics

import com.noop.data.StepSample

/**
 * Finds walks and runs in the strap's own step counter. A WHOOP 5.0 labels every second as still, walking or
 * running, so nothing is guessed from the pulse; a strap without labels finds none. Feed [accept] the samples in
 * order, in pages of any size, then ask [finish].
 */
class WalkFinder(private val ticksPerStep: Double = 1.0) {
    /** One outing. [end] is its last step. */
    data class Outing(val start: Long, val end: Long, val steps: Int, val running: Boolean)

    private val found = ArrayList<Outing>()
    private var previous: StepSample? = null
    private var start = 0L
    private var last = 0L
    private var ticks = 0
    private var stepSeconds = 0
    private var runSeconds = 0

    fun accept(page: List<StepSample>) = apply {
        for (now in page) {
            val before = previous
            if (before != null && now.ts <= before.ts) continue
            previous = now
            if (stepSeconds > 0 && now.ts - last > MAX_PAUSE_S) close()
            if (before == null || now.activityClass !in WALKING..RUNNING) continue
            val delta = (now.counter - before.counter) and 0xFFFF
            if (!StepsCounter.isPlausibleDelta(before.ts, now.ts, delta)) continue
            if (stepSeconds == 0) start = now.ts
            last = now.ts
            ticks += delta
            stepSeconds++
            if (now.activityClass == RUNNING) runSeconds++
        }
    }

    /** Everything that is over. An outing the data ends in may still go on, so it waits for the next look. */
    fun finish(): List<Outing> = found

    private fun close() {
        val steps = (ticks / ticksPerStep.coerceAtLeast(0.5)).toInt()
        val seconds = last - start
        if (seconds >= MIN_S && steps * 60L >= seconds * MIN_STEPS_A_MINUTE) found += Outing(start, last, steps, runSeconds * 2 > stepSeconds)
        ticks = 0
        stepSeconds = 0
        runSeconds = 0
    }

    companion object {
        /** Shorter ones are the way to the kitchen; they count as steps, not as a walk. */
        const val MIN_S = 10 * 60L

        /** A red light, not the end of the walk. */
        const val MAX_PAUSE_S = 90L

        /** A slow walk has about 80; cooking or shopping stays under this. */
        const val MIN_STEPS_A_MINUTE = 60
        private const val WALKING = 1
        private const val RUNNING = 2
    }
}
