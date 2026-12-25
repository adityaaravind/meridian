package com.noop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.DaytimeStress
import com.noop.data.DailyMetric
import com.noop.widget.StressPoint
import java.time.LocalDate
import java.util.Locale
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.roundToInt

/** What the Stress hero shows for one day. [score] runs from 0 to 3; [usual] is the average of the month before it. */
internal data class StressDay(val day: String, val label: String, val score: Double, val usual: Double?, val hrv: Double?, val restingHr: Int?)

/** Every scored day, newest first. Today's entry uses [StressModel.score], the figure the rest of the app shows. */
internal fun stressDays(model: StressModel, days: List<DailyMetric>, today: LocalDate, label: (String) -> String): List<StressDay> {
    val byDay = days.associateBy { it.day }
    val trend = model.fullTrend.filter { it.day <= today.toString() }
    if (trend.isEmpty()) return listOf(StressDay(today.toString(), label(today.toString()), model.score, null, model.hrvToday, model.rhrToday))
    return trend.indices.reversed().map { i ->
        val before = trend.subList(max(0, i - 30), i)
        StressDay(
            trend[i].day, label(trend[i].day), if (i == trend.lastIndex) model.score else trend[i].value,
            if (before.isEmpty()) null else before.map { it.value }.average(), byDay[trend[i].day]?.avgHrv, byDay[trend[i].day]?.restingHr,
        )
    }
}

@Composable
internal fun stressWord(score: Double): String = uiString(
    when (StressBand.forScore(score)) {
        StressBand.Low -> R.string.stress_low
        StressBand.Medium -> R.string.stress_medium
        StressBand.High -> R.string.stress_high
    },
)

private fun oneDecimal(v: Double) = String.format(Locale.getDefault(), "%.1f", v)

/** The day's stress as one number, a pair of waves that grow taller and busier with it, and where it sits from 0 to 3. */
@Composable
internal fun StressHero(day: StressDay, index: Int, lastIndex: Int, onIndex: (Int) -> Unit) {
    val still = rememberPoseStill()
    val drift by rememberInfiniteTransition(label = "stress").animateFloat(
        0f, if (still) 0f else (2 * Math.PI).toFloat(), infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart), label = "drift",
    )
    DaySwipe(day, index, lastIndex, onIndex) { d ->
        val shown = animatedValue(d.score)
        val f = (shown / 3).toFloat().coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(Metrics.heroHeight).aura(Aura.Sage, radius = Metrics.cardRadius)
                .drawBehind {
                    crossingWaves(30 * density, size.width - 30 * density, 222 * density, (8 + 20 * f) * density, 1.5f + 2.5f * f, drift)
                    val x0 = 44 * density
                    tickRuler(x0, size.width - x0, 300 * density, 26 * density, f)
                }
                .semantics(mergeDescendants = true) {},
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.label, style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
                Text(oneDecimal(shown), style = AuraType.dot(92f), color = Color.White, maxLines = 1)
                Text(stressWord(d.score), style = NoopType.title2, color = Color.White)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 38.dp).padding(bottom = 26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HeroFact(uiString(R.string.stress_usual), d.usual?.let { oneDecimal(it) } ?: "--")
                HeroFact("HRV", d.hrv?.roundToInt()?.toString() ?: "--")
                HeroFact(uiString(R.string.stress_resting), d.restingHr?.toString() ?: "--")
            }
        }
    }
}

/** Rows a dot column has. Three rows for each of the low, medium and high bands. */
internal const val STRESS_ROWS = 9

/** How many of [STRESS_ROWS] light up for a level from 0 to 3. A measured level always lights at least one. */
internal fun stressRows(level: Double): Int = (level / 3 * STRESS_ROWS).roundToInt().coerceIn(1, STRESS_ROWS)

/** Hours awake a day needs before its hours can be compared with one another. Below it "tense" only means "not the other one". */
internal const val STRESS_HOURS_NEEDED = 4

/** The day field runs from six in the morning to ten at night, one column for each half hour. */
internal const val STRESS_SLOTS = 32

/** The column a moment falls in, by the clock, so a gap in the readings stays a gap. */
internal fun stressSlot(ts: Long, zone: ZoneId): Int =
    Instant.ofEpochSecond(ts).atZone(zone).toLocalTime().let { (it.toSecondOfDay() - 6 * 3600).floorDiv(1800) }

/** The tensest hour of a day: when it began, and how much faster the heart beat than in the day's calm hours. */
internal data class StressPeak(val ts: Long, val overCalm: Int)

/** Null until there are [STRESS_HOURS_NEEDED] hours. The calm end is the lower quarter of the hours, as in the score itself. */
internal fun stressPeak(day: DaytimeStress.Result): StressPeak? {
    val hours = day.scored.filter { it.meanHr != null }
    if (hours.size < STRESS_HOURS_NEEDED) return null
    val top = hours.maxBy { it.level ?: 0.0 }
    return StressPeak(top.startTs, (top.meanHr!! - DaytimeStress.quantile(hours.map { it.meanHr!! }.sorted(), 0.25)).roundToInt())
}

/**
 * The day as dots: one column per half hour, taller when stress was higher. The colour of a dot is its
 * height, so blue is low and orange is high everywhere. A ring on the floor marks time spent moving,
 * which is not scored. Drag across to read one moment.
 */
@Composable
internal fun StressField(points: List<StressPoint>, modifier: Modifier = Modifier, ink: Color = Color.White, picked: Int? = null, onPick: ((Int?) -> Unit)? = null) {
    val zone = remember { ZoneId.systemDefault() }
    val columns = remember(points) { points.associateBy { stressSlot(it.ts, zone) } }
    val now = remember(points) { points.lastOrNull()?.let { stressSlot(it.ts, zone) } ?: -1 }
    val spoken = points.mapNotNull { p -> p.level?.let { "${pointTimeLabel(p.ts)} ${stressWord(it)}" } }.joinToString(", ")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = spoken }
                .then(
                    if (onPick == null) Modifier else Modifier.pointerInput(points) {
                        fun at(x: Float) = (x / size.width * STRESS_SLOTS).toInt().coerceIn(0, now.coerceAtLeast(0))
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            onPick(at(down.position.x))
                            awaitHorizontalTouchSlopOrCancellation(down.id) { c, _ -> c.consume(); onPick(at(c.position.x)) }
                                ?.let { drag -> horizontalDrag(drag.id) { it.consume(); onPick(at(it.position.x)) } }
                            onPick(null)
                        }
                    },
                ),
        ) {
            val slot = size.width / STRESS_SLOTS
            val step = size.height / STRESS_ROWS
            val r = minOf(slot, step) * 0.42f
            for (i in 0 until STRESS_SLOTS) {
                val p = columns[i]
                val lit = p?.level?.let { stressRows(it) } ?: 0
                for (row in 0 until STRESS_ROWS) {
                    val c = Offset((i + 0.5f) * slot, size.height - (row + 0.5f) * step)
                    when {
                        row < lit -> drawCircle(if (i == picked) Aura.Lime else StressRamp.color((row + 0.5) * 3 / STRESS_ROWS), r, c)
                        row == 0 && p?.moving == true -> drawCircle(ink, r * 0.8f, c, alpha = 0.6f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density))
                        else -> drawCircle(ink, r * 0.34f, c, alpha = if (i == picked) 0.5f else if (i > now) 0.10f else 0.22f)
                    }
                }
            }
        }
        // Four times at their own columns: every quarter of the day begins one.
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            for (hour in intArrayOf(6, 10, 14, 18)) Text(clockHour(hour), style = NoopType.footnote, color = ink.copy(alpha = 0.65f), maxLines = 1, modifier = Modifier.weight(1f))
        }
    }
}

/** A full hour in the wearer's own clock style. */
@Composable
private fun clockHour(hour: Int): String = ClockPrefs.timeLabel(LocalContext.current, hour * 60)

/**
 * The hours awake, compared with one another. The headline is a time and a heart rate, not the 0 to 3 level: the
 * level is measured against the same day's calm hours, so its highest value is near the top on every day. Before
 * [STRESS_HOURS_NEEDED] hours there is nothing to compare, and the card shows what it will look like instead.
 * With a [preset] it is a card that opens the Stress page; without one it is on that page and can be dragged across.
 */
@Composable
internal fun StressDayCard(points: List<StressPoint>, scoredHours: Int, tensest: StressPeak?, preset: AuraPreset? = null, onOpen: (() -> Unit)? = null) {
    if (tensest == null) {
        val example = remember { Example.stress() }
        ExampleCard(
            uiString(R.string.hosted_card_stress_title),
            uiString(if (DaytimeStress.isWakingHourOfDay(LocalTime.now().hour)) R.string.stress_day_need else R.string.stress_day_morning, STRESS_HOURS_NEEDED),
            Modifier.then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier), steps = scoredHours.coerceAtMost(STRESS_HOURS_NEEDED) to STRESS_HOURS_NEEDED,
        ) { StressDayFace(example, StressPeak(example[10].ts, 18), preset, null) }
    } else {
        StressDayFace(points, tensest, preset, onOpen)
    }
}

@Composable
private fun StressDayFace(points: List<StressPoint>, tensest: StressPeak, preset: AuraPreset?, onOpen: (() -> Unit)?) {
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val zone = remember { ZoneId.systemDefault() }
    val at = picked?.let { slot -> points.firstOrNull { stressSlot(it.ts, zone) == slot } }
    val ink = inkOn(preset)
    AuraCard(preset, onOpen = onOpen) {
        CardHead(uiString(R.string.hosted_card_stress_title), preset, arrow = onOpen != null)
        Text(
            when {
                picked == null -> pointTimeLabel(tensest.ts)
                at?.level != null -> stressWord(at.level)
                at?.moving == true -> uiString(R.string.stress_moving)
                else -> "--"
            },
            style = AuraType.dot(44f), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            if (picked == null) uiString(if (tensest.overCalm > 0) R.string.stress_tensest else R.string.stress_tensest_flat, tensest.overCalm) else at?.let { uiString(R.string.stress_at_time, pointTimeLabel(it.ts)) }.orEmpty(),
            style = NoopType.subhead, color = ink.copy(alpha = 0.85f), minLines = 2,
        )
        StressField(points, Modifier.padding(top = 14.dp), ink, picked, if (onOpen == null) ({ picked = it }) else null)
        Text(uiString(R.string.stress_day_versus), style = NoopType.footnote, color = ink.copy(alpha = 0.7f), modifier = Modifier.padding(top = 12.dp))
    }
}
