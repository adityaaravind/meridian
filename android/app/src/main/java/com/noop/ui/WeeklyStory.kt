package com.noop.ui

import android.content.Context
import android.content.Intent
import java.time.DayOfWeek
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.RestScorer
import com.noop.analytics.WeeklyDigest
import com.noop.analytics.WeeklyDigestEngine
import com.noop.analytics.WeeklyMetricSummary
import com.noop.data.DailyMetric
import com.noop.data.WhoopRepository
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class StoryKind(val titleRes: Int, val preset: AuraPreset) {
    BestNight(R.string.story_night, Aura.Rest),
    HardestDay(R.string.story_hardest, Aura.Effort),
    CalmestDay(R.string.story_calmest, Aura.Sage),
}

/** The day that stood out in a week. [week] holds Monday to Sunday, null where nothing was measured. */
internal class StoryDay(val kind: StoryKind, val index: Int, val week: List<Double?>) {
    val value: Double get() = week[index]!!
    val average: Double get() = week.filterNotNull().average()
}

/** Picks the best night, the hardest day and the calmest day. A week needs two readings before one can stand out. */
internal fun storyDays(weekStart: String, rest: Map<String, Double>, effort: Map<String, Double>, stress: Map<String, Double>): List<StoryDay> {
    val keys = (0..6).map { WeeklyDigestEngine.addDays(weekStart, it) }
    fun pick(kind: StoryKind, from: Map<String, Double>, lowest: Boolean = false): StoryDay? {
        val week = keys.map { from[it] }
        val measured = week.indices.filter { week[it] != null }
        if (measured.size < 2) return null
        return StoryDay(kind, if (lowest) measured.minBy { week[it]!! } else measured.maxBy { week[it]!! }, week)
    }
    return listOfNotNull(pick(StoryKind.BestNight, rest), pick(StoryKind.HardestDay, effort), pick(StoryKind.CalmestDay, stress, lowest = true))
}

/** The names of the days of the week that starts on [weekStart]. */
internal fun weekDays(weekStart: String, style: TextStyle): List<String> =
    (0..6).map { LocalDate.parse(weekStart).plusDays(it.toLong()).dayOfWeek.getDisplayName(style, Locale.getDefault()) }

/** What a full bar is worth, and how a day's number is written. */
private fun StoryKind.top() = if (this == StoryKind.CalmestDay) 3.0 else 100.0
private fun StoryKind.format(scale: EffortScale): (Double) -> String = when (this) {
    StoryKind.BestNight -> { v -> "${v.roundToInt()}" }
    StoryKind.HardestDay -> { v -> UnitFormatter.effortDisplay(v, scale) }
    StoryKind.CalmestDay -> { v -> String.format(Locale.getDefault(), "%.1f", v) }
}

/** What the bars count, in words. */
@Composable
private fun StoryKind.meaning(scale: EffortScale) = when (this) {
    StoryKind.BestNight -> uiString(R.string.story_means_sleep)
    StoryKind.HardestDay -> uiString(R.string.story_means_effort, UnitFormatter.effortScaleMax(scale))
    StoryKind.CalmestDay -> uiString(R.string.story_means_stress)
}

private suspend fun loadStory(repo: WhoopRepository, strapId: String, weekOffset: Int, scale: EffortScale): Pair<List<StoryDay>, WeeklyDigest> {
    val days: List<DailyMetric> = repo.daysMerged(strapId)
    val slept = runCatching {
        repo.resolvedSeries("sleep_performance", "my-whoop", "0000-00-00", "9999-99-99", strapDeviceId = strapId).values.associate { it.first to it.second }
    }.getOrDefault(emptyMap())
    val stress = runCatching { repo.metricSeries("my-whoop", "stress", "0000-01-01", "9999-12-31").associate { it.day to it.value } }.getOrDefault(emptyMap())
    val digest = buildWeeklyDigest(days, WeeklyDigestEngine.addDays(logicalDayKeyNow(), weekOffset * 7), effortDisplayFactor(scale), slept)
    val rest = days.mapNotNull { d -> (slept[d.day] ?: RestScorer.restFromDaily(d))?.let { d.day to it } }.toMap()
    val effort = days.mapNotNull { d -> d.strain?.let { d.day to it } }.toMap()
    return storyDays(digest.weekStart, rest, effort, stress) to digest
}

/** The Monday of this week and its first story in one line, for the note on Sunday. Null when the week has none. */
internal suspend fun storyNote(context: Context, repo: WhoopRepository, strapId: String): Pair<String, String>? {
    val scale = UnitPrefs.effortScale(context)
    val (cards, digest) = loadStory(repo, strapId, 0, scale)
    val d = cards.firstOrNull() ?: return null
    return digest.weekStart to uiString(R.string.say_week_fact, uiString(d.kind.titleRes), weekDays(digest.weekStart, TextStyle.FULL)[d.index], d.kind.format(scale)(d.value))
}

/** A notification asks for the story of a week with the day of its Monday. Kept until the pages are there to open it. */
internal object StoryLink {
    const val EXTRA = "story"
    val week = MutableStateFlow<Int?>(null)

    /** Any app can send this, so only a day of this week or an earlier one counts. Taken out, so turning the phone does not open it again. */
    fun take(intent: Intent) {
        offset(intent.getStringExtra(EXTRA), LocalDate.now())?.let { week.value = it }
        intent.removeExtra(EXTRA)
    }

    fun offset(day: String?, today: LocalDate): Int? {
        val from = runCatching { LocalDate.parse(day) }.getOrNull()?.with(DayOfWeek.MONDAY) ?: return null
        val back = ChronoUnit.WEEKS.between(from, today.with(DayOfWeek.MONDAY))
        return if (back in 0..520) -back.toInt() else null
    }
}

/**
 * The week so far on the home page: swipe through the best night, the hardest day and the calmest day. A new
 * week has nothing to compare yet, so until then it is last week's. Nothing is drawn without either.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeekRecapCard(vm: AppViewModel, days: List<DailyMetric>, onOpen: (Int) -> Unit) {
    val scale = UnitPrefs.effortScale(LocalContext.current)
    var shown by remember { mutableStateOf<Triple<Int, List<StoryDay>, String>?>(null) }
    LaunchedEffect(days) {
        shown = withContext(Dispatchers.Default) {
            listOf(0, -1).firstNotNullOfOrNull { week -> loadStory(vm.repo, vm.activeStrapId, week, scale).let { (cards, digest) -> if (cards.isEmpty()) null else Triple(week, cards, digest.weekStart) } }
        }
    }
    val (week, cards, weekStart) = shown ?: return
    val pager = rememberPagerState { cards.size }
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val preset = cards[pager.currentPage.coerceIn(cards.indices)].kind.preset
    Column(
        Modifier.fillMaxWidth().trackBounds { bounds = it }.liquidPress(press).aura(preset, radius = Metrics.cardRadius)
            .clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, preset); onOpen(week) }.padding(top = 22.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(uiString(if (week == 0) R.string.trends_this_week else R.string.trends_last_week), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(horizontal = 26.dp))
        HorizontalPager(pager) { page ->
            val d = cards[page]
            Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(uiString(d.kind.titleRes), style = NoopType.title2, color = Color.White)
                        AutoSizeValue(weekDays(weekStart, TextStyle.FULL)[d.index], style = AuraType.dot(30f), color = Color.White)
                    }
                    Text(d.kind.format(scale)(d.value), style = AuraType.dot(48f), color = Aura.Lime, maxLines = 1)
                }
                WeekBars(d.week, weekDays(weekStart, TextStyle.NARROW), d.index, d.kind.top(), d.kind.format(scale), Modifier.fillMaxWidth().height(116.dp))
                Text(d.kind.meaning(scale), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f), minLines = 1)
            }
        }
        PageDots(cards.size, pager.currentPage)
    }
}

/** Where you are among a few pages. */
@Composable
private fun PageDots(count: Int, at: Int) {
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        for (i in 0 until count) drawCircle(if (i == at) Color.White else Color.White.copy(alpha = 0.4f), (if (i == at) 3.6f else 2.6f) * density, Offset(center.x + (i - (count - 1) / 2f) * 14 * density, center.y))
    }
}

/** The card that opens the story, built like the week's scores above it: the first story, its day, its number. */
@Composable
internal fun StoryEntry(vm: AppViewModel, weekOffset: Int, onOpen: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val scale = UnitPrefs.effortScale(LocalContext.current)
    var first by remember { mutableStateOf<Pair<StoryDay, String>?>(null) }
    LaunchedEffect(weekOffset) {
        first = withContext(Dispatchers.Default) { loadStory(vm.repo, vm.activeStrapId, weekOffset, scale).let { (cards, digest) -> cards.firstOrNull()?.to(digest.weekStart) } }
    }
    Column(
        Modifier.fillMaxWidth().trackBounds { bounds = it }.liquidPress(press).aura(Aura.Orchid, radius = Metrics.cardRadius)
            .clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, Aura.Orchid); onOpen() }
            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(uiString(R.string.story_title), style = AuraType.cardTitle, color = Color.White)
                Text(
                    first?.let { (d, week) -> uiString(d.kind.titleRes) + "\n" + weekDays(week, TextStyle.FULL)[d.index] } ?: uiString(R.string.story_inside),
                    style = NoopType.footnote, color = Color.White.copy(alpha = 0.85f), minLines = 2,
                )
            }
            Text(first?.let { (d, _) -> d.kind.format(scale)(d.value) }.orEmpty(), style = AuraType.dot(46f), color = Color.White, maxLines = 1)
            Icon(Icons.Filled.ChevronRight, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            first?.let { (d, _) -> dotProgress(0f, size.width, size.height / 2, 44, (d.value / d.kind.top()).toFloat()) }
        }
    }
}

/** The week in a few full-screen cards: best night, hardest day, calmest day, and what changed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WeeklyStoryScreen(vm: AppViewModel, weekOffset: Int, onClose: () -> Unit) {
    val scale = UnitPrefs.effortScale(LocalContext.current)
    var story by remember { mutableStateOf<Pair<List<StoryDay>, WeeklyDigest>?>(null) }
    LaunchedEffect(weekOffset) { story = loadStory(vm.repo, vm.activeStrapId, weekOffset, scale) }
    val (cards, digest) = story ?: return
    val changes = digest.metrics.filter { it.thisWeek.n > 0 && it.weekOverWeek.previous.n > 0 }
    val count = cards.size + if (changes.isEmpty()) 0 else 1
    val pager = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage >= count - 1
    val context = LocalContext.current
    var pages by remember { mutableStateOf<Rect?>(null) }
    val side = 16.dp
    val sidePx = with(LocalDensity.current) { side.toPx() }
    Column(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(uiString(R.string.story_title), style = AuraType.screenTitle, color = Palette.textPrimary)
                Text(weekRangeLabel(digest), style = NoopType.subhead, color = Palette.textSecondary)
            }
            if (count > 0) RoundButton(Icons.Filled.IosShare, uiString(R.string.story_share), Modifier.padding(end = 10.dp)) {
                val card = pages?.let { Rect(it.left + sidePx, it.top, it.right - sidePx, it.bottom) }
                val picture = card?.let { RecapShare.picture(context, it, uiString(R.string.story_title), weekRangeLabel(digest)) }
                scope.launch { RecapShare.share(context, picture, digest.weekStart) }
            }
            RoundButton(Icons.Filled.Close, uiString(R.string.story_close)) { onClose() }
        }
        if (count == 0) {
            Text(uiString(R.string.story_empty), style = NoopType.body, color = Palette.textSecondary, modifier = Modifier.weight(1f).padding(24.dp))
        } else {
            HorizontalPager(pager, Modifier.weight(1f).onGloballyPositioned { pages = it.boundsInWindow() }, contentPadding = PaddingValues(horizontal = side), pageSpacing = 12.dp) { page ->
                if (page < cards.size) StoryCard(cards[page], digest.weekStart, scale) else ChangeCard(changes, scale)
            }
            PageDots(count, pager.currentPage)
        }
        AuraCta(
            uiString(if (last) R.string.story_done else R.string.story_next), Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            icon = if (last) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward,
        ) { if (last) onClose() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
    }
}

/** One day that stood out: its name, its number, and the whole week as bars with that day in lime. */
@Composable
private fun StoryCard(d: StoryDay, weekStart: String, scale: EffortScale) {
    val format = d.kind.format(scale)
    val text = format(d.value)
    Column(Modifier.fillMaxSize().aura(d.kind.preset, radius = Metrics.cardRadius).padding(horizontal = 30.dp, vertical = 36.dp).semantics(mergeDescendants = true) {}) {
        Text(uiString(d.kind.titleRes), style = NoopType.title2, color = Color.White.copy(alpha = 0.85f))
        AutoSizeValue(weekDays(weekStart, TextStyle.FULL)[d.index], style = AuraType.dot(38f), color = Color.White)
        Spacer(Modifier.weight(1f))
        Text(text, style = AuraType.dot(if (text.length > 3) 92f else 124f), color = Color.White, maxLines = 1, softWrap = false)
        Text(uiString(R.string.story_average, format(d.average)), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
        Spacer(Modifier.weight(1f))
        WeekBars(d.week, weekDays(weekStart, TextStyle.NARROW), d.index, d.kind.top(), format, Modifier.fillMaxWidth().height(190.dp))
        Text(d.kind.meaning(scale), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 8.dp))
    }
}

/** This week against the one before, a row per metric. Dots to the right of the mark are a change for the better. */
@Composable
private fun ChangeCard(changes: List<WeeklyMetricSummary>, scale: EffortScale) {
    Column(
        Modifier.fillMaxSize().aura(Aura.Orchid, radius = Metrics.cardRadius).padding(horizontal = 30.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(uiString(R.string.story_changed), style = AuraType.dot(34f), color = Color.White)
            Text(uiString(R.string.story_versus), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
        }
        changes.forEach { s ->
            val move = (abs(s.normalisedMove) * 12).roundToInt() * s.wowGoodness
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(uiString(s.metric.labelRes()), style = NoopType.headline, color = Color.White)
                        Text((if (s.wowDelta >= 0) "+" else "-") + deltaText(s), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
                    }
                    Text(meanText(s, scale).substringBefore(" /"), style = AuraType.dot(30f), color = Color.White, maxLines = 1)
                }
                Canvas(Modifier.fillMaxWidth().height(16.dp)) { pushDots(move, color = if (s.isRoughComparison) Color.White else if (move >= 0) Aura.Lime else Color(0xFFFF8A73)) }
            }
        }
        Text(uiString(R.string.story_better), style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f))
    }
}
