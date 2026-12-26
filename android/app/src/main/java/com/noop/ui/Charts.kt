package com.noop.ui

import com.noop.R
import com.noop.analytics.ClockFormat
import com.noop.analytics.StagePercentages
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// MARK: - Charts (pure Compose Canvas — dark, instrument-grade, no external library)
//
// Implements the shared chart contract used across the port. Every chart is
// null/empty-safe: with no usable data it renders nothing but a faint baseline
// (or, for the hypnogram, the inset well) so layouts never collapse or crash.
//
//   Sparkline  — tiny inline trend line, no axes
//   LineChart  — line with optional soft gradient fill, height driven by Modifier
//   Hypnogram  — proportional sleep-stage strip (deep / rem / light / awake)

// MARK: - Accessibility summaries
//
// Each chart primitive contributes exactly ONE semantics node via `Modifier.clearAndSetSemantics`, so the
// Compose accessibility delegate never walks a per-bar/per-band/per-point subtree (the giant semantics
// tree the a11y walk re-copied on every scroll was a contributor to the #707 OOM). The node carries a
// concise spoken summary (count + latest/low/high, or per-stage totals) — O(1) instead of O(elements).
// These are pure helpers; they change NO drawing.

/** One-line spoken summary of a numeric series: count + latest + low/high. Empty → "No data". */
private fun seriesSummary(values: List<Double>, noun: String): String {
    val clean = values.filter { it.isFinite() }
    if (clean.isEmpty()) return uiString(R.string.lit_summary_no_data, noun)
    val last = clean.last()
    val lo = clean.min()
    val hi = clean.max()
    return uiString(
        R.string.lit_summary_series,
        noun, clean.size, formatLineValue(last), formatLineValue(lo), formatLineValue(hi),
    )
}

/**
 * Per-stage total summary for the Hypnogram, naming only the stages present.
 *
 * Spoken in the SAME order the rows are drawn in, awake · REM · light · deep (#2534). It used to announce
 * deep first, so a screen-reader user heard a different order from the one on screen.
 *
 * `internal` only so the order and the apportionment can be pinned by a test; nothing else calls it.
 */
internal fun hypnogramSummary(stages: List<Pair<String, Float>>): String {
    if (stages.isEmpty()) return "Sleep stages, no data"
    // Weights are relative widths, not minutes, so report the share of the night in each stage.
    val total = stages.map { if (it.second.isFinite() && it.second > 0f) it.second else 0f }.sum()
    if (total <= 0f) return "Sleep stages, no data"
    // TWO orders, deliberately separate, because they answer different questions.
    //
    // `spoken` is what a screen-reader user hears, and it matches the visible row stacks (#2534).
    //
    // `apportion` is the input order to the largest-remainder split, and it must stay the one EVERY visible
    // surface uses. `wholePercentages` breaks ties by lower index, so the input order decides which stage
    // gets the spare point: feeding it a different order is how the spoken percentages could disagree by
    // one with the rows on screen for the same night. Reordering this list to match `spoken` would look
    // tidier and would silently reintroduce that.
    val spoken = listOf("awake", "rem", "light", "deep")
    val apportion = listOf("awake", "light", "deep", "rem")
    val byStage = LinkedHashMap<String, Float>()
    for (key in apportion) byStage[key] = 0f
    stages.forEach { (name, w) ->
        val v = if (w.isFinite() && w > 0f) w else 0f
        val key = when (name.trim().lowercase()) {
            "deep" -> "deep"; "rem" -> "rem"; "light" -> "light"; "awake", "wake" -> "awake"; else -> "light"
        }
        byStage[key] = (byStage[key] ?: 0f) + v
    }
    // One apportionment (largest-remainder) over the four stages so the read-out shares sum to 100 rather
    // than 99/101 — same helper the visible breakdown rows use; absent stages get 0 and are skipped below.
    val shares = StagePercentages.wholePercentages(apportion.map { (byStage[it] ?: 0f).toDouble() })
    val parts = spoken.mapNotNull { key ->
        val v = byStage[key] ?: 0f
        if (v <= 0f || shares == null) null else {
            val label = if (key == "rem") "REM" else key.replaceFirstChar { it.uppercase() }
            // Indexed by APPORTIONMENT position, iterated in SPOKEN order.
            "${shares[apportion.indexOf(key)]} percent $label"
        }
    }
    return if (parts.isEmpty()) "Sleep stages, no data" else "Sleep stages, " + parts.joinToString(", ")
}

// MARK: - Shared geometry helpers

/** Map a list of values into evenly-spaced points within [bounds], scaling y to the
 *  value range. A flat series (min == max) is centered vertically. Returns an empty
 *  list when there are fewer than two finite points. */
internal fun pointsFor(
    values: List<Double>,
    width: Float,
    height: Float,
    topPad: Float,
    bottomPad: Float,
    yDomain: ClosedFloatingPointRange<Double>? = null,
    timestamps: List<Long>? = null,
): List<Offset> {
    val clean = values.filter { it.isFinite() }
    if (clean.size < 2 || width <= 0f || height <= 0f) return emptyList()
    val (lo, hi) = yBounds(clean, yDomain) ?: return emptyList()
    return pointsFor(clean, width, height, topPad, bottomPad, timestamps, lo, hi)
}

/**
 * The value range a chart plots into, shared by the series and by anything drawn ON the same scale.
 *
 * Extracted rather than repeated so a reference rule cannot drift from the series it annotates: a rule
 * computed against its own bounds would sit at a plausible-looking wrong height the moment either copy
 * changed, and nothing about the picture would say so.
 *
 * [values] must already be finite-filtered. Returns null when there is nothing to scale.
 */
internal fun yBounds(
    values: List<Double>,
    yDomain: ClosedFloatingPointRange<Double>?,
): Pair<Double, Double>? {
    if (values.isEmpty()) return null
    // A supplied domain never HIDES a reading: it widens to contain anything outside it, so anchoring can
    // only ever change the scale, never clip a value off the chart.
    val lo = yDomain?.let { minOf(it.start, values.min()) } ?: values.min()
    var hi = yDomain?.let { maxOf(it.endInclusive, values.max()) } ?: values.max()
    // A series that is entirely flat AT the supplied floor would otherwise have zero span, and the
    // zero-span fallback puts a flat line mid-chart. That is right when the scale came from the data
    // (a steady 70bpm belongs in the middle) and wrong when a floor was asked for: an all-zero Effort
    // week must sit ON the floor, which is the whole property the floor exists to give. Widening by one
    // unit puts it there. Only when a domain was supplied, so auto-scaled charts keep their behaviour.
    if (yDomain != null && hi <= lo) hi = lo + 1.0
    return lo to hi
}

/**
 * The y pixel for one [value] under the same scale [pointsFor] gives the series, or null when the value
 * falls outside the plotted range.
 *
 * Null rather than a clamped edge on purpose: a rule pinned to the top or bottom of the plot would read as
 * "your baseline is the highest value here", which is a different claim from "your baseline is off this
 * chart". Drawing nothing says the second honestly.
 */
internal fun yForValue(
    value: Double,
    values: List<Double>,
    height: Float,
    topPad: Float,
    bottomPad: Float,
    yDomain: ClosedFloatingPointRange<Double>? = null,
): Float? {
    if (!value.isFinite() || height <= 0f) return null
    val clean = values.filter { it.isFinite() }
    if (clean.size < 2) return null
    val (lo, hi) = yBounds(clean, yDomain) ?: return null
    if (value < lo || value > hi) return null
    val span = hi - lo
    val usableH = (height - topPad - bottomPad).coerceAtLeast(1f)
    val norm = if (span > 0.0) ((value - lo) / span).toFloat() else 0.5f
    return topPad + (1f - norm) * usableH
}

private fun pointsFor(
    values: List<Double>,
    width: Float,
    height: Float,
    topPad: Float,
    bottomPad: Float,
    timestamps: List<Long>?,
    minV: Double,
    maxV: Double,
): List<Offset> {
    if (values.size < 2 || width <= 0f || height <= 0f) return emptyList()

    val span = (maxV - minV)
    val usableH = (height - topPad - bottomPad).coerceAtLeast(1f)
    val fractions = xFractions(values.size, timestamps)

    return values.mapIndexed { i, v ->
        val x = fractions[i] * width
        val norm = if (span > 0.0) ((v - minV) / span).toFloat() else 0.5f
        val y = topPad + (1f - norm) * usableH
        Offset(x, y)
    }
}

/**
 * A dashed horizontal rule at [y], for a personal-baseline reference drawn UNDER the series.
 *
 * Dashed and faint on purpose: it is a reference the readings are judged against, not a second series. A
 * solid stroke at the line's own weight would read as data.
 */
private fun DrawScope.drawReferenceRule(y: Float, color: Color) {
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
    )
}

/** Draw the faint zero/empty baseline used when there is nothing to plot. */
private fun DrawScope.drawBaseline(color: Color = Palette.hairline) {
    val y = size.height / 2f
    drawLine(
        color = color.copy(alpha = StrandAlpha.subtleLine),
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1f,
        cap = StrokeCap.Round,
    )
}

// MARK: - Sparkline

/**
 * Tiny inline line, no axes — for use inside tiles and list rows. Draws a single
 * smooth-capped stroke spanning the full width. Empty/flat data renders a baseline.
 */
@Composable
fun Sparkline(
    values: List<Double>,
    modifier: Modifier = Modifier,
    color: Color = Palette.accent,
) {
    // PERF (#scroll-jank): the point mapping + Path were rebuilt inside the Canvas draw lambda EVERY
    // frame. drawWithCache tessellates the Path ONCE (keyed on the values + size — the cache block
    // re-runs only when those change) and the cached draw lambda just replays it on every scroll frame.
    // Pixel-identical: same pointsFor geometry, same strokePx/cap/join, same empty→drawBaseline state.
    // ONE collapsed semantics node (see "Accessibility summaries"): the delegate reads a single trend
    // summary instead of walking the canvas. clearAndSetSemantics drops any child nodes (there are none
    // here) and contributes exactly this contentDescription. Changes no drawing.
    val axSummary = seriesSummary(values, uiString(R.string.trends_trend))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Metrics.sparklineHeight)
            .clearAndSetSemantics { contentDescription = axSummary }
            .drawWithCache {
                val pitch = 5.5.dp.toPx()
                val pts = pointsFor(values, size.width, size.height, 0f, 0f)
                val columns = dotColumns(xFractions(pts.size, null), pts.map { 1f - it.y / size.height }, size.width, pitch) { color }
                onDrawBehind {
                    if (columns.isEmpty()) drawBaseline()
                    else drawDotColumns(columns, pitch, 0f, size.height, selectedX = columns.last().x)
                }
            },
    )
}

// MARK: - LineChart

/**
 * Segment ids for a bucketed time series, changing wherever the series SKIPS a bucket.
 *
 * A bucket aggregate only emits rows for buckets that had samples, so an hour the strap was off simply
 * is not in the list. The chart spaces points by index, so those two neighbours land side by side and
 * the stroke joins them: a straight line drawn across time where nothing was measured, reading as a
 * steady climb the wearer never had. Feeding these ids to [LineChart] breaks the stroke there instead,
 * the same way an estimator change already breaks the VO2max line, so a gap looks like a gap.
 *
 * A step of exactly one bucket is contiguous. Anything longer means at least one bucket held nothing,
 * and that is the break. No tolerance for "just one missing": a five-minute hole is still five minutes
 * of invention, and the stress trace made the same call when it stopped drawing through unscored hours.
 *
 * Byte-identical twin of Swift `hrGapSegments`.
 */
internal fun hrGapSegmentIds(bucketTs: List<Long>, bucketSeconds: Long): List<String> {
    var segment = 0
    return bucketTs.mapIndexed { i, ts ->
        if (i > 0 && ts - bucketTs[i - 1] > bucketSeconds) segment++
        segment.toString()
    }
}

/** Contiguous point-index ranges for a segmented line. A null/misaligned id list preserves the classic
 *  single-line behavior. Equal ids that reappear later become a new range because only adjacency connects. */
internal fun lineChartSegmentRanges(count: Int, segmentIds: List<String>?): List<IntRange> {
    if (count <= 0) return emptyList()
    if (segmentIds == null || segmentIds.size != count) return listOf(0 until count)
    val ranges = ArrayList<IntRange>()
    var start = 0
    for (i in 1 until count) {
        if (segmentIds[i] != segmentIds[i - 1]) {
            ranges.add(start until i)
            start = i
        }
    }
    ranges.add(start until count)
    return ranges
}

/**
 * Line chart with an optional soft vertical gradient fill under the curve. Height is
 * taken from [modifier] (e.g. `Modifier.height(Metrics.chartHeight)`). A faint
 * baseline shows when data is empty. No axes/labels — the surrounding card supplies
 * context, keeping the chart instrument-grade.
 */
@Composable
fun LineChart(
    values: List<Double>,
    modifier: Modifier,
    color: Color = Palette.accent,
    fill: Boolean = true,
    // Default OFF so the long-standing static LineCharts across the app (Today HR, Stress, Apple
    // Health, Trends Explore, the Health HR section) stay static; the screens that want the new
    // tap/swipe-to-inspect interaction opt in explicitly (Sleep, Trends, the Vital Signs detail).
    selectionEnabled: Boolean = false,
    dragSelectionEnabled: Boolean = true,
    // Selection-label formatter (#463): the tap/drag pinpoint read-out draws the RAW plotted value by
    // default; screens whose surrounding chrome converts values for display (Trends' Effort chart on
    // the 0-21 scale) pass their axis formatter so the label can't leak the stored scale as a bare
    // unconverted number. Default null keeps every other caller byte-identical.
    formatValue: ((Double) -> String)? = null,
    // Optional per-point unix-second timestamps, index-aligned with [values]: when supplied, the
    // tap/drag pinpoint read-out prefixes the selected sample's local clock time ("14:32 · 87 bpm").
    timestamps: List<Long>? = null,
    // Optional per-point display labels, index-aligned with [values]. Daily charts use this for a
    // human-readable date prefix ("16 Jul · 87"); live charts keep using [timestamps].
    selectionLabels: List<String>? = null,
    // Optional color for each point and the line leading from it to the next point.
    // The workout HR chart uses this to show when its bucket means reached each HR zone.
    pointColors: List<Color>? = null,
    // Override only the selection readout size; the established 30 px default stays unchanged.
    selectionLabelTextSize: TextUnit? = null,
    // Optional sequential line-segment ids, index-aligned with [values]. Adjacent unequal ids break the
    // stroke/fill without dropping either reading; used by VO₂max when its estimator changes.
    segmentIds: List<String>? = null,
    /**
     * Optional FIXED y-domain, instead of scaling to the data's own min/max.
     *
     * Auto-scaling makes every chart fill its full height whatever the metric actually did, so a Rest
     * series moving 46..93 on a natural 0..100 scale is drawn exactly as violently as an Effort series
     * moving 0..42. A reader cannot tell a calm metric from a volatile one, and a single low day rewrites
     * the whole shape. Where a metric HAS a natural domain, saying so is what makes the height mean
     * something.
     *
     * Default null keeps every existing caller byte-identical: only metrics that genuinely have a fixed
     * range should pass one. A metric whose interesting variation is a narrow band inside its nominal
     * range (blood oxygen lives at 90..100) is WORSE anchored, because the real movement flattens to a
     * line at the top, so this is opt-in per metric rather than "percentages get 0..100".
     */
    yDomain: ClosedFloatingPointRange<Double>? = null,
    /**
     * Draw a small marker at every reading.
     *
     * A line alone cannot say WHERE the measurements are. On a daily trend with missing days that matters:
     * a long straight run is either a steady week or one reading either side of a gap, and the line looks
     * identical. Markers say which, without fragmenting the stroke the way breaking it did.
     *
     * Opt-in, so the dense live charts (HR at 1 Hz) are untouched, where a dot per sample would be noise.
     */
    showsPoints: Boolean = false,
    // Optional personal-baseline reference, drawn as a dashed rule under the series. Null (the default)
    // draws nothing, so every existing caller is byte-identical. A value outside the plotted range draws
    // nothing either: `yForValue` returns null rather than clamping a rule to an edge it does not sit on.
    baselineValue: Double? = null,
) {
    val cleanValues = remember(values) { values.filter { it.isFinite() } }
    // Timestamps filtered by the SAME finiteness cut as cleanValues so indices stay aligned;
    // dropped entirely on a length mismatch rather than mislabelling times.
    val cleanTimestamps = remember(values, timestamps) {
        if (timestamps == null || timestamps.size != values.size) null
        else values.indices.filter { values[it].isFinite() }.map { timestamps[it] }
    }
    val cleanSelectionLabels = remember(values, selectionLabels) {
        if (selectionLabels == null || selectionLabels.size != values.size) null
        else values.indices.filter { values[it].isFinite() }.map { selectionLabels[it] }
    }
    val cleanPointColors = remember(values, pointColors) {
        if (pointColors == null || pointColors.size != values.size) null
        else values.indices.filter { values[it].isFinite() }.map { pointColors[it] }
    }
    val cleanSegmentIds = remember(values, segmentIds) {
        if (segmentIds == null || segmentIds.size != values.size) null
        else values.indices.filter { values[it].isFinite() }.map { segmentIds[it] }
    }
    var selectedIndex by remember(cleanValues) { mutableIntStateOf(-1) }
    // Hoisted, not recomputed per gesture event: the drag handler fires every frame and this allocates a
    // list the length of the series. Keyed on both inputs so the gesture handlers can be keyed on IT:
    // keying them on `cleanValues` alone would let a timestamp change leave them hit-testing against
    // stale positions, highlighting one day while labelling another.
    val xFracs = remember(cleanValues, cleanTimestamps) { xFractions(cleanValues.size, cleanTimestamps) }
    val interactiveModifier = if (selectionEnabled) {
        Modifier
            .pointerInput(cleanValues, xFracs) {
                detectTapGestures(
                    onTap = { offset ->
                        if (cleanValues.size >= 2 && size.width > 0) {
                            selectedIndex = nearestIndexForX(
                                fractions = xFracs,
                                width = size.width.toFloat(),
                                x = offset.x,
                            )
                        }
                    },
                )
            }
            .then(
                if (dragSelectionEnabled) {
                    Modifier.pointerInput(cleanValues, xFracs) {
                        detectHorizontalDragGestures(
                            onDragStart = { start ->
                                if (cleanValues.size < 2 || size.width <= 0f) return@detectHorizontalDragGestures
                                selectedIndex = nearestIndexForX(
                                    fractions = xFracs,
                                    width = size.width.toFloat(),
                                    x = start.x,
                                )
                            },
                            onHorizontalDrag = { change, _ ->
                                if (cleanValues.size < 2 || size.width <= 0f) return@detectHorizontalDragGestures
                                selectedIndex = nearestIndexForX(
                                    fractions = xFracs,
                                    width = size.width.toFloat(),
                                    x = change.position.x,
                                )
                                change.consume()
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
    } else {
        Modifier
    }

    // ONE collapsed semantics node for the whole chart (line + fill + selection marker subtree) so the
    // accessibility delegate reads a single trend summary rather than descending into the canvas. The
    // summary uses the same finite-filtered values the line draws. Changes no drawing or interaction.
    val axSummary = seriesSummary(cleanValues, uiString(R.string.trends_trend))
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Clip drawing to the chart bounds so the gradient fill (which runs to
            // size.height with no bottom pad) and the round-capped stroke can't bleed
            // past the edges. Compose Canvas does NOT clip by default — macOS parity for
            // TrendChart.swift's `.chartPlotStyle { $0.clipped() }` + `.clipped()`.
            .clipToBounds()
            .clearAndSetSemantics { contentDescription = axSummary }
            .then(interactiveModifier),
    ) {
        // PERF (#scroll-jank): the fill Path, the line Path AND the verticalGradient Brush were all
        // rebuilt inside the draw lambda every frame. Hoist the whole STATIC chart (baseline / fill /
        // line) into drawWithCache, keyed on (cleanValues, color, fill) + the implicit size — it
        // tessellates once and replays on scroll. The fast-moving SELECTION marker stays in a thin
        // separate drawWithContent overlay so a cursor drag re-issues only the marker, never the chart.
        // The pre-laid Paint for the value label is remembered, not allocated per draw. Pixel-identical:
        // same pointsFor geometry, same strokePx/pads, same gradient stops, same marker + label drawing.
        val density = LocalDensity.current
        val selectionTextPx = with(density) { (selectionLabelTextSize ?: 17.sp).toPx() }
        val context = LocalContext.current
        val ink = Palette.textPrimary
        val markerPaint = remember(ink, selectionTextPx) { AuraFonts.paint(context, selectionTextPx, ink) }
        // An interactive chart always names one reading: the one under the finger, or the newest.
        val readout = if (selectionEnabled && cleanValues.isNotEmpty()) selectionTextPx * 1.7f else 0f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val pitch = 8.dp.toPx()
                    val plot = (size.height - readout).coerceAtLeast(1f)
                    val levels = if (cleanValues.size < 2) emptyList() else yBounds(cleanValues, yDomain)
                        ?.let { (lo, hi) -> cleanValues.map { if (hi > lo) ((it - lo) / (hi - lo)).toFloat() else 0.5f } }.orEmpty()
                    val columns = dotColumns(xFracs, levels, size.width, pitch) { cleanPointColors?.getOrNull(it) ?: color }
                    val baselineY = baselineValue?.let { yForValue(it, cleanValues, plot, 0f, 0f, yDomain) }
                    onDrawBehind {
                        if (columns.isEmpty()) return@onDrawBehind drawBaseline()
                        if (baselineY != null) drawReferenceRule(readout + baselineY, Palette.textTertiary)
                        val shown = if (selectionEnabled) selectedIndex.takeIf { it in levels.indices } ?: levels.lastIndex else -1
                        val picked = if (shown < 0) null else {
                            val x = pitch / 2 + xFracs[shown] * (size.width - pitch)
                            columns.minBy { kotlin.math.abs(it.x - x) }.x
                        }
                        drawDotColumns(columns, pitch, readout, size.height, selectedX = picked)
                        if (shown >= 0) {
                            val label = lineChartSelectionLabel(
                                value = cleanValues[shown],
                                formatValue = formatValue,
                                epochSec = cleanTimestamps?.getOrNull(shown),
                                pointLabel = cleanSelectionLabels?.getOrNull(shown),
                                uses24Hour = ClockPrefs.uses24Hour(context),
                            )
                            drawContext.canvas.nativeCanvas.drawText(label, 0f, selectionTextPx, markerPaint)
                        }
                    }
                },
        )
    }
}

data class LineSeries(
    val values: List<Double>,
    val color: Color,
)

@Composable
fun MultiLineChart(
    series: List<LineSeries>,
    modifier: Modifier,
) {
    val cleanSeries = remember(series) {
        series.map { it.copy(values = it.values.filter { value -> value.isFinite() }) }
            .filter { it.values.size >= 2 }
    }

    // ONE collapsed semantics node: summarise across all series (count of lines + overall low/high) so
    // the a11y delegate reads a single line rather than walking the canvas. Changes no drawing.
    val axSummary = run {
        val all = cleanSeries.flatMap { it.values }
        if (all.isEmpty()) "Trends, no data"
        else "Trends, ${cleanSeries.size} series, low ${formatLineValue(all.min())}, high ${formatLineValue(all.max())}"
    }

    Canvas(modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = axSummary }) {
        if (cleanSeries.isEmpty()) {
            drawBaseline()
            return@Canvas
        }

        val allValues = cleanSeries.flatMap { it.values }
        val minV = allValues.minOrNull() ?: return@Canvas
        val maxV = allValues.maxOrNull() ?: return@Canvas
        val topPad = 4 * density
        val bottomPad = 4 * density

        cleanSeries.forEach { line ->
            // MultiLineChart keeps index spacing: its series are index-aligned to each other, not to a
            // shared clock, so positioning by time would need a per-series timeline it does not have.
            val pts = pointsFor(line.values, size.width, size.height, topPad, bottomPad, null, minV, maxV)
            if (pts.isEmpty()) return@forEach
            val gap = size.width / pts.size
            for (p in pts) drawCircle(line.color, (gap * 0.38f).coerceIn(1.2f * density, 3.2f * density), p)
        }
    }
}

/**
 * Where each point sits horizontally, as a 0..1 fraction of the width.
 *
 * Index spacing puts every reading an equal step apart, so a four-day gap is drawn exactly like a one-day
 * step. With per-point timestamps the position is proportional to TIME instead, which is what makes a gap
 * occupy the width it actually spans, and what makes breaking the stroke across one read as "nothing
 * measured here" rather than as a chopped line.
 *
 * Falls back to index spacing whenever time cannot order the points: no timestamps, a length mismatch, a
 * zero span (every reading at the same instant), or a non-ascending sequence. Refusing rather than
 * guessing, the same stance the rest of this file takes.
 */
internal fun xFractions(count: Int, timestamps: List<Long>?): List<Float> {
    if (count <= 1) return List(count) { 0f }
    val indexFractions = { List(count) { it.toFloat() / (count - 1) } }
    if (timestamps == null || timestamps.size != count) return indexFractions()
    if (timestamps.zipWithNext().any { (a, b) -> b < a }) return indexFractions()
    val span = (timestamps.last() - timestamps.first()).toDouble()
    if (span <= 0.0) return indexFractions()
    return timestamps.map { ((it - timestamps.first()) / span).toFloat() }
}

/**
 * The nearest point to a tapped x. Takes the SAME fractions the geometry used: deriving it from a uniform
 * step independently would select the wrong reading the moment spacing stopped being uniform.
 */
private fun nearestIndexForX(fractions: List<Float>, width: Float, x: Float): Int {
    if (fractions.size <= 1 || width <= 0f) return 0
    val clampedX = x.coerceIn(0f, width)
    var best = 0
    var bestDist = Float.MAX_VALUE
    fractions.forEachIndexed { i, f ->
        val d = kotlin.math.abs(f * width - clampedX)
        if (d < bestDist) { bestDist = d; best = i }
    }
    return best
}

/** The tap/drag pinpoint label: the caller's display formatter when supplied (#463), else the raw
 *  near-integer-collapsing default. A non-blank [pointLabel] prefixes the formatted value; otherwise
 *  [epochSec] prefixes its local clock time ("14:32 · 87 bpm"). Split out so each choice is
 *  JVM-testable. */
internal fun lineChartSelectionLabel(
    value: Double,
    formatValue: ((Double) -> String)?,
    epochSec: Long? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    pointLabel: String? = null,
    uses24Hour: Boolean = true,
): String {
    val base = formatValue?.invoke(value) ?: formatLineValue(value)
    pointLabel?.takeIf { it.isNotBlank() }?.let { return "$it · $base" }
    if (epochSec == null) return base
    val time = Instant.ofEpochSecond(epochSec).atZone(zone).format(chartTimeFormat(uses24Hour))
    return "$time · $base"
}

private fun formatLineValue(value: Double): String {
    if (!value.isFinite()) return "-"
    val rounded = value.roundToInt().toDouble()
    return if (abs(value - rounded) < 0.05) {
        rounded.toInt().toString()
    } else {
        String.format(Locale.US, "%.1f", value)
    }
}

// MARK: - Hypnogram

/**
 * Proportional sleep-stage strip. [stages] is an ordered list of (stageName,
 * fractionOfWidth) where fractions are taken as relative weights and normalized to
 * fill the available width. Stage names are matched case-insensitively to the
 * design-system sleep palette:
 *
 *   "deep"  → Palette.sleepDeep      "rem"   → Palette.sleepREM
 *   "light" → Palette.sleepLight     "awake" → Palette.sleepAwake
 *
 * Unknown names fall back to the light tone. Empty/zero-weight input renders the
 * inset well so the row keeps its height.
 */
@Composable
fun Hypnogram(
    stages: List<Pair<String, Float>>,
    modifier: Modifier,
) {
    // PERF (#scroll-jank): the weights sum + per-segment fraction/width geometry was recomputed inside
    // the Canvas draw lambda every frame. Hoist it into drawWithCache (keyed on stages + the implicit
    // size) as a list of (color,left,width) segments; the onDrawBehind just replays them. The inset
    // well + the empty/zero-weight state are preserved exactly.
    // ONE collapsed semantics node (per-stage share) so the a11y delegate reads a single sleep-stage
    // summary instead of walking each band — the Android twin of the iOS Hypnogram's single node.
    val axSummary = hypnogramSummary(stages)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Metrics.segmentBarHeight)
            .clearAndSetSemantics { contentDescription = axSummary }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val weights = stages.map { it.second }.map { if (it.isFinite() && it > 0f) it else 0f }
                val total = weights.sum()
                if (w <= 0f || h <= 0f || stages.isEmpty() || total <= 0f) {
                    // Inset well only (or nothing if degenerate) — matches the old baseline-only state.
                    onDrawBehind {
                        if (w > 0f && h > 0f) drawRoundedTrack(Palette.surfaceInset)
                    }
                } else {
                    val segs = ArrayList<Triple<Color, Float, Float>>(stages.size)
                    var x = 0f
                    val gap = if (stages.size > 1) 1.5f else 0f
                    stages.forEachIndexed { i, (name, _) ->
                        val frac = weights[i] / total
                        val segW = (w * frac)
                        if (segW <= 0f) return@forEachIndexed
                        val drawW = (segW - if (i < stages.size - 1) gap else 0f).coerceAtLeast(0f)
                        if (drawW > 0f) segs.add(Triple(stageColor(name), x, drawW))
                        x += segW
                    }
                    onDrawBehind {
                        // Inset well background so the strip reads as a recessed track.
                        drawRoundedTrack(Palette.surfaceInset)
                        segs.forEach { (c, left, width) ->
                            drawSegment(color = c, left = left, width = width, height = h)
                        }
                    }
                }
            },
    )
}

// MARK: - SegmentBar

/**
 * Generic proportional color strip (the Hypnogram geometry with caller-supplied colors).
 * [segments] is an ordered list of (color, weight); weights are normalized to fill the
 * width. Zero/NaN weights are skipped. Empty/zero input renders the inset well so rows
 * keep their height.
 */
@Composable
fun SegmentBar(
    segments: List<Pair<Color, Float>>,
    modifier: Modifier,
    height: Dp = Metrics.segmentBarHeight,
) {
    // PERF (#scroll-jank): same hoist as Hypnogram — the weight sum + per-segment widths move into
    // drawWithCache (keyed on segments + the implicit size); the draw lambda replays the segment list.
    // ONE collapsed semantics node so the a11y delegate doesn't walk each segment. The segments are a
    // caller-supplied colour breakdown with no inherent label, so the summary is just the segment count.
    val axSummary = if (segments.isEmpty()) uiString(R.string.lit_summary_no_data, uiString(R.string.lit_breakdown))
        else uiPlural(R.plurals.lit_breakdown_segments, segments.size, segments.size)
    Box(modifier = modifier.fillMaxWidth().height(height).clearAndSetSemantics { contentDescription = axSummary }.drawWithCache {
        val weights = segments.map { if (it.second.isFinite() && it.second > 0f) it.second else 0f }
        val total = weights.sum()
        val rows = (size.height / 7.dp.toPx()).toInt().coerceIn(1, 5)
        val pitch = size.height / rows.coerceAtLeast(2)
        val columns = (size.width / pitch).toInt().coerceAtLeast(1)
        val ends = weights.runningFold(0f) { a, b -> a + b }.drop(1)
        val hues = List(columns) { c -> if (total <= 0f) null else ends.indexOfFirst { (c + 0.5f) / columns * total <= it }.let { segments.getOrNull(it)?.first } }
        onDrawBehind {
            for (c in 0 until columns) for (r in 0 until rows) {
                val at = Offset((c + 0.5f) * size.width / columns, (r + 0.5f) * size.height / rows)
                drawCircle(hues[c] ?: Color.White, pitch * if (hues[c] == null) 0.16f else 0.36f, at, alpha = if (hues[c] == null) 0.3f else 1f)
            }
        }
    })
}

private fun DrawScope.drawRoundedTrack(color: Color) {
    drawLine(
        color = color,
        start = Offset(0f, size.height / 2f),
        end = Offset(size.width, size.height / 2f),
        strokeWidth = size.height,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.drawSegment(color: Color, left: Float, width: Float, height: Float) {
    val cap = (height / 2f).coerceAtMost(width / 2f)
    drawLine(
        color = color,
        start = Offset(left + cap, height / 2f),
        end = Offset((left + width - cap).coerceAtLeast(left + cap), height / 2f),
        strokeWidth = height,
        cap = StrokeCap.Round,
    )
}

/** Map a stage name to its design-system sleep tone (case-insensitive). */
private fun stageColor(name: String): Color = when (name.trim().lowercase()) {
    "deep" -> Palette.sleepDeep
    "rem" -> Palette.sleepREM
    "light" -> Palette.sleepLight
    "awake", "wake" -> Palette.sleepAwake
    else -> Palette.sleepLight
}

// MARK: - Deep Timeline chart (#575) — time-indexed, zoom + pan
//
// A time-aware line (each point carries its own unix-second timestamp, unlike the evenly-spaced
// LineChart) over a visible [windowStart, windowEnd] window, with pinch-to-zoom + drag-to-pan via
// detectTransformGestures. The Swift twin is OverviewHRChart's zoom binding. The point COUNT stays low
// because the read layer downsamples to the zoom window (TimelinePoint list is ~targetPoints) — the
// chart never receives ~86k points. Mirrors macOS OverviewHRChart's gesture-driven x-domain.

/** One timeline sample: a unix-second timestamp + a value (bpm, °C, ms, …). */
data class TimelinePoint(val ts: Long, val value: Double)

/**
 * Pure adaptive-resolution decision shared with the macOS `Repository.timelineBucketSeconds`: the bucket
 * width (seconds) to read for a `[from, to]` window that should yield ABOUT [targetPoints] points. A
 * bucket of 1 means "read raw per-second rows". A day-scale window picks a coarse bucket (never raw); a
 * few-minute zoom drops to 1. Kept in Charts.kt so it's unit-testable without Room or a clock.
 */
fun timelineBucketSeconds(spanSeconds: Long, targetPoints: Int): Long {
    val span = spanSeconds.coerceAtLeast(1L)
    val target = targetPoints.coerceAtLeast(1)
    val ideal = span / target
    if (ideal <= 1L) return 1L
    val steps = longArrayOf(2, 5, 10, 15, 30, 60, 120, 300, 600, 1800, 3600)
    for (s in steps) if (s >= ideal) return s
    return steps.last()
}

/**
 * Scale [base] window about [anchorFraction] (0…1) by [scale] (>1 zooms in), clamped into [bounds] and
 * floored at [minSpan] seconds. Pure — the Compose twin of OverviewHRChart.zoomed.
 */
fun zoomedWindow(
    base: LongRange,
    scale: Float,
    anchorFraction: Float,
    bounds: LongRange,
    minSpan: Long = 60L,
): LongRange {
    val span = (base.last - base.first).coerceAtLeast(1L)
    if (scale <= 0f) return base
    val pivot = base.first + (span * anchorFraction.coerceIn(0f, 1f)).toLong()
    val boundsSpan = (bounds.last - bounds.first).coerceAtLeast(minSpan)
    val newSpan = (span / scale).toLong().coerceIn(minSpan, boundsSpan)
    var newLo = pivot - ((pivot - base.first).toDouble() * newSpan / span).toLong()
    var newHi = newLo + newSpan
    if (newLo < bounds.first) { newLo = bounds.first; newHi = newLo + newSpan }
    if (newHi > bounds.last) { newHi = bounds.last; newLo = newHi - newSpan }
    newLo = newLo.coerceAtLeast(bounds.first)
    return newLo..(newLo + newSpan).coerceAtLeast(newLo + 1)
}

// MARK: - Round-time x-axis ticks (prototype hr-chart-time-axis)

/** The tick and readout time in the reader's own clock (#1821). */
private fun chartTimeFormat(uses24Hour: Boolean): DateTimeFormatter =
    DateTimeFormatter.ofPattern(ClockFormat.hourMinutePattern(uses24Hour), Locale.US)

/**
 * Round wall-clock x-axis ticks for a `[startEpochSec, endEpochSec]` window: (epochSec, "HH:mm")
 * pairs at fixed round intervals chosen by the visible span (a full day ticks every 6h, a 1h zoom
 * every 15min). Ticks step in LOCAL wall-clock time from the window's local midnight — a window
 * crossing midnight labels "00:00" and DST labels stay round; java.time resolves the spring-forward
 * gap to a valid time and the epoch-dedupe drops the resulting double tick. Pure and clock-free
 * (ChartTimeTicksTest).
 *
 * [deepZoom] opens the sub-hour tiers (5min/2min/1min) that the Deep Timeline's pinch-to-zoom wants.
 * It is OFF by default because the Today HR card calls this with the RENDERED extent of its banked
 * buckets rather than a nominal window: a morning holding ten minutes of HR would otherwise draw ten
 * 1-minute gridlines on a small card, and the gridlines have no overlap-skip of their own.
 */
fun chartTimeTicks(
    startEpochSec: Long,
    endEpochSec: Long,
    zone: ZoneId,
    deepZoom: Boolean = false,
    uses24Hour: Boolean = true,
): List<Pair<Long, String>> {
    val format = chartTimeFormat(uses24Hour)
    // "12 PM" for a full hour: with its minutes the labels run into each other.
    val hour = if (uses24Hour) format else DateTimeFormatter.ofPattern("h a", Locale.US)
    if (endEpochSec <= startEpochSec) return emptyList()
    val spanMinutes = (endEpochSec - startEpochSec) / 60.0
    // Thresholds sit below the nominal Today-card windows (24h/12h/6h/3h/1h) so a window whose
    // banked data covers slightly less than nominal still lands on its intended interval. The
    // deep-zoom tiers (≤30min down to 1-min steps) serve the Deep Timeline's pinch-to-zoom, so
    // a user zoomed onto a 5-minute window sees per-minute ticks instead of 15-min gaps.
    val stepMinutes = when {
        spanMinutes >= 20 * 60 -> 360L   // 6h ticks above 20h
        spanMinutes >= 10 * 60 -> 180L   // 3h ticks above 10h
        spanMinutes >= 5 * 60 -> 120L    // 2h ticks above 5h
        spanMinutes >= 2 * 60 -> 60L     // 1h ticks above 2h
        // Below 2h the static cards stop at 15min; only the zooming surface goes finer.
        !deepZoom -> 15L
        spanMinutes >= 60 -> 15L         // 15min ticks above 1h
        spanMinutes >= 30 -> 5L          // 5min ticks above 30min
        spanMinutes >= 10 -> 2L          // 2min ticks above 10min
        else -> 1L                       // 1min ticks below 10min
    }
    var tick = Instant.ofEpochSecond(startEpochSec).atZone(zone).toLocalDate().atStartOfDay()
    val out = ArrayList<Pair<Long, String>>()
    var lastEpoch = Long.MIN_VALUE
    // Bounded walk: even a multi-day window at 15-min steps stays well under the guard. A deep-zoom
    // at 1-min steps over a 10-min window is ~10 iterations, still far below it.
    var guard = 0
    while (guard++ < 4096) {
        val zoned = tick.atZone(zone)
        val epoch = zoned.toEpochSecond()
        if (epoch > endEpochSec) break
        if (epoch in startEpochSec..endEpochSec && epoch > lastEpoch) {
            out.add(epoch to zoned.format(if (zoned.minute == 0) hour else format))
            lastEpoch = epoch
        }
        tick = tick.plusMinutes(stepMinutes)
    }
    return out
}

/**
 * Where wall-clock [ts] falls (0…1) across an INDEX-spaced line, interpolating between the
 * per-point [timestamps] exactly like OverviewHRChart's marker mapping — so a tick's gridline and
 * its axis label land on the same pixel even when the series has gaps. Null when [ts] is outside
 * the plotted extent (an off-window tick draws nothing rather than pinning to an edge).
 */
fun timestampFraction(timestamps: List<Long>, ts: Long): Float? {
    val n = timestamps.size
    if (n < 2) return null
    if (ts < timestamps.first() || ts > timestamps.last()) return null
    val hi = timestamps.indexOfFirst { it >= ts }
    if (hi <= 0) return 0f
    val lo = hi - 1
    val t0 = timestamps[lo]
    val t1 = timestamps[hi]
    val f = if (t1 > t0) (ts - t0).toFloat() / (t1 - t0).toFloat() else 0f
    return (lo + f) / (n - 1)
}

/** Pan [base] by [deltaSeconds], clamped into [bounds] (span preserved). Pure — twin of OverviewHRChart.panned. */
fun pannedWindow(base: LongRange, deltaSeconds: Long, bounds: LongRange): LongRange {
    val span = base.last - base.first
    var newLo = base.first + deltaSeconds
    newLo = newLo.coerceIn(bounds.first, (bounds.last - span).coerceAtLeast(bounds.first))
    return newLo..(newLo + span)
}

/**
 * The Deep Timeline chart: a line over [points] within the visible [windowStart, windowEnd], pinch to
 * zoom + drag to pan (both clamped to [bounds]). Reports the settled window via [onWindowChange] so the
 * host can re-read at the new resolution. Empty-safe: with no points it draws a faint baseline.
 *
 * [timeTicks] (epochSec, "HH:mm") are drawn as dotted vertical gridlines under the curve, matching the
 * Today HR chart's axis convention. The matching labels render OUTSIDE this composable by the host.
 */
@Composable
fun TimelineChart(
    points: List<TimelinePoint>,
    windowStart: Long,
    windowEnd: Long,
    bounds: LongRange,
    color: Color,
    modifier: Modifier,
    onWindowChange: (LongRange) -> Unit,
    // Round wall-clock (epochSec, "HH:mm") ticks, each drawn as a dotted gridline under the curve.
    // The matching labels render OUTSIDE this plot-height composable by the host. Empty = no gridlines.
    timeTicks: List<Pair<Long, String>> = emptyList(),
) {
    val span = (windowEnd - windowStart).coerceAtLeast(1L)
    val vis = remember(points, windowStart, windowEnd) {
        points.filter { it.ts in windowStart..windowEnd && it.value.isFinite() }
    }

    // #2368: rememberUpdatedState so the gesture handler always reads the LATEST window values
    // without being recreated. The old code captured windowStart/windowEnd in the closure, but when
    // onWindowChange triggered a recomposition with new values, the gesture handler still used the
    // stale captured values, causing the graph to snap back. rememberUpdatedState gives us a stable
    // reference that always points to the current value.
    val currentWindowStart by rememberUpdatedState(windowStart)
    val currentWindowEnd by rememberUpdatedState(windowEnd)

    // ONE collapsed semantics node (summary of the VISIBLE window) so the a11y delegate reads a single
    // line instead of walking the canvas; recomputes as the zoom/pan window changes. Changes no drawing.
    val axSummary = seriesSummary(vis.map { it.value }, uiString(R.string.lit_timeline))
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .clearAndSetSemantics { contentDescription = axSummary }
            .pointerInput(bounds) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    var window = currentWindowStart..currentWindowEnd
                    // Pinch zooms about the gesture centroid; pan shifts the window.
                    if (zoom != 1f) {
                        val frac = (centroid.x / width).coerceIn(0f, 1f)
                        window = zoomedWindow(window, zoom, frac, bounds)
                    }
                    if (pan.x != 0f) {
                        val curSpan = window.last - window.first
                        val secPerPx = curSpan.toDouble() / width
                        window = pannedWindow(window, (-pan.x * secPerPx).toLong(), bounds)
                    }
                    onWindowChange(window)
                }
            },
    ) {
        // Dotted round-time gridlines, FIRST so the curve reads over them (matching OverviewHRChart z-order).
        if (timeTicks.isNotEmpty()) {
            val gridDash = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 6f), 0f) }
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (size.width <= 0f || size.height <= 0f) return@Canvas
                timeTicks.forEach { (ts, _) ->
                    val x = ((ts - windowStart).toFloat() / span) * size.width
                    if (x in 0f..size.width) {
                        drawLine(
                            color = Palette.hairline,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1f,
                            pathEffect = gridDash,
                        )
                    }
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.5f
            val topPad = strokePx + 4f
            val bottomPad = strokePx + 4f
            if (vis.size < 2 || size.width <= 0f || size.height <= 0f) {
                drawBaseline()
                return@Canvas
            }
            val minV = vis.minOf { it.value }
            val maxV = vis.maxOf { it.value }
            val range = (maxV - minV).takeIf { it > 0.0 } ?: 1.0
            val usable = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun px(ts: Long): Float = ((ts - windowStart).toFloat() / span) * size.width
            fun py(v: Double): Float = topPad + ((maxV - v) / range).toFloat() * usable

            val linePath = Path().apply {
                moveTo(px(vis.first().ts), py(vis.first().value))
                for (i in 1 until vis.size) lineTo(px(vis[i].ts), py(vis[i].value))
            }
            // Soft gradient fill under the curve.
            val fillPath = Path().apply {
                moveTo(px(vis.first().ts), size.height)
                lineTo(px(vis.first().ts), py(vis.first().value))
                for (i in 1 until vis.size) lineTo(px(vis[i].ts), py(vis[i].value))
                lineTo(px(vis.last().ts), size.height)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = StrandAlpha.chartFillStrong),
                        color.copy(alpha = StrandAlpha.chartFillSoft),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = size.height,
                ),
            )
            drawPath(
                path = linePath,
                color = color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
