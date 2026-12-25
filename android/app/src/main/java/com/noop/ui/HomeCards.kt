package com.noop.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.noop.analytics.RestScorer
import com.noop.analytics.SleepDebt
import com.noop.data.DailyMetric
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Calendar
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
internal enum class PlanLevel(val wordRes: Int) {
    Easy(R.string.plan_easy), Steady(R.string.plan_steady), Push(R.string.plan_push);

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

// MARK: - Bedtime

/**
 * When to put the light out tonight. [sleepMin] is the sleep to aim for, [paybackMin] the part of it that makes up
 * for short nights. [mornings] is how many mornings the wake time comes from, 0 when an alarm sets it, and
 * [needNights] how many nights the sleep need comes from, 0 while it is the usual figure for an adult.
 */
internal data class BedtimePlan(val bedSec: Long, val wakeSec: Long, val sleepMin: Int, val paybackMin: Int, val mornings: Int = 0, val needNights: Int = 0)

private const val FALL_ASLEEP_MIN = 15
private const val MAX_PAYBACK_MIN = 60.0
/** One short night says little: only from the third night on is lost sleep added to tonight. */
internal const val PAYBACK_NIGHTS = 3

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

/** The next time any alarm rings, on the phone or on the strap. Null when none is set. */
internal fun nextAlarmSec(context: android.content.Context, strapOn: Boolean, strapMinute: Int): List<Long> {
    val phone = SmartAlarmStore.from(context)
    return listOfNotNull(
        if (phone.enabled) SmartAlarmScheduler.nextDeadline(Calendar.getInstance().apply { timeInMillis = phone.searchFromMs() }, phone.weekdays, phone.windowMinutes) { phone.targetFor(it) }?.timeInMillis?.div(1000) else null,
        if (strapOn) nextSmartAlarmEpochSec(strapMinute, NoopPrefs.smartAlarmWeekdays(context), nowMs = strapAlarmSearchFromMs(context), dayOverrides = NoopPrefs.smartAlarmDayOverrides(context)) else null,
    ).sorted()
}

/** What there is to say about tonight. No [plan] means no wake time to count back from. */
internal class Tonight(val plan: BedtimePlan?)

/** Works out tonight from the same sleep need and debt as the Rest screen. Null while it is still at it. */
@Composable
internal fun rememberTonight(viewModel: AppViewModel, days: List<DailyMetric>): Tonight? {
    val context = LocalContext.current
    val strapOn by viewModel.smartAlarmEnabled.collectAsStateWithLifecycle()
    val strapMinute by viewModel.smartAlarmMinutes.collectAsStateWithLifecycle()
    return produceState<Tonight?>(null, days, strapOn, strapMinute) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val sleeps = viewModel.repo.allSleepSessionsUnion(viewModel.activeStrapId, 60)
        val alarms = nextAlarmSec(context, strapOn, strapMinute)
        val midsleep = runCatching { viewModel.repo.habitualMidsleepSec(viewModel.activeStrapId) }.getOrNull()
        // Whole nights, as on the Night page: after a gap in the middle the strap stores a night in two parts.
        val ends = consistencyNightSpans(sleeps, midsleep).filter { (from, to) -> to > now.epochSecond - 14L * 86_400 && to - from > 3 * 3600 }.map { it.second }
        val wake = nextWakeSec(alarms, usualWakeMinute(ends, zone), now, zone)
        val nights = days.mapNotNull { it.totalSleepMin?.div(60.0) }.filter { it > 0 }
        val need = RestScorer.personalizedNeedHours(nights, null)
        val naps = napSleepMinutesByDay(sleeps, midsleep)
        val debt = SleepDebt.ledger(days.map { it.day to SleepDebt.creditedSleepMin(it.totalSleepMin, naps[it.day] ?: 0.0) }, needHours = need)
        value = Tonight(wake?.let {
            bedtimePlan(it, need * 60, if (debt.isDebt && debt.nightCount >= PAYBACK_NIGHTS) debt.magnitudeMin else 0.0)
                .copy(mornings = if (it in alarms) 0 else ends.size, needNights = if (nights.size < RestScorer.minNeedNights) 0 else nights.size)
        })
    }.value
}

/**
 * Tonight: when to go to bed, and the sum behind it, line by line, so it is plain that the time is worked out and
 * from what. Without a plan there is no wake time yet: the card says so and opens the alarm.
 */
@Composable
internal fun BedtimeCard(tonight: Tonight?, onOpen: () -> Unit) {
    val context = LocalContext.current
    val plan = tonight?.plan
    fun at(sec: Long) = clockTimeLabel(sec, ClockPrefs.uses24Hour(context))
    AuraCard(Aura.Dusk, onOpen = onOpen) {
        CardHead(uiString(R.string.bedtime_title), Aura.Dusk, arrow = true)
        if (plan == null) {
            Text(if (tonight == null) " " else uiString(R.string.bedtime_no_wake), style = NoopType.body, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 8.dp))
            return@AuraCard
        }
        Text(at(plan.bedSec), style = AuraType.dot(54f), color = Color.White, maxLines = 1, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        SumLine(uiString(if (plan.mornings == 0) R.string.bedtime_from_alarm else R.string.bedtime_from_mornings), if (plan.mornings == 0) null else uiString(R.string.bedtime_mornings, plan.mornings), at(plan.wakeSec))
        SumLine(uiString(R.string.bedtime_need), if (plan.needNights == 0) uiString(R.string.bedtime_need_usual, RestScorer.minNeedNights) else uiString(R.string.bedtime_nights, plan.needNights), "\u2212" + durationText((plan.sleepMin - plan.paybackMin).toDouble()))
        if (plan.paybackMin >= 5) SumLine(uiString(R.string.bedtime_short_nights), null, "\u2212" + durationText(plan.paybackMin.toDouble()))
        SumLine(uiString(R.string.bedtime_fall_asleep), null, "\u2212" + durationText((plan.wakeSec - plan.bedSec) / 60.0 - plan.sleepMin))
    }
}

/** One line of a sum: what it is, where it comes from, and the amount. */
@Composable
private fun SumLine(label: String, from: String?, amount: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = NoopType.subhead, color = Color.White)
            if (from != null) Text(from, style = NoopType.footnote, color = Color.White.copy(alpha = 0.75f))
        }
        Text(amount, style = NoopType.title2, color = Color.White, maxLines = 1)
    }
}

// MARK: - Notices

/** A one-line notice. The full explanation opens on tap, so it never pushes the day's cards down unasked. */
@Composable
fun NoticeRow(icon: ImageVector, tint: Color, title: String, detail: String, modifier: Modifier = Modifier, extra: String? = null, startOpen: Boolean = false) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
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
