package com.noop.ui

import android.app.Activity
import android.graphics.Rect
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay

/**
 * Opens every page, scrolls it from top to bottom and checks each text on it: none cut off, none over another, none
 * outside its card or against the edge of the screen. `Tools/layout_check.sh` runs it and fails on any fault.
 *
 * It runs on whatever data the demo app holds, in the phone's font size and the app's language. It is part of the
 * debug build instead of an instrumented test, because the live backgrounds never stand still and a compose test rule
 * would wait for them for ever; reading the semantics tree needs no test library at all.
 */
internal object LayoutCheck {
    private const val TAG = "LayoutCheck"
    private const val OPEN_MS = 3_500L
    private const val SCROLL_MS = 700L
    private const val MAX_STEPS = 25
    private const val EDGE_DP = 12

    val routes = listOf(
        "today", "sleep", "move", "mind", "body", "touch", "insights", "stress", "strength", "intervals", "live", "workouts", "health",
        "trends", "breathe", "meditate", "more", "notifications", "settings", "smart_alarm",
    )

    private class Piece(val text: String, val full: Rect, val seen: Rect, val cut: Boolean, val floats: Boolean, val slides: Boolean)

    /** Writes one log line per fault and a last one with the count. */
    suspend fun run(activity: Activity, routes: List<String>, open: (String) -> Unit) {
        val screen = activity.window.decorView
        val density = activity.resources.displayMetrics.density
        var count = 0
        for (route in routes) {
            open(route)
            delay(OPEN_MS)
            val faults = LinkedHashSet<String>()
            var texts = 0
            for (step in 0..MAX_STEPS) {
                val nodes = root(screen)?.semanticsOwner?.getAllSemanticsNodes(mergingEnabled = false).orEmpty()
                val pieces = nodes.mapNotNull(::piece)
                texts += pieces.size
                faults += check(pieces, screen.width, density)
                if (!scroll(nodes, screen.height * 0.6f)) break
                delay(SCROLL_MS)
            }
            if (texts == 0) faults += "no text at all"
            faults.forEach { Log.w(TAG, "$route: $it") }
            count += faults.size
            Log.i(TAG, "$route looked at, $texts texts")
        }
        Log.i(TAG, "done, $count faults on ${routes.size} pages")
    }

    private fun check(all: List<Piece>, width: Int, density: Float): List<String> = buildList {
        val shown = all.filter { it.seen.width() > 0 && it.seen.height() > 0 }
        shown.forEach { p ->
            if (p.cut) add("cut off: \"${p.text}\"")
            if (p.slides) return@forEach
            if (p.full.width() > p.seen.width() + 2) add("runs out of its card: \"${p.text}\"")
            if (p.full.left < EDGE_DP * density || p.full.right > width - EDGE_DP * density) add("against the edge: \"${p.text}\"")
        }
        val still = shown.filter { !it.floats && it.full.height() == it.seen.height() }
        still.forEachIndexed { i, a ->
            still.drop(i + 1).forEach { b ->
                val w = min(a.full.right, b.full.right) - max(a.full.left, b.full.left)
                val h = min(a.full.bottom, b.full.bottom) - max(a.full.top, b.full.top)
                // Line boxes of large type may touch; a third of the smaller one is words over words.
                if (w > 4 * density && h > min(a.full.height(), b.full.height()) * 0.35f) add("over each other: \"${a.text}\" and \"${b.text}\"")
            }
        }
    }

    private fun piece(n: SemanticsNode): Piece? {
        // A list keeps the rows that scrolled away for reuse; they are in the tree with their last place.
        if (!n.layoutInfo.isPlaced) return null
        val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ")?.takeIf { it.isNotBlank() } ?: return null
        val at = n.positionInRoot
        val seen = n.boundsInRoot
        val layout = ArrayList<TextLayoutResult>()
        n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)
        val up = generateSequence(n) { it.parent }.toList()
        if (up.any { it.config.getOrNull(SemanticsProperties.TestTag) == EXAMPLE_TAG }) return null
        return Piece(
            text.take(60).replace('\n', ' '),
            Rect(at.x.toInt(), at.y.toInt(), at.x.toInt() + n.size.width, at.y.toInt() + n.size.height),
            Rect(seen.left.toInt(), seen.top.toInt(), seen.right.toInt(), seen.bottom.toInt()),
            cut = layout.any(::cutOff),
            floats = up.none { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null },
            slides = up.any { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null },
        )
    }

    /** A line that ends in dots, runs past its box, or did not get its place. A pixel or two is only rounding. */
    private fun cutOff(t: TextLayoutResult): Boolean =
        t.multiParagraph.didExceedMaxLines || t.multiParagraph.height > t.size.height + 2 ||
            (0 until t.lineCount).any { t.isLineEllipsized(it) || t.getLineRight(it) - t.getLineLeft(it) > t.size.width + 2 }

    /** Scrolls the page itself, the tallest list on it. False once it is at its end. */
    private fun scroll(nodes: List<SemanticsNode>, by: Float): Boolean {
        val list = nodes.filter { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }.maxByOrNull { it.size.height } ?: return false
        val range = list.config[SemanticsProperties.VerticalScrollAxisRange]
        if (range.value() >= range.maxValue()) return false
        return list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, by) ?: false
    }

    private fun root(v: View): RootForTest? =
        v as? RootForTest ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { root(g.getChildAt(it)) } }
}
