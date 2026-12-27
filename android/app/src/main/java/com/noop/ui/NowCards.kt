package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.Baselines
import com.noop.data.DailyMetric
import com.noop.mind.Practice
import com.noop.touch.StrapTouch
import kotlin.math.ceil
import kotlin.math.roundToInt

// The cards of the Now page below the scores: the day's plan, the body and the strap.

/** One thing to do today. [part] is how much of it is done, or null when it only happens tonight. */
internal class PlanStep(val title: String, val note: String, val part: Double?, val onOpen: () -> Unit) {
    val done: Boolean get() = part != null && part >= 1.0
}

/** The steps to aim for: a little more than the wearer's own average, or 7,000 until a week is known. */
internal fun stepGoal(recent: List<Int>): Int =
    if (recent.size < 7) 7_000 else (ceil(recent.takeLast(14).average() / 500) * 500).roundToInt().coerceIn(3_000, 15_000)

/** Minutes of breathing or meditation that count as a pause for the day. */
internal const val CALM_MIN = 5

/** What today asks for, from what is known today. Every line works on the first day. */
@Composable
internal fun rememberPlanSteps(
    vm: AppViewModel, days: List<DailyMetric>, today: String, steps: Int?, waterMl: Double, waterGoalMl: Int, nights: Int?, bedtime: BedtimePlan?,
    onOpenMetric: (String) -> Unit, onOpenHydration: () -> Unit, onOpenPractice: (Practice) -> Unit, onOpenJournal: () -> Unit, onOpenProfile: () -> Unit,
    onOpenBackup: () -> Unit,
): List<PlanStep> {
    val context = LocalContext.current
    val calm = Practice.entries.map { rememberPractice(vm, it).minutes }.sum()
    var written by remember { mutableStateOf(false) }
    LaunchedEffect(days) { written = runCatching { vm.repo.journal(JOURNAL_DEVICE_ID, journalDayKey(0), journalDayKey(0)).isNotEmpty() }.getOrDefault(false) }
    val goal = remember(days, today) { stepGoal(days.filter { it.day < today }.mapNotNull { it.steps }) }
    val units = UnitPrefs.system(context)
    val bodyKnown = remember(days) { ProfileStore.from(context.applicationContext).bodyKnown }
    // Two nights are worth keeping, and this phone holds the only copy.
    val copied = remember(days) { BackupSyncPrefs.treeUri(context) != null || days.count { it.totalSleepMin != null } < 2 }
    return buildList {
        if (!bodyKnown) add(PlanStep(uiString(R.string.plan_body), uiString(R.string.plan_body_note), 0.0, onOpenProfile))
        if (!copied) add(PlanStep(uiString(R.string.plan_backup), uiString(R.string.plan_backup_note), 0.0, onOpenBackup))
        add(PlanStep(uiString(R.string.plan_steps, "%,d".format(goal)), uiString(R.string.plan_so_far, "%,d".format(steps ?: 0)), (steps ?: 0) / goal.toDouble()) { onOpenMetric("steps_est") })
        if (waterGoalMl > 0) add(PlanStep(uiString(R.string.plan_water, waterDay(waterGoalMl.toDouble(), units)), uiString(R.string.plan_so_far, waterDay(waterMl, units)), waterMl / waterGoalMl, onOpenHydration))
        add(PlanStep(uiString(R.string.plan_calm, CALM_MIN), uiString(R.string.plan_so_far, uiString(R.string.mind_minutes, minutesShown(calm))), calm / CALM_MIN) { onOpenPractice(Practice.Breathe) })
        add(PlanStep(uiString(R.string.plan_journal), uiString(if (written) R.string.plan_journal_done else R.string.plan_journal_note), if (written) 1.0 else 0.0, onOpenJournal))
        if (nights != null) add(PlanStep(uiString(R.string.plan_wear), uiString(R.string.plan_wear_note, nights, Baselines.minNightsSeed), null) { onOpenMetric(HERO_REST_METRIC_KEY) })
        if (bedtime != null) add(PlanStep(uiString(R.string.plan_bed, ClockPrefs.timeLabel(context, minuteOfDay(bedtime.bedSec))), uiString(R.string.plan_bed_note), null) { onOpenMetric(HERO_REST_METRIC_KEY) })
    }
}

private fun minuteOfDay(ts: Long): Int = java.time.Instant.ofEpochSecond(ts).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }

/**
 * Today's plan: how hard to go, from Charge, how much of it is done, and the [steps] of the day. While there is
 * no Charge to plan from, the effort so far still shows, and [waiting] says what the aim needs.
 */
@Composable
internal fun PlanCard(charge: Double?, effort: Double?, waiting: String, nights: Int?, steps: List<PlanStep> = emptyList(), onOpen: () -> Unit) {
    val scale = UnitPrefs.effortScale(LocalContext.current)
    val level = PlanLevel.of(charge)
    val target = optimalFractionRange(charge)
    val f = animatedValue((effort ?: 0.0) / 100.0).toFloat()
    val white = Color.White
    val top = if (scale == EffortScale.WHOOP) 21.0 else 100.0
    val now = (effort ?: 0.0) / 100.0 * top
    AuraCard(Aura.Effort, onOpen = onOpen, openLabel = uiString(R.string.today_action_full_readiness)) {
        val counted = steps.filter { it.part != null }
        CardHead(
            uiString(if (steps.isEmpty()) R.string.plan_effort_title else R.string.plan_title), Aura.Effort,
            trailing = if (counted.isEmpty()) null else uiString(R.string.plan_count, counted.count { it.done }, counted.size),
        )
        AutoSizeValue(if (level != null) uiString(level.wordRes).replaceFirstChar { it.uppercase() } else uiString(R.string.plan_effort_now, now.roundToInt()), style = AuraType.dot(44f), color = white, modifier = Modifier.padding(top = 4.dp))
        val note = if (level == null || target == null) waiting else planNote(now, target.start * top, target.endInclusive * top).let { (text, n) -> if (n != null) uiString(text, n) else uiString(text) }
        Text(note, style = NoopType.subhead, color = white.copy(alpha = 0.85f))
        Box(
            Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp).drawBehind {
                tickRuler(2 * density, size.width - 2 * density, size.height - 13 * density, 34 * density, f, goal = target)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (level == null) uiString(R.string.plan_no_aim) else uiString(R.string.plan_done, now.roundToInt()), style = NoopType.footnote, color = white.copy(alpha = 0.8f))
            if (target != null) Text(uiString(R.string.plan_aim, (target.start * top).roundToInt(), (target.endInclusive * top).roundToInt()), style = NoopType.footnote, color = white.copy(alpha = 0.8f))
            else if (nights != null) StepDots(nights, Baselines.minNightsSeed)
        }
        if ((effort ?: 0.0) < 1.0) Text(uiString(R.string.plan_effort_zero), style = NoopType.footnote, color = white.copy(alpha = 0.7f), modifier = Modifier.padding(top = 10.dp))
        if (steps.isNotEmpty()) Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { steps.forEach { PlanRow(it) } }
    }
}

@Composable
private fun PlanRow(step: PlanStep) {
    val white = Color.White
    val state = uiString(if (step.done) R.string.plan_state_done else R.string.plan_state_open)
    Row(
        Modifier.fillMaxWidth().clip(Squircle(Metrics.innerRadius)).background(Color.Black.copy(alpha = 0.24f)).clickable(role = Role.Button, onClick = step.onOpen)
            .semantics(mergeDescendants = true) { if (step.part != null) stateDescription = state }.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (step.part == null) Icon(Icons.Outlined.Bedtime, null, tint = white, modifier = Modifier.size(24.dp))
            else {
                Canvas(Modifier.size(28.dp)) {
                    val w = 3 * density
                    if (step.done) drawCircle(Aura.Lime) else {
                        drawCircle(white, size.minDimension / 2 - w / 2, alpha = 0.3f, style = Stroke(w))
                        if (step.part > 0) drawArc(Aura.Lime, -90f, (360 * step.part).toFloat(), false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                }
                if (step.done) Icon(Icons.Filled.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(step.title, style = NoopType.body, color = white)
            Text(step.note, style = NoopType.footnote, color = white.copy(alpha = 0.75f))
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = white.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
    }
}

/** The body in one card: the heart as it beats now and six readings of the last night. */
@Composable
internal fun BodyCard(vm: AppViewModel, value: (DashboardCard) -> String, onOpen: () -> Unit) {
    val live by vm.live.collectAsStateWithLifecycle()
    val white = Color.White
    val cells = listOf(DashboardCard.HRV, DashboardCard.RESTING_HR, DashboardCard.RESPIRATORY, DashboardCard.BLOOD_OXYGEN, DashboardCard.SKIN_TEMP, DashboardCard.CALORIES).map { it to value(it) }
    AuraCard(Room.Body.preset, onOpen = onOpen) {
        CardHead(uiString(R.string.room_body), Room.Body.preset, arrow = true)
        val bpm = live.heartRate?.takeIf { live.connected && live.worn }
        Row(Modifier.padding(top = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (bpm != null) Text(bpm.toString(), style = AuraType.dot(64f), color = white, maxLines = 1)
            Text(
                uiString(if (bpm != null) R.string.body_beating else R.string.body_not_worn), style = NoopType.subhead, color = white.copy(alpha = 0.85f),
                modifier = Modifier.weight(1f).padding(bottom = if (bpm != null) 12.dp else 0.dp),
            )
        }
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cells.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (card, shown) ->
                        val none = shown == NO_DATA
                        val unit = shown.takeLastWhile { !it.isDigit() }.trim()
                        Column(
                            Modifier.weight(1f).clip(Squircle(Metrics.innerRadius)).background(Color.Black.copy(alpha = 0.24f)).heightIn(min = 88.dp).padding(horizontal = 12.dp, vertical = 12.dp).semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            AutoSizeValue(uiString(card.titleRes), style = NoopType.footnote, color = white.copy(alpha = 0.78f), minScale = 0.5f)
                            AutoSizeValue(if (none) "--" else shown.removeSuffix(unit).trim(), style = AuraType.dot(26f), color = white.copy(alpha = if (none) 0.5f else 1f))
                            Text(if (none) "" else unit, style = NoopType.footnote, color = white.copy(alpha = 0.7f), maxLines = 1)
                        }
                    }
                }
            }
        }
        if (cells.take(3).all { it.second == NO_DATA }) Text(uiString(R.string.body_first_night), style = NoopType.footnote, color = white.copy(alpha = 0.78f), modifier = Modifier.padding(top = 12.dp))
    }
}

/** The strap in one card: what one to four double taps ask, as set on the Touch page. */
@Composable
internal fun TouchCard(onOpen: () -> Unit) {
    val slots by StrapTouch.slots.collectAsStateWithLifecycle()
    val white = Color.White
    AuraCard(Room.Touch.preset, onOpen = onOpen) {
        CardHead(uiString(R.string.touch_ask), Room.Touch.preset, arrow = true)
        Text(uiString(R.string.touch_card_note), style = NoopType.subhead, color = white.copy(alpha = 0.85f), modifier = Modifier.padding(top = 4.dp))
        Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            slots.forEachIndexed { i, action ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Canvas(Modifier.size(44.dp, 24.dp)) { tapDots(i + 1, white) }
                    Text(uiString(action.nameRes), style = NoopType.body, color = white, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
