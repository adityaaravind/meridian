package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** What one bar stands for. [note] says so under the chart. */
internal enum class Period(@StringRes val note: Int) { Day(R.string.chart_each_day), Week(R.string.chart_each_week), Month(R.string.chart_each_month), Year(R.string.chart_each_year) }

/** One bar from [from] to [to]: the average of its readings, or null when there are none. */
internal data class PeriodBar(val from: LocalDate, val to: LocalDate, val value: Double?)

/** Few enough bars to read each one: days up to two weeks, then weeks, then months, then years. The last bar ends with the newest reading. */
internal fun periodBars(days: List<String>, values: List<Double>): Pair<Period, List<PeriodBar>> {
    val points = days.zip(values).mapNotNull { (d, v) -> runCatching { LocalDate.parse(d) }.getOrNull()?.takeIf { v.isFinite() }?.to(v) }
    if (points.isEmpty()) return Period.Day to emptyList()
    val (period, spans) = periodSpans(points.minOf { it.first }, points.maxOf { it.first })
    return period to spans.map { (from, to) -> PeriodBar(from, to, points.filter { it.first in from..to }.map { it.second }.averageOrNull()) }
}

private fun periodSpans(first: LocalDate, last: LocalDate): Pair<Period, List<Pair<LocalDate, LocalDate>>> {
    val span = ChronoUnit.DAYS.between(first, last).toInt() + 1
    val months = ChronoUnit.MONTHS.between(first.withDayOfMonth(1), last.withDayOfMonth(1)).toInt() + 1
    val period = if (span <= 14) Period.Day else if (span <= 56) Period.Week else if (months <= 12) Period.Month else Period.Year
    val spans = when (period) {
        Period.Day -> (if (span <= 7) 7 else 14).let { n -> List(n) { last.minusDays(n - 1L - it).let { d -> d to d } } }
        Period.Week -> ((span + 6) / 7).let { n -> List(n) { last.minusDays(7L * (n - 1 - it)).let { d -> d.minusDays(6) to d } } }
        Period.Month -> List(months) { first.withDayOfMonth(1).plusMonths(it.toLong()).let { d -> d to d.plusMonths(1).minusDays(1) } }
        Period.Year -> List(last.year - first.year + 1) { LocalDate.of(first.year + it, 1, 1).let { d -> d to d.plusYears(1).minusDays(1) } }
    }
    return period to spans
}

/** The bars of several readings over the same days, so bar 3 of one stands above bar 3 of the next. */
internal fun sharedPeriodBars(series: List<List<Pair<String, Double>>>): Pair<Period, List<List<PeriodBar>>> {
    val points = series.map { rows -> rows.mapNotNull { (d, v) -> runCatching { LocalDate.parse(d) }.getOrNull()?.takeIf { v.isFinite() }?.to(v) } }
    val days = points.flatten().map { it.first }
    if (days.isEmpty()) return Period.Day to series.map { emptyList() }
    val (period, spans) = periodSpans(days.min(), days.max())
    return period to points.map { p -> spans.map { (from, to) -> PeriodBar(from, to, p.filter { it.first in from..to }.map { it.second }.averageOrNull()) } }
}

/** With up to this many bars every one carries its number. */
private const val NUMBERED = 8

/**
 * A daily reading over time as a few solid bars. Each has its number on top and its day, week or month below.
 * The newest is lime. The dashed rule is the average, or [usual] when the screen knows the wearer's normal.
 * [fromZero] is for amounts, such as steps and hours: twice as much is twice as tall. Tap a bar for its dates.
 */
@Composable
internal fun PeriodBars(
    days: List<String>, values: List<Double>, color: Color, format: (Double) -> String, modifier: Modifier = Modifier,
    fromZero: Boolean = false, usual: Double? = null, @StringRes usualNote: Int = R.string.chart_usual, quiet: Color = Palette.textSecondary, height: Dp = 190.dp,
) {
    val (period, bars) = remember(days, values) { periodBars(days, values) }
    val shown = bars.mapNotNull { it.value }
    if (shown.isEmpty()) return
    val mean = usual ?: remember(values) { values.filter { it.isFinite() }.average() }
    fun dates(b: PeriodBar) = barDates(b)
    val names = barNames(period, bars)
    var picked by remember(bars) { mutableIntStateOf(-1) }
    val low = shown.min()
    val high = maxOf(shown.max(), mean)
    // Bars that start near the lowest one would show a small change as floor to ceiling, so there is always room under it.
    val floor = if (fromZero) 0.0 else (minOf(low, mean) - maxOf((high - low) * 0.9, high * 0.06)).coerceAtLeast(if (low >= 0) 0.0 else -Double.MAX_VALUE)
    val ink = Palette.textPrimary
    val context = LocalContext.current
    val density = LocalDensity.current
    val number = remember(ink, density) { AuraFonts.paint(context, with(density) { 15.sp.toPx() }, ink) }
    val name = remember(quiet, density) { AuraFonts.paint(context, with(density) { 12.sp.toPx() }, quiet) }
    val spoken = bars.indices.filter { bars[it].value != null }.joinToString { "${dates(bars[it])}: ${format(bars[it].value!!)}" }
    Column(modifier.clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(height).pointerInput(bars) {
                detectTapGestures { at -> (at.x / size.width * bars.size).toInt().coerceIn(bars.indices).let { picked = if (it == picked || bars[it].value == null) -1 else it } }
            },
        ) {
            val slot = size.width / bars.size
            val top = 24.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            fun y(v: Double) = bottom - ((v - floor) / (high - floor).coerceAtLeast(1e-9)).toFloat().coerceIn(0.02f, 1f) * (bottom - top)
            // Five-digit steps on seven bars are wider than their bar's place.
            number.textSize = 15.sp.toPx()
            if (bars.size <= NUMBERED) number.textSize *= (slot * 0.94f / shown.maxOf { number.measureText(format(it)) }).coerceIn(0.6f, 1f)
            val newest = bars.indexOfLast { it.value != null }
            // Where a number sits on the average: the line steps aside.
            val taken = mutableListOf<Pair<Float, Float>>()
            bars.forEachIndexed { i, b ->
                val x = (i + 0.5f) * slot
                bar(x, bottom, minOf(slot * 0.62f, 34.dp.toPx()), b.value?.let(::y), if (i == picked) ink else if (i == newest) Aura.Lime else color)
                drawContext.canvas.nativeCanvas.drawText(fit(names[i], name, slot), x, size.height - 2.dp.toPx(), name.apply { textAlign = android.graphics.Paint.Align.CENTER })
                if (b.value != null && (if (picked >= 0) i == picked else bars.size <= NUMBERED || i == newest)) {
                    val text = if (i == picked) "${dates(b)}: ${format(b.value)}" else format(b.value)
                    val half = number.measureText(text) / 2
                    val at = x.coerceIn(minOf(half, size.width / 2), maxOf(size.width - half, size.width / 2))
                    val foot = y(b.value) - 7.dp.toPx()
                    if (mean.isFinite() && y(mean) in foot - number.textSize..foot + 4.dp.toPx()) taken += at - half - 5.dp.toPx() to at + half + 5.dp.toPx()
                    drawContext.canvas.nativeCanvas.drawText(text, at, foot, number.apply { textAlign = android.graphics.Paint.Align.CENTER })
                }
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
            var from = 0f
            (taken + (size.width to size.width)).forEach { (left, right) ->
                if (left > from) drawLine(ink, Offset(from, y(mean)), Offset(left, y(mean)), 1.5.dp.toPx(), pathEffect = dash, alpha = 0.55f)
                from = maxOf(from, right)
            }
        }
        Text(uiString(period.note) + " " + uiString(if (usual != null) usualNote else R.string.chart_average, format(mean)), style = NoopType.footnote, color = quiet)
    }
}

private fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))

/** The day a bar stands for, or its first and last day. */
internal fun barDates(b: PeriodBar): String = if (b.from == b.to) shortDate(b.from) else "${shortDate(b.from)} - ${shortDate(b.to)}"

/** What stands below each bar. */
internal fun barNames(period: Period, bars: List<PeriodBar>): List<String> = bars.map { b ->
    val locale = Locale.getDefault()
    when (period) {
        Period.Day -> b.from.dayOfWeek.getDisplayName(if (bars.size <= 7) TextStyle.SHORT else TextStyle.NARROW, locale)
        Period.Week -> shortDate(b.from)
        Period.Month -> b.from.month.getDisplayName(if (bars.size <= 7) TextStyle.SHORT_STANDALONE else TextStyle.NARROW_STANDALONE, locale)
        Period.Year -> "${b.from.year}"
    }
}

/** Monday to Sunday, or any few days: a number on every bar, [names] below, and day [lit] in lime. [top] is a full bar. */
@Composable
internal fun WeekBars(values: List<Double?>, names: List<String>, lit: Int, top: Double, format: (Double) -> String, modifier: Modifier = Modifier, ink: Color = Color.White) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val paint = remember(density, ink) { AuraFonts.paint(context, 0f, ink).apply { textAlign = android.graphics.Paint.Align.CENTER } }
    Canvas(modifier.clearAndSetSemantics { contentDescription = values.indices.joinToString { i -> "${names[i]}: ${values[i]?.let(format) ?: "--"}" } }) {
        val slot = size.width / values.size
        val bottom = size.height - 24.dp.toPx()
        val room = bottom - 22.dp.toPx()
        values.forEachIndexed { i, v ->
            val x = (i + 0.5f) * slot
            val y = v?.let { bottom - (it / top).toFloat().coerceIn(0.03f, 1f) * room }
            bar(x, bottom, minOf(slot * 0.62f, 34.dp.toPx()), y, if (i == lit) Aura.Lime else ink.copy(alpha = 0.75f))
            paint.textSize = 15.sp.toPx()
            if (y != null) drawContext.canvas.nativeCanvas.drawText(format(v), x, y - 6.dp.toPx(), paint)
            paint.textSize = 13.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText(names[i], x, size.height - 3.dp.toPx(), paint)
        }
    }
}

/** One bar with round ends standing on [bottom]. Without a reading only its foot is drawn. */
internal fun DrawScope.bar(x: Float, bottom: Float, width: Float, top: Float?, color: Color) {
    val round = CornerRadius(minOf(width / 2, 9.dp.toPx()))
    val foot = 3.dp.toPx()
    if (top == null) return drawRoundRect(color, Offset(x - width / 2, bottom - foot), Size(width, foot), CornerRadius(foot / 2), alpha = 0.25f)
    val h = (bottom - top).coerceAtLeast(foot)
    drawRoundRect(color, Offset(x - width / 2, bottom - h), Size(width, h), round)
}

/** [text] cut to [room], so neighbouring names never run into each other. */
internal fun fit(text: String, paint: android.graphics.Paint, room: Float): String = text.take(paint.breakText(text, true, room, null).coerceAtLeast(1))
