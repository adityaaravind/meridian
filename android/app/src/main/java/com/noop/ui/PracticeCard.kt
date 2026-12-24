package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.BreathProtocolCatalog
import com.noop.mind.MindLibrary
import com.noop.mind.MindShelf
import com.noop.mind.MindToday
import com.noop.mind.Practice
import com.noop.mind.PracticeReminder
import com.noop.mind.PracticeStore
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Today's practice against the goal, and the days in a row. */
class PracticeDay(val minutes: Double, val goal: Int, val streak: Int, val week: List<Pair<String, Double>>) {
    val fraction: Double get() = if (goal > 0) (minutes / goal).coerceIn(0.0, 1.0) else 0.0
}

/** Reads one practice and follows every change to it. */
@Composable
fun rememberPractice(vm: AppViewModel, p: Practice, day: String = PracticeStore.today()): PracticeDay {
    val context = LocalContext.current
    val changes by PracticeStore.mutationSeq.collectAsStateWithLifecycle()
    var state by remember { mutableStateOf(PracticeDay(0.0, PracticeStore.goal(context, p), 0, emptyList())) }
    LaunchedEffect(changes, day) {
        val all = runCatching { PracticeStore.minutesByDay(vm.repo, p) }.getOrDefault(emptyMap())
        val today = LocalDate.parse(day)
        state = PracticeDay(
            all[day] ?: 0.0, PracticeStore.goal(context, p), PracticeStore.streak(all, today),
            (6 downTo 0).map { today.minusDays(it.toLong()).toString().let { d -> d to (all[d] ?: 0.0) } },
        )
    }
    return state
}

/** Whole minutes, but never 0 once something was practised. */
internal fun minutesShown(minutes: Double): Int = if (minutes > 0 && minutes < 1) 1 else minutes.roundToInt()

/** The daily practice: how much of the goal is done, the row of days, the week, and the goal and reminder behind a fold. */
@Composable
fun PracticeCard(vm: AppViewModel, p: Practice) {
    val context = LocalContext.current
    val day = rememberPractice(vm, p)
    var reminder by remember { mutableIntStateOf(PracticeReminder.at(context, p) ?: -1) }
    val ink = Palette.textPrimary
    val spoken = uiString(R.string.mind_minutes, minutesShown(day.minutes))
    NoopCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                DialReading(
                    minutesShown(day.minutes).toDouble(), day.fraction, { it.roundToInt().toString() }, diameter = 112.dp, scale = 0.32f,
                    modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiString(R.string.practice_of_goal, day.goal), style = NoopType.title2, color = ink)
                    if (day.streak > 0) Text(uiString(R.string.practice_streak, day.streak), style = NoopType.subhead, color = LocalGroup.current.tint)
                }
            }
            if (day.week.any { it.second > 0 }) WeekDots(day)
            Fold(uiString(R.string.practice_settings)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(uiString(R.string.practice_goal), style = NoopType.footnote, color = Palette.textSecondary)
                    BeadChoice(PracticeStore.GOALS, day.goal, { it.toString() }, { PracticeStore.setGoal(context, p, it) }, Modifier.fillMaxWidth())
                    SwitchRow(uiString(R.string.mind_reminder), uiString(R.string.mind_reminder_note), reminder >= 0) { on ->
                        reminder = if (on) DEFAULT_REMINDER else -1
                        PracticeReminder.set(context, p, reminder.takeIf { it >= 0 })
                    }
                    if (reminder >= 0) TimeChip(reminder, uiString(R.string.mind_reminder)) {
                        reminder = it
                        PracticeReminder.set(context, p, it)
                    }
                }
            }
        }
    }
}

private const val DEFAULT_REMINDER = 20 * 60

/** Seven days as columns of dots. A full column is the goal; the lit row on top marks a day that reached it. */
@Composable
private fun WeekDots(day: PracticeDay) {
    val ink = Palette.textPrimary
    val tint = LocalGroup.current.tint
    val rows = 5
    Row(Modifier.fillMaxWidth()) {
        day.week.forEach { (key, minutes) ->
            val spoken = uiString(R.string.mind_minutes, minutesShown(minutes))
            val lit = if (minutes <= 0) 0 else ceil(minutes / day.goal * rows).toInt().coerceIn(1, rows)
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = spoken },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Canvas(Modifier.fillMaxWidth().height(58.dp)) {
                    for (i in 0 until rows) {
                        val on = i < lit
                        drawCircle(
                            if (on && i == rows - 1) Aura.Lime else if (on) tint else ink, (if (on) 4f else 1.6f) * density,
                            Offset(center.x, size.height - (6 + i * 11.5f) * density), alpha = if (on) 1f else 0.35f,
                        )
                    }
                }
                Text(weekdayInitial(key), style = NoopType.footnote, color = Palette.textTertiary, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A daily practice as a card on the Now page: its minutes against the goal, or what to do today while there are none. */
@Composable
internal fun practiceScoreCard(vm: AppViewModel, p: Practice, dayKey: String, onOpen: () -> Unit): ScoreCardModel {
    val context = LocalContext.current
    val day = rememberPractice(vm, p, dayKey)
    val breathe = p == Practice.Breathe
    val name = uiString(if (breathe) R.string.nav_breathe else R.string.nav_meditate)
    val (next, minutes) = if (breathe) {
        BreathGoal.suggested(context).let { id -> localizedBreathTitle(id) to (BreathProtocolCatalog.protocolById(id)?.recommendedDurationMs ?: 0) / 60_000 }
    } else {
        MindToday.pick(MindLibrary.get(context), MindShelf(context).done, LocalDate.now(), LocalTime.now().hour).let { it.title to it.usual }
    }
    return ScoreCardModel(
        title = name, preset = if (breathe) Aura.Sage else Aura.Dawn, art = if (breathe) ScoreArt.Breath else ScoreArt.Bloom,
        value = day.minutes.takeIf { it > 0 }?.let { minutesShown(it).toDouble() }, fraction = day.fraction, format = { it.roundToInt().toString() },
        emptyTitle = next, emptyDetail = uiString(R.string.mind_minutes, minutes),
        status = uiString(R.string.practice_of_goal, day.goal), note = if (day.streak > 1) uiString(R.string.practice_streak, day.streak) else null,
        openLabel = uiString(R.string.practice_open, name), onOpen = onOpen,
    )
}
