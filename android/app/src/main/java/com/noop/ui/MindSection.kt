package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.data.DailyMetric
import com.noop.data.MoodStore
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.launch

// MARK: - Mind (mood check-in and what it goes together with)
//
// One check-in per local day, stored via MoodStore (source id "noop-mood", key "mood", value 1.0-5.0, overwrite on
// edit). The bars carry no good or bad colour: mood is self-knowledge, not a score.

private val MOOD_WORDS = listOf(R.string.mood_1, R.string.mood_2, R.string.mood_3, R.string.mood_4, R.string.mood_5)

/** Check-ins needed before mood is compared with anything (the same number as on iOS). */
private const val MIND_GATE_DAYS = 7

/** Shared verbatim footnote, identical on macOS/iOS; do not reword. */
private const val MIND_FOOTNOTE =
    "Self-tracking, not a clinical assessment. If low mood persists, talk to a " +
        "professional. You deserve support."

/** Today's mood on five bars, the last week below them, and what mood goes together with. */
@Composable
fun MindSection(vm: AppViewModel) {
    val days by vm.recentDays.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val store = remember { MoodStore(vm.repo) }
    var moods by remember { mutableStateOf<List<Pair<String, Double>>?>(null) }
    var seq by remember { mutableIntStateOf(0) }
    LaunchedEffect(seq) { moods = store.moodSeries() }
    val known = moods ?: return
    val today = MoodStore.todayKey()
    val links = remember(days, known) { if (known.size >= MIND_GATE_DAYS) buildMindCorrelations(days, known) else emptyList() }

    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        MoodCard(known.toMap(), today) { value -> scope.launch { store.setMood(today, value); seq++ } }
        if (links.isEmpty()) ExampleCard(uiString(R.string.mood_body), uiString(R.string.mood_need), steps = known.size.coerceAtMost(MIND_GATE_DAYS) to MIND_GATE_DAYS) {
            MoodLinks(listOf(MindLine(R.string.link_mood_sleep, 0.72, 21), MindLine(R.string.link_mood_hrv, 0.55, 21)))
        } else MoodLinks(links)
        Text(MIND_FOOTNOTE, style = NoopType.footnote, color = Palette.textTertiary)
    }
}

@Composable
private fun MoodCard(moods: Map<String, Double>, today: String, onPick: (Double) -> Unit) = AuraCard(LocalGroup.current.hero, gap = 16.dp) {
    val now = moods[today]?.roundToInt()
    val white = Color.White
    CardHead(uiString(R.string.l10n_mind_section_how_are_you_feeling_today_5667deff), Aura.Dawn)
    Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MOOD_WORDS.forEachIndexed { i, word ->
            val name = uiString(word)
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(Squircle(18.dp)).selectable(now == i + 1, role = Role.RadioButton) { onPick(i + 1.0) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            ) {
                Box(Modifier.fillMaxWidth().height((26 + 21 * i).dp).clip(Squircle(18.dp)).background(if (now == i + 1) Aura.Lime else white.copy(alpha = if (now == null) 0.42f else 0.24f)))
                AutoSizeValue(name, style = NoopType.footnote, color = white, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    Text(uiString(R.string.mood_pick), style = NoopType.footnote, color = white.copy(alpha = 0.8f))
    val week = (6L downTo 0L).map { LocalDate.now().minusDays(it) }
    val values = week.map { moods[it.toString()] }
    if (values.count { it != null } > 1) WeekBars(
        values, week.map { it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }, 6, 5.0, { it.roundToInt().toString() }, Modifier.fillMaxWidth().height(120.dp),
    )
}

@Composable
private fun MoodLinks(links: List<MindLine>) = NoopCard {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CardHead(uiString(R.string.mood_body))
        links.forEachIndexed { i, l ->
            if (i > 0) RowLine()
            LinkRow(uiString(l.title), l.r, l.n, linkIsClear(l.r, l.n))
        }
    }
}

// MARK: - Correlation math

/** A computed mood ↔ outcome line. */
private data class MindLine(@StringRes val title: Int, val r: Double, val n: Int)

/**
 * Up to three mood ↔ body lines over the cached daily metrics: HRV, recovery and
 * total sleep. A line only appears when Pearson r is computable over the day-aligned
 * pairs (≥3 overlapping days with variance) — no fabricated values.
 */
private fun buildMindCorrelations(
    days: List<DailyMetric>,
    mood: List<Pair<String, Double>>,
): List<MindLine> {
    fun line(@StringRes title: Int, series: List<Pair<String, Double>>): MindLine? {
        val c = MindCorrelationEngine.pearson(MindCorrelationEngine.alignByDay(mood, series))
            ?: return null
        return MindLine(title, c.r, c.n)
    }
    return listOfNotNull(
        line(R.string.link_mood_hrv, days.mapNotNull { d -> d.avgHrv?.let { d.day to it } }),
        line(R.string.link_mood_charge, days.mapNotNull { d -> d.recovery?.let { d.day to it } }),
        line(R.string.link_mood_sleep, days.mapNotNull { d -> d.totalSleepMin?.let { d.day to it } }),
    )
}

private data class MindCorrelation(val r: Double, val n: Int)

/** Same math as the Compare screen's engine — both are value-for-value ports of
 *  StrandAnalytics/CorrelationEngine.swift (kept private per file; there is no shared
 *  com.noop.analytics CorrelationEngine to import yet). */
private object MindCorrelationEngine {
    /** Inner-join two day-keyed series on the day key → (x, y) pairs sorted by day. */
    fun alignByDay(
        a: List<Pair<String, Double>>,
        b: List<Pair<String, Double>>,
    ): List<Pair<Double, Double>> {
        val mapA = HashMap<String, Double>()
        for ((day, v) in a) mapA[day] = v
        val mapB = HashMap<String, Double>()
        for ((day, v) in b) mapB[day] = v
        val common = mapA.keys.filter { mapB.containsKey(it) }.sorted()
        return common.map { mapA[it]!! to mapB[it]!! }
    }

    /** Pearson r over the pairs. Null when <3 pairs or either variable has zero variance. */
    fun pearson(xy: List<Pair<Double, Double>>): MindCorrelation? {
        val n = xy.size
        if (n < 3) return null
        val nD = n.toDouble()
        var sumX = 0.0
        var sumY = 0.0
        for (p in xy) { sumX += p.first; sumY += p.second }
        val meanX = sumX / nD
        val meanY = sumY / nD
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (p in xy) {
            val dx = p.first - meanX
            val dy = p.second - meanY
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        if (sxx <= 0.0 || syy <= 0.0) return null
        var r = sxy / (sqrt(sxx) * sqrt(syy))
        if (r > 1.0) r = 1.0
        if (r < -1.0) r = -1.0
        return MindCorrelation(r = r, n = n)
    }
}
