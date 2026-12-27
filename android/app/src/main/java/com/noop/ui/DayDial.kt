package com.noop.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noop.R
import com.noop.data.DailyMetric
import com.noop.data.HrBucket
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/** A quarter of an hour on the dial. */
internal const val SLOT_SEC = 900L
internal const val SLOTS = 96

/** What one quarter of an hour was. [Before] is sleep from the evening before, shown where the clock puts it. */
internal enum class SlotKind { Ahead, Awake, Asleep, Before, Workout }

/** One day around the clock, from midnight at the top. [now] is null on a day that is over. [read] is false until the stored day is in. */
internal class DayMarks(val start: Long, val now: Long?, val sleep: LongRange?, val workouts: List<LongRange>, val heart: List<HrBucket>, val read: Boolean = true) {
    private val zone = ZoneId.systemDefault()
    private val midnight = Instant.ofEpochSecond(start).atZone(zone).toLocalDate().atStartOfDay()

    val slots: List<SlotKind> = List(SLOTS) { i ->
        // By the clock on the wall, as the hand goes: a day that changes to summer time has 23 hours.
        val from = midnight.plusSeconds(i * SLOT_SEC).atZone(zone).toEpochSecond()
        val slot = from until from + SLOT_SEC
        fun LongRange.meets(r: LongRange) = first <= r.last && last >= r.first
        when {
            workouts.any { it.meets(slot) } -> SlotKind.Workout
            sleep?.meets(slot) == true -> SlotKind.Asleep
            sleep?.meets(slot.first - 86_400..slot.last - 86_400) == true -> SlotKind.Before
            now != null && from > now -> SlotKind.Ahead
            else -> SlotKind.Awake
        }
    }

    /** Heart rate per slot, from 0 at the day's lowest to 1 at its highest. Null where nothing was measured. */
    val pulse: List<Float?> = run {
        val by = heart.associateBy { (Instant.ofEpochSecond(it.bucket).atZone(zone).toLocalTime().toSecondOfDay() / SLOT_SEC).toInt() }
        val low = heart.minOfOrNull { it.avgBpm } ?: 0.0
        val span = ((heart.maxOfOrNull { it.avgBpm } ?: 0.0) - low).coerceAtLeast(1.0)
        List(SLOTS) { i -> by[i]?.let { ((it.avgBpm - low) / span).toFloat() } }
    }
}

/** How many days of history reach back to the night before the day that starts at [start]. */
internal fun daysBack(start: Long, now: Long = System.currentTimeMillis() / 1000): Int = ((now - start).coerceAtLeast(0) / 86_400).toInt() + 2

/** Reads the night, the workouts and the heart rate of [day]. Follows every sync. */
@Composable
internal fun rememberDayMarks(vm: AppViewModel, days: List<DailyMetric>, day: LocalDate, synced: Long?): DayMarks {
    val zone = remember { ZoneId.systemDefault() }
    val start = remember(day) { day.atStartOfDay(zone).toEpochSecond() }
    val next = remember(day) { day.plusDays(1).atStartOfDay(zone).toEpochSecond() }
    fun clock() = (System.currentTimeMillis() / 1000).takeIf { it in start until next }
    return produceState(DayMarks(start, clock(), null, emptyList(), emptyList(), read = false), days, day, synced) {
        // Another day starts empty; the old day's marks must not stand under the new date.
        if (value.start != start) value = DayMarks(start, clock(), null, emptyList(), emptyList(), read = false)
        while (true) {
            val now = clock()
            val end = now ?: (next - 1)
            val sleep = runCatching {
                mainSleepSpan(
                    // Imported nights and the strap's own. A day's night is the one it wakes from.
                    vm.repo.allSleepSessionsUnion(vm.activeStrapId, daysBack(start)).filter { it.endTs in start..end },
                    vm.repo.habitualMidsleepSec(vm.activeStrapId),
                )
            }.getOrNull()
            val workouts = runCatching {
                vm.repo.workoutsAllSources(vm.deviceId, start - 6 * 3600L, end).filter { it.startTs <= end && it.endTs >= start }
            }.getOrDefault(emptyList())
            val heart = runCatching { vm.repo.hrBucketsUnion(vm.activeStrapId, start, end, SLOT_SEC) }.getOrDefault(emptyList())
            value = DayMarks(start, now, sleep?.let { it.first..it.second }, workouts.map { it.startTs..it.endTs }, heart)
            // Scoring saves the day's row a moment before the times of its night.
            val nightToCome = sleep == null && days.any { it.day == day.toString() && it.totalSleepMin != null }
            if (now == null) break
            delay(if (nightToCome) 5_000 else SLOT_SEC * 1000 / 3)
        }
    }.value
}

private val dialWorkout = Color(0xFFFFB066)

/**
 * The day on one dial. The ring is the clock, midnight at the top: big dots are sleep, orange dots are
 * workouts, small dots are the rest of the day so far. The rays inside it are heart rate. The middle holds
 * one of [scores]; the beads under the dial choose which. The four corners lead to what belongs to the moment.
 */
@Composable
internal fun DayDial(scores: List<ScoreCardModel>, marks: DayMarks, bedtime: Long?, onCoach: (() -> Unit)?, onLive: () -> Unit, onTrends: () -> Unit) {
    var focus by rememberSaveable { mutableIntStateOf(1) }
    val m = scores[focus.coerceIn(scores.indices)]
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            BoxWithConstraints(Modifier.widthIn(max = 336.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = maxWidth
                // The scores stand in the order of the beads, so pulling the dial left brings the one on the right.
                val last = scores.lastIndex
                DaySwipe(m, last - focus.coerceIn(scores.indices), last, { focus = last - it }) { Dial(it, marks, bedtime, side) }
            }
            if (onCoach != null) RoundButton(Icons.Filled.AutoAwesome, uiString(R.string.nav_coach), Modifier.align(Alignment.TopStart), onClick = onCoach)
            m.onInfo?.let { RoundButton(Icons.Outlined.Info, m.infoLabel, Modifier.align(Alignment.TopEnd), onClick = it) }
            RoundButton(Icons.Filled.FavoriteBorder, uiString(R.string.action_live_hr), Modifier.align(Alignment.BottomStart), onClick = onLive)
            RoundButton(Icons.Outlined.BarChart, uiString(R.string.nav_trends), Modifier.align(Alignment.BottomEnd), onClick = onTrends)
        }
        Legend(marks, bedtime)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scores.forEachIndexed { i, s -> ScoreBead(s, i == focus, Modifier.weight(1f)) { focus = i } }
        }
    }
}

@Composable
private fun Dial(m: ScoreCardModel, marks: DayMarks, bedtime: Long?, side: androidx.compose.ui.unit.Dp) {
    val turn = pointerTurn(if (marks.read) 1f else null, key = marks.start)
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val label = remember(density) {
        AuraFonts.paint(context, with(density) { 13.sp.toPx() }, Color.White.copy(alpha = 0.7f)).apply { textAlign = Paint.Align.CENTER }
    }
    val spoken = listOf(m.title, m.value?.let(m.format) ?: m.emptyTitle, m.status).joinToString(", ")
    Box(
        Modifier.size(side).trackBounds { bounds = it }.liquidPress(press).clip(CircleShape)
            .clickable(press, indication = null, enabled = m.onOpen != null, onClickLabel = m.openLabel, role = Role.Button) {
                CardMorph.tap(bounds, m.preset, m.value?.let(m.format)); m.onOpen?.invoke()
            }
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().aura(m.preset, radius = side / 2))
        Canvas(Modifier.fillMaxSize()) { clock(marks, bedtime, turn, label) }
        Column(Modifier.size(side * 0.5f).graphicsLayer { alpha = if (m.dimmed) 0.8f else 1f }, Arrangement.Center, Alignment.CenterHorizontally) {
            if (m.value != null) {
                val text = m.format(animatedValue(m.value))
                Text(m.title, style = AuraType.cardTitle, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                Text(text, style = AuraType.dot(if (text.length > 2) 58f else 76f), color = Color.White, maxLines = 1, softWrap = false)
                Text(m.status, style = NoopType.headline, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (m.note != null) AutoSizeValue(m.note, style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = side * 0.42f))
            } else {
                Text(m.title, style = AuraType.cardTitle, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                Text(m.emptyTitle, style = NoopType.title2, color = Color.White, textAlign = TextAlign.Center)
                if (m.emptyDetail != null) Text(m.emptyDetail, style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
            }
        }
    }
}

/** [turn] runs from 0 to 1 while the hand goes from midnight to its place. The day appears behind it. */
private fun DrawScope.clock(marks: DayMarks, bedtime: Long?, turn: Float, label: Paint) {
    val d = density
    val ring = size.minDimension / 2 - 17 * d
    val floor = ring - 40 * d
    fun at(slot: Float, r: Float): Offset {
        val a = 2 * PI * slot / SLOTS - PI / 2
        return Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
    }
    val zone = ZoneId.systemDefault()
    fun slotOf(sec: Long) = Instant.ofEpochSecond(sec).atZone(zone).toLocalTime().toSecondOfDay() / SLOT_SEC.toFloat()
    val hand = (marks.now?.let(::slotOf) ?: SLOTS.toFloat()) * turn
    marks.slots.forEachIndexed { i, real ->
        val passed = turn >= 1f || i < hand
        val kind = if (passed) real else SlotKind.Ahead
        val (r, alpha) = when (kind) {
            SlotKind.Asleep -> 4.2f to 1f
            SlotKind.Before -> 4.2f to 0.45f
            SlotKind.Workout -> 4.8f to 1f
            SlotKind.Awake -> 1.9f to 0.8f
            SlotKind.Ahead -> 1.3f to 0.35f
        }
        drawCircle(if (kind == SlotKind.Workout) dialWorkout else Color.White, r * d, at(i + 0.5f, ring), alpha = alpha)
        val p = marks.pulse[i]?.takeIf { passed } ?: return@forEachIndexed
        drawLine(Color.White, at(i + 0.5f, floor), at(i + 0.5f, floor + (2 + 24 * p) * d), 2.2f * d, StrokeCap.Round, alpha = 0.45f + 0.5f * p)
    }
    for (h in 0 until 24 step 6) at(h * 4f, floor - 15 * d).let { drawContext.canvas.nativeCanvas.drawText(h.toString(), it.x, it.y + label.textSize * 0.35f, label) }
    fun pointer(slot: Float, inner: Float) = drawLine(Aura.Lime, at(slot, ring - inner * d), at(slot, ring + 9 * d), 3.2f * d, StrokeCap.Round)
    if (marks.now != null || turn < 1f) pointer(hand, 40f)
    bedtime?.let { pointer(slotOf(it), 7f) }
}

/** What the dots mean, for the kinds that are on the dial today. */
@Composable
private fun Legend(marks: DayMarks, bedtime: Long?) {
    val context = LocalContext.current
    val items = listOfNotNull(
        if (marks.sleep != null) Color.White to uiString(R.string.dial_asleep) else null,
        if (marks.workouts.isNotEmpty()) dialWorkout to uiString(R.string.dial_workout) else null,
        bedtime?.let {
            Aura.Lime to uiString(R.string.dial_bed, clockTimeLabel(it, ClockPrefs.uses24Hour(context)))
        },
    )
    if (items.isEmpty()) return
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items.forEach { (color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).background(color, CircleShape))
                Text(text, style = NoopType.footnote, color = Palette.textSecondary, maxLines = 1)
            }
        }
    }
}

/** One score under the dial: its number and name. The chosen one carries its colour and sits in the dial. */
@Composable
private fun ScoreBead(m: ScoreCardModel, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val shape = remember { Squircle(30.dp) }
    val press = remember { MutableInteractionSource() }
    val ink = if (on) Color.White else Palette.textPrimary
    Column(
        modifier.heightIn(min = 76.dp).liquidPress(press).then(if (on) Modifier.aura(m.preset, radius = 30.dp) else Modifier.matteGlass(shape))
            .selectable(on, press, indication = null, role = Role.Tab, onClick = onPick)
            .drawBehind { dotProgress(18 * density, size.width - 18 * density, size.height - 12 * density, 14, m.fraction.toFloat().coerceIn(0f, 1f), ink) }
            .padding(start = 8.dp, top = 10.dp, end = 8.dp, bottom = 20.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(m.value?.let(m.format) ?: "--", style = AuraType.dot(24f), color = ink, maxLines = 1)
        AutoSizeValue(m.title, style = NoopType.footnote, color = if (on) Color.White else Palette.textSecondary)
    }
}

/** A daily practice as a card: today's minutes, or the session to start with while there are none. */
@Composable
internal fun PracticeTile(m: ScoreCardModel, modifier: Modifier) {
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val f = animatedValue(m.fraction).toFloat()
    Column(
        modifier.height(Metrics.halfCardHeight).trackBounds { bounds = it }.liquidPress(press).aura(m.preset, radius = Metrics.cardRadius)
            .clickable(press, indication = null, onClickLabel = m.openLabel, role = Role.Button) { CardMorph.tap(bounds, m.preset, m.value?.let(m.format)); m.onOpen?.invoke() }
            .drawBehind { practiceArt(m.art, f) }.padding(horizontal = 22.dp, vertical = 20.dp).semantics(mergeDescendants = true) {},
    ) {
        Text(m.title, style = AuraType.cardTitle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (m.value != null) {
            Text(m.format(m.value), style = AuraType.dot(48f), color = Color.White, maxLines = 1)
            Text(m.status, style = NoopType.footnote, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
        } else {
            Text(m.emptyTitle, style = NoopType.headline, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            if (m.emptyDetail != null) Text(m.emptyDetail, style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
        }
    }
}
