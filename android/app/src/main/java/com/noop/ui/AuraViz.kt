package com.noop.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// MARK: - Dot charts
//
// Every graph in the app is a field of dots. A column is one reading, or one slice of time holding
// several. The lit dots say where the readings sat; the faint ones below show the way down to the floor.

/** One column: centre [x], and the lit span from [low] to [high] as fractions of the height (0 = floor). */
data class DotColumn(val x: Float, val low: Float, val high: Float, val color: Color, val index: Int)

/**
 * Puts readings into columns wide enough to see. [fractions] place each reading from 0 to 1 across
 * [width]; [levels] are its height from 0 to 1. Readings that land in one slot become one taller span.
 */
fun dotColumns(fractions: List<Float>, levels: List<Float>, width: Float, pitch: Float, colorAt: (Int) -> Color): List<DotColumn> {
    if (levels.isEmpty() || width <= 0f) return emptyList()
    val slots = max(1, (width / pitch).toInt())
    if (levels.size <= slots) {
        val inset = pitch / 2
        return levels.indices.map { i -> DotColumn(inset + fractions[i] * (width - pitch), levels[i], levels[i], colorAt(i), i) }
    }
    return levels.indices.groupBy { (fractions[it] * (slots - 1)).roundToInt() }.toSortedMap().map { (slot, ids) ->
        val mid = ids[ids.size / 2]
        DotColumn((slot + 0.5f) * width / slots, ids.minOf { levels[it] }, ids.maxOf { levels[it] }, colorAt(mid), mid)
    }
}

/** Draws [columns] as dots on a grid of [pitch]. */
fun DrawScope.drawDotColumns(columns: List<DotColumn>, pitch: Float, top: Float, bottom: Float, selectedX: Float? = null) {
    if (columns.isEmpty()) return
    val rows = max(2, ((bottom - top) / pitch).toInt())
    val step = (bottom - top) / rows
    // A sparse series gets bigger dots, so seven nights do not look like a scatter of dust.
    val xs = columns.map { it.x }
    val gap = if (xs.size > 1) (xs.max() - xs.min()) / (xs.size - 1) else pitch
    val r = min(step * 0.40f, max(gap * 0.40f, pitch * 0.26f))
    for (c in columns) {
        val picked = selectedX != null && abs(c.x - selectedX) < 0.5f
        val hue = if (picked) Aura.Lime else c.color
        val hi = (c.high.coerceIn(0f, 1f) * (rows - 1)).roundToInt()
        val lo = (c.low.coerceIn(0f, 1f) * (rows - 1)).roundToInt()
        for (row in 0 until rows) {
            val at = Offset(c.x, bottom - (row + 0.5f) * step)
            when {
                row in lo..hi -> drawCircle(hue, if (row == hi) r else r * 0.86f, at)
                row < lo -> drawCircle(hue, r * 0.55f, at, alpha = if (picked) 0.6f else 0.30f)
                picked -> drawCircle(Color.White, r * 0.35f, at, alpha = 0.35f)
                else -> drawCircle(Color.White, r * 0.35f, at, alpha = 0.09f)
            }
        }
    }
}

// MARK: - Rulers

/**
 * A scale of ticks from [x0] to [x1]. Ticks grow towards [fraction], which carries a lime tick and a
 * small triangle under it. [goal] is the range to aim for, drawn as brighter ticks.
 */
fun DrawScope.tickRuler(
    x0: Float, x1: Float, bottom: Float, height: Float, fraction: Float?, goal: ClosedFloatingPointRange<Float>? = null,
    ink: Color = Color.White, n: Int = ((x1 - x0) / (6.2f * density)).toInt().coerceAtLeast(8),
) {
    val at = fraction?.let { (it.coerceIn(0f, 1f) * (n - 1)).roundToInt() }
    for (i in 0 until n) {
        val x = x0 + (x1 - x0) * i / (n - 1)
        val near = if (at == null) 0f else (1f - abs(i - at) / 7f).coerceAtLeast(0f)
        val h = height * (0.42f + 0.40f * near * near + if (i == at) 0.18f else 0f)
        val p = i.toFloat() / (n - 1)
        val a = when {
            i == at -> 1f
            goal != null && p in goal -> 0.95f
            at != null && i < at -> 0.62f
            else -> 0.26f
        }
        drawRoundRect(
            if (i == at) Aura.Lime else ink, Offset(x - (if (i == at) 1.6f else 0.9f) * density, bottom - h),
            Size((if (i == at) 3.2f else 1.8f) * density, h), CornerRadius(1.6f * density), alpha = a,
        )
    }
    if (at != null) triangle(x0 + (x1 - x0) * at / (n - 1), bottom + 5 * density, Aura.Lime)
}

/** A small marker pointing up at [x]. */
fun DrawScope.triangle(x: Float, y: Float, color: Color, half: Float = 4.6f) {
    val s = half * density
    drawPath(Path().apply { moveTo(x, y); lineTo(x + s, y + s * 1.6f); lineTo(x - s, y + s * 1.6f); close() }, color)
}

/** Two waves crossing, for heart readings. The left end fades in; the right end settles on the value. */
fun DrawScope.crossingWaves(x0: Float, x1: Float, y: Float, amp: Float, cycles: Float, phase: Float, color: Color = Aura.Lime) {
    val n = 90
    for (k in 0..1) {
        val path = Path()
        for (i in 0..n) {
            val u = i / n.toFloat()
            val envelope = kotlin.math.sin(u * Math.PI).toFloat()
            val yy = y + kotlin.math.sin(u * cycles * 2 * Math.PI + phase + k * Math.PI).toFloat() * amp * envelope
            if (i == 0) path.moveTo(x0, yy) else path.lineTo(x0 + (x1 - x0) * u, yy)
        }
        drawPath(
            path, androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 0.35f to color, 1f to color, startX = x0, endX = x1),
            style = androidx.compose.ui.graphics.drawscope.Stroke(2.2f * density, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
}
