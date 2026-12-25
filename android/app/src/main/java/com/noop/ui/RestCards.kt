package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import kotlin.math.roundToInt

/** What the Rest hero shows for one night. [bed] and [woke] are clock times, null for a night without a session. */
internal data class RestNight(val label: String, val score: Double?, val asleepMin: Double?, val bed: String?, val woke: String?, val source: String)

/** The night in one card: a ring that fills to the score, the score, and when it ran. Swipe sideways for other nights. */
@Composable
internal fun RestHero(night: RestNight, index: Int, lastIndex: Int, onIndex: (Int) -> Unit) {
    DaySwipe(night, index, lastIndex, onIndex) { n ->
        val f = pointerTurn(n.score?.let { (it / 100).toFloat() })
        Box(
            Modifier.fillMaxWidth().height(Metrics.heroHeight).aura(Aura.Dusk, radius = Metrics.cardRadius)
                .drawBehind {
                    val c = Offset(size.width / 2, 172 * density)
                    val at = (f * 80).roundToInt()
                    tickRing(c, 116 * density, 134 * density, 80) { i ->
                        when {
                            i == at && f > 0f -> Tick(1f, Aura.Lime, 3.4f, 7f)
                            i < at -> Tick(1f, Color.White, 2f)
                            else -> Tick(0.24f, Color.White, 1.7f)
                        }
                    }
                    dottedCircle(c, 100 * density, 0.4f)
                }
                .semantics(mergeDescendants = true) {},
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(n.label, style = NoopType.subhead, color = Color.White.copy(alpha = 0.8f))
                // A night without a score still shows how long it was.
                Text(
                    if (n.score != null) n.score.roundToInt().toString() else durationText(n.asleepMin ?: 0.0),
                    style = AuraType.dot(if (n.score != null) 92f else 44f), color = Color.White, maxLines = 1,
                )
                Text(n.score?.let { sleepScoreWord(it) } ?: n.source, style = NoopType.title2, color = Color.White)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 30.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom,
            ) {
                HeroFact(uiString(R.string.l10n_sleep_screen_asleep_b9692bbe), n.bed ?: "--")
                HeroFact(uiString(R.string.rest_slept), n.asleepMin?.let { durationText(it) } ?: "--")
                HeroFact(uiString(R.string.l10n_sleep_screen_woke_cfbb59a8), n.woke ?: "--")
            }
        }
    }
}

/** A small label with its value under it, for the foot of a hero card. */
@Composable
internal fun HeroFact(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = NoopType.footnote, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        Text(value, style = NoopType.title2, color = Color.White, maxLines = 1)
    }
}

/** One row of the night: a dot per slice of time, lit where the night was in this stage. Spans are fractions of the night. */
internal fun DrawScope.stageDots(spans: List<Pair<Float, Float>>, color: Color) {
    val step = 6.4f * density
    val n = (size.width / step).toInt().coerceAtLeast(1)
    val slot = size.width / n
    for (i in 0 until n) {
        val from = i / n.toFloat()
        val to = (i + 1) / n.toFloat()
        val on = spans.any { (start, width) -> width.isFinite() && start.isFinite() && start < to && start + width > from }
        drawCircle(if (on) color else Color.White, if (on) slot * 0.42f else slot * 0.16f, Offset((i + 0.5f) * slot, size.height / 2), alpha = if (on) 1f else 0.35f)
    }
}

/** A stage's minutes as a row of dots. The lime tick is what is usual for you. */
internal fun DrawScope.typicalDots(fraction: Float, typical: Float?, color: Color) {
    val n = (size.width / (7.4f * density)).toInt().coerceAtLeast(2)
    val lit = (fraction * n).roundToInt()
    val slot = size.width / n
    for (i in 0 until n) drawCircle(if (i < lit) color else Color.White, slot * if (i < lit) 0.42f else 0.16f, Offset((i + 0.5f) * slot, size.height / 2), alpha = if (i < lit) 1f else 0.35f)
    if (typical != null) {
        val x = (typical * size.width).coerceIn(2 * density, size.width - 2 * density)
        drawLine(Aura.Lime, Offset(x, 0f), Offset(x, size.height), 3f * density, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}
