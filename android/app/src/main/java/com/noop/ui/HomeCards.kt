package com.noop.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.alarm.SmartAlarmScheduler
import com.noop.alarm.SmartAlarmStore
import com.noop.analytics.ClockFormat
import com.noop.analytics.RestScorer
import com.noop.analytics.SleepDebt
import com.noop.data.DailyMetric
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

// MARK: - Score card gauges

/** Where one Charge word ends and the next begins, as fractions. Same steps as the words themselves. */
private val CHARGE_STEPS = floatArrayOf(0.25f, 0.50f, 0.70f, 0.88f, 1f)

/**
 * The Charge gauge: ticks that rise like a volume control, in five groups, one per word from Depleted to
 * Peak. Lit ticks are the charge you have; the lime tick is where you stand.
 */
fun DrawScope.chargeLevels(f: Float, x0: Float, x1: Float, bottom: Float, height: Float) {
    val n = 44
    val gap = 7 * density
    val step = (x1 - x0 - gap * (CHARGE_STEPS.size - 1)) / (n - 1)
    val at = (f * (n - 1)).roundToInt()
    for (i in 0 until n) {
        val p = i / (n - 1f)
        val x = x0 + i * step + CHARGE_STEPS.count { p >= it && it < 1f } * gap
        val here = i == at && f > 0f
        val h = height * (0.30f + 0.70f * p) + if (here) 9 * density else 0f
        val w = (if (here) 3.2f else 2f) * density
        drawRoundRect(if (here) Aura.Lime else Color.White, Offset(x - w / 2, bottom - h), Size(w, h), CornerRadius(w / 2), alpha = if (here || i < at) 1f else 0.28f)
        if (here) triangle(x, bottom + 6 * density, Aura.Lime)
    }
}

/**
 * The Effort gauge: a field of dots that fills from the left as the day's load builds. The lime outline
 * dots are the range to aim for today.
 */
fun DrawScope.effortField(f: Float, target: ClosedFloatingPointRange<Float>?, x0: Float, x1: Float, bottom: Float, rows: Int = 5) {
    val cols = 24
    val step = (x1 - x0) / (cols - 1)
    val lit = (f * cols * rows).roundToInt()
    for (c in 0 until cols) for (r in 0 until rows) {
        val at = Offset(x0 + c * step, bottom - r * step)
        val on = c * rows + r < lit
        val aim = target != null && (c + 0.5f) / cols in target
        drawCircle(if (aim) Aura.Lime else Color.White, step * if (on) 0.38f else if (aim) 0.24f else 0.15f, at, alpha = if (on) 1f else if (aim) 0.85f else 0.4f)
    }
}

// MARK: - Today's plan

/** How hard to train, in three steps that follow the same Charge bands as the target range. */
internal enum class PlanLevel(val wordRes: Int, val preset: AuraPreset) {
    Easy(R.string.plan_easy, Aura.Indigo), Steady(R.string.plan_steady, Aura.Moss), Push(R.string.plan_push, Aura.Effort);

    companion object {
        fun of(charge: Double?): PlanLevel? = when (optimalStrainRange(charge)?.low) {
            null -> null
            4 -> Easy
            10 -> Steady
            else -> Push
        }
    }
}

/** What is left of today's plan, in whole points of the scale on screen. */
internal fun planNote(effort: Double, low: Double, high: Double): Pair<Int, Int?> = when {
    effort < low -> R.string.plan_to_go to (low - effort).roundToInt().coerceAtLeast(1)
    effort <= high -> R.string.plan_reached to null
    else -> R.string.plan_over to null
}

/**
 * Today's plan: how hard to go, from Charge, and how much of it is done. [waiting] replaces the plan
 * while there is no Charge to plan from, and says what is missing.
 */
@Composable
fun PlanCard(charge: Double?, effort: Double?, waiting: String, onOpen: () -> Unit) {
    val scale = UnitPrefs.effortScale(LocalContext.current)
    val level = PlanLevel.of(charge)
    val target = optimalFractionRange(charge)
    val press = remember { MutableInteractionSource() }
    val f = animatedValue((effort ?: 0.0) / 100.0).toFloat()
    val preset = level?.preset ?: Aura.LampG
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    Column(
        Modifier.fillMaxWidth().trackBounds { bounds = it }.liquidPress(press).aura(preset, radius = 56.dp)
            .clickable(press, indication = null, role = Role.Button, onClickLabel = uiString(R.string.today_action_full_readiness)) { CardMorph.tap(bounds, preset); onOpen() }
            .padding(horizontal = 26.dp).padding(top = 20.dp, bottom = 22.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(uiString(R.string.plan_title), style = AuraType.cardTitle, color = Color.White)
        if (level == null || target == null) {
            Text(waiting, style = NoopType.body, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 8.dp))
            return@Column
        }
        val top = if (scale == EffortScale.WHOOP) 21.0 else 100.0
        val now = (effort ?: 0.0) / 100.0 * top
        val low = target.start * top
        val high = target.endInclusive * top
        val (note, count) = planNote(now, low, high)
        Text(uiString(level.wordRes), style = AuraType.dot(44f), color = Color.White, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
        Text(
            if (count != null) uiString(note, count) else uiString(note),
            style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f),
        )
        Box(
            Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp).drawBehind {
                tickRuler(2 * density, size.width - 2 * density, size.height - 13 * density, 34 * density, f, goal = target)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(uiString(R.string.plan_done, now.roundToInt()), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f))
            Text(uiString(R.string.plan_aim, low.roundToInt(), high.roundToInt()), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

// MARK: - Bedtime

/** When to put the light out tonight. [sleepMin] is the sleep to aim for, [paybackMin] the part of it that makes up for short nights. */
internal data class BedtimePlan(val bedSec: Long, val wakeSec: Long, val sleepMin: Int, val paybackMin: Int)

private const val FALL_ASLEEP_MIN = 15
private const val MAX_PAYBACK_MIN = 60.0

/** Counts back from [wakeSec]: the sleep you need, up to an hour of recent debt, and time to fall asleep. Rounded to five minutes, earlier. */
internal fun bedtimePlan(wakeSec: Long, needMin: Double, debtMin: Double): BedtimePlan {
    val payback = debtMin.coerceIn(0.0, MAX_PAYBACK_MIN).roundToInt()
    val sleep = needMin.roundToInt() + payback
    val bed = wakeSec - (sleep + FALL_ASLEEP_MIN) * 60L
    return BedtimePlan(Math.floorDiv(bed, 300L) * 300L, wakeSec, sleep, payback)
}

/** The next morning's wake time: the first alarm that is set for it, or else [usualMinute], the usual time. Null when neither is known. */
internal fun nextWakeSec(alarms: List<Long>, usualMinute: Int?, now: Instant, zone: ZoneId): Long? {
    val today = now.atZone(zone)
    // Until four in the morning, the night under way still ends today.
    val morning = today.toLocalDate().plusDays(if (today.hour < 4) 0 else 1)
    val from = morning.atTime(2, 0).atZone(zone).toEpochSecond()
    val to = morning.atTime(14, 0).atZone(zone).toEpochSecond()
    return alarms.filter { it in from..to && it > now.epochSecond }.minOrNull()
        ?: usualMinute?.let { morning.atTime(LocalTime.of(it / 60, it % 60)).atZone(zone).toEpochSecond() }
}

/** The middle of the recent wake times, as minutes after midnight. */
internal fun usualWakeMinute(endsSec: List<Long>, zone: ZoneId): Int? = endsSec
    .map { Instant.ofEpochSecond(it).atZone(zone).run { hour * 60 + minute } }
    .filter { it in 120..840 }.sorted().let { it.getOrNull(it.size / 2) }

/** Works out tonight from the same sleep need and debt as the Rest screen. Null until there is a wake time to count back from. */
@Composable
internal fun rememberBedtimePlan(viewModel: AppViewModel, days: List<DailyMetric>): BedtimePlan? {
    val context = LocalContext.current
    val strapOn by viewModel.smartAlarmEnabled.collectAsStateWithLifecycle()
    val strapMinute by viewModel.smartAlarmMinutes.collectAsStateWithLifecycle()
    return produceState<BedtimePlan?>(null, days, strapOn, strapMinute) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val sleeps = viewModel.repo.allSleepSessionsUnion(viewModel.activeStrapId, 60)
        val phone = SmartAlarmStore.from(context)
        val alarms = listOfNotNull(
            if (phone.enabled) SmartAlarmScheduler.nextDeadline(Calendar.getInstance().apply { timeInMillis = phone.searchFromMs() }, phone.weekdays, phone.windowMinutes) { phone.targetFor(it) }?.timeInMillis?.div(1000) else null,
            if (strapOn) nextSmartAlarmEpochSec(strapMinute, NoopPrefs.smartAlarmWeekdays(context), nowMs = strapAlarmSearchFromMs(context), dayOverrides = NoopPrefs.smartAlarmDayOverrides(context)) else null,
        )
        val ends = sleeps.filter { it.endTs > now.epochSecond - 14L * 86_400 && it.endTs - it.startTs > 3 * 3600 }.map { it.endTs }
        val wake = nextWakeSec(alarms, usualWakeMinute(ends, zone), now, zone)
        val need = RestScorer.personalizedNeedHours(days.mapNotNull { it.totalSleepMin?.div(60.0) }, null)
        val naps = napSleepMinutesByDay(sleeps, runCatching { viewModel.repo.habitualMidsleepSec(viewModel.activeStrapId) }.getOrNull())
        val debt = SleepDebt.ledger(days.map { it.day to SleepDebt.creditedSleepMin(it.totalSleepMin, naps[it.day] ?: 0.0) }, needHours = need)
        value = wake?.let { bedtimePlan(it, need * 60, if (debt.isDebt) debt.magnitudeMin else 0.0) }
    }.value
}

/** Tonight: when to go to bed, the night it leads to, and how the time was worked out. */
@Composable
internal fun BedtimeCard(plan: BedtimePlan, onOpen: () -> Unit) {
    val context = LocalContext.current
    val clock = remember { DateTimeFormatter.ofPattern(ClockFormat.hourMinutePattern(ClockPrefs.uses24Hour(context)), Locale.getDefault()) }
    fun at(sec: Long) = clock.format(Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault()))
    val press = remember { MutableInteractionSource() }
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val grow = animatedValue(1.0).toFloat()
    Column(
        Modifier.fillMaxWidth().trackBounds { bounds = it }.liquidPress(press).aura(Aura.Dusk, radius = 56.dp)
            .clickable(press, indication = null, role = Role.Button) { CardMorph.tap(bounds, Aura.Dusk); onOpen() }
            .padding(horizontal = 26.dp).padding(top = 20.dp, bottom = 22.dp).semantics(mergeDescendants = true) {},
    ) {
        Text(uiString(R.string.bedtime_title), style = AuraType.cardTitle, color = Color.White)
        Text(at(plan.bedSec), style = AuraType.dot(54f), color = Color.White, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        Box(
            Modifier.fillMaxWidth().padding(top = 12.dp).height(16.dp).drawBehind {
                val round = CornerRadius(size.height / 2)
                drawRoundRect(Color.White, size = Size(size.width * grow, size.height), cornerRadius = round, alpha = 0.45f)
                // The first part, in lime, is the extra sleep for recent short nights.
                val extra = plan.paybackMin * 60f / (plan.wakeSec - plan.bedSec)
                if (plan.paybackMin >= 10) drawRoundRect(Aura.Lime, size = Size(size.width * extra.coerceIn(0.06f, 1f) * grow, size.height), cornerRadius = round)
            },
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(uiString(R.string.bedtime_sleep, plan.sleepMin / 60, plan.sleepMin % 60), style = NoopType.subhead, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text(uiString(R.string.bedtime_wake, at(plan.wakeSec)), style = NoopType.subhead, color = Color.White, maxLines = 1)
        }
        if (plan.paybackMin >= 10) Text(uiString(R.string.bedtime_payback, plan.paybackMin), style = NoopType.footnote, color = Aura.Lime, modifier = Modifier.padding(top = 2.dp))
        Text(uiString(R.string.bedtime_why), style = NoopType.footnote, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 10.dp))
    }
}

// MARK: - Notices

/** A one-line notice. The full explanation opens on tap, so it never pushes the day's cards down unasked. */
@Composable
fun NoticeRow(icon: ImageVector, tint: Color, title: String, detail: String, modifier: Modifier = Modifier, extra: String? = null) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp)).frostedCardSurface(cornerRadius = 26.dp)
            .clickable(role = Role.Button) { open = !open }.animateContentSize()
            .padding(start = 18.dp, end = 44.dp, top = 15.dp, bottom = 15.dp)
            .semantics(mergeDescendants = true) { contentDescription = uiString(R.string.l10n_today_screen_state_title_state_detail_f5380609, title, detail) },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Text(title, style = NoopType.subhead, color = Palette.textPrimary, maxLines = if (open) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
        if (open) {
            Text(detail, style = NoopType.footnote, color = Palette.textSecondary)
            if (extra != null) Text(extra, style = NoopType.footnote, color = Palette.textTertiary)
        }
    }
}
