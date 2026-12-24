package com.noop.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import com.noop.analytics.SleepDebt
import com.noop.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noop.data.SleepSession
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// Sleep metric grid, debt ledger, stage comparison, trend cards + shared chart helpers.
// Extracted from SleepScreen.kt (behavioral no-op; pure UI code-motion).

/**
 * #today-hosted-cards: the "Night detail" metric grid rendered from the shared [SleepModel]. `internal` so
 * the Today host (TodayScreen) can render the SAME grid the Sleep tab does (a mirror, not a copy); lives
 * here so its [MetricGrid]/[SparkTile] siblings stay in-file. Twin of the iOS `NightDetailCard`. The Sleep
 * tab passes an [onMetricClick] to open per-metric detail; the Today host omits it (no detail sheet there),
 * so the tiles render read-only when hosted.
 */
@Composable
internal fun NightDetailHostCard(m: SleepModel, onMetricClick: (String) -> Unit = {}) {
    MetricGrid(m, onMetricClick = onMetricClick)
}

/** The night's other numbers. A percentage fills towards 100; the rest show where they sit among recent nights. */
@Composable
private fun MetricGrid(m: SleepModel, onMetricClick: (String) -> Unit = {}) {
    fun tile(key: String, label: String, metric: Metric, preset: AuraPreset, value: String, unit: String, goal: Boolean) = BentoTile(
        key = key, label = label, value = value, unit = unit, fraction = metric.latest?.let { (it / 100).coerceIn(0.0, 1.0) },
        caption = null, spark = metric.series, preset = preset, tint = Color.White, hasValue = metric.latest != null, goal = goal,
        spoken = "$label, $value $unit", onClick = { onMetricClick(key) },
    )
    fun percent(key: String, label: String, metric: Metric, preset: AuraPreset) =
        tile(key, label, metric, preset, metric.latest?.roundToInt()?.toString() ?: "--", "%", goal = true)
    BentoGrid(
        listOf(
            tile("sleep_debt", uiString(R.string.rest_short), m.sleepDebt, Aura.Heart, m.sleepDebt.latest?.let { durationText(it) } ?: "--", "", goal = false),
            percent("efficiency", uiString(R.string.rest_efficiency), m.efficiency, Aura.Moss),
            percent("consistency", uiString(R.string.rest_consistency), m.consistency, Aura.Indigo),
            tile(
                "hours_vs_needed", uiString(R.string.rest_slept_of, durationText((m.trendNeedHours.lastOrNull() ?: 8.0) * 60)), m.hoursVsNeeded, Aura.Rest,
                m.trendHours.lastOrNull()?.let { durationText(it * 60) } ?: "--", "", goal = true,
            ),
            percent("restorative", uiString(R.string.rest_restorative), m.restorative, Aura.Hrv),
            tile("respiratory", uiString(R.string.rest_breaths), m.respiratory, Aura.Resp, m.respiratory.latest?.let { String.format(Locale.getDefault(), "%.1f", it) } ?: "--", "", goal = false),
        ),
        detailed = false,
    )
}

// MARK: - 2b. Sleep-debt ledger (actionable next-night target)

/**
 * A recency-weighted estimate of unmet current need, surfaced with the raw per-night deltas.
 * Meeting base need plus displayed debt clears it; extra sleep does not create a positive bank.
 * History stays capped at 14 counted nights and no-data nights remain skipped.
 * Mirrors the macOS SleepDebtLedgerCard section-for-section. `internal` and keyed on the shared
 * [SleepModel] so the Today host (TodayScreen) can render the SAME view the Sleep tab does (a mirror,
 * not a copy); the nap-credited ledger is read from `m.sleepDebtLedger`, never recomputed here. Twin of
 * the iOS `SleepDebtLedgerCard`. (#242) (#today-hosted-cards)
 */
@Composable
internal fun SleepDebtLedgerHostCard(m: SleepModel) {
    val ledger = m.sleepDebtLedger
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SectionHeader(uiString(R.string.rest_debt))
        NoopCard(padding = Metrics.cardPadding, tint = Palette.restColor) {
            if (ledger.nightCount == 0) {
                Text(
                    uiString(R.string.l10n_sleep_screen_no_nights_with_sleep_data_yet_fa71b6b3),
                    style = NoopType.subhead,
                    color = Palette.textTertiary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Metrics.space14)) {
                    val behind = ledger.isDebt && ledger.magnitudeMin >= SleepDebt.ON_TARGET_BAND_MIN
                    Text(debtHeadline(ledger), style = AuraType.dot(44f), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(uiString(if (behind) R.string.debt_behind else R.string.debt_none, durationText(ledger.needMin)), style = NoopType.subhead, color = Palette.textSecondary)
                    val nights = ledger.nights.takeLast(7)
                    PeriodBars(
                        nights.map { it.day }, nights.map { (ledger.needMin + it.deltaMin) / 60 }, Color(0xFF9DB1FF), { String.format(Locale.getDefault(), "%.1f", it) },
                        fromZero = true, usual = ledger.needMin / 60, usualNote = R.string.debt_rule,
                    )
                }
            }
        }
    }
}

// MARK: - Stages (read-only latest-night host card)

/**
 * #today-hosted-cards: the READ-ONLY "Stages" card hosted in Today — the latest night's stage chart +
 * breakdown rendered from the shared [SleepModel] (the SAME stages the Sleep tab hero shows). Unlike the
 * Sleep tab hero it carries NONE of the interaction: no night ◀/▶ navigation, no wake-time edit, no nap
 * add/edit/delete — only the display is mirrored. It reuses the SAME StageTimeline / FilledHypnogram /
 * HypnogramWithAxis + StageBreakdownRows renderers the hero uses (each owns its own transient tap-
 * highlight), so the stage split can never diverge between the two surfaces. `internal` so the Today host
 * (TodayScreen) can render it; lives here so its private [StageTimeline] sibling is in-file. Twin of the
 * iOS `StagesCard`.
 *
 * NOTE (feature-level parity): the Kotlin [SleepModel] carries no session timestamps or nap blocks (those
 * ride [HeroNight]/[HeroDisplay] on the Sleep tab), so — unlike iOS, whose `SleepModel.night` carries the
 * session + source blocks — this card shows no clock-window row and no Main/Nap(s)/Total split. The stage
 * chart + breakdown is the shared data both platforms mirror.
 */
@Composable
internal fun StagesHostCard(m: SleepModel) {
    val s = m.stages
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        // Read-only header: the night's span label in the trailing slot — NO ◀/▶ nav controls.
        SectionHeader("Stages", overline = "Last night", trailing = m.clockLabel)
        // Verbatim of the Sleep tab Hero's stage-chart block, read from the shared model with a null
        // session window (no clock axis) and no motion strip — the fractions/segments are identical.
        val subtitle = "${durationText(s.total)} in bed · ${m.efficiencyText} efficiency" +
            (if (m.realSegments != null) " · approx. stages (on-device)" else "")
        val real = m.realSegments?.takeIf { it.size >= 2 }
        if (real != null) {
            val chartStyle = UnitPrefs.sleepChartStyle(LocalContext.current)
            val filledSegments = m.hypnogramSegments?.takeIf { it.size >= 2 }
            if (chartStyle != SleepChartStyle.CLASSIC && filledSegments != null) {
                SleepChartCard(
                    title = uiString(R.string.l10n_sleep_screen_stage_breakdown_e9b714f9),
                    subtitle = subtitle,
                    trailing = durationText(s.asleep),
                    tint = Palette.restColor,
                    // #1536: the stage LEGEND that used to sit here is gone, and the rows below now
                    // take the chart's ramp. Those two go together. The legend decoded the hypnogram
                    // above it, which is real work — but it listed the stages in a different order than
                    // the rows, and the rows were drawing FIXED theme tokens while the chart drew ramp
                    // colours, so on Oura/Garmin three things in one card disagreed. Making the rows
                    // ramp-aware leaves them naming and colouring every stage correctly, which IS the
                    // key; a separate legend above a correct key is the redundancy that was reported.
                    footer = { StageBreakdownRows(s, chartStyle.stagePalette) },
                ) {
                    FilledHypnogram(
                        segments = filledSegments,
                        onsetTs = null,
                        wakeTs = null,
                        filled = chartStyle.isFilled,
                        palette = chartStyle.stagePalette,
                    )
                }
            } else {
                SleepChartCard(
                    title = uiString(R.string.l10n_sleep_screen_stage_breakdown_e9b714f9),
                    subtitle = subtitle,
                    trailing = durationText(s.asleep),
                    tint = Palette.restColor,
                    footer = {},
                ) {
                    StageTimeline(
                        realSegments = real,
                        s = s,
                        onsetTs = null,
                        wakeTs = null,
                        motionEpochs = emptyList(),
                    )
                }
            }
        } else {
            SleepChartCard(
                title = uiString(R.string.l10n_sleep_screen_stage_breakdown_e9b714f9),
                subtitle = subtitle,
                trailing = durationText(s.asleep),
                tint = Palette.restColor,
                footer = { StageBreakdownRows(s) },
            ) {
                val segments = stageSegments(s)
                if (segments.isNotEmpty()) {
                    HypnogramWithAxis(stages = segments, onsetTs = null, wakeTs = null)
                } else {
                    Text(
                        uiString(R.string.l10n_sleep_screen_no_stage_breakdown_for_this_night_b74bf9c3),
                        style = NoopType.subhead,
                        color = Palette.textTertiary,
                    )
                }
            }
        }
    }
}

// MARK: - 3. Stages vs typical

/**
 * #today-hosted-cards: the "Stages vs typical" card — last night's Deep/REM/Light against the wearer's
 * personal per-stage means from the shared [SleepModel]. `internal` so the Today host (TodayScreen) can
 * render the SAME view the Sleep tab does (a mirror, not a copy); lives here so its StageRow/SleepHairline
 * siblings are in-file. Twin of the iOS `StagesVsTypicalCard`.
 */
@Composable
internal fun StagesVsTypicalHostCard(m: SleepModel) {
    val s = m.stages
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SectionHeader(uiString(R.string.rest_vs_usual))
        NoopCard(tint = Palette.restColor) {
            Column(verticalArrangement = Arrangement.spacedBy(Metrics.space14)) {
                StageRow("Deep", last = s.deep, typical = m.typicalDeepMin, color = Palette.sleepDeep)
                StageRow("REM", last = s.rem, typical = m.typicalRemMin, color = Palette.sleepREM)
                StageRow("Light", last = s.light, typical = m.typicalLightMin, color = Palette.sleepLight)
            }
        }
    }
}

@Composable
internal fun SleepHairline() {
    Box(modifier = Modifier.fillMaxWidth().height(Metrics.divider).background(Palette.hairline))
}

/** One stage bar: last-night minutes filled, with a vertical marker at the typical mean. */
@Composable
private fun StageRow(label: String, last: Double, typical: Double?, color: Color) {
    val scaleMax = max(last, typical ?: 0.0) * 1.18
    val scale = if (scaleMax > 0.0) scaleMax else 1.0
    val deltaText: String = run {
        if (typical == null || typical <= 0.0) {
            ""
        } else {
            val diff = last - typical
            val sign = if (diff >= 0) "+" else "−"
            "$sign${durationText(abs(diff))}"
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.space6)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = NoopType.subhead, color = Palette.textPrimary, modifier = Modifier.weight(1f))
            Text(durationText(last), style = AuraType.dot(26f), color = Palette.textPrimary)
            if (deltaText.isNotEmpty()) {
                Text(
                    deltaText,
                    style = NoopType.footnote,
                    color = Palette.textSecondary,
                    modifier = Modifier.padding(start = Metrics.space8),
                )
            }
        }
        // Track + last-night fill + typical marker.
        val fillFrac = (last / scale).coerceIn(0.0, 1.0).toFloat()
        val markerFrac = typical?.takeIf { it > 0.0 }?.let { (it / scale).coerceIn(0.0, 1.0).toFloat() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .semantics { contentDescription = uiString(R.string.l10n_sleep_screen_label_minutes_vs_your_typical_bar_b8f6a482, label) }
                .drawBehind { typicalDots(fillFrac, markerFrac, color) },
        )
    }
}

// MARK: - 4. 14-day asleep-hours trend

/**
 * #today-hosted-cards P1: the hosted "Asleep duration" card — the hours-asleep BarChart from [DurationTrend],
 * hours-only (no debt sub-chart, so no nap/session data needed), built from the pure [sleepDurationTrend].
 * `internal` so the Today host (TodayScreen) can render it; lives here so its SleepChartCard/BarChart siblings
 * are in-file. Twin of the iOS `AsleepDurationCard`.
 */
@Composable
internal fun AsleepDurationHostCard(hours: List<Double>, dates: List<String>) {
    val avg = hours.sleepAverageOrNull()
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SleepChartCard(
            title = uiString(R.string.l10n_sleep_screen_hours_asleep_06f68993),
            subtitle = "",
            trailing = avg?.let { String.format(Locale.US, "%.1fh", it) },
            tint = Palette.restColor,
            footer = {
                SleepChartFooter(
                    listOf(
                        uiString(R.string.stress_lowest) to (hours.minOrNull()?.let { String.format(Locale.US, "%.1f h", it) } ?: "—"),
                        uiString(R.string.stress_highest) to (hours.maxOrNull()?.let { String.format(Locale.US, "%.1f h", it) } ?: "—"),
                    ),
                )
            },
        ) {
            if (hours.isNotEmpty()) {
                PeriodBars(dates, hours, Palette.restColor, { String.format(Locale.US, "%.1f", it) }, fromZero = true)
            } else {
                TrendPlaceholder()
            }
        }
    }
}

@Composable
internal fun DurationTrend(m: SleepModel) = AsleepDurationHostCard(m.trendHours, m.trendDates)

@Composable
// internal (not private) so the Today hosted-cards duration card (#today-hosted-cards) can reuse it.
internal fun TrendPlaceholder() {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        InsetChartPlaceholder(message = "Not enough nights yet.")
    }
}

// internal (not private) so the Today hosted-cards duration card (#today-hosted-cards) can reuse it.
// MARK: - SleepChartCard / SleepChartFooter (local — mirror the macOS SleepChartCard the screen used)

/**
 * The chart container the macOS screen leaned on: a NoopCard with a header (overline-
 * style title + subtitle + trailing read-out), the chart body, then a footer row of
 * label/value pairs. Kept local so the shared component set stays minimal.
 */
@Composable
internal fun SleepChartCard(
    title: String,
    subtitle: String,
    trailing: String?,
    footer: @Composable () -> Unit,
    tint: Color? = null,
    chart: @Composable () -> Unit,
) {
    NoopCard(padding = Metrics.cardPadding, tint = tint) {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.space14)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = NoopType.title2, color = Palette.textPrimary)
                    if (subtitle.isNotEmpty()) Text(subtitle, style = NoopType.footnote, color = Palette.textSecondary)
                }
                if (trailing != null) {
                    Text(trailing, style = AuraType.dot(32f), color = Palette.textPrimary, maxLines = 1)
                }
            }
            chart()
            footer()
        }
    }
}

/** A footer strip of label/value pairs, evenly distributed. */
@Composable
private fun SleepChartFooter(items: List<Pair<String, String>>) {
    Row(modifier = Modifier.fillMaxWidth()) {
        items.forEach { (label, value) ->
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = NoopType.footnote, color = Palette.textSecondary)
                // Stage-breakdown values like "1h 23m (24%)" wrapped to a second line in a narrow column,
                // pushing the row taller and clipping against the card edge (#406). Hold them to one line.
                Text(
                    value,
                    style = NoopType.title2,
                    color = Palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
    }
}

// MARK: - Empty state

@Composable
internal fun SleepEmptyState() {
    DataPendingNote(
        title = uiString(R.string.l10n_sleep_screen_no_nights_here_yet_607248f5),
        body = "No nights here yet. Import your WHOOP export in Data Sources to see " +
            "every night, your sleep stages and trends straight away.",
    )
}

// MARK: - Model + derivation (faithful to SleepView.swift)

// MARK: - Model + derivation lives in SleepModels.kt, SleepNightSelection.kt, SleepModelLogic.kt, and SleepStageTimelineLogic.kt

// MARK: - Hours vs Needed card

/** Last night's sleep and the sleep you needed, as two rows of dots on one scale. */
@Composable
internal fun HoursVsNeededCard(m: SleepModel) {
    // trendHours.last() is the most-recent night's ASLEEP total (totalSleepMin / 60) over the
    // full history — the same asleep figure the tiles and the debt ledger read, never an in-bed
    // window. Falls back to the hero stages' asleep sum when no trend rows exist.
    val sleptH = m.trendHours.lastOrNull() ?: (m.stages.asleep / 60.0)
    val neededH = (m.trendNeedHours.lastOrNull() ?: 8.0)
    val debtH = m.trendDebtHours.lastOrNull() ?: 0.0
    // #691: show the TRUE percentage (e.g. 104% when you slept past your need) instead of a capped
    // "100%" that's indistinguishable from exactly meeting it. The progress-bar fill below stays
    // clamped to 1.0 (it can't overfill); only the displayed number is uncapped.
    val score = (sleptH / neededH * 100.0).coerceAtLeast(0.0)
    val longest = maxOf(sleptH, neededH, 1.0)
    SleepChartCard(
        title = uiString(R.string.l10n_sleep_screen_hours_vs_needed_500a0aca), subtitle = "", trailing = "${score.roundToInt()}%", tint = Palette.restColor,
        footer = {
            if (debtH > 0.05) SleepChartFooter(listOf(uiString(R.string.rest_debt) to durationText(debtH * 60.0)))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.space14)) {
            for ((label, hours, color) in listOf(
                Triple(uiString(R.string.rest_slept), sleptH, Palette.restBright), Triple(uiString(R.string.rest_need), neededH, Color.White),
            )) Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Metrics.space6)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = NoopType.subhead, color = Palette.textPrimary, modifier = Modifier.weight(1f))
                    Text(durationText(hours * 60.0), style = AuraType.dot(26f), color = Palette.textPrimary)
                }
                Canvas(Modifier.fillMaxWidth().height(14.dp)) { typicalDots((hours / longest).toFloat(), null, color) }
            }
        }
    }
}

// MARK: - Consistency host card (#today-hosted-cards)

/**
 * A SIMPLE standalone "Consistency" score card for the Today host — mirrors the [HoursVsNeededCard]
 * presentation (a NoopCard header with a trend arrow + big % + a sparkline), NOT the rich scatter
 * [SleepConsistencyCard] (which needs raw sessions). Renders `m.consistency` (latest / typical / series) —
 * the SAME shared SleepModel metric the Sleep tab's Night-detail tile reads (bedtime-onset spread, honouring
 * the imported-consistency preference, byte-identical to iOS `SleepModel.consistency`), so the number and the
 * sparkline can never diverge between the two surfaces.
 */
@Composable
internal fun ConsistencyHostCard(m: SleepModel) {
    val cons = m.consistency
    // Uncapped % (consistency is already 0–100); "—" when there is no latest night yet.
    val latest = cons.latest
    // Trend arrow off the last two nights of the consistency series (same idiom as HoursVsNeededCard).
    val trendArrow = if (cons.series.size >= 2) {
        val delta = cons.series.last() - cons.series[cons.series.lastIndex - 1]
        when {
            delta > 0.5 -> "↑"
            delta < -0.5 -> "↓"
            else -> "→"
        }
    } else "→"
    val arrowColor = when (trendArrow) {
        "↑" -> Palette.statusPositive
        "↓" -> Palette.statusCritical
        else -> Palette.textTertiary
    }
    // The simple host card summarizes the trend via the arrow + sparkline rather than a "vs typical"
    // caption (mirrors the Android HoursVsNeeded host presentation, which carries no caption literal).
    NoopCard(padding = Metrics.cardPadding, tint = Palette.restColor) {
        Column(verticalArrangement = Arrangement.spacedBy(Metrics.space14)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Overline("Sleep")
                    Text(uiString(R.string.l10n_sleep_screen_consistency_0ea7b95e), style = NoopType.headline, color = Palette.textPrimary)
                }
                Text(trendArrow, style = NoopType.title2, color = arrowColor)
                Spacer(Modifier.width(Metrics.space6))
                Text(
                    if (latest != null) uiString(R.string.l10n_sleep_screen_score_roundtoint_a2d1cc99, latest.roundToInt()) else "—",
                    style = NoopType.chartValue,
                    color = Palette.restColor,
                )
            }
            // Sparkline of the consistency history, in metricCyan to match the Sleep-tab Night-detail tile.
            if (cons.series.size > 1) {
                Sparkline(values = cons.series.takeLast(30), color = Palette.metricCyan)
            }
        }
    }
}

// MARK: - Sleep Consistency card

/** One night's bed/wake fold for [SleepConsistencyCard], memoized off `sleeps` (#perf). */
private data class SleepNightTiming(val label: String, val bedHour: Float, val wakeHour: Float)

/**
 * Sleep-consistency chart: for the trailing 14 sessions, draws each night's bed→wake window
 * as a vertical bar against a time-of-day axis, with dashed overlays at the typical bed and
 * wake times. The headline score is the share of nights whose bed AND wake fell within 45 min
 * of the personal typical. (PR #260)
 */
@Composable
internal fun SleepConsistencyCard(
    sleeps: List<SleepSession>,
    habitualMidsleepSec: Long? = null,
    // #sleep-consistency-parity: the iOS-canonical onset-spread score (model.consistency, which also
    // honours the imported-consistency preference). Passed in so the card headline matches iOS + the tile
    // instead of the old local "share of nights within 45 min" count (a third, divergent value).
    consistencyScore: Double? = null,
) {
    // #perf: building the per-night fold allocates 2 Calendars + a SimpleDateFormat per session (~28
    // objects for 14 nights). It's a pure derivation of `sleeps` (no wall-clock input), so memoize it on
    // `sleeps` — scrolling the Sleep screen then reuses it instead of rebuilding it every recompose frame.
    val timings = remember(sleeps, habitualMidsleepSec) {
        val sdf = SimpleDateFormat("EEE", Locale.US)
        // #699: bridged bed→wake spans (one per day, night-tail fragments folded in), not raw sessions —
        // see consistencyNightSpans.
        consistencyNightSpans(sleeps, habitualMidsleepSec).map { (onsetTs, wakeTs) ->
            val bedCal = Calendar.getInstance().apply { timeInMillis = onsetTs * 1000L } // edited bedtime (PR #395)
            val wakeCal = Calendar.getInstance().apply { timeInMillis = wakeTs * 1000L }
            val bedH = bedCal.get(Calendar.HOUR_OF_DAY) + bedCal.get(Calendar.MINUTE) / 60f
            // Fold an evening bedtime to a negative hour so it sorts ABOVE the next-day wake on the axis.
            val bedNorm = if (bedH > 12f) bedH - 24f else bedH
            val wakeH = wakeCal.get(Calendar.HOUR_OF_DAY) + wakeCal.get(Calendar.MINUTE) / 60f
            SleepNightTiming(sdf.format(Date(wakeTs * 1000L)), bedNorm, wakeH)
        }
    }
    if (timings.size < 3) return

    fun sd(vals: List<Float>): Float {
        val m = vals.average().toFloat()
        return kotlin.math.sqrt(vals.sumOf { ((it - m) * (it - m)).toDouble() }.toFloat() / vals.size)
    }
    val bedSdH = sd(timings.map { it.bedHour })
    val wakeSdH = sd(timings.map { it.wakeHour })
    val typicalBed = timings.map { it.bedHour }.average().toFloat()
    val typicalWake = timings.map { it.wakeHour }.average().toFloat()
    // #sleep-consistency-parity: the headline is the shared onset-spread score (iOS-canonical), not the
    // old "share of nights within 45 min of typical" count. The bed/wake scatter + SD labels below are
    // unchanged (they visualise the same onsets). Falls back to 0 only when the score is unavailable.
    val consistencyPct = consistencyScore?.toFloat()?.coerceIn(0f, 100f) ?: 0f
    val context = LocalContext.current
    fun clock(h: Float): String {
        val minutes = (((h + 24f) % 24f) * 60).roundToInt()
        return clockTimeLabel(java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() + minutes * 60L, ClockPrefs.uses24Hour(context))
    }
    val top = timings.minOf { it.bedHour } - 0.5f
    val floor = timings.maxOf { it.wakeHour } + 0.5f

    SleepChartCard(
        title = uiString(R.string.l10n_sleep_screen_bedtime_wake_time_b2a22c32), subtitle = uiString(R.string.rest_bed_wake_note), trailing = "${consistencyPct.roundToInt()}%", tint = Palette.restColor,
        footer = {
            SleepChartFooter(
                listOf(
                    uiString(R.string.rest_usual_bed) to clock(typicalBed), uiString(R.string.rest_usual_wake) to clock(typicalWake),
                    uiString(R.string.rest_drift) to "${((bedSdH + wakeSdH) / 2f * 60f).roundToInt()}m",
                ),
            )
        },
    ) {
        val color = Palette.restBright
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = uiString(R.string.l10n_sleep_screen_sleep_consistency_nightly_bed_and_wake_14526f89) },
        ) {
            fun level(h: Float) = 1f - (h - top) / (floor - top)
            val slot = size.width / timings.size
            val width = minOf(slot * 0.62f, 34.dp.toPx())
            timings.forEachIndexed { i, t ->
                val y = size.height * (1f - level(t.bedHour))
                val tall = size.height * (level(t.bedHour) - level(t.wakeHour))
                drawRoundRect(if (i == timings.lastIndex) Aura.Lime else color, Offset((i + 0.5f) * slot - width / 2, y), Size(width, tall), CornerRadius(minOf(width / 2, 10.dp.toPx())))
            }
        }
    }
}
