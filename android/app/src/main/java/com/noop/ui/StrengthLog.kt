package com.noop.ui

import androidx.annotation.StringRes
import com.noop.R
import com.noop.analytics.LiftMetrics
import com.noop.data.LiftDao
import com.noop.data.LiftExerciseRow
import com.noop.data.LiftMuscle
import com.noop.data.LiftMuscle.*
import com.noop.data.LiftSessionRow
import com.noop.data.LiftSetEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.withLock

/** An exercise as it is logged: the name the user sees and the muscles its sets count for. [startKg] is offered the first time, null is body weight. */
data class Exercise(val name: String, val primary: LiftMuscle?, val secondary: List<LiftMuscle> = emptyList(), val startKg: Double? = null)

/** A short list to start from. Whatever else someone does, they type in and pick a muscle for once. */
internal enum class StarterExercise(@StringRes val nameRes: Int, val startKg: Double?, val primary: LiftMuscle, vararg val secondary: LiftMuscle) {
    BenchPress(R.string.lift_bench_press, 20.0, chest, triceps, frontDelts),
    InclinePress(R.string.lift_incline_press, 20.0, chest, frontDelts, triceps),
    PushUp(R.string.lift_push_up, null, chest, triceps, frontDelts),
    ChestFly(R.string.lift_chest_fly, 5.0, chest),
    ShoulderPress(R.string.lift_shoulder_press, 20.0, frontDelts, triceps, sideDelts),
    LateralRaise(R.string.lift_lateral_raise, 5.0, sideDelts),
    Dip(R.string.lift_dip, null, triceps, chest),
    TricepsPushdown(R.string.lift_triceps_pushdown, 10.0, triceps),
    PullUp(R.string.lift_pull_up, null, lats, biceps, upperBack),
    LatPulldown(R.string.lift_lat_pulldown, 20.0, lats, biceps),
    BarbellRow(R.string.lift_barbell_row, 20.0, upperBack, lats, biceps),
    CableRow(R.string.lift_cable_row, 20.0, upperBack, lats, biceps),
    FacePull(R.string.lift_face_pull, 10.0, rearDelts, upperBack),
    Shrug(R.string.lift_shrug, 20.0, traps),
    BicepsCurl(R.string.lift_biceps_curl, 5.0, biceps, forearms),
    HammerCurl(R.string.lift_hammer_curl, 5.0, biceps, forearms),
    Squat(R.string.lift_squat, 20.0, quads, glutes),
    LegPress(R.string.lift_leg_press, 40.0, quads, glutes),
    Lunge(R.string.lift_lunge, null, quads, glutes),
    LegExtension(R.string.lift_leg_extension, 20.0, quads),
    Deadlift(R.string.lift_deadlift, 20.0, glutes, hamstrings, lowerBack, upperBack),
    RomanianDeadlift(R.string.lift_romanian_deadlift, 20.0, hamstrings, glutes, lowerBack),
    LegCurl(R.string.lift_leg_curl, 20.0, hamstrings),
    HipThrust(R.string.lift_hip_thrust, 20.0, glutes, hamstrings),
    CalfRaise(R.string.lift_calf_raise, null, calves),
    Crunch(R.string.lift_crunch, null, abs),
    LegRaise(R.string.lift_leg_raise, null, abs),
    RussianTwist(R.string.lift_russian_twist, null, obliques, abs),
    BackExtension(R.string.lift_back_extension, null, lowerBack, glutes),
}

/** The strength session under way. [weightKg] null is body weight alone. [plan] is what is still ahead when an earlier session is repeated. */
data class StrengthRun(
    val session: LiftSessionRow, val sets: List<LiftSetEntity> = emptyList(), val exercise: Exercise? = null,
    val weightKg: Double? = null, val reps: Int = DEFAULT_REPS, val last: LiftSetEntity? = null, val plan: List<Exercise> = emptyList(),
) {
    val setsOfExercise: List<LiftSetEntity> get() = sets.filter { it.exercise == exercise?.name }

    /** Every exercise of this session, done or planned, in order. */
    val exercises: List<Exercise> get() = (sets.map { it.asExercise() } + plan + listOfNotNull(exercise)).distinctBy { it.name }

    companion object { const val DEFAULT_REPS = 10 }
}

internal fun LiftSetEntity.asExercise() = Exercise(exercise, LiftMuscle.fromRaw(primaryMuscle), LiftMuscle.decodeList(secondaryMuscles))

/**
 * Runs a strength session. Every set is stored the moment it is done, so nothing is lost when the app is closed;
 * an unfinished session is picked up again the next time. [rest] starts the pause between sets on the strap, null ends it.
 */
class StrengthLog(
    private val dao: LiftDao, private val scope: CoroutineScope, private val deviceId: () -> String,
    private val rest: (Int?) -> Unit, private val felt: () -> Unit, private val now: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val _run = MutableStateFlow<StrengthRun?>(null)
    val run: StateFlow<StrengthRun?> = _run
    val sessions = dao.sessions()
    val sets = dao.sets()
    val exercises = dao.exercises()

    /** Seconds between sets, 0 for no timer. */
    var restSec: Int = 90
        set(value) { field = value; onRest(value) }

    /** Hears about a new [restSec], to keep it. */
    var onRest: (Int) -> Unit = {}

    // Two taps in quick succession must become two sets, one after the other.
    private val turn = Mutex()

    init {
        scope.launch {
            // One nobody finished ended with its last set. Without this it would never show in the history.
            for (s in dao.left(now() - RESUME_WITHIN_SEC)) {
                val last = dao.setsOf(s.id).lastOrNull()
                if (last == null) dao.delete(s.id) else dao.put(s.copy(endTs = last.endTs ?: s.startTs))
            }
            val open = dao.open(now() - RESUME_WITHIN_SEC) ?: return@launch
            if (_run.value == null) {
                val done = dao.setsOf(open.id)
                _run.value = StrengthRun(open, done)
                done.lastOrNull()?.let { pick(it.asExercise()) }
            }
        }
    }

    fun start(startTs: Long, sport: String, plan: List<Exercise> = emptyList()) {
        if (_run.value != null) return
        val session = LiftSessionRow(UUID.randomUUID().toString(), deviceId(), startTs, sport = sport)
        _run.value = StrengthRun(session, plan = plan)
        scope.launch { dao.put(session) }
        plan.firstOrNull()?.let(::pick)
    }

    /** Turns to [e], with the weight and reps of the last set done of it. */
    fun pick(e: Exercise) {
        val r = _run.value ?: return
        _run.value = r.copy(exercise = e, last = null)
        scope.launch {
            val last = dao.lastSet(e.name)
            val at = _run.value ?: return@launch
            if (at.exercise?.name == e.name) _run.value = at.copy(last = last, weightKg = if (last != null) last.weightKg else e.startKg, reps = last?.reps ?: StrengthRun.DEFAULT_REPS)
            val id = dao.exerciseId(deviceId(), e.name)
            dao.put(LiftExerciseRow(id ?: UUID.randomUUID().toString(), deviceId(), e.name, e.primary?.name, LiftMuscle.encodeList(e.secondary, e.primary), now(), now()))
        }
    }

    fun change(weightKg: Double?, reps: Int) {
        _run.value = _run.value?.copy(weightKg = weightKg?.takeIf { it > 0 }, reps = reps.coerceIn(1, 100))
    }

    /** One set done, by the button or by a double tap on the strap. */
    fun setDone() {
        scope.launch {
            turn.withLock {
                val r = _run.value ?: return@launch
                val e = r.exercise ?: return@launch
                val before = r.sets.lastOrNull()
                val set = LiftSetEntity(
                    UUID.randomUUID().toString(), r.session.deviceId, r.session.id, (before?.ord ?: -1) + 1, e.name, e.primary?.name, LiftMuscle.encodeList(e.secondary, e.primary),
                    r.setsOfExercise.size + 1, r.weightKg, r.reps, endTs = now(),
                )
                dao.put(set)
                _run.value = (_run.value ?: return@launch).let { it.copy(sets = it.sets + set) }
            }
            if (restSec > 0) rest(restSec)
            felt()
        }
    }

    fun undo(set: LiftSetEntity) {
        _run.value = _run.value?.let { r -> r.copy(sets = r.sets - set) }
        scope.launch { dao.deleteSet(set.id) }
    }

    /** Ends the session and returns it, or null when it held no set and was dropped. [effort] is the user's own 1 to 10. */
    fun finish(effort: Int?): LiftSessionRow? {
        val r = _run.value ?: return null
        _run.value = null
        rest(null)
        val done = r.session.copy(endTs = now(), sessionRpe = effort?.toDouble())
        scope.launch { if (r.sets.isEmpty()) dao.delete(r.session.id) else dao.put(done) }
        return done.takeIf { r.sets.isNotEmpty() }
    }

    fun delete(sessionId: String) { scope.launch { dao.delete(sessionId) } }

    private companion object { const val RESUME_WITHIN_SEC = 6 * 3600L }
}

private fun LiftSetEntity.asRow() = LiftMetrics.Row(ord, exercise, isWarmup, weightKg, reps, rpe, LiftMuscle.fromRaw(primaryMuscle), LiftMuscle.decodeList(secondaryMuscles))

/** One finished session with what was done in it. */
internal class PastSession(val session: LiftSessionRow, val sets: List<LiftSetEntity>) {
    val exercises: List<Exercise> get() = sets.map { it.asExercise() }.distinctBy { it.name }
    val volumeKg: Double get() = LiftMetrics.volumeLoadKg(sets.map { it.asRow() }) ?: 0.0
}

/** The best an exercise has gone: the set, and the one repetition it points to. */
internal data class LiftRecord(val exercise: String, val oneRepMaxKg: Double, val weightKg: Double, val reps: Int, val isNew: Boolean)

/** Finished sessions with their sets, the newest first. */
internal fun pastSessions(sessions: List<LiftSessionRow>, sets: List<LiftSetEntity>): List<PastSession> {
    val bySession = sets.groupBy { it.sessionId }
    return sessions.filter { it.endTs != null }.mapNotNull { s -> bySession[s.id]?.let { PastSession(s, it.sortedBy { x -> x.ord }) } }
}

/** Sets for each muscle since [from]. A muscle that only helps counts half, as in the studies the log's own maths follows. */
internal fun muscleSets(past: List<PastSession>, from: Long): Map<LiftMuscle, Double> =
    LiftMetrics.muscleCounts(past.filter { it.session.startTs >= from }.flatMap { it.sets }.map { it.asRow() }).fractional

/** The best set of each exercise, the most recently trained first. New means it was beaten in the last session. */
internal fun liftRecords(past: List<PastSession>): List<LiftRecord> {
    val newest = past.firstOrNull()?.session?.id
    return past.flatMap { it.sets }.groupBy { it.exercise }.mapNotNull { (name, sets) ->
        val best = LiftMetrics.perExercise(sets.map { it.asRow() }).firstOrNull() ?: return@mapNotNull null
        val max = best.bestEstimatedOneRepMaxKg ?: return@mapNotNull null
        val before = sets.filter { it.sessionId != newest }.mapNotNull { LiftMetrics.estimatedOneRepMaxKg(it.weightKg, it.reps) }.maxOrNull()
        LiftRecord(name, max, best.bestWeightKg ?: 0.0, best.bestReps ?: 0, before != null && max > before + 0.01)
    }
}

/** Weight times reps for each training day, the oldest first. */
internal fun volumeByDay(past: List<PastSession>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, Double>> =
    past.filter { it.volumeKg > 0 }.groupBy { Instant.ofEpochSecond(it.session.startTs).atZone(zone).toLocalDate() }
        .map { (day, list) -> day to list.sumOf { it.volumeKg } }.sortedBy { it.first }

/** A weight in the user's own unit, without a needless ".0". */
internal fun liftWeight(kg: Double, system: UnitSystem): String {
    val v = if (system == UnitSystem.IMPERIAL) UnitFormatter.kgToPounds(kg) else kg
    val rounded = Math.round(v * 10) / 10.0
    return (if (rounded % 1.0 == 0.0) "%,d".format(rounded.toLong()) else "%,.1f".format(rounded)) + " " + UnitFormatter.massUnit(system)
}

/** [kg] as a weight that can be loaded: unchanged in kilograms, the nearest 5 lb in pounds, where 20 kg would read 44.1. */
internal fun plateWeight(kg: Double, system: UnitSystem): Double =
    if (system == UnitSystem.IMPERIAL) (UnitFormatter.kgToPounds(kg) / 5).roundToInt() * 5 / UnitFormatter.kgToPounds(1.0) else kg
