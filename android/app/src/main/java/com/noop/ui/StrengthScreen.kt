package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.data.LiftMuscle
import com.noop.data.LiftSetEntity
import com.noop.touch.StrapTouch
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val WEEK_SEC = 7 * 86_400L

/** The strength log: what was trained this week, what to do again, and the session while it runs. */
@Composable
fun StrengthScreen(vm: AppViewModel) {
    val run by vm.strength.run.collectAsStateWithLifecycle()
    val sessions by vm.strength.sessions.collectAsStateWithLifecycle(null)
    val sets by vm.strength.sets.collectAsStateWithLifecycle(null)
    val past = remember(sessions, sets) { sessions?.let { s -> sets?.let { pastSessions(s, it) } } }
    val system = UnitPrefs.system(LocalContext.current)
    var opened by remember { mutableStateOf<PastSession?>(null) }
    var picking by remember { mutableStateOf(false) }
    var ending by remember { mutableStateOf(false) }
    // A session that starts or ends is a new page, read from the top.
    key(run != null) {
        LazyScreenScaffold(title = uiString(R.string.nav_strength)) {
            val r = run
            if (r != null) {
                item(key = "run") { RunCard(vm, r, system) }
                if (r.exercise != null) item(key = "set") { SetCard(vm, r, system) }
                item(key = "exercises") { ExercisesCard(vm, r) { picking = true } }
                item(key = "end") { AuraCta(uiString(R.string.lift_finish), Modifier.fillMaxWidth(), Icons.Filled.Check) { ending = true } }
            } else {
                item(key = "week") { WeekCard(past) }
                item(key = "start") { AuraCta(uiString(R.string.lift_start), Modifier.fillMaxWidth(), Icons.Filled.PlayArrow) { vm.startStrength() } }
                if (past != null) {
                    if (past.isNotEmpty()) item(key = "again") { AgainCard(past) { opened = it } }
                    item(key = "volume") { VolumeCard(past, system) }
                    item(key = "records") { RecordsCard(past, system) }
                }
            }
        }
    }
    if (picking) ExercisePicker(vm, onPick = { vm.strength.pick(it); picking = false }) { picking = false }
    if (ending) EndSheet({ ending = false }) { effort -> ending = false; vm.finishStrength(effort) }
    opened?.let { p ->
        SessionSheet(p, system, { opened = null }, onAgain = { opened = null; vm.startStrength(p.exercises) }, onDelete = { opened = null; vm.strength.delete(p.session.id) })
    }
}

@StringRes
internal fun muscleName(m: LiftMuscle): Int = when (m) {
    LiftMuscle.chest -> R.string.muscle_chest
    LiftMuscle.frontDelts -> R.string.muscle_front_delts
    LiftMuscle.sideDelts -> R.string.muscle_side_delts
    LiftMuscle.rearDelts -> R.string.muscle_rear_delts
    LiftMuscle.triceps -> R.string.muscle_triceps
    LiftMuscle.lats -> R.string.muscle_lats
    LiftMuscle.upperBack -> R.string.muscle_upper_back
    LiftMuscle.traps -> R.string.muscle_traps
    LiftMuscle.biceps -> R.string.muscle_biceps
    LiftMuscle.forearms -> R.string.muscle_forearms
    LiftMuscle.quads -> R.string.muscle_quads
    LiftMuscle.hamstrings -> R.string.muscle_hamstrings
    LiftMuscle.glutes -> R.string.muscle_glutes
    LiftMuscle.adductors -> R.string.muscle_adductors
    LiftMuscle.abductors -> R.string.muscle_abductors
    LiftMuscle.calves -> R.string.muscle_calves
    LiftMuscle.abs -> R.string.muscle_abs
    LiftMuscle.obliques -> R.string.muscle_obliques
    LiftMuscle.lowerBack -> R.string.muscle_lower_back
    LiftMuscle.neck -> R.string.muscle_neck
}

@StringRes
private fun regionName(r: LiftMuscle.Region): Int = when (r) {
    LiftMuscle.Region.push -> R.string.region_push
    LiftMuscle.Region.pull -> R.string.region_pull
    LiftMuscle.Region.legs -> R.string.region_legs
    LiftMuscle.Region.trunk -> R.string.region_trunk
}

private fun day(ts: Long): String = shortDayLabel(Instant.ofEpochSecond(ts).atZone(ZoneId.systemDefault()).toLocalDate().toString())

/** The number of a set in words: "60 kg x 8", or "x 12" with body weight alone. */
@Composable
private fun setText(weightKg: Double?, reps: Int?, system: UnitSystem): String =
    if (weightKg != null) uiString(R.string.lift_set, liftWeight(weightKg, system), reps ?: 0) else uiString(R.string.lift_set_body, reps ?: 0)

// MARK: - Before and after a session

/** The muscles of the last seven days. */
@Composable
private fun WeekCard(past: List<PastSession>?) {
    val now = remember { System.currentTimeMillis() / 1000 }
    val week = remember(past) { past?.let { muscleSets(it, now - WEEK_SEC) }.orEmpty() }
    val count = past.orEmpty().filter { it.session.startTs >= now - WEEK_SEC }.sumOf { it.sets.size }
    if (past != null && past.isEmpty()) {
        ExampleCard(uiString(R.string.lift_week), uiString(R.string.lift_week_need)) { WeekFace(mapOf(LiftMuscle.chest to 9.0, LiftMuscle.triceps to 5.0, LiftMuscle.quads to 8.0, LiftMuscle.lats to 6.0, LiftMuscle.glutes to 4.0), 24) }
    } else WeekFace(week, count)
}

@Composable
private fun WeekFace(week: Map<LiftMuscle, Double>, count: Int) {
    val top = week.entries.sortedByDescending { it.value }.take(3)
    AuraCard(Aura.Orange) {
        CardHead(uiString(R.string.lift_week), Aura.Orange, trailing = uiString(R.string.lift_sets, count))
        val names = top.map { uiString(muscleName(it.key)) }.joinToString(", ")
        MuscleFigure(week, Modifier.fillMaxWidth().height(260.dp).padding(vertical = 12.dp).semantics { contentDescription = names })
        Text(if (top.isEmpty()) uiString(R.string.lift_week_rest) else names, style = NoopType.title2, color = inkOn(Aura.Orange))
        Text(uiString(R.string.lift_week_note), style = NoopType.footnote, color = inkOn(Aura.Orange).copy(alpha = 0.78f), modifier = Modifier.padding(top = 4.dp))
    }
}

/** The last sessions, each ready to be looked at or done again. */
@Composable
private fun AgainCard(past: List<PastSession>, onOpen: (PastSession) -> Unit) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardHead(uiString(R.string.lift_again))
        past.take(5).forEach { p ->
            Row(
                Modifier.fillMaxWidth().clip(Squircle(Metrics.innerRadius)).background(Palette.textPrimary.copy(alpha = 0.06f)).clickable(role = Role.Button) { onOpen(p) }
                    .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(p.exercises.joinToString(", ") { it.name }, style = NoopType.body, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(day(p.session.startTs) + "  " + uiString(R.string.lift_sets, p.sets.size), style = NoopType.footnote, color = Palette.textSecondary)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textTertiary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun VolumeCard(past: List<PastSession>, system: UnitSystem) {
    val days = remember(past) { volumeByDay(past).takeLast(8) }
    if (days.size >= 2) VolumeFace(days.map { it.first.toString() }, days.map { it.second }, system)
    else ExampleCard(uiString(R.string.lift_volume), uiString(R.string.lift_volume_need), steps = days.size to 2) {
        VolumeFace(Example.days(6).map { it.day }, listOf(3200.0, 3600.0, 3400.0, 4100.0, 3900.0, 4400.0), system)
    }
}

@Composable
private fun VolumeFace(days: List<String>, kg: List<Double>, system: UnitSystem) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardHead(uiString(R.string.lift_volume), trailing = liftWeight(kg.last(), system))
        PeriodBars(days, kg, Group.Effort.tint, { liftWeight(it, system).substringBefore(' ') }, fromZero = true)
        Text(uiString(R.string.lift_volume_note), style = NoopType.footnote, color = Palette.textSecondary)
    }
}

@Composable
private fun RecordsCard(past: List<PastSession>, system: UnitSystem) {
    val records = remember(past) { liftRecords(past) }
    if (records.isNotEmpty()) RecordsFace(records.take(8), system)
    else ExampleCard(uiString(R.string.lift_records), uiString(R.string.lift_records_need)) {
        RecordsFace(listOf(LiftRecord(uiString(R.string.lift_squat), 105.0, 90.0, 5, true), LiftRecord(uiString(R.string.lift_bench_press), 76.0, 65.0, 5, false), LiftRecord(uiString(R.string.lift_deadlift), 128.0, 110.0, 5, false)), system)
    }
}

@Composable
private fun RecordsFace(records: List<LiftRecord>, system: UnitSystem) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardHead(uiString(R.string.lift_records))
        records.forEach { r ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(r.exercise, style = NoopType.body, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(setText(r.weightKg, r.reps, system) + if (r.isNew) "  " + uiString(R.string.lift_new) else "", style = NoopType.footnote, color = if (r.isNew) Aura.Lime else Palette.textSecondary)
                }
                Text(liftWeight(r.oneRepMaxKg.roundToInt().toDouble(), system), style = AuraType.dot(26f), color = Palette.textPrimary, maxLines = 1)
            }
        }
        Text(uiString(R.string.lift_records_note), style = NoopType.footnote, color = Palette.textSecondary)
    }
}

/** One finished session, exercise by exercise. */
@Composable
private fun SessionSheet(p: PastSession, system: UnitSystem, onDismiss: () -> Unit, onAgain: () -> Unit, onDelete: () -> Unit) = NoopBottomSheet(onDismiss) {
    var sure by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(day(p.session.startTs), style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        val facts = listOfNotNull(
            uiString(R.string.lift_sets, p.sets.size), p.volumeKg.takeIf { it > 0 }?.let { liftWeight(it, system) }, p.session.sessionRpe?.let { uiString(R.string.lift_effort_was, it.roundToInt()) },
        )
        Text(facts.joinToString("   "), style = NoopType.subhead, color = Palette.textSecondary)
        p.sets.groupBy { it.exercise }.forEach { (name, sets) ->
            Column {
                Text(name, style = NoopType.body, color = Palette.textPrimary)
                val line = sets.map { setText(it.weightKg, it.reps, system) }
                Text(line.joinToString("   "), style = NoopType.footnote, color = Palette.textSecondary)
            }
        }
        AuraCta(uiString(R.string.lift_again_start), Modifier.fillMaxWidth(), Icons.Filled.PlayArrow, onClick = onAgain)
        Text(
            uiString(if (sure) R.string.lift_delete_sure else R.string.lift_delete), style = NoopType.subhead, color = Palette.statusCritical,
            modifier = Modifier.clickable(role = Role.Button) { if (sure) onDelete() else sure = true }.padding(vertical = 14.dp),
        )
    }
}

// MARK: - The session under way

/** The clock of the session and, between sets, the rest that is left. */
@Composable
private fun RunCard(vm: AppViewModel, r: StrengthRun, system: UnitSystem) {
    val live by vm.live.collectAsStateWithLifecycle()
    val restEnd by StrapTouch.timerEnd.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val rest = restEnd?.let { ((it - now + 999) / 1000).coerceAtLeast(0) }?.takeIf { it > 0 }
    val ink = inkOn(Aura.Orange)
    AuraCard(Aura.Orange) {
        CardHead(uiString(if (rest != null) R.string.lift_resting else R.string.lift_running), Aura.Orange, trailing = if (rest != null) elapsedClock(now / 1000 - r.session.startTs) else null)
        Text(if (rest != null) playClock(rest * 1000) else elapsedClock((now / 1000 - r.session.startTs).coerceAtLeast(0)), style = AuraType.dot(64f), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        val kg = pastVolume(r.sets)
        val facts = listOfNotNull(
            uiString(R.string.lift_sets, r.sets.size), kg.takeIf { it > 0 }?.let { liftWeight(it, system) },
            live.heartRate?.takeIf { live.connected && live.worn }?.let { uiString(R.string.touch_bpm, it) },
        )
        Text(facts.joinToString("   "), style = NoopType.subhead, color = ink.copy(alpha = 0.85f))
        if (rest != null) Text(
            uiString(R.string.lift_skip_rest), style = NoopType.subhead, color = ink,
            modifier = Modifier.padding(top = 12.dp).clip(Squircle(Metrics.innerRadius)).background(ink.copy(alpha = 0.16f)).clickable(role = Role.Button) { StrapTouch.stopTimer() }.padding(horizontal = 18.dp, vertical = 14.dp),
        )
    }
}

private fun pastVolume(sets: List<LiftSetEntity>): Double = sets.sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }

/** The set at hand: how heavy, how often, and one button for done. The strap's double tap presses the same button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetCard(vm: AppViewModel, r: StrengthRun, system: UnitSystem) = NoopCard {
    val log = vm.strength
    val e = r.exercise!!
    // One plate a side: 2.5 kg, or 5 lb.
    val step = if (system == UnitSystem.IMPERIAL) 5 / UnitFormatter.kgToPounds(1.0) else 2.5
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            CardHead(e.name, trailing = uiString(R.string.lift_set_number, r.setsOfExercise.size + 1))
            Text(r.last?.let { uiString(R.string.lift_last_time, setText(it.weightKg, it.reps, system)) } ?: uiString(R.string.lift_first_time), style = NoopType.subhead, color = Palette.textSecondary)
        }
        Dial(uiString(R.string.lift_weight), r.weightKg?.let { liftWeight(it, system) } ?: uiString(R.string.lift_body_weight), { log.change((r.weightKg ?: 0.0) - step, r.reps) }, { log.change((r.weightKg ?: 0.0) + step, r.reps) })
        Dial(uiString(R.string.lift_reps), r.reps.toString(), { log.change(r.weightKg, r.reps - 1) }, { log.change(r.weightKg, r.reps + 1) })
        AuraCta(uiString(R.string.lift_set_done), Modifier.fillMaxWidth(), Icons.Filled.Check) { log.setDone() }
        Text(uiString(R.string.lift_tap_hint), style = NoopType.footnote, color = Palette.textSecondary)
        if (r.setsOfExercise.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.setsOfExercise.forEach { s ->
                val undo = uiString(R.string.lift_undo_set)
                Row(
                    Modifier.clip(CircleShape).background(Palette.textPrimary.copy(alpha = 0.09f)).clickable(role = Role.Button, onClickLabel = undo) { log.undo(s) }.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(setText(s.weightKg, s.reps, system), style = NoopType.subhead, color = Palette.textPrimary, maxLines = 1)
                    Icon(Icons.Filled.Close, null, tint = Palette.textTertiary, modifier = Modifier.size(16.dp))
                }
            }
        }
        var rest by remember { mutableIntStateOf(log.restSec) }
        Text(uiString(R.string.lift_rest), style = NoopType.subhead, color = Palette.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 60, 90, 120, 180).forEach { s -> Pill(if (s == 0) uiString(R.string.touch_hour_off) else playClock(s * 1000L), s == rest, Modifier.weight(1f)) { rest = s; log.restSec = s } }
        }
    }
}

/** A number with a button on each side of it. */
@Composable
internal fun Dial(name: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RoundButton(Icons.Filled.Remove, uiString(R.string.lift_less, name), onLess)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            AutoSizeValue(value, style = AuraType.dot(40f), color = Palette.textPrimary)
            Text(name, style = NoopType.footnote, color = Palette.textSecondary)
        }
        RoundButton(Icons.Filled.Add, uiString(R.string.lift_more, name), onMore)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, name: String, onClick: () -> Unit) {
    Box(Modifier.size(56.dp).clip(CircleShape).background(Palette.textPrimary.copy(alpha = 0.10f)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, name, tint = Palette.textPrimary, modifier = Modifier.size(24.dp))
    }
}

/** The exercises of this session: tap one to go on with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExercisesCard(vm: AppViewModel, r: StrengthRun, onAdd: () -> Unit) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardHead(uiString(R.string.lift_exercises))
        if (r.exercises.isEmpty()) Text(uiString(R.string.lift_pick_first), style = NoopType.subhead, color = Palette.textSecondary)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            r.exercises.forEach { e -> Pill(e.name + r.sets.count { it.exercise == e.name }.let { if (it > 0) "  $it" else "" }, e.name == r.exercise?.name) { vm.strength.pick(e) } }
        }
        AuraCta(uiString(R.string.lift_add_exercise), Modifier.fillMaxWidth(), Icons.Filled.Add, onClick = onAdd)
    }
}

/** The user's own exercises first, then the starter list, by region. Anything else can be typed and given a muscle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExercisePicker(vm: AppViewModel, onPick: (Exercise) -> Unit, onDismiss: () -> Unit) = NoopBottomSheet(onDismiss) {
    val own by vm.strength.exercises.collectAsStateWithLifecycle(emptyList())
    val system = UnitPrefs.system(LocalContext.current)
    var text by rememberSaveable { mutableStateOf("") }
    val mine = own.map { Exercise(it.name, LiftMuscle.fromRaw(it.primaryMuscle), LiftMuscle.decodeList(it.secondaryMuscles)) }
    val starters = StarterExercise.entries.map { Exercise(uiString(it.nameRes), it.primary, it.secondary.toList(), it.startKg?.let { kg -> plateWeight(kg, system) }) }.filter { s -> mine.none { it.name == s.name } }
    val q = text.trim()
    fun List<Exercise>.found() = filter { it.name.contains(q, ignoreCase = true) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(uiString(R.string.lift_add_exercise), style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(vertical = 12.dp).semantics { heading() })
        DialogField(uiString(R.string.lift_search), text, { text = it })
        if (q.isNotEmpty() && (mine + starters).none { it.name.equals(q, ignoreCase = true) }) {
            Text(uiString(R.string.lift_own, q), style = NoopType.subhead, color = Palette.textSecondary, modifier = Modifier.padding(top = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LiftMuscle.entries.forEach { m -> Pill(uiString(muscleName(m)), false) { onPick(Exercise(q, m)) } }
            }
        }
        if (mine.found().isNotEmpty()) PickerGroup(uiString(R.string.lift_mine), mine.found(), onPick)
        LiftMuscle.Region.entries.forEach { region ->
            val list = starters.filter { it.primary?.region == region }.found()
            if (list.isNotEmpty()) PickerGroup(uiString(regionName(region)), list, onPick)
        }
    }
}

@Composable
private fun PickerGroup(title: String, list: List<Exercise>, onPick: (Exercise) -> Unit) {
    Text(title, style = NoopType.subhead, color = Palette.textSecondary, modifier = Modifier.padding(top = 14.dp).semantics { heading() })
    list.forEach { e ->
        Row(Modifier.fillMaxWidth().clip(Squircle(Metrics.innerRadius)).clickable(role = Role.Button) { onPick(e) }.padding(vertical = 12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(e.name, style = NoopType.body, color = Palette.textPrimary)
                val muscles = (listOfNotNull(e.primary) + e.secondary).map { uiString(muscleName(it)) }
                if (muscles.isNotEmpty()) Text(muscles.joinToString(", "), style = NoopType.footnote, color = Palette.textSecondary)
            }
        }
    }
}

/** How hard it was, from one to ten, and the end of the session. */
@Composable
private fun EndSheet(onDismiss: () -> Unit, onEnd: (Int?) -> Unit) = NoopBottomSheet(onDismiss) {
    var effort by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(uiString(R.string.lift_how_hard), style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        Text(uiString(R.string.lift_how_hard_note), style = NoopType.subhead, color = Palette.textSecondary)
        (1..10).chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { n -> Pill(n.toString(), n == effort, Modifier.weight(1f)) { effort = if (effort == n) null else n } } }
        }
        AuraCta(uiString(R.string.lift_save), Modifier.fillMaxWidth(), Icons.Filled.Check) { onEnd(effort) }
    }
}
