package com.noop.ui

import com.noop.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Lets a child draw past the screen's side padding, edge to edge. */
fun Modifier.bleed(side: Dp = Metrics.screenPadding): Modifier = layout { measurable, constraints ->
    val extra = side.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

/** Counts up to [value] when it first appears. Jumps straight there when motion is off. */
@Composable
fun animatedValue(value: Double, instant: Boolean = false): Double {
    val still = rememberPoseStill()
    val v by animateFloatAsState(value.toFloat(), if (still || instant) tween(0) else tween(900, easing = Motion.easeOut), label = "value")
    return v.toDouble()
}

enum class ScoreArt { Breath, Bloom }

/** One score or practice on the Now page. A null [value] shows [emptyTitle] and [emptyDetail] instead. */
class ScoreCardModel(
    val title: String,
    val preset: AuraPreset,
    val value: Double?,
    val fraction: Double,
    val format: (Double) -> String,
    val emptyTitle: String,
    val emptyDetail: String?,
    val status: String,
    val note: String?,
    val art: ScoreArt = ScoreArt.Breath,
    val dimmed: Boolean = false,
    val infoLabel: String = "",
    val openLabel: String,
    val onInfo: (() -> Unit)? = null,
    val onOpen: (() -> Unit)?,
)

/** The moving figure in the lower corner of a practice card, inside a ring that fills with the day's goal. */
internal fun DrawScope.practiceArt(art: ScoreArt, f: Float) = scale(0.82f, Offset(size.width, size.height)) {
    val d = density
    val c = Offset(size.width - 54 * d, size.height - 54 * d)
    when (art) {
        ScoreArt.Breath -> {
            // Rings that swell and sink like one slow breath.
            val lungs = 0.5f + 0.5f * sin(AuraClock.time * 0.62f)
            for (k in 0 until 3) dottedCircle(c, (12 + 6 * k + (2 + 2 * k) * lungs) * d, 0.8f - 0.15f * k)
        }
        ScoreArt.Bloom -> bloom(c, 14 * d, AuraClock.time * 0.05f, 0.85f)
    }
    goalRing(c, 38 * d, f, n = 32)
}

/** A ring of dots that fills clockwise, with a lime dot at the reading. */
internal fun DrawScope.goalRing(c: Offset, radius: Float, f: Float, n: Int = 48) {
    val last = (f * n).roundToInt()
    for (i in 0 until n) {
        val a = 2 * PI * i / n - PI / 2
        val at = Offset(c.x + radius * cos(a).toFloat(), c.y + radius * sin(a).toFloat())
        val mark = f > 0f && i == last % n
        drawCircle(if (mark) Aura.Lime else Color.White, (if (mark) 4f else if (i < last) 2.4f else 1.1f) * density, at, alpha = if (mark || i < last) 1f else 0.45f)
    }
}

/** Eight dotted petals around a centre, turning by [turn] radians. */
internal fun DrawScope.bloom(c: Offset, radius: Float, turn: Float, alpha: Float = 0.6f) {
    for (k in 0 until 8) {
        val a = turn + k * PI.toFloat() / 4
        dottedCircle(Offset(c.x + radius * 0.78f * cos(a), c.y + radius * 0.78f * sin(a)), radius * 0.78f, alpha)
    }
    drawCircle(Color.White, 3 * density, c)
}

// MARK: - Bento tiles

/**
 * One tile in the Today metric grid. A tile with a [goal] shows how much of it is done. Any other shows
 * the last seven readings in [spark].
 */
class BentoTile(
    val key: String,
    val label: String,
    val value: String,
    val unit: String,
    val fraction: Double?,
    val caption: String?,
    val spark: List<Double>,
    val tint: Color,
    val hasValue: Boolean,
    val goal: Boolean,
    val spoken: String,
    val onClick: (() -> Unit)?,
)

/**
 * Tiles in groups of three: one tall and two short, swapping sides each time. A leftover pair sits side
 * by side and a leftover single takes the full width, so there is never an empty cell.
 */
@Composable
fun BentoGrid(tiles: List<BentoTile>, detailed: Boolean) {
    val gap = Metrics.gap
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        if (detailed) {
            tiles.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    pair.forEach { BentoTileView(it, tall = true, detailed = true, Modifier.weight(1f).height(Metrics.halfCardHeight)) }
                }
            }
            return@Column
        }
        tiles.chunked(3).forEachIndexed { row, group ->
            if (group.size == 3) {
                Row(Modifier.height(212.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    val tall = @Composable { m: Modifier -> BentoTileView(group[0], tall = true, detailed = false, m) }
                    val pair = @Composable { m: Modifier ->
                        Column(m, verticalArrangement = Arrangement.spacedBy(gap)) {
                            BentoTileView(group[1], tall = false, detailed = false, Modifier.weight(1f).fillMaxWidth())
                            BentoTileView(group[2], tall = false, detailed = false, Modifier.weight(1f).fillMaxWidth())
                        }
                    }
                    val m = Modifier.weight(1f).fillMaxHeight()
                    if (row % 2 == 0) { tall(m); pair(m) } else { pair(m); tall(m) }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    val height = if (group.any { it.caption != null }) 212.dp.forText else Metrics.halfCardHeight
                    group.forEach { BentoTileView(it, tall = true, detailed = false, Modifier.weight(1f).height(height), low = height == Metrics.halfCardHeight) }
                }
            }
        }
    }
}

@Composable
private fun BentoTileView(t: BentoTile, tall: Boolean, detailed: Boolean, modifier: Modifier, low: Boolean = false) {
    val ink = Palette.textPrimary
    val group = LocalGroup.current
    val press = remember { MutableInteractionSource() }
    val f = pointerTurn(t.fraction?.toFloat(), sound = false)
    var bounds by remember { mutableStateOf<Rect?>(null) }
    Box(
        modifier
            .trackBounds { bounds = it }
            .then(if (t.onClick != null) Modifier.liquidPress(press) else Modifier)
            .frostedCardSurface()
            .then(if (t.onClick != null) Modifier.clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, group.hero); t.onClick.invoke() } else Modifier)
            .drawBehind {
                if (!t.hasValue || detailed) return@drawBehind
                if (!t.goal) return@drawBehind drawRecent(t.spark, tall, ink, if (t.caption != null) 48f else if (size.height > 190 * density) 74f else 56f)
                if (t.fraction == null) return@drawBehind
                if (tall) {
                    dotProgress(16 * density, size.width - 16 * density, size.height - 26 * density, 27, f)
                } else {
                    val c = Offset(size.width - 40 * density, size.height / 2)
                    val lit = (f * 32).roundToInt()
                    tickRing(c, 15 * density, 21 * density, 32) { i ->
                        if (i == min(lit, 31)) Tick(1f, Aura.Lime, 2f, 2f) else Tick(if (i < lit) 0.95f else 0.25f, ink, 1.4f)
                    }
                }
            }
            .semantics(mergeDescendants = true) { contentDescription = t.spoken },
    ) {
        Column(
            Modifier.fillMaxSize().padding(start = 20.dp, end = if (tall || !t.hasValue) 16.dp else 66.dp, top = if (tall) 22.dp else 15.dp, bottom = if (tall) 0.dp else 13.dp)
                .clearAndSetSemantics {},
        ) {
            AutoSizeValue(t.label, style = AuraType.cardTitle.copy(fontSize = if (tall) 17.sp else 15.sp), color = ink)
            Spacer(if (tall) Modifier.height(if (detailed) 10.dp else if (t.caption != null) 12.dp else if (low) 4.dp else 22.dp) else Modifier.weight(1f))
            Row(verticalAlignment = Alignment.Bottom) {
                if (t.hasValue) AutoSizeValue(t.value, style = AuraType.dot(if (tall) 44f else 32f), color = ink, modifier = Modifier.weight(1f, fill = false))
                else Text(t.value, style = if (tall) NoopType.subhead else NoopType.footnote, color = ink.copy(alpha = 0.7f), maxLines = if (tall) 4 else 2)
                if (t.unit.isNotEmpty() && t.hasValue) {
                    Text(t.unit, style = NoopType.subhead, color = ink.copy(alpha = 0.55f), modifier = Modifier.padding(start = 5.dp, bottom = 3.dp))
                }
            }
            if (t.caption != null && tall) {
                AutoSizeValue(t.caption, style = NoopType.caption, color = ink.copy(alpha = 0.6f))
            }
            if (tall && !detailed && !t.goal && t.spark.size >= 3) {
                Spacer(Modifier.weight(1f))
                AutoSizeValue(uiString(R.string.tile_last_seven), style = NoopType.caption, color = ink.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 14.dp))
            }
            if (detailed && t.spark.size >= 2) {
                Spacer(Modifier.weight(1f))
                Sparkline(values = t.spark, color = t.tint, modifier = Modifier.fillMaxWidth().height(40.dp))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The last seven readings as bars, the newest in lime: along the foot of a tall tile, or small at the end of a short one. */
private fun DrawScope.drawRecent(recent: List<Double>, tall: Boolean, ink: Color, rise: Float) {
    val seven = recent.takeLast(7)
    val lowest = seven.minOrNull() ?: return
    val spread = seven.max() - lowest
    if (seven.size < 3 || spread <= 0) return
    val x0 = if (tall) 20 * density else size.width - 66 * density
    val slot = (size.width - x0 - (if (tall) 20 else 18) * density) / 7
    val bottom = if (tall) size.height - 36 * density else size.height / 2 + 15 * density
    val room = if (tall) (rise - 22) * density else 30 * density
    seven.forEachIndexed { i, v ->
        val at = i + 7 - seven.size
        bar(x0 + (at + 0.5f) * slot, bottom, slot * 0.62f, bottom - room * (0.25f + 0.75f * ((v - lowest) / spread).toFloat()), if (i == seven.lastIndex) Aura.Lime else ink.copy(alpha = 0.55f))
    }
}
