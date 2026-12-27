package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.data.DailyMetric
import com.noop.mind.Practice
import com.noop.mind.PracticeStore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// The week in three habits. Five good days of seven are the goal, so one bad day never spoils a week.

/** Days of a week that make it a good one. */
internal const val GOOD_DAYS = 5

/** The sleep that counts, in minutes. Seven hours is the least that sleep societies advise for adults. */
private const val GOOD_NIGHT_MIN = 420.0

/** One habit over a week. [days] is Monday to Sunday: reached, not reached, or null when nothing was measured or the day is to come. */
internal class WeekGoal(val days: List<Boolean?>, val lastWeek: Int?) {
    val reached: Int get() = days.count { it == true }
}

/** The week of [today] against [goal], from one value a day. [lastWeek] stays null when last week has no reading at all. */
internal fun weekGoal(today: LocalDate, goal: Double, value: (String) -> Double?): WeekGoal {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun week(from: LocalDate) = (0L..6L).map { i -> from.plusDays(i).takeIf { it <= today }?.let { value(it.toString()) }?.let { it >= goal } }
    val before = week(monday.minusWeeks(1))
    return WeekGoal(week(monday), if (before.all { it == null }) null else before.count { it == true })
}

/** This week's sleep, steps and calm, and the streak of nights. Absent until a first night is measured. */
@Composable
internal fun WeekGoalsCard(vm: AppViewModel, days: List<DailyMetric>, today: String, stepsToday: Int?, onOpenMetric: (String) -> Unit, onOpenPractice: (Practice) -> Unit) {
    if (days.none { it.totalSleepMin != null }) return
    val streak by vm.streaks.collectAsStateWithLifecycle()
    val changes by PracticeStore.mutationSeq.collectAsStateWithLifecycle()
    var calm by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(changes) {
        calm = runCatching { Practice.entries.map { PracticeStore.minutesByDay(vm.repo, it) }.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() } }.getOrDefault(emptyMap())
    }
    val byDay = remember(days) { days.associateBy { it.day } }
    val now = LocalDate.parse(today)
    // The plan above asks for the same steps, so both cards count today alike.
    val steps = remember(days, today) { stepGoal(days.filter { it.day < today }.mapNotNull { it.steps }) }
    AuraCard(Aura.Indigo) {
        CardHead(uiString(R.string.goals_title), Aura.Indigo, trailing = if (streak.current > 0) uiString(R.string.goals_streak, streak.current) else null)
        Text(uiString(R.string.goals_note, GOOD_DAYS), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        GoalRow(uiString(R.string.goals_sleep, (GOOD_NIGHT_MIN / 60).toInt()), weekGoal(now, GOOD_NIGHT_MIN) { byDay[it]?.totalSleepMin }) { onOpenMetric(HERO_REST_METRIC_KEY) }
        GoalRow(uiString(R.string.plan_steps, "%,d".format(steps)), weekGoal(now, steps.toDouble()) { (if (it == today) stepsToday else byDay[it]?.steps)?.toDouble() }) { onOpenMetric("steps_est") }
        // A day without practice is a day that was not reached. A day before the first one is unknown.
        val first = calm.keys.minOrNull()
        GoalRow(uiString(R.string.goals_calm, CALM_MIN), weekGoal(now, CALM_MIN.toDouble()) { calm[it] ?: if (first != null && it > first) 0.0 else null }) { onOpenPractice(Practice.Breathe) }
    }
}

@Composable
private fun GoalRow(title: String, goal: WeekGoal, onOpen: () -> Unit) {
    val white = Color.White
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = NoopType.body, color = white)
            val last = goal.lastWeek?.let { " · " + uiString(R.string.goals_last_week, it) }.orEmpty()
            Text(uiString(R.string.plan_count, goal.reached, GOOD_DAYS) + last, style = NoopType.footnote, color = white.copy(alpha = 0.75f))
        }
        Canvas(Modifier.width(98.dp).height(16.dp)) {
            goal.days.forEachIndexed { i, hit ->
                val at = Offset((i * 14 + 7) * density, center.y)
                when (hit) {
                    true -> drawCircle(Aura.Lime, 5 * density, at)
                    false -> drawCircle(white, 4 * density, at, alpha = 0.55f, style = Stroke(1.5f * density))
                    null -> drawCircle(white, 1.8f * density, at, alpha = 0.45f)
                }
            }
        }
    }
}
