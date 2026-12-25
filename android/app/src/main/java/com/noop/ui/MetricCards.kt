package com.noop.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noop.R
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/** Readings that make up "your usual": the last month, counted back from the reading itself. */
private const val USUAL_WINDOW = 30
private const val USUAL_MIN = 7

/**
 * The middle half of the month before a reading, as the range the person usually sits in. Null until
 * there is a week of readings, because a range made from a few nights says nothing.
 */
internal fun usualRange(before: List<Double>): ClosedFloatingPointRange<Double>? {
    val sorted = before.takeLast(USUAL_WINDOW).sorted()
    if (sorted.size < USUAL_MIN) return null
    return sorted[sorted.size / 4]..sorted[sorted.size * 3 / 4]
}

/** One reading as the hero card shows it. [low] and [high] are the ends of the month's scale. */
internal data class MetricDay(
    val day: String, val label: String, val value: Double, val usual: ClosedFloatingPointRange<Double>?,
    val low: Double, val high: Double, val change: Double?, val average: Double,
)

/** Builds what the hero shows for each of [readings], newest first. */
internal fun metricDays(readings: List<VitalReading>, today: LocalDate, label: (String, LocalDate) -> String): List<MetricDay> {
    val values = readings.map { it.value }
    return readings.indices.reversed().map { i ->
        val month = values.subList((i + 1 - USUAL_WINDOW).coerceAtLeast(0), i + 1)
        val week = values.subList((i - 6).coerceAtLeast(0), i + 1)
        MetricDay(
            readings[i].day, label(readings[i].day, today), values[i], usualRange(values.subList(0, i)),
            month.min(), month.max(), if (i > 0) values[i] - values[i - 1] else null, week.average(),
        )
    }
}

/** The word under the number: the score's own word, or where the reading sits against the usual range. */
@Composable
private fun metricWord(key: String, d: MetricDay): String = when (key) {
    HERO_CHARGE_METRIC_KEY -> synthesisWord(d.value)
    HERO_REST_METRIC_KEY -> sleepScoreWord(d.value)
    HERO_EFFORT_METRIC_KEY -> strainBandWord(d.value / 100).lowercase().replaceFirstChar { it.uppercase() }
    else -> when {
        d.usual == null -> uiString(R.string.metric_learning)
        d.value > d.usual.endInclusive -> uiString(R.string.metric_above)
        d.value < d.usual.start -> uiString(R.string.metric_below)
        else -> uiString(R.string.metric_usual)
    }
}

/**
 * The reading as one card: the number, its word, and a gauge that says where it sits. Charge and Effort
 * keep the gauge of their Home card; every other reading gets a ruler of the month with the usual range lit.
 */
@Composable
internal fun MetricHero(model: VitalDetailModel, days: List<MetricDay>, index: Int, onIndex: (Int) -> Unit) {
    val beats = model.key == "hrv" || model.key == "rhr"
    val still = rememberPoseStill()
    val drift = if (beats && !still) rememberInfiniteTransition(label = "beat").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    ) else null
    DaySwipe(days[index], index, days.lastIndex, onIndex) { d ->
        val shown = animatedValue(d.value)
        val text = model.format(shown)
        val place = if (d.high > d.low) ((shown - d.low) / (d.high - d.low)).toFloat().coerceIn(0f, 1f) else 0.5f
        val usual = d.usual?.takeIf { d.high > d.low }?.let {
            ((it.start - d.low) / (d.high - d.low)).toFloat()..((it.endInclusive - d.low) / (d.high - d.low)).toFloat()
        }
        Box(
            Modifier.fillMaxWidth().height(Metrics.heroHeight).aura(LocalGroup.current.hero, radius = Metrics.cardRadius)
                .drawBehind {
                    val x0 = 42 * density
                    val x1 = size.width - x0
                    val foot = 274 * density
                    when (model.key) {
                        HERO_CHARGE_METRIC_KEY -> chargeLevels((shown / 100).toFloat(), x0, x1, foot, 62 * density)
                        HERO_EFFORT_METRIC_KEY -> effortField((shown / 100).toFloat(), null, x0, x1, foot)
                        else -> {
                            if (beats) crossingWaves(x0, x1, 214 * density, 11 * density, 2.5f, drift?.value ?: 0f)
                            tickRuler(x0, x1, foot, 32 * density, place, usual)
                        }
                    }
                }
                .semantics(mergeDescendants = true) {},
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(d.label, style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(text, style = AuraType.dot(if (text.length > 4) 64f else 88f), color = Color.White, maxLines = 1, softWrap = false)
                    if (model.unit.isNotEmpty() && model.unit != "%") {
                        Text(model.unit, style = NoopType.title2, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(start = 6.dp, bottom = 16.dp))
                    }
                }
                Text(metricWord(model.key, d), style = NoopType.title2, color = Color.White)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 36.dp).padding(bottom = 26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HeroFact(uiString(R.string.stress_usual), d.usual?.let { "${model.format(it.start)}-${model.format(it.endInclusive)}" } ?: "--")
                HeroFact(uiString(R.string.metric_week), model.format(d.average))
                HeroFact(uiString(R.string.metric_change), d.change?.let { (if (it >= 0) "+" else "-") + model.format(abs(it)) } ?: "--")
            }
        }
    }
}

/** Small cards side by side, each a label, a number and one short note. */
@Composable
internal fun NumberRow(items: List<Triple<String, String, String?>>) {
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        items.forEach { (label, value, note) ->
            NoopCard(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {}, padding = 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = NoopType.footnote, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    AutoSizeValue(value, style = AuraType.dot(28f), color = Palette.textPrimary)
                    if (note != null) Text(note, style = NoopType.footnote, color = Palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * How far something pushed a score, as dots from a centre line: to the right when it helped, to the left
 * when it held it back. [reach] is the number of points at a full side.
 */
internal fun DrawScope.pushDots(points: Int, reach: Int = 24, color: Color) {
    val side = 13
    val step = size.width / (side * 2)
    val lit = if (points == 0) 0 else (abs(points) * side / reach.toFloat()).roundToInt().coerceIn(1, side)
    for (i in 0 until side) for (way in intArrayOf(-1, 1)) {
        val on = i < lit && (points > 0) == (way > 0)
        drawCircle(if (on) color else Color.White, (if (on) 2.6f else 1.1f) * density, Offset(center.x + way * (i + 0.7f) * step, center.y), alpha = if (on) 1f else 0.35f)
    }
    drawLine(Color.White, Offset(center.x, center.y - 7 * density), Offset(center.x, center.y + 7 * density), 1.6f * density, alpha = 0.8f)
}

/** A card that shows one line until it is tapped, for detail most visits do not need. */
@Composable
internal fun FoldCard(title: String, trailing: String? = null, startOpen: Boolean = false, icon: ImageVector? = null, onToggle: ((Boolean) -> Unit)? = null, content: @Composable () -> Unit) {
    NoopCard(padding = 0.dp) { Fold(title, trailing, startOpen, inset = 22.dp, icon = icon, onToggle = onToggle, content = content) }
}

/** The folding row by itself, for use inside a card that already exists. */
@Composable
internal fun Fold(title: String, trailing: String? = null, startOpen: Boolean = false, inset: Dp = 0.dp, icon: ImageVector? = null,
    onToggle: ((Boolean) -> Unit)? = null, content: @Composable () -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
    val state = uiString(if (open) R.string.fold_open else R.string.fold_closed)
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (inset > 0.dp) 60.dp else 48.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { open = !open; onToggle?.invoke(open) }
                .padding(horizontal = inset, vertical = if (inset > 0.dp) 12.dp else 4.dp).semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) Icon(icon, null, tint = Palette.textPrimary, modifier = Modifier.padding(end = 4.dp).size(20.dp))
            Text(title, style = NoopType.headline, color = Palette.textPrimary, modifier = Modifier.weight(1f))
            if (trailing != null) Text(trailing, style = NoopType.subhead, color = Palette.textSecondary)
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.textSecondary, modifier = Modifier.size(20.dp).rotate(turn))
        }
        AnimatedVisibility(open) { Box(Modifier.padding(horizontal = inset).padding(bottom = if (inset > 0.dp) 20.dp else 0.dp)) { content() } }
    }
}

/** A setting in one row: its name on the left, its control on the right. */
@Composable
internal fun ControlRow(label: String, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(label, style = NoopType.headline, color = Palette.textPrimary, modifier = Modifier.weight(1f))
        control()
    }
}

/** A square-ish button card: an icon on top, what it does underneath. */
@Composable
internal fun ActionTile(label: String, icon: ImageVector, preset: AuraPreset, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.height(116.dp).liquidPress(press).graphicsLayer { alpha = if (enabled) 1f else 0.5f }.aura(preset, radius = Metrics.cardRadius)
            .clickable(press, indication = null, enabled = enabled, role = Role.Button, onClick = onClick).padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
        // One long word shrinks to fit; it must not break in the middle.
        if (label.trim().contains(' ') || label.contains('-')) Text(label, style = NoopType.headline, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        else AutoSizeValue(label, style = NoopType.headline, color = Color.White)
    }
}

/** A setting that is on or off: its name, one short line, and the switch. */
@Composable
internal fun SwitchRow(label: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = NoopType.headline, color = Palette.textPrimary)
            Text(note, style = NoopType.footnote, color = Palette.textSecondary)
        }
        BeadSwitch(on, label, onChange)
    }
}
