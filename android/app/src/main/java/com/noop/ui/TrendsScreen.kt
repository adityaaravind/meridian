package com.noop.ui

import com.noop.analytics.RestScorer
import java.time.format.TextStyle
import java.time.DayOfWeek
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.annotation.StringRes
import com.noop.analytics.WeeklyMetricSummary
import com.noop.analytics.WeeklyMetric
import com.noop.analytics.WeeklyDigest
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import com.noop.analytics.WeeklyDigestEngine
import com.noop.data.DailyMetric
import java.time.LocalDate
import kotlin.math.roundToInt

// MARK: - Trends
//
// The longitudinal view, ported from Strand/Screens/TrendsView.swift onto the locked
// Android component system so every surface, height and gap matches: one
// SegmentedPillControl for the range (W / M / 3M / 6M / 1Y / ALL), a hero Recovery
// ChartCard, and a uniform set of HRV / Resting HR / Day-strain ChartCards (all
// Metrics.chartHeight tall), followed by a recovery history strip.
//
// Windows are taken relative to the phone's actual local day, with the macOS auto-expand
// rule: if the selected window holds zero points for a metric, the smallest larger range
// that does is used and the card caption notes the widening.
//
// Data: full history is loaded once via repo.days("my-whoop"); until it arrives the
// reactive recentDays flow backs the charts, so the screen is never empty when data exists.


@Composable
fun TrendsScreen(vm: AppViewModel, onOpenStory: (Int) -> Unit = {}) {
    // Reactive cache (oldest → newest) as the immediate backing.
    val reactiveDays by vm.recentDays.collectAsStateWithLifecycle()

    // Full history loaded once for the long (1Y / ALL) ranges; falls back to the flow
    // until it lands so the screen is populated on first frame when any data exists.
    var fullHistory by remember { mutableStateOf<List<DailyMetric>?>(null) }
    LaunchedEffect(Unit) {
        // Merged: imported WHOOP days win; on-device computed days gap-fill the trends. Reads the registry's
        // ACTIVE strap id so daysMerged resolves the active-id ∪ canonical "my-whoop" union (SPINE / #814) ,
        // a re-added strap's data and the canonical import both surface; a single-WHOOP install is unchanged.
        fullHistory = vm.repo.daysMerged(vm.activeStrapId)
    }
    val days = fullHistory ?: reactiveDays

    // Effort display scale (#268) , routes the Effort small-multiple's numbers + unit. Display-only.
    val effortScale = UnitPrefs.effortScale(LocalContext.current)

    // Day-cycle sky backdrop (#698). Default ON. When off, Trends drops the liquid sky and the scaffold
    // paints the plain dark surface canvas instead. SharedPreferences isn't reactive, so this is read once
    // into local state (mirrors Today's showDayCycleBackground gate).
    val trendsCtx = LocalContext.current
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(trendsCtx) }
    // Sky-behind-cards (#434 family): when on, the sky fills the whole viewport so the transparent
    // cards reveal it the whole way down, exactly like Today and the metric-detail screens.
    val skyBehindCards = remember { NoopPrefs.skyBehindCards(trendsCtx) }

    var range by rememberSaveable { mutableStateOf(TrendsRange.Quarter) }

    // #710 , browse previous weeks in the Week-in-review digest. 0 = the week containing today; each step
    // back is one Mon–Sun week earlier, clamped so it never runs past the earliest day we hold. The Trends
    // RANGE control above scopes the long charts; this only moves the weekly digest at the top.
    var weekOffset by remember { mutableStateOf(0) }
    // Re-clamp the offset whenever the loaded history changes (e.g. an import lands more weeks), so a
    // stored offset can never point past the new earliest week. Mirrors the iOS minWeekOffset clamp.
    val minWeekOffset = remember(days) { minWeekOffset(days) }
    LaunchedEffect(minWeekOffset) { weekOffset = weekOffset.coerceIn(minWeekOffset, 0) }

    // Resolve each metric's window ONCE per composition and reuse below , mirrors the macOS resolve(_:)
    // so caption / widened / points aren't recomputed per use. HOISTED above the lazy scaffold: these
    // are @Composable `remember` hooks, which can't run inside the LazyListScope content lambda. They're
    // cheap memoized resolves (no-ops over an empty `days`), so the empty branch below simply ignores
    // them , same as Intelligence's hoisted range/filter. Mirrors the eager body's per-composition resolve.
    val recovery = remember(days, range) { resolveMetric(days, range) { it.recovery } }
    val hrv = remember(days, range) { resolveMetric(days, range) { it.avgHrv } }
    val rhr = remember(days, range) { resolveMetric(days, range) { it.restingHr?.toDouble() } }
    val strain = remember(days, range) { resolveMetric(days, range) { it.strain } }
    // Rest = the sleep_performance COMPOSITE (0–100) , the SAME metric the Today Rest score/tile and the
    // Sleep Rest-detail plot (#614 follow-up), NOT raw efficiency, which is a different number under the
    // same "Rest" label and made the Trends Rest graph disagree with the Today Rest score (#732).
    // sleep_performance is a metricSeries (imported-wins resolved), not a DailyMetric column, so fetch the
    // resolved series and key it by day for the existing windowing/widening below. Mirrors the source
    // TodayScreen's restScore reads, so the two screens now plot the same number.
    var sleepPerfByDay by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    LaunchedEffect(days) {
        sleepPerfByDay = runCatching {
            vm.repo.resolvedSeries("sleep_performance", "my-whoop", "0000-00-00", "9999-99-99",
                strapDeviceId = vm.activeStrapId)
                .values.associate { it.first to it.second }
        }.getOrDefault(emptyMap())
    }
    LazyScreenScaffold(
        title = stringResource(R.string.nav_trends),
        subtitle = stringResource(R.string.trends_subtitle),
        // LIQUID SKY BACKDROP (the pilot pattern — LiquidScreenSky.kt): the time-of-day liquid sky settles
        // into the theme canvas behind the header + top rows, full-bleed via the scaffold's topBackground
        // plumbing. Static (LiquidSkyStatic, inside the helper) — never an animated sky behind a scrolling
        // list. Gated on the same day-cycle pref as Today; when off, the scaffold paints the flat canvas.
        topBackground = screenBackdropSlot(showDayCycleBackground, skyBehindCards),
        // Sky-behind-cards fills the viewport so the transparent cards reveal the sky the whole way down
        // (Today / metric-detail parity — the same two prefs drive the same two behaviours everywhere).
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground, skyBehindCards),
    ) {
        if (days.isEmpty()) {
            item { EmptyTrends() }
            return@LazyScreenScaffold
        }

        // The main card list ripples in once on appear (Reduce-Motion safe), mirroring the iOS
        // staggeredAppear sequence , each top-level section is one staggered child.

        // --- Week-in-review digest (#208) with prev/next week browsing (#710). Past weeks render in the
        // same format; the chevrons stay visible on an empty PAST week so the user can step on. ---
        item {
            Column(modifier = Modifier.staggeredAppear(index = 0)) {
                WeeklyDigestNav(
                    days = days,
                    weekOffset = weekOffset,
                    minWeekOffset = minWeekOffset,
                    restByDay = sleepPerfByDay,
                    onOpenStory = onOpenStory,
                    onStep = { delta -> weekOffset = (weekOffset + delta).coerceIn(minWeekOffset, 0) },
                )
            }
        }

        // --- Range control ---
        item {
            Column(
                modifier = Modifier.staggeredAppear(index = 2),
                verticalArrangement = Arrangement.spacedBy(Metrics.space8),
            ) {
                SegmentedPillControl(
                    items = TrendsRange.entries.toList(),
                    selection = range,
                    label = { it.label },
                    onSelect = { range = it },
                    modifier = Modifier.fillMaxWidth(), adaptsToAvailableWidth = true,
                )
                // Only worth a line when the choice had no readings and a longer range is shown instead.
                if (recovery.widened && recovery.values.isNotEmpty()) Text(recovery.caption, style = NoopType.footnote, color = Palette.statusWarning)
            }
        }

        // --- Hero , charge over time. Charge (green) world: domain card wash, a crisp flat line with a
        // bright "now" end-cap, and a TrendChip for the window's move. ---
        item {
            MetricTrendCard(
                modifier = Modifier.staggeredAppear(index = 3),
                title = stringResource(R.string.trends_charge), unit = "",
                color = Color.White, hero = Aura.Charge,
                higherIsBetter = true,
                resolved = recovery,
                fmt = { "${it.roundToInt()}" },
            )
        }

        // --- Small multiples , HRV / Resting HR / Effort. HRV/RHR are Charge sub-signals; the card
        // surface is neutral (EXP-004) and each line keeps its metric hue; Effort is the WHOOP blue
        // strain world. ---
        // No trailing window label , the range bar's overline already states it.
        item {
            Column(
                modifier = Modifier.staggeredAppear(index = 4),
                verticalArrangement = Arrangement.spacedBy(Metrics.gap),
            ) {
                MetricTrendCard(
                    title = stringResource(R.string.trends_hrv_full), unit = "ms",
                    color = Palette.metricPurple,
                    higherIsBetter = true,
                    resolved = hrv,
                    fmt = { "${it.roundToInt()}" },
                )
                MetricTrendCard(
                    title = stringResource(R.string.trends_resting_hr_full), unit = "bpm",
                    color = Palette.metricRose,
                    higherIsBetter = false,
                    resolved = rhr,
                    fmt = { "${it.roundToInt()}" },
                )
                MetricTrendCard(
                    // Plotted values stay on the stored 0–100 scale (line shape unchanged); only the displayed
                    // numbers + unit follow the Effort-scale toggle, converted inside `fmt`. (#268)
                    title = stringResource(R.string.trends_effort), unit = "/ ${UnitFormatter.effortScaleMax(effortScale)}",
                    // WHOOP: Effort/Strain is always BLUE , a deep→bright blue line, not the amber ramp.
                    color = Palette.effortColor,
                    higherIsBetter = null,
                    resolved = strain,
                    fmt = { UnitFormatter.effortDisplay(it, effortScale) },
                )
            }
        }

        // --- Long-horizon training load (CTL/ATL/TSB). Full history, not the range window — chronic
        // load is inherently a 42-day horizon. Shows an honest "needs N more days" state until enough
        // contiguous Effort history exists. Twin of the Apple TrainingLoadCard. ---
        item {
            TrainingLoadCard(days = days, modifier = Modifier.staggeredAppear(index = 5))
        }

        // --- Recovery history strip (stands in for the macOS YearHeatStrip) ---
        item {
            Column(modifier = Modifier.staggeredAppear(index = 6)) {
                YearDots(days, effortScale)
            }
        }

        // --- Export trends report (#436) , the shareable offline PDF exporter. Mirrors the iOS
        // TrendsView.exportReportRow footer; the same composable Settings hosts, so both surfaces
        // offer it. Routed through NoopButton like every other CTA (no gold). ---
        item {
            Column(modifier = Modifier.staggeredAppear(index = 7)) {
                TrendsReportExportSection(vm)
            }
        }
    }
}

// MARK: - Week-in-review digest with prev/next week browsing (#710)

/**
 * The most-negative weekOffset allowed: the number of whole Mon–Sun weeks between the earliest day we
 * hold and this week. Beyond it there's no data to digest, so the back chevron disables. 0 when history
 * is empty or unparseable (so we stay on this week). `days` is oldest → newest. Mirrors iOS minWeekOffset.
 */
private fun minWeekOffset(days: List<DailyMetric>): Int {
    val earliest = days.firstOrNull()?.day ?: return 0
    val earliestMon = WeeklyDigestEngine.mondayOfWeek(earliest) ?: return 0
    val thisMon = WeeklyDigestEngine.mondayOfWeek(logicalDayKeyNow()) ?: return 0
    var off = 0
    var mon = thisMon
    // Walk weeks back until we pass the earliest week. Hard cap ~10 years so a bad date can't spin.
    while (mon > earliestMon && off > -520) {
        mon = WeeklyDigestEngine.addDays(mon, -7)
        off -= 1
    }
    return off
}

/**
 * The Week-in-review digest for the selected week, with prev/next chevrons in its header. The digest for
 * the offset week is built straight from the shared [buildWeeklyDigest] (the same builder
 * WeeklyDigestCard uses) so past weeks render in the identical format. The whole block self-hides only
 * when the WHOLE history is empty; an empty PAST week still shows the chevrons so the user can step on.
 * Mirrors iOS TrendsView.weeklyDigestNav.
 */
@Composable
private fun WeeklyDigestNav(
    days: List<DailyMetric>,
    weekOffset: Int,
    minWeekOffset: Int,
    restByDay: Map<String, Double>,
    onOpenStory: (Int) -> Unit,
    onStep: (Int) -> Unit,
) {
    if (days.isEmpty()) return
    // Anchor day for this offset = today shifted back by weekOffset whole weeks; the engine snaps it to
    // that week's Monday. Memoised so the (cheap but non-trivial) digest rebuild only runs on a real change.
    val anchorDay = remember(weekOffset) {
        WeeklyDigestEngine.addDays(logicalDayKeyNow(), weekOffset * 7)
    }
    // #268/#463: past weeks quote Effort on the user's display scale too, same as the live card.
    val context = LocalContext.current
    val scale = UnitPrefs.effortScale(context)
    val digest = remember(days, anchorDay, scale, restByDay) {
        buildWeeklyDigest(days, anchorDay, effortDisplayFactor(scale), restByDay)
    }
    // "Share recap" capture: track the card's on-screen bounds, then draw the Compose host view + crop
    // (RecapShare.captureCropped) — the Compose-1.7 GraphicsLayer capture API isn't in this 1.6.8 build.
    val scope = rememberCoroutineScope()
    val hostView = LocalView.current
    var cardBounds by remember { mutableStateOf<Rect?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WeekNavBar(weekOffset, minWeekOffset, weekRangeLabel(digest), onStep)
        if (digest.isEmpty) {
            DataPendingNote(
                title = stringResource(R.string.trends_no_readings_this_week),
                body = stringResource(R.string.trends_no_readings_body),
            )
        } else {
            Box(modifier = Modifier.onGloballyPositioned { cardBounds = it.boundsInRoot() }) { WeekStack(digest, scale) }
            Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap), verticalAlignment = Alignment.CenterVertically) {
                StoryEntry(Modifier.weight(1f)) { onOpenStory(weekOffset) }
                RoundButton(Icons.Filled.IosShare, uiString(R.string.story_share), size = 66.dp) {
                    val bmp = cardBounds?.let { RecapShare.captureCropped(hostView, it) }
                    if (bmp != null) scope.launch { RecapShare.share(context, bmp, anchorDay) }
                }
            }
        }
    }
}

/**
 * Prev/next week stepper. Back is clamped at the earliest week we hold; forward at this week (no future
 * weeks). Flat accent chevrons, mirroring the iOS FullDayChart day stepper (#597).
 */
@Composable
private fun WeekNavBar(weekOffset: Int, minWeekOffset: Int, dates: String, onStep: (Int) -> Unit) {
    val atOldest = weekOffset <= minWeekOffset
    val atNewest = weekOffset >= 0
    val label = when {
        weekOffset == 0 -> stringResource(R.string.trends_this_week)
        weekOffset == -1 -> stringResource(R.string.trends_last_week)
        else -> pluralStringResource(R.plurals.trends_weeks_ago, -weekOffset, -weekOffset)
    }
    // liquidPress on the two week-step chevrons (the screen's tappable controls): each settles inward on
    // press, wired to the SAME interactionSource the IconButton uses for its own ripple, matching the pilot.
    val prevInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Metrics.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { onStep(-1) },
            enabled = !atOldest,
            interactionSource = prevInteraction,
            modifier = Modifier.liquidPress(prevInteraction),
        ) {
            Icon(
                Icons.Filled.ChevronLeft,
                contentDescription = stringResource(R.string.trends_previous_week),
                tint = if (atOldest) Palette.textTertiary else Palette.accent,
            )
        }
        Spacer(Modifier.weight(1f))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = NoopType.headline, color = Palette.textPrimary)
            Overline(dates, color = Palette.textSecondary)
        }
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = { onStep(1) },
            enabled = !atNewest,
            interactionSource = nextInteraction,
            modifier = Modifier.liquidPress(nextInteraction),
        ) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = stringResource(R.string.trends_next_week),
                tint = if (atNewest) Palette.textTertiary else Palette.accent,
            )
        }
    }
}

// MARK: - The week's three scores

/** Rest, Charge and Effort for the chosen week as three overlapping cards: each covers the bottom of the one behind. */
@Composable
private fun WeekStack(digest: WeeklyDigest, effortScale: EffortScale) {
    val rows = listOfNotNull(
        digest.summary(WeeklyMetric.REST)?.let { StackRow(it, Aura.Rest) },
        digest.summary(WeeklyMetric.CHARGE)?.let { StackRow(it, Aura.Charge) },
        digest.summary(WeeklyMetric.EFFORT)?.let { StackRow(it, Aura.Effort) },
    ).filter { it.week.thisWeek.n > 0 }
    Column(verticalArrangement = Arrangement.spacedBy((-30).dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEachIndexed { i, r -> StackCard(r, effortScale, inset = 14.dp * (rows.lastIndex - i), last = i == rows.lastIndex) }
    }
}

private class StackRow(val week: WeeklyMetricSummary, val preset: AuraPreset)

/** One score in the week stack: label, change against the week before, dot-matrix value, and a dotted bar showing where it sits. */
@Composable
private fun StackCard(row: StackRow, effortScale: EffortScale, inset: Dp, last: Boolean) {
    val mean = animatedValue(row.week.thisWeek.mean)
    val ink = Palette.textPrimary
    val effort = row.week.metric == WeeklyMetric.EFFORT
    Column(
        Modifier.padding(horizontal = inset).fillMaxWidth().heroSurface(row.preset)
            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = if (last) 22.dp else 46.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(uiString(row.week.metric.labelRes()), style = AuraType.cardTitle, color = ink)
                if (row.week.weekOverWeek.previous.n > 0) {
                    Text((if (row.week.wowDelta >= 0) "+" else "-") + deltaText(row.week), style = NoopType.footnote, color = ink.copy(alpha = 0.75f))
                }
            }
            Text(if (effort) UnitFormatter.effortDisplay(mean, effortScale) else mean.roundToInt().toString(), style = AuraType.dot(46f), color = ink, maxLines = 1)
        }
        Canvas(Modifier.fillMaxWidth().height(18.dp)) { dotProgress(0f, size.width, size.height / 2, 44, (mean / 100).toFloat().coerceIn(0f, 1f), ink) }
    }
}

// MARK: - Range control model (ported from TrendsView.Range)

/** W(7) / M(30) / 3M(90) / 6M(180) / 1Y(365) / ALL. */
private enum class TrendsRange(val days: Int?, val label: String, val longName: String) {
    Week(7, "W", "week"),
    Month(30, "M", "month"),
    Quarter(90, "3M", "3 months"),
    Half(180, "6M", "6 months"),
    Year(365, "1Y", "year"),
    All(null, "ALL", "all history");

    /** This range plus every LARGER range, ascending , the auto-expand search order. */
    val widening: List<TrendsRange>
        get() = entries.dropWhile { it != this }
}

// MARK: - Resolved metric (mirrors TrendsView.ResolvedMetric / resolve)

/** A metric's window: its plotted values + the day-string of each point, the range it
 *  resolved to, whether the selection was widened to find data, and the caption to show. */
private data class ResolvedMetric(
    val values: List<Double>,
    val dates: List<String>,
    val effective: TrendsRange,
    val widened: Boolean,
    val caption: String,
)

/**
 * Walk the widening order once: take the smallest range ≥ selected whose window holds
 * ≥1 non-null point for [value]; if none do, fall back to ALL. Windows are taken
 * relative to the LATEST recorded day, exactly like the macOS `days(for:)`.
 */
private fun resolveMetric(
    days: List<DailyMetric>,
    selected: TrendsRange,
    value: (DailyMetric) -> Double?,
): ResolvedMetric {
    for (r in selected.widening) {
        val pts = windowPoints(days, r, value)
        if (pts.isNotEmpty()) {
            return ResolvedMetric(
                values = pts.map { it.second },
                dates = pts.map { it.first },
                effective = r,
                widened = r != selected,
                caption = caption(pts.size, r, selected),
            )
        }
    }
    val pts = windowPoints(days, TrendsRange.All, value)
    return ResolvedMetric(
        values = pts.map { it.second },
        dates = pts.map { it.first },
        effective = TrendsRange.All,
        widened = TrendsRange.All != selected,
        caption = caption(pts.size, TrendsRange.All, selected),
    )
}

/**
 * Non-null metric points (day, value) within [range]'s trailing window, taken relative to
 * the latest recorded day (oldest → newest). `days` is the full oldest-first history. A null
 * `range.days` (ALL) returns every non-null point. The day string is carried alongside each
 * value so the chart can draw a real date X-axis.
 */
private fun windowPoints(
    days: List<DailyMetric>,
    range: TrendsRange,
    value: (DailyMetric) -> Double?,
): List<Pair<String, Double>> {
    if (days.isEmpty()) return emptyList()
    val sliced = when (val n = range.days) {
        null -> days
        // Trailing N CALENDAR days ending today , anchored to the phone's date, NOT the last N rows
        // (which on a stale import made months-old data fill the W/M/3M windows, looking current , #23).
        // ISO yyyy-MM-dd sorts chronologically. Empty short windows auto-widen via resolveMetric, so old
        // imports surface under a wider range / All history rather than masquerading as recent.
        else -> {
            val cutoff = LocalDate.now().minusDays((n - 1).toLong()).toString()
            days.filter { it.day >= cutoff }
        }
    }
    return sliced.mapNotNull { d -> value(d)?.let { d.day to it } }
}

/** Caption text, mirroring TrendsView.caption(count:eff:). */
private fun caption(count: Int, eff: TrendsRange, selected: TrendsRange): String {
    val unit = if (count == 1) "reading" else "readings"
    return if (eff != selected) {
        "$count $unit · sparse, widened to ${eff.longName}"
    } else {
        "$count $unit · ${selected.longName}"
    }
}

/** A TrendChip for a window's period change , green/rose by whether the move is good for THIS metric. */
@Composable
private fun ChangeChip(change: Double?, higherIsBetter: Boolean?, fmt: (Double) -> String, onHero: Color? = null) {
    if (change == null || kotlin.math.abs(change) <= 0.0001) return
    val sign = if (change >= 0) "+" else "−"
    val deltaText = uiString(R.string.l10n_trends_screen_sign_fmt_kotlin_math_abs_change_9ad2f71e, sign, fmt(kotlin.math.abs(change)))
    // A hero card is already a strong colour, so its chip stays white; the arrow and sign carry the direction.
    val color = onHero ?: when (higherIsBetter) {
        null -> Palette.textTertiary
        else -> if ((change > 0) == higherIsBetter) Palette.statusPositive else Palette.metricRose
    }
    // Parity with iOS #967 (fix(trends): label change indicators): a "Trend" overline above the delta chip
    // so it reads as a labeled statistic beside the ChartFooter columns instead of an unlabeled pill at the
    // card edge. Mirrors the sibling TrendsRangeCaption's leading-aligned Overline stack + merged a11y
    // announcement ("Trend: +5") so TalkBack reads it as one statistic, not two.
    val trendLabel = stringResource(R.string.trends_trend)
    // A11y announces the label + delta as ONE statistic ("Trend: +5"), in natural case (not the visible
    // all-caps, which readers may spell out). Routed through a format resource so the label + locale-correct
    // separator (e.g. French thin space, Chinese full-width colon) are localized — a bare "$label: $delta"
    // template is both un-localizable and flagged by the i18n regression gate.
    val trendA11y = stringResource(R.string.trends_trend_a11y, deltaText)
    Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = trendA11y },
        horizontalAlignment = Alignment.Start,
    ) {
        Overline(trendLabel, color = onHero ?: Palette.textTertiary)
        TrendChip(text = deltaText, color = color)
    }
}

/**
 * One Trends metric trend, rendered as a Today host card (#today-hosted-cards).
 *
 * Renders the SAME [MetricTrendCard] the Trends tab draws, so the hosted copy cannot drift into a
 * second chart of the same numbers. What it does NOT carry is the range selector: a home-screen card
 * has nowhere to put one and no obvious place to persist a per-card choice, so it takes a fixed
 * trailing month and keeps the tab's widening fallback for a wearer whose history is shorter than
 * that. The Trends tab remains where you change the window.
 *
 * Costs nothing to host. [resolveMetric] is a pure walk over the `days` list Today already holds, so
 * unlike the sleep model or the stress curve there is no read behind this and nothing to gate.
 */
@Composable
internal fun TrendHostCard(card: HostedCard, days: List<DailyMetric>, effortScale: EffortScale) {
    val range = TrendsRange.Month
    when (card) {
        HostedCard.TREND_HRV -> MetricTrendCard(
            title = stringResource(R.string.trends_hrv_full), unit = "ms",
            color = Palette.metricPurple,
            higherIsBetter = true,
            resolved = remember(days) { resolveMetric(days, range) { it.avgHrv } },
            fmt = { "${it.roundToInt()}" },
        )
        HostedCard.TREND_RESTING_HR -> MetricTrendCard(
            title = stringResource(R.string.trends_resting_hr_full), unit = "bpm",
            color = Palette.metricRose,
            higherIsBetter = false,
            resolved = remember(days) { resolveMetric(days, range) { it.restingHr?.toDouble() } },
            fmt = { "${it.roundToInt()}" },
        )
        HostedCard.TREND_EFFORT -> MetricTrendCard(
            // Plotted values stay on the stored 0-100 scale (line shape unchanged); only the displayed
            // numbers and unit follow the Effort-scale toggle, converted inside `fmt`, exactly as the
            // Trends tab does it (#268).
            title = stringResource(R.string.trends_effort),
            unit = "/ ${UnitFormatter.effortScaleMax(effortScale)}",
            color = Palette.effortColor,
            higherIsBetter = null,
            resolved = remember(days) { resolveMetric(days, range) { it.strain } },
            fmt = { UnitFormatter.effortDisplay(it, effortScale) },
            fromZero = true,
        )
        else -> Unit
    }
}

/** One metric over the range: its average, which way it moved, the dots, and the lowest and highest day. */
@Composable
private fun MetricTrendCard(
    title: String,
    unit: String,
    color: Color,
    resolved: ResolvedMetric,
    fmt: (Double) -> String,
    modifier: Modifier = Modifier,
    higherIsBetter: Boolean? = null,
    hero: AuraPreset? = null,
    fromZero: Boolean = false,
) {
    if (resolved.values.size < 2) {
        // Shaped like the real card, whatever the metric: the numbers are out of focus.
        val days = remember { Example.days() }
        ExampleCard(title, stringResource(R.string.trend_need), modifier, resolved.values.size to 2) {
            MetricTrendCard(title, unit, color, ResolvedMetric(days.map { it.strain!! }, days.map { it.day }, resolved.effective, false, ""), fmt, Modifier, higherIsBetter, hero, true)
        }
        return
    }
    val avg = resolved.values.averageOrNull()
    val ink = if (hero != null) Palette.textPrimary else color
    val quiet = if (hero != null) heroText else Palette.textSecondary
    val body = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = AuraType.cardTitle, color = Palette.textPrimary)
                    Text(stringResource(R.string.trends_avg), style = NoopType.footnote, color = quiet)
                }
                Text(avg?.let { fmt(it) } ?: "--", style = AuraType.dot(44f), color = Palette.textPrimary, maxLines = 1)
                if (unit.isNotEmpty()) Text(unit, style = NoopType.subhead, color = quiet, modifier = Modifier.padding(start = 6.dp))
            }
            PeriodBars(resolved.dates, resolved.values, ink, fmt, quiet = quiet, fromZero = fromZero)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrendFact(stringResource(R.string.trends_min), fmt(resolved.values.min()), quiet, Modifier.weight(1f))
                TrendFact(stringResource(R.string.trends_max), fmt(resolved.values.max()), quiet, Modifier.weight(1f))
                ChangeChip(periodChange(resolved.values), higherIsBetter, fmt, if (hero != null) ink else null)
            }
        }
    }
    if (hero != null) Box(modifier.fillMaxWidth().heroSurface(hero).padding(24.dp)) { body() }
    else NoopCard(modifier = modifier) { body() }
}

@Composable
private fun TrendFact(label: String, value: String, quiet: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = NoopType.footnote, color = quiet)
        Text(value, style = NoopType.title2, color = Palette.textPrimary)
    }
}

/**
 * The window's trend as a signed mean-of-recent-half minus mean-of-earlier-half , drives the card's
 * TrendChip so a glance reads the direction, like Today's deltas. null for a window too short to split.
 */
private fun periodChange(values: List<Double>): Double? {
    if (values.size < 4) return null
    val mid = values.size / 2
    val earlier = values.take(mid)
    val recent = values.drop(mid)
    if (earlier.isEmpty() || recent.isEmpty()) return null
    return recent.average() - earlier.average()
}

// MARK: - The year

private const val YEAR_HALF = 26

private enum class YearScore(@StringRes val nameRes: Int, val read: (DailyMetric) -> Double?) {
    Charge(R.string.trends_charge, { it.recovery }),
    Effort(R.string.trends_effort, { it.strain }),
    Rest(R.string.trends_rest, { RestScorer.restFromDaily(it) }),
}

/** The average score of each weekday, Monday first, or null for a weekday without one. */
internal fun weekdayAverages(scores: List<Pair<LocalDate, Double>>): List<Double?> =
    DayOfWeek.entries.map { d -> scores.filter { it.first.dayOfWeek == d }.map { it.second }.averageOrNull() }

/**
 * A year of one score, one dot per day: Monday on top, a column per week, the older half above the recent one.
 * The dot grows with the score. A day without a score is a speck. Below, what each weekday comes to.
 */
@Composable
private fun YearDots(days: List<DailyMetric>, effortScale: EffortScale) {
    var kind by rememberSaveable { mutableStateOf(YearScore.Charge) }
    val today = LocalDate.now()
    val start = today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks(YEAR_HALF * 2 - 1L)
    val scores = remember(days, today, kind) {
        val byDay = days.associate { it.day to kind.read(it) }
        List(YEAR_HALF * 2 * 7) { i -> start.plusDays(i.toLong()).takeIf { it <= today }?.let { byDay[it.toString()] ?: -1.0 } }
    }
    val week = remember(scores) { weekdayAverages(scores.mapIndexedNotNull { i, v -> v?.takeIf { it >= 0 }?.let { start.plusDays(i.toLong()) to it } }) }
    val tint = when (kind) { YearScore.Charge -> Palette.chargeColor; YearScore.Effort -> Palette.effortColor; YearScore.Rest -> Palette.restColor }
    val ink = Palette.textPrimary
    NoopCard(tint = tint) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.trends_year), style = AuraType.cardTitle, color = Palette.textPrimary)
            BeadChoice(YearScore.entries.toList(), kind, { uiString(it.nameRes) }, { kind = it }, Modifier.fillMaxWidth(), tint = tint)
            // Without a score in the older half there is no reason to draw it.
            val from = if (scores.take(YEAR_HALF * 7).any { (it ?: -1.0) >= 0 }) 0 else YEAR_HALF
            Canvas(Modifier.fillMaxWidth().aspectRatio(YEAR_HALF / (if (from == 0) 15f else 7f))) {
                val pitch = size.width / YEAR_HALF
                scores.forEachIndexed { i, score ->
                    val col = i / 7
                    if (score == null || col < from) return@forEachIndexed
                    val at = Offset((col % YEAR_HALF + 0.5f) * pitch, (i % 7 + 0.5f + if (col >= YEAR_HALF && from == 0) 8 else 0) * pitch)
                    if (score < 0) drawCircle(ink, pitch * 0.07f, at, alpha = 0.4f)
                    else { val f = (score / 100).toFloat().coerceIn(0f, 1f); drawCircle(tint, pitch * (0.14f + 0.32f * f), at, alpha = 0.35f + 0.65f * f) }
                }
            }
            Text(stringResource(R.string.trends_year_note), style = NoopType.footnote, color = Palette.textSecondary)
            if (week.any { it != null }) {
                Text(stringResource(R.string.trends_weekdays), style = NoopType.headline, color = Palette.textPrimary)
                WeekBars(
                    week, weekDays(start.toString(), TextStyle.SHORT), week.indexOf(week.filterNotNull().max()), week.filterNotNull().max(),
                    { if (kind == YearScore.Effort) UnitFormatter.effortDisplay(it, effortScale) else "${it.roundToInt()}" },
                    Modifier.fillMaxWidth().height(130.dp), ink = ink,
                )
            }
        }
    }
}

// MARK: - Shared bits

/** Shown when a window has too few points to plot. */
@Composable
private fun EmptyTrends() {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        DataPendingNote(
            title = stringResource(R.string.trends_empty_title),
            body = stringResource(R.string.trends_empty_body),
        )
        OpenDataSources()
    }
}

// MARK: - Small numeric helpers

internal fun List<Double>.averageOrNull(): Double? =
    if (isEmpty()) null else sum() / size
