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
import androidx.compose.ui.graphics.drawscope.DrawScope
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
            Modifier.fillMaxWidth().height(404.dp).aura(Aura.Sage, radius = 96.dp)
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

/** Slots across the day field. A short day keeps room on the right for the hours still to come. */
internal fun stressSlots(points: Int): Int = max(points, 24)

/**
 * The day as dots: one column per half hour, taller when stress was higher. The colour of a dot is its
 * height, so blue is low and orange is high everywhere. A ring on the floor marks time spent moving,
 * which is not scored. Drag across to read one moment.
 */
@Composable
internal fun StressField(points: List<StressPoint>, modifier: Modifier = Modifier, picked: Int? = null, onPick: ((Int?) -> Unit)? = null) {
    val slots = stressSlots(points.size)
    val spoken = points.mapNotNull { p -> p.level?.let { "${pointTimeLabel(p.ts)} ${oneDecimal(it)}" } }.joinToString(", ")
    Canvas(
        modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = spoken }
            .then(
                if (onPick == null) Modifier else Modifier.pointerInput(points) {
                    fun at(x: Float) = (x / size.width * slots).toInt().coerceIn(0, points.lastIndex.coerceAtLeast(0))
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
        val slot = size.width / slots
        val step = size.height / STRESS_ROWS
        val r = minOf(slot, step) * 0.40f
        for (i in 0 until slots) {
            val p = points.getOrNull(i)
            val lit = p?.level?.let { stressRows(it) } ?: 0
            for (row in 0 until STRESS_ROWS) {
                val c = Offset((i + 0.5f) * slot, size.height - (row + 0.5f) * step)
                when {
                    row < lit -> drawCircle(if (i == picked) Aura.Lime else StressRamp.color((row + 0.5) * 3 / STRESS_ROWS), r, c)
                    row == 0 && p?.moving == true -> drawCircle(Color.White, r * 0.8f, c, alpha = 0.6f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density))
                    else -> drawCircle(Color.White, r * 0.34f, c, alpha = if (i == picked) 0.5f else if (p == null) 0.08f else 0.18f)
                }
            }
        }
    }
}

/** The day field with its title and one read-out: the highest moment, or the one under your finger. */
@Composable
internal fun StressDayCard(day: DaytimeStress.Result) {
    val points = remember(day) { day.timeline.map { StressPoint(it.startTs, it.level, it.maskedForActivity) } }
    var picked by remember(day) { mutableStateOf<Int?>(null) }
    val shown = picked?.let { points.getOrNull(it) } ?: points.filter { it.level != null }.maxByOrNull { it.level!! }
    Column(
        Modifier.fillMaxWidth().aura(Aura.Forest, radius = 52.dp).padding(horizontal = 26.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(uiString(if (picked == null) R.string.stress_peak else R.string.stress_at), style = AuraType.cardTitle, color = Color.White.copy(alpha = 0.8f))
                Text(shown?.level?.let { oneDecimal(it) } ?: if (shown?.moving == true) uiString(R.string.stress_moving) else "--", style = AuraType.dot(44f), color = Color.White, maxLines = 1)
            }
            if (shown != null) Text(pointTimeLabel(shown.ts), style = NoopType.title2, color = Color.White, modifier = Modifier.padding(bottom = 6.dp))
        }
        StressField(points, picked = picked, onPick = { picked = it })
        if (points.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(pointTimeLabel(points.first().ts), style = NoopType.footnote, color = Color.White.copy(alpha = 0.6f))
            Text(pointTimeLabel(points.last().ts), style = NoopType.footnote, color = Color.White.copy(alpha = 0.6f))
        }
    }
}

/** Hours spent low, medium and high today: a number each, with one dot per hour. */
@Composable
internal fun StressSplitCard(day: DaytimeStress.Result) {
    val counts = remember(day) { StressBand.entries.map { band -> day.scored.count { StressBand.forScore(it.level ?: 0.0) == band } } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        StressBand.entries.forEachIndexed { i, band ->
            val color = StressRamp.color(i + 0.5)
            Column(
                Modifier.weight(1f).height(164.dp).aura(Aura.Slate, radius = 40.dp).padding(horizontal = 18.dp, vertical = 18.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(stressWord(i + 0.5), style = AuraType.cardTitle, color = Color.White, maxLines = 1)
                Text(uiString(R.string.l10n_stress_screen_hours_h_7610ac7c, counts[i]), style = AuraType.dot(40f), color = Color.White, maxLines = 1)
                Canvas(Modifier.fillMaxWidth().weight(1f)) { hourDots(counts[i], color) }
            }
        }
    }
}

private fun DrawScope.hourDots(hours: Int, color: Color) {
    val n = 6
    val slot = size.width / n
    for (i in 0 until 18) {
        val on = i < hours
        drawCircle(if (on) color else Color.White, slot * if (on) 0.34f else 0.12f, Offset((i % n + 0.5f) * slot, size.height - (i / n + 0.5f) * slot), alpha = if (on) 1f else 0.25f)
    }
}
