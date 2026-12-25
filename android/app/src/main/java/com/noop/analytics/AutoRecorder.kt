package com.noop.analytics

import android.content.Context
import com.noop.data.SleepSession
import com.noop.data.WhoopRepository
import com.noop.data.WorkoutRow
import com.noop.ingest.ActivityFileImporter
import com.noop.ingest.LiftingImporter
import com.noop.location.GpsSession
import com.noop.ui.ActiveWorkoutStore
import com.noop.ui.AutoWorkoutPrefs
import com.noop.ui.NoopPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Writes down what the strap has seen without a tap, after every sync: walks and runs by the strap's step labels
 * ([WalkFinder]), and other workouts when a trained pulse and a moving wrist agree. Anything less certain is only
 * asked about, on the card on Now. The rows are the "auto" kind, which can be renamed or dismissed, and a dismissed
 * one never comes back.
 *
 * [AutoWorkoutDetector] alone is not enough: 30 beats above resting is reached by doing the dishes, and it found
 * seven workouts in two days without one. So a candidate also has to be real exercise by [effortShare].
 */
object AutoRecorder {
    private const val KEY_LOOKED = "auto.lookedAt"
    private const val HOUR = 3_600L
    private const val DAY = 24 * HOUR
    private const val PAGE = 20_000

    /** Moderate exercise begins at 40 % of the range between resting and highest pulse. From here on it is worth a question. */
    const val ASK_FROM = 0.4

    /** In the middle of moderate and beyond, with a moving wrist, there is nothing left to ask. */
    const val SURE_FROM = 0.5
    const val MIN_MINUTES = 15

    /** Mean change of the wrist's position from second to second, in g. At a desk it stays under 0.1, walking starts at 0.2. */
    private const val MOVING = 0.15

    private val _recorded = MutableStateFlow(0)

    /** Goes up when something was written, so an open list can load again. */
    val recorded: StateFlow<Int> = _recorded

    /** Returns what it wrote. */
    suspend fun run(context: Context, repo: WhoopRepository, deviceId: String, profile: UserProfile, hrMax: Double): List<WorkoutRow> {
        if (!NoopPrefs.autoDetectWorkouts(context)) return emptyList()
        val prefs = NoopPrefs.of(context)
        val now = System.currentTimeMillis() / 1000
        val from = maxOf(now - 14 * DAY, prefs.getLong(KEY_LOOKED, 0L) - 2 * DAY)
        val resting = repo.daysMerged(deviceId).lastOrNull { it.restingHr != null }?.restingHr
        val effort = NoopPrefs.effortMethod(context)
        val source = repo.computedDeviceId(deviceId)

        val asleep = (repo.sleepSessionsUnion(deviceId, from - DAY, now) + repo.computedSleepSessionsUnion(deviceId, from - DAY, now))
        val dismissed = repo.dismissedDetectedUnion(deviceId).map { it.startTs to it.endTs }
        val taken = ArrayList<Pair<Long, Long>>()
        for (rows in listOf(repo.workoutsUnion(deviceId, from - DAY, now), repo.detectedWorkoutsUnion(deviceId, from - DAY, now)) +
            listOf("apple-health", "health-connect", LiftingImporter.SOURCE_ID, ActivityFileImporter.SOURCE_ID).map { repo.workouts(it, from - DAY, now) }
        ) rows.mapTo(taken) { it.startTs to it.endTs }
        // A workout the user started is still running: whatever is found since then belongs to it.
        val running = listOfNotNull(ActiveWorkoutStore.from(context).load()?.startMs, GpsSession.state.value.takeIf { it.active }?.startMs).minOrNull()
        if (running != null) taken += running / 1000 to Long.MAX_VALUE

        val out = ArrayList<WorkoutRow>()
        suspend fun write(start: Long, end: Long, sport: String, steps: Int?) {
            val hr = repo.hrSamplesUnion(deviceId, start, end)
            val s = ManualWorkoutRescore.scored(hr, profile, hrMax, resting?.toDouble(), effort)
            out += WorkoutRow(
                deviceId = source, startTs = start, endTs = end, sport = sport, source = source, durationS = (end - start).toDouble(),
                energyKcal = s?.kcal, avgHr = s?.avgHr, maxHr = s?.maxHr, strain = s?.strain, steps = steps,
            )
            taken += start to end
        }

        val finder = WalkFinder(profile.stepTicksPerStep)
        var after = from - 1
        while (true) {
            val page = repo.stepSamplesPage(deviceId, after, now, PAGE)
            after = page.lastOrNull()?.ts ?: break
            finder.accept(page)
        }
        for (o in finder.finish()) {
            if (free(o.start, o.end, taken + dismissed) && !sleeping(o.start, o.end, asleep)) write(o.start, o.end, if (o.running) "Running" else "Walking", o.steps)
        }

        val cards = AutoWorkoutPrefs.dismissed(context)
        var day = from
        while (day < now) {
            // Three hours of the day before, so a workout over midnight is seen whole.
            val hr = repo.hrSamplesUnion(deviceId, day - 3 * HOUR, minOf(day + DAY, now))
            day += DAY
            val seen = hr.lastOrNull()?.ts ?: continue
            for (w in AutoWorkoutDetector.detect(hr, resting, emptyList(), taken)) {
                // One that touches the end of the data may still go on.
                if (seen - w.endSec < AutoWorkoutDetector.mergeGapS || !free(w.startSec, w.endSec, taken)) continue
                if (AutoWorkoutPrefs.isDismissed(w, cards, dismissed) || sleeping(w.startSec, w.endSec, asleep)) continue
                if (w.durationMin < MIN_MINUTES || effortShare(w.avgBpm, resting, hrMax) < SURE_FROM) continue
                val motion = AutoWorkoutDetector.motionIntensityByTs(repo.gravitySamplesUnion(deviceId, w.startSec, w.endSec))
                if (motion.isNotEmpty() && motion.values.average() >= MOVING) write(w.startSec, w.endSec, "detected", null)
            }
        }
        if (out.isNotEmpty()) {
            repo.upsertWorkouts(out)
            _recorded.update { it + 1 }
        }
        prefs.edit().putLong(KEY_LOOKED, now).apply()
        return out
    }

    /** How far [bpm] is up the range from resting to highest pulse, 0 to 1. */
    fun effortShare(bpm: Int, resting: Int?, hrMax: Double): Double {
        val low = (resting ?: AutoWorkoutDetector.defaultRestingHR).toDouble()
        return if (hrMax <= low) 0.0 else (bpm - low) / (hrMax - low)
    }

    internal fun free(start: Long, end: Long, spans: List<Pair<Long, Long>>) = spans.none { (a, b) -> start < b && a < end }

    /** By its middle, so a walk that starts with getting up still counts. */
    internal fun sleeping(start: Long, end: Long, nights: List<SleepSession>) = ((start + end) / 2).let { mid -> nights.any { mid in it.effectiveStartTs..it.endTs } }
}
