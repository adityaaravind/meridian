package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.noop.data.LiftMuscle
import com.noop.data.LiftMuscle.*
import kotlin.math.abs
import kotlin.math.hypot

/** One dot of the figure: where it is, one unit wide and [FIGURE_HEIGHT] high, and the muscle it belongs to. */
internal class BodyDot(val x: Float, val y: Float, val muscle: LiftMuscle?)

private const val FIGURE_HEIGHT = 2.06f
private const val DOT_GAP = 0.034f

/** How far a point is from the line between two others. */
private fun off(x: Float, y: Float, x0: Float, y0: Float, x1: Float, y1: Float): Float {
    val t = (((x - x0) * (x1 - x0) + (y - y0) * (y1 - y0)) / ((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0))).coerceIn(0f, 1f)
    return hypot(x - x0 - t * (x1 - x0), y - y0 - t * (y1 - y0))
}

/** A person made of dots, seen from the [front] or the back. The two halves mirror each other, so only the distance from the middle counts. */
internal fun bodyDots(front: Boolean): List<BodyDot> {
    val out = ArrayList<BodyDot>()
    val cols = (1f / DOT_GAP).toInt() / 2
    var y = DOT_GAP
    while (y < FIGURE_HEIGHT) {
        for (c in -cols..cols) {
            val dx = abs(c * DOT_GAP)
            val part = part(dx, y, front) ?: continue
            out += BodyDot(0.5f + c * DOT_GAP, y, part.second)
        }
        y += DOT_GAP
    }
    return out
}

/** Null outside the body, else whether it carries a muscle and which. */
private fun part(dx: Float, y: Float, front: Boolean): Pair<Boolean, LiftMuscle?>? {
    if (hypot(dx / 0.078f, (y - 0.135f) / 0.105f) <= 1f) return false to null
    if (dx < 0.045f && y in 0.22f..0.31f) return true to if (front) neck else traps
    if (off(dx, y, 0.236f, 0.40f, 0.295f, 0.70f) < 0.052f && dx > 0.18f) return true to when {
        y < 0.47f -> if (front) sideDelts else rearDelts
        front -> biceps
        else -> triceps
    }
    if (off(dx, y, 0.295f, 0.70f, 0.345f, 1.00f) < 0.040f) return true to if (y < 0.95f) forearms else null
    val half = when {
        y < 0.30f || y > 1.02f -> 0f
        y < 0.38f -> 0.10f + (y - 0.30f) / 0.08f * 0.12f
        y < 0.78f -> 0.22f - (y - 0.38f) / 0.40f * 0.085f
        else -> 0.135f + (y - 0.78f) / 0.24f * 0.032f
    }
    if (dx <= half) return true to if (front) when {
        y < 0.36f -> traps
        y < 0.42f && dx > 0.13f -> frontDelts
        y < 0.56f -> chest
        dx < 0.072f -> abs
        y < 0.94f -> obliques
        else -> null
    } else when {
        y < 0.46f && dx < 0.11f -> traps
        y < 0.46f -> rearDelts
        y < 0.58f && dx < 0.12f -> upperBack
        y < 0.76f -> lats
        y < 0.90f -> lowerBack
        else -> glutes
    }
    if (off(dx, y, 0.088f, 1.05f, 0.105f, 1.46f) < 0.074f) return true to if (front) (if (dx < 0.055f && y < 1.30f) adductors else quads) else when {
        y < 1.12f && dx > 0.13f -> abductors
        y < 1.12f -> glutes
        else -> hamstrings
    }
    if (off(dx, y, 0.105f, 1.52f, 0.108f, 1.94f) < 0.047f) return true to if (y < 1.80f) calves else null
    return null
}

/** The body from both sides. The dots of a muscle grow and turn lime with its [sets]; at [full] sets they are at their brightest. */
@Composable
internal fun MuscleFigure(sets: Map<LiftMuscle, Double>, modifier: Modifier = Modifier, ink: Color = Color.White, full: Double = 10.0) {
    val sides = remember { listOf(bodyDots(true), bodyDots(false)) }
    Canvas(modifier) {
        val scale = minOf(size.height / FIGURE_HEIGHT, size.width / 2f)
        val left = (size.width - 2 * scale) / 2
        sides.forEachIndexed { side, dots ->
            for (d in dots) {
                val part = ((sets[d.muscle] ?: 0.0) / full).coerceIn(0.0, 1.0).toFloat()
                val at = Offset(left + (side + d.x) * scale, d.y * scale)
                if (part > 0f) drawCircle(lerp(ink, Aura.Lime, 0.45f + part * 0.55f), DOT_GAP * scale * (0.30f + 0.16f * part), at)
                else drawCircle(ink, DOT_GAP * scale * 0.24f, at, alpha = if (d.muscle == null) 0.22f else 0.36f)
            }
        }
    }
}
