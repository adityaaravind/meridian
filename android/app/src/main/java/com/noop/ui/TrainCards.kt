package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.LiveSessionEngine
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The four ways to train, two by two. A tile whose session is running shows its clock and leads back to it. [paceOn] is the coach's switch in Settings. */
@Composable
internal fun TrainCards(vm: AppViewModel, paceOn: Boolean, onPace: () -> Unit, onOpenWorkout: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val live by vm.live.collectAsStateWithLifecycle()
    val workout by vm.activeWorkout.collectAsStateWithLifecycle()
    val lifting by vm.strength.run.collectAsStateWithLifecycle()
    val sessions by vm.strength.sessions.collectAsStateWithLifecycle(null)
    val sets by vm.strength.sets.collectAsStateWithLifecycle(null)
    val today by vm.today.collectAsStateWithLifecycle()
    val pace by LiveSessionRunner.active.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifting == null, workout == null) { while (lifting != null || workout != null) { now = System.currentTimeMillis(); delay(1000) } }
    val running = uiString(R.string.train_running)
    val week = remember(sessions, sets) { pastSessions(sessions.orEmpty(), sets.orEmpty()).filter { it.session.startTs >= now / 1000 - 7 * 86_400 }.sumOf { it.sets.size } }

    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            val run = lifting
            HalfCard(
                uiString(R.string.nav_strength),
                if (run != null) elapsedClock((now / 1000 - run.session.startTs).coerceAtLeast(0)) else if (week > 0) week.toString() else uiString(R.string.train_strength_value),
                if (run != null) running else uiString(if (week > 0) R.string.train_strength_week else R.string.train_strength_note),
                Modifier.weight(1f), Aura.Orange, Icons.Filled.FitnessCenter,
            ) { onOpen(Destination.Strength.route) }
            val w = workout?.takeIf { lifting == null }
            HalfCard(
                w?.sport?.name ?: uiString(R.string.train_workout),
                if (w != null) elapsedClock(ActiveWorkoutClock.activeElapsedSeconds(w.startMs, w.pausedAtMs, w.pausedDurationMs, now)) else uiString(R.string.train_workout_value),
                if (w != null) running else uiString(R.string.train_workout_note),
                Modifier.weight(1f), Aura.Effort, Icons.AutoMirrored.Filled.DirectionsRun,
            ) { if (w != null) onOpenWorkout() else if (workout == null) choosing = true else onOpen(Destination.Workouts.route) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            val runner = pace
            if (paceOn || runner != null) {
                val snap = runner?.snapshot?.collectAsStateWithLifecycle()?.value
                val band = remember(today) { LiveSessionEngine.band(liveSessionConfig(vm, context)) }
                HalfCard(
                    uiString(R.string.train_guided),
                    if (snap != null) elapsedClock(snap.elapsedSec.toLong()) else "${band.floorBpm.roundToInt()}-${band.ceilingBpm.roundToInt()}",
                    if (snap == null) uiString(R.string.train_guided_note) else if (snap.ended) uiString(R.string.train_guided_done) else running,
                    Modifier.weight(1f), Aura.Ember, Icons.Filled.TrackChanges, onOpen = onPace,
                )
            }
            val (work, rest, rounds) = remember { intervalSetup(context) }
            HalfCard(
                uiString(Destination.Intervals.titleRes), "$work/$rest", uiString(R.string.train_intervals_note, "$rounds"),
                Modifier.weight(1f), Aura.Magenta, Icons.Filled.Repeat,
            ) { onOpen(Destination.Intervals.route) }
        }
    }
    if (choosing) StartWorkoutSheet(vm) { choosing = false }
}
