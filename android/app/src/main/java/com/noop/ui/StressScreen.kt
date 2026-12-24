package com.noop.ui

import com.noop.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.noop.analytics.DaytimeStress
import com.noop.analytics.HrvFreqDomain
import com.noop.analytics.StressIndex
import com.noop.data.DailyMetric
import com.noop.data.RrInterval
import com.noop.widget.StressPoint
import com.noop.widget.StressTrace
import com.noop.widget.StressWidgetProducer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// MARK: - Stress Monitor (ported from Strand/Screens/StressView.swift)
//
// A Whoop-style "Stress Monitor": one 0–3 number, a band (LOW/MEDIUM/HIGH), and a
// single plain-English line on *why*. The score is a transparent proxy for autonomic
// load, DERIVED from how today's resting HR / HRV sit against a personal 30-day
// baseline (a stored "stress" series, if present, takes priority):
//
//   zRHR = (todayRHR − meanRHR) / sdRHR        // positive when RHR is UP
//   zHRV = (meanHRV − todayHRV) / sdHRV        // positive when HRV is DOWN
//   raw  = zRHR + zHRV                          // combined autonomic load
//   stress = 3 / (1 + e^(−raw))                // 0 calm · 1.5 baseline · 3 high
//
// Bands: 0–1 LOW · 1–2 MEDIUM · 2–3 HIGH. Everything is computed live from
// `recentDays` (+ the stored series) so the math is fully inspectable — see the
// "How this is computed" card at the bottom.
//
// Source priority for today's value:
//   1. A persisted daily `stress` value from the metricSeries store ("my-whoop").
//   2. Otherwise the z-score derivation above.
// Both the hero number and the full trend line share ONE baseline so the line is
// internally comparable.

@Composable
fun StressScreen(vm: AppViewModel, onBreathe: () -> Unit = {}) {
    val days by vm.recentDays.collectAsStateWithLifecycle()

    // #698: the liquid day-of-sky backdrop is gated on the same "Day-cycle background" setting as Today,
    // so turning it off falls back to the flat theme canvas on every liquid screen alike.
    val context = LocalContext.current
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(context) }
    val skyBehindCards = remember { NoopPrefs.skyBehindCards(context) }

    // Stored daily "stress" values (0–3), keyed by day. Loaded once per device; the
    // metricSeries store is the Android analogue of the macOS `repo.series(key:source:)`.
    // We pull a wide range so the whole history is covered.
    var stored by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var storedLoaded by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val rows = StressLoadCancellation.read {
            vm.repo.metricSeries("my-whoop", "stress", "0000-01-01", "9999-12-31")
        }.orEmpty()
        stored = rows.associate { it.day to it.value.coerceIn(0.0, 3.0) }
        storedLoaded = true
    }

    // Today's intraday stress read (hourly timeline + sustained-high flag), from the day's
    // banked HR + R-R via the SAME 0–3 proxy the daily score uses. Null until the read
    // completes; DaytimeStress.Result.EMPTY when the day has no usable intraday HR.
    var daytime by remember { mutableStateOf<DaytimeStress.Result?>(null) }
    var daytimeUsesPersonalBaseline by remember { mutableStateOf(false) }
    // ADDITIVE, on-demand advanced readouts, computed live from the SAME day's R-R the daytime
    // timeline already reads. These do NOT feed the 0..3 score or the timeline; they are two extra,
    // clearly-labelled HRV lenses surfaced in their own card. Each stays null when its engine's
    // span/beat gate is not met. Faithful twin of the iOS StressView readouts.
    var stressIndex by remember { mutableStateOf<StressIndex.Components?>(null) }
    var freqHrv by remember { mutableStateOf<HrvFreqDomain.Bands?>(null) }
    // #2144: on the SAME interval the Today card and the widget score on, and gated the same way.
    // This used to read once, on open, which is why the screen happened to be the fresher of the two
    // when the report was filed: it had simply been opened later. Refreshing only the card would have
    // moved the disagreement rather than ended it, since a screen left open would then be the stale
    // one. Both surfaces now age at the same rate, which is the actual ask in the report.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.LaunchedEffect(vm.activeStrapId, lifecycleOwner) {
        // Guarded on a witness as WIDE as the read it stands in front of. `loadDaytimeCore` fetches
        // hrSamplesUnion, rrIntervalsUnion and gravitySamplesUnion, so a gate keyed on the active strap
        // alone is narrower than what it guards: a backfill landing today's rows under an alias id
        // (#908, a strap re-added through the device manager) moves the read's answer without moving
        // the gate, and this screen then holds the pre-backfill curve for as long as it stays open.
        // That is the screen half of #2710.
        //
        // `loadDaytimeCore` is the expensive read on this screen, three windowed row fetches plus the
        // two HRV engines, and repeating it was free when it happened once on open. On a timer it is
        // not: with the strap disconnected, or simply quiet, nothing about today's heart rate has moved
        // and re-reading produces a result identical to the one already on screen. One indexed count
        // and max per source id answers that for the price of neither.
        var lastHrFingerprint: String? = null
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val nowSeconds = System.currentTimeMillis() / 1000L
                val window = stressLocalDayWindowContaining(nowSeconds, ZoneId.systemDefault())
                val fingerprint = StressLoadCancellation.read {
                    vm.repo.hrUnionFingerprint(vm.activeStrapId, window.fromEpochSecond, nowSeconds)
                }
                // A failed fingerprint reads as "cannot tell", which loads rather than skips: being
                // wrong about this costs one pass, being wrong the other way freezes the screen.
                if (fingerprint == null || fingerprint != lastHrFingerprint) {
                    lastHrFingerprint = fingerprint
                    // TWO phases, so the chart is not held behind work it does not use (#2181). The
                    // scoring pass publishes first and the line can draw; the two optional HRV lenses,
                    // which live in their own card and include a Lomb-Scargle periodogram over the whole
                    // day of beats, fill in after. Both phases run on Dispatchers.Default rather than on
                    // the LaunchedEffect's main thread, which is what made this a frozen screen instead
                    // of a slow one.
                    val personal = NoopPrefs.stressPersonalBaseline(context)
                    val core = runCatching { loadDaytimeCore(vm, personal) }.getOrNull()
                    daytime = core?.daytime ?: DaytimeStress.Result.EMPTY
                    daytimeUsesPersonalBaseline = core?.usesPersonalBaseline == true
                    val beats = core?.rr.orEmpty()
                    val lenses = if (beats.isEmpty()) null else StressLoadCancellation.read {
                        withContext(Dispatchers.Default) {
                            StressIndex.components(beats) to HrvFreqDomain.freqDomain(beats)
                        }
                    }
                    stressIndex = lenses?.first
                    freqHrv = lenses?.second
                }
                delay(StressWidgetProducer.RESCORE_INTERVAL_MS)
            }
        }
    }

    // Rebuild the model only when the inputs (days, stored) actually change — the
    // derivation is O(n) over the full history, so we memoize on the inputs.
    val model = remember(days, stored) { StressModel.build(days, stored) }
    var dayBack by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val today = LocalDate.now()
    val heroDays = remember(model, days, today) {
        model?.let { m ->
            stressDays(m, days, today) { key ->
                when (key) {
                    today.toString() -> uiString(R.string.today_day_today)
                    today.minusDays(1).toString() -> uiString(R.string.today_day_yesterday)
                    else -> shortDayLabel(key)
                }
            }
        }.orEmpty()
    }

    // The hours of the day on the main card. Today's are kept fresh above; an earlier day is read once, when it is shown.
    val shownDay = heroDays.getOrNull(dayBack)?.day?.takeIf { it != today.toString() }
    val past by androidx.compose.runtime.produceState<Pair<String, DaytimeStress.Result>?>(null, shownDay, vm.activeStrapId) {
        if (shownDay != null) {
            val core = StressLoadCancellation.read { loadDaytimeCore(vm, NoopPrefs.stressPersonalBaseline(context), LocalDate.parse(shownDay)) }
            value = shownDay to (core?.daytime ?: DaytimeStress.Result.EMPTY)
        }
    }

    LazyScreenScaffold(
        title = uiString(R.string.l10n_stress_screen_stress_bad33342),
        // LIQUID SKY BACKDROP (the pilot pattern — LiquidScreenSky.kt): the time-of-day liquid sky settles
        // into the theme canvas behind the header + hero vessel, full-bleed (full-width, up behind the
        // status bar via the scaffold's topBackground plumbing), and the cards float OVER it on the flat
        // surface below. The Android equivalent of the iOS `ScreenScaffold(topBackground: liquidScaffoldSky())`.
        // Gated on the "Day-cycle background" setting like Today; off passes null (the flat-canvas path).
        topBackground = screenBackdropSlot(showDayCycleBackground, skyBehindCards),
        // Sky-behind-cards fills the viewport so the transparent cards reveal the sky the whole way
        // down (Today / Trends / Sleep / metric-detail parity - same two prefs, same two behaviours).
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground, skyBehindCards),
    ) {
        when {
            model != null -> StressContent(
                model, days, heroDays, dayBack, { dayBack = it }, daytime,
                if (shownDay == null) daytime else past?.takeIf { it.first == shownDay }?.second,
                daytimeUsesPersonalBaseline, stressIndex, freqHrv, onBreathe,
            )
            !storedLoaded -> item { StressLoading() }
            else -> item { StressEmpty() }
        }
    }
}

/**
 * The scoring pass and the beats it read, which is everything the chart needs (#2181).
 *
 * The two optional HRV lenses are deliberately NOT in here. They live in their own card, the chart does
 * not use them, and one of them is a Lomb-Scargle periodogram over the whole day of beats. Carrying the
 * beats out lets the caller compute them afterwards without reading a second time.
 */
private data class DaytimeCore(
    val daytime: DaytimeStress.Result,
    val rr: List<RrInterval>,
    val usesPersonalBaseline: Boolean,
)

/**
 * Read one day's banked HR + R-R (today's unless [day] says otherwise) and build the intraday stress timeline.
 * Local-day window [midnight, now or the day's end]; [DaytimeStress] buckets it into waking hours and reuses the daily score's math, so
 * this is the same proxy at a finer grain (never a new score).
 *
 * WITHOUT the two additive HRV lenses, and OFF the main thread (#2181). Until then this ran straight
 * from a LaunchedEffect body, so it sat on Dispatchers.Main: Room's suspend DAOs move the queries off
 * it, but the merge, the scoring pass and both lenses ran on the UI thread. That does not merely delay
 * the chart, it holds the frame, which is why the screen sat blank rather than showing an empty chart
 * filling in. FullDayChartScreen already wraps its equivalent work in Dispatchers.Default.
 *
 * The lenses moved out because the chart never used them and was waiting for them anyway.
 * `HrvFreqDomain` is a Lomb-Scargle periodogram, chosen so uneven beat spacing is not resampled away,
 * and it costs what that choice costs: about 79 probed frequencies across VLF/LF/HF, each walking the
 * whole beat series with a sine and a cosine per beat. The caller computes them from the `rr` carried
 * out here, so they cost no second read and hold up nothing.
 */
private suspend fun loadDaytimeCore(
    vm: AppViewModel,
    personalBaseline: Boolean,
    day: LocalDate = LocalDate.now(),
): DaytimeCore = withContext(Dispatchers.Default) {
    val zone = ZoneId.systemDefault()
    val dayWindow = stressLocalDayWindow(day, zone)
    val from = dayWindow.fromEpochSecond
    // Today is read up to now, an earlier day to its end.
    val nowSeconds = minOf(System.currentTimeMillis() / 1000L, dayWindow.toEpochSecondInclusive)
    val tzOffsetSeconds = zone.rules.getOffset(Instant.ofEpochSecond(nowSeconds)).totalSeconds.toLong()
    val hr = vm.repo.hrSamplesUnion(vm.activeStrapId, from, nowSeconds, limit = 200_000)
    if (hr.size < DaytimeStress.minHourHrSamples) {
        return@withContext DaytimeCore(DaytimeStress.Result.EMPTY, emptyList(), false)
    }
    val rr = vm.repo.rrIntervalsUnion(vm.activeStrapId, from, nowSeconds, limit = 200_000)
    // Wrist accelerometer for the motion gate: an ambulatory hour is EXERTION, not stress, so it is
    // masked rather than scored (DaytimeStress). Same repo read as R-R; empty on hardware or imports
    // with no gravity, which is exactly the "no masking, prior behaviour" degradation.
    val gravity = vm.repo.gravitySamplesUnion(vm.activeStrapId, from, nowSeconds, limit = 200_000)
    // Score against the PERSONAL cross-day baseline only when the user opted in (#463) AND enough worn
    // history exists (DaytimeBaselines.scoringMode is the degradation gate); else the day's own calm
    // hours (DayRelative, the default). The trailing-history reads happen only past the HR-count guard
    // above and only while the toggle is ON, so the default read is byte-identical to before. Twin of
    // the shared iOS DaytimeStressMode resolver.
    val mode = selectedDaytimeStressMode(
        vm.repo, vm.activeStrapId, dayWindow.day, zone, personalBaseline,
    )
    // includeTimeline: the SLIDING read, so the screen's line moves in half-hours instead of stepping
    // through whole clock hours (#2144). The scored unit is still a full hour; this only decides how
    // often that hour is re-read, so a thin ten minutes now costs the windows that overlap it rather
    // than a whole hour of chart. The Today card and the widget have always asked for this; the screen
    // people actually study was the one still stepping.
    //
    // It is not free, which is why it was opt-in: a second bucketing pass and one RMSSD per extra
    // window, on a screen already doing three windowed reads. Since #2144 that cost only lands when
    // today's heart rate has actually moved, which is what makes it affordable here.
    val daytime = DaytimeStress.analyze(hr, rr, gravity, tzOffsetSeconds, mode, includeTimeline = true)
    // ADDITIVE advanced readouts from the SAME `rr`. Each engine self-gates and returns null when
    // its requirement is not met, in which case its row is simply hidden in the UI.
    DaytimeCore(
        daytime,
        rr,
        usesPersonalBaseline = mode is DaytimeStress.ScoringMode.BaselineRelative,
    )
}

// MARK: - Loaded content

// PERF (#scroll-jank): a [LazyListScope] extension so the 5 sections build lazily under
// [LazyScreenScaffold] (only the rows on screen are composed). Same order, the SAME
// `staggeredAppear(0..4)` indices, and the inter-section spacing is the scaffold's 20dp
// `Arrangement.spacedBy` — identical to the eager ColumnScope it replaced.
private fun androidx.compose.foundation.lazy.LazyListScope.StressContent(
    model: StressModel,
    days: List<DailyMetric>,
    heroDays: List<StressDay>,
    dayBack: Int,
    onDayBack: (Int) -> Unit,
    daytime: DaytimeStress.Result?,
    shownHours: DaytimeStress.Result?,
    daytimeUsesPersonalBaseline: Boolean,
    stressIndex: StressIndex.Components?,
    freqHrv: HrvFreqDomain.Bands?,
    onBreathe: () -> Unit,
) {
    val back = dayBack.coerceIn(0, heroDays.lastIndex)
    item { StressHero(heroDays[back], back, heroDays.lastIndex, onDayBack) }
    item {
        AuraCta(
            if (daytime?.sustainedHigh == true) uiString(R.string.stress_breathe_now, daytime.sustainedRun) else uiString(R.string.l10n_stress_screen_start_a_breathe_session_9619e5c0),
            Modifier.fillMaxWidth(),
            onClick = onBreathe,
        )
    }
    // The chosen day's hours. A null read is still running, which is said; an empty one is a day without readings.
    when {
        shownHours == null -> item { StressDaytimeLoading(today = back == 0) }
        shownHours.scored.isNotEmpty() -> {
            item { StressDayCard(shownHours) }
            item { StressSplitCard(shownHours) }
        }
    }
    // These are today's readings. On an earlier day the main card already carries that day's own.
    if (back == 0) item { StressSignals(model, days, stressIndex, freqHrv) }
    item { StressTrendSection(model) }
    item { StressHow(shownHours, daytimeUsesPersonalBaseline) }
}

/** The readings behind the number. The two short tiles are extra measures from today's beats; they do not change the score. */
@Composable
private fun StressSignals(model: StressModel, days: List<DailyMetric>, stressIndex: StressIndex.Components?, freqHrv: HrvFreqDomain.Bands?) {
    fun versus(delta: Double?) = delta?.let { d -> uiString(R.string.stress_vs_usual, (if (d > 0) "+" else "") + d.roundToInt()) }
    fun tile(key: String, label: String, value: String?, unit: String, caption: String?, spark: List<Double>, preset: AuraPreset) = BentoTile(
        key = key, label = label, value = value ?: "--", unit = unit, fraction = null, caption = caption, spark = spark, preset = preset,
        tint = Color.White, hasValue = value != null, goal = false, spoken = "$label, ${value ?: "--"} $unit ${caption.orEmpty()}", onClick = null,
    )
    val tiles = buildList {
        add(tile("hrv", "HRV", model.hrvToday?.roundToInt()?.toString(), "ms", versus(model.hrvDelta), days.mapNotNull { it.avgHrv }.takeLast(14), Aura.Hrv))
        add(tile("rhr", uiString(R.string.l10n_stress_screen_resting_hr_26677094), model.rhrToday?.toString(), "bpm", versus(model.rhrDelta), days.mapNotNull { it.restingHr?.toDouble() }.takeLast(14), Aura.Heart))
        add(tile("calm", uiString(R.string.stress_calm_days), model.calmTimeValue.removeSuffix("%"), "%", null, emptyList(), Aura.Indigo))
        if (stressIndex != null) add(tile("index", uiString(R.string.stress_index), stressIndex.si.roundToInt().toString(), "", null, emptyList(), Aura.Body))
        val ratio = freqHrv?.lfhf
        if (ratio != null) add(tile("balance", "LF/HF", StressTrace.formatRatio(ratio), "", null, emptyList(), Aura.Spo2))
        else if (freqHrv != null && freqHrv.hf > 0) add(tile("hf", "HF", freqHrv.hf.roundToInt().toString(), "ms²", null, emptyList(), Aura.Spo2))
    }
    BentoGrid(tiles, detailed = false)
}

/** One line that opens to say how the number is made, and what today's hours left out. */
@Composable
private fun StressHow(day: DaytimeStress.Result?, usesPersonalBaseline: Boolean) {
    val moving = day?.activityMaskedHours ?: 0
    val lastScored = day?.timeline?.lastOrNull { it.level != null }?.startTs
    val notes = listOfNotNull(
        uiString(if (usesPersonalBaseline) R.string.stress_timeline_caption_personal else R.string.stress_timeline_caption_day).takeIf { day != null },
        if (moving > 0) pluralStringResource(R.plurals.stress_hours_excluded_moving, moving, moving) else null,
        // Said only when the newest reading is far enough behind the clock to look broken (#2144).
        lastScored?.takeIf { System.currentTimeMillis() / 1000L - it >= staleTimelineSeconds }
            ?.let { uiString(R.string.l10n_stress_screen_scored_through_1_s_later_hours_fbb7d6c7, pointTimeLabel(it)) },
    )
    NoticeRow(
        Icons.Outlined.Info, StressRamp.CALM, uiString(R.string.stress_how),
        uiString(R.string.l10n_stress_screen_we_compare_today_s_resting_heart_a9cd0955), extra = notes.joinToString("\n\n").ifEmpty { null },
    )
}

/**
 * How far behind the clock the newest scored hour has to be before the timeline says so (#2144).
 *
 * An hour is scored once its bucket holds [DaytimeStress.minHourHrSamples] heart-rate samples, and
 * that is the ONLY test: there is no completeness rule, so the hour in progress scores as soon as it
 * has banked enough, which on a strap streaming at roughly 1 Hz is a few minutes in. What actually
 * decides how far back the curve ends is therefore sample DENSITY, not the clock, and a strap that
 * banks history in chunks rather than streaming leaves recent hours under the bar for a while.
 *
 * So a healthy curve can end anywhere from minutes to an hour or two back depending on how the day's
 * data arrived, and a threshold here has to clear all of that to avoid crying wolf. Two and a half
 * hours is past what any of it explains, which is about where a reader starts wondering whether
 * syncing has died rather than reading the chart.
 */
private const val staleTimelineSeconds: Long = 150L * 60L

// MARK: - Today host: the intraday curve as a compact card (#2040 follow-up)

/**
 * The stress curve as a card for the Today screen, mirroring the home-screen widget.
 *
 * READ-ONLY on purpose. The Stress tab's own timeline is the interactive one, with scrubbing, a
 * crosshair and per-hour tooltips; hosting that here would put two live charts on two screens fighting
 * over the same gestures. This is the same rule the Sleep tab's hosted "Stages" card follows, where the
 * Today host mirrors only the display.
 *
 * The scale and the peak come from [StressTrace], the helper the widget draws through, so the two agree.
 */
@Composable
internal fun StressTodayCard(
    points: List<StressPoint>,
    activityMaskedHours: Int,
    modifier: Modifier = Modifier,
) {
    val stats = remember(points) { StressTrace.stats(points) }
    val textTertiary = Palette.textTertiary
    // #2106: the movement marks read as data, not chrome, so they take the same tone the WIDGET
    // already uses for them rather than the tertiary one the axis labels use.

    NoopCard(tint = Palette.stressColor, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The SAME title the Customise list offers, so what you added and what appears are
                // recognisably one thing. "Stress" alone collided with the pinned Your Cards tile,
                // which shows a number rather than this curve.
                Overline(uiString(R.string.hosted_card_stress_title), modifier = Modifier.weight(1f))
                if (stats != null) {
                    Text(
                        uiString(R.string.trends_complete_04771532, StressTrace.formatLevel(stats.peak.level ?: 0.0), pointTimeLabel(stats.peak.ts)),
                        style = NoopType.footnote,
                        color = Palette.textSecondary,
                    )
                }
            }

            if (stats == null) {
                // Two states, two answers, which is the distinction the WIDGET already draws and this card
                // did not. Outside the 06:00-22:00 scored window nothing is coming until morning, and at
                // 1am the local day has just rolled over with no waking hour in it at all: saying
                // "Calibrating" there claims the app is working on something it will not touch for hours.
                // Inside the window it is the honest word, the day simply not having produced a scorable
                // hour yet. Both strings already exist and are translated, so this borrows rather than
                // adds. Honest blank either way, never a flat line at zero.
                val outsideScoredWindow =
                    !DaytimeStress.isWakingHourOfDay(java.time.LocalTime.now().hour)
                Text(
                    uiString(
                        if (outsideScoredWindow) {
                            R.string.l10n_stress_glance_widget_resumes_in_the_morning_a640b49f
                        } else {
                            R.string.l10n_today_screen_calibrating_37c2c9bd
                        }
                    ),
                    style = NoopType.footnote,
                    color = textTertiary,
                )
            } else {
                StressField(points)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(points.first(), points.last()).forEach { Text(pointTimeLabel(it.ts), style = NoopType.footnote, color = textTertiary) }
                }

                Text(
                    uiString(R.string.l10n_stress_screen_avg_complete_9c906427, StressTrace.formatLevel(stats.mean)),
                    style = NoopType.footnote,
                    color = textTertiary,
                )
                if (activityMaskedHours > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.stress_hours_excluded_moving,
                            activityMaskedHours,
                            activityMaskedHours,
                        ),
                        style = NoopType.footnote,
                        color = textTertiary,
                    )
                }
            }
        }
    }
}

/**
 * A point's clock time, in the device's own short format.
 *
 * NOT [hourLabel]: that renders an hour-of-day and nothing finer, which was correct while every point
 * sat on the hour. The timeline now reads its window every half hour, so a peak at 09:30 would have
 * been labelled "9 am" and an axis tick at 06:30 "6 am" — wrong by up to half an hour, and silently,
 * since the number beside it would still be the right one. The widget formats the timestamp for the
 * same reason.
 */
internal fun pointTimeLabel(ts: Long): String =
    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
        .format(java.util.Date(ts * 1_000L))

// MARK: - Daytime autonomic-load line (gradient, same scale as the gauge)
//
// Interactive Canvas line over the scored waking hours. Tap or drag to scrub across hours
// and see the stress level at a specific time in a tooltip pill. The Y-axis shows the 0–3
// scale with hairline grid lines. Unscored hours break the line (honest gap, no interpolation).

// MARK: - 3 · Trend (range-controlled)

@Composable
private fun StressTrendSection(model: StressModel, modifier: Modifier = Modifier) {
    var range by remember { mutableStateOf(StressRange.Month) }
    val points = remember(model, range) { model.windowedTrend(range) }
    val values = remember(points) { points.map { it.value } }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        SectionHeader(uiString(R.string.stress_trend))
        if (points.size >= 2) {
            val avg = values.average()
            NoopCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PeriodBars(points.map { it.day }, values, StressRamp.STEADY, { String.format(Locale.US, "%.1f", it) }, fromZero = true)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        TrendFooterItem(uiString(R.string.stress_lowest), String.format(Locale.US, "%.1f", values.min()))
                        TrendFooterItem(uiString(R.string.stress_average), String.format(Locale.US, "%.1f", avg))
                        TrendFooterItem(uiString(R.string.stress_highest), String.format(Locale.US, "%.1f", values.max()))
                    }
                }
            }
            // The one segmented control — full width, right-aligned.
            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                SegmentedPillControl(
                    items = StressRange.entries,
                    selection = range,
                    label = { it.label },
                    onSelect = { range = it },
                )
            }
        } else {
            NoopCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        uiString(R.string.l10n_stress_screen_not_enough_recent_days_to_chart_c072bade),
                        style = NoopType.subhead,
                        color = Palette.textTertiary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TrendFooterItem(label: String, value: String) {
    Column(modifier = Modifier.weight(1f)) {
        Text(label, style = NoopType.footnote, color = Palette.textSecondary)
        Text(value, style = AuraType.dot(32f), color = Palette.textPrimary)
    }
}

// MARK: - Empty / loading states

/**
 * The intraday timeline while its read is still running (#2535).
 *
 * Deliberately NOT the same as [StressEmpty]: that one says there is no stress history at all, which is a
 * conclusion. This one says the answer is still being computed, which is what a caller waiting on the
 * thirty-day fold actually needs to see.
 *
 * Keeps the header and the tint [StressDaytimeSection] uses, so the section does not appear out of nowhere
 * when the read lands. The height is approximate, not equal: the real card carries a chart and is taller.
 * Twin of the Swift `daytimeLoading`.
 */
@Composable
private fun StressDaytimeLoading(today: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        NoopCard {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                // An earlier day arrives in a moment, so its card only holds the space.
                if (today) Text(
                    uiString(R.string.l10n_stress_screen_reading_today_s_heart_rate_7491835a),
                    style = NoopType.subhead,
                    color = Palette.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun StressLoading() {
    NoopCard {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                uiString(R.string.l10n_stress_screen_reading_your_heart_rate_variability_and_c0249246),
                style = NoopType.subhead,
                color = Palette.textTertiary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun StressEmpty() {
    DataPendingNote(
        title = uiString(R.string.l10n_stress_screen_no_stress_history_yet_ec962e3c),
        body = "No stress history yet. Import your WHOOP export in Data Sources to see it.",
    )
}

// MARK: - Stress band

internal enum class StressBand(val title: String, val tone: StrandTone) {
    Low("LOW", StrandTone.Positive),
    Medium("MEDIUM", StrandTone.Warning),
    High("HIGH", StrandTone.Critical);

    companion object {
        fun forScore(score: Double): StressBand = when {
            score < 1.0 -> Low
            score < 2.0 -> Medium
            else -> High
        }
    }
}

// MARK: - Stress ramp (the WHOOP Stress sweep: blue → green → amber)
//
// The Stress screen's one ramp, matching the iOS StressRamp exactly. WHOOP has NO gold:
// calm reads as the link blue, a balanced day as positive green, and a high-stress day as
// warning amber. The PipBar tint, the day autonomic-load line, the Calm/Moderate/High totals
// bar and the trend all sample this SAME ramp, so the colour language is identical across the
// screen. Never the gold or red→green recovery ramp.

internal object StressRamp {
    val CALM = Color(0xFF86B4FF)   // blue: low
    val STEADY = Color(0xFFC79BFF) // violet: medium
    val TENSE = Color(0xFFFF8A5C)  // orange: high

    /** The 3-stop ramp, evenly spaced (blue → green → amber). */
    val stops: List<Pair<Float, Color>> = listOf(
        0.00f to CALM,
        0.50f to STEADY,
        1.00f to TENSE,
    )

    /** Sample the ramp at a 0–3 stress score. */
    fun color(score: Double): Color = Palette.sample(stops, (score / 3.0).toFloat())
}

// MARK: - Trend range (the W/M/3M/6M/1Y/ALL window, mirroring ExploreRange)

internal enum class StressRange(val label: String, val days: Int?) {
    Week("W", 7),
    Month("M", 30),
    Quarter("3M", 90),
    Half("6M", 180),
    Year("1Y", 365),
    All("ALL", null),
}

// MARK: - Stress model (transparent: stored value OR z-score derivation)

// #753: `internal` (was file-private) so Today's pinned Stress card can build the SAME model the detail
// screen shows and read `model.score`, instead of taking the stress series' last banked row. The pinned card
// and the detail page then derive today's score identically (stored row preferred, else live RHR/HRV
// baseline) and refresh on the same data, so the pinned card never lags the detail page (e.g. a stale "2").
// The constructor stays private; only the companion `build` factory is exposed.
internal class StressModel private constructor(
    val score: Double,            // 0–3 (today)
    val band: StressBand,
    val explanation: String,
    val rhrToday: Int?,
    val hrvToday: Double?,
    val rhrDelta: Double?,        // today − baseline mean (bpm)
    val hrvDelta: Double?,        // today − baseline mean (ms)
    val fullTrend: List<TrendPoint>, // entire daily proxy history, oldest → newest
    val calmTimeValue: String,
    val calmTimeCaption: String,
    val usingStored: Boolean,     // true when today's value came from the stored series
) {
    data class TrendPoint(val day: String, val value: Double)

    /** The full daily proxy trend, sliced to the selected trailing window (count-based,
     *  matching the day budget). Falls back to ALL when the trailing slice has < 2 points.
     *
     *  #1600: returns the POINTS, not bare values. The chart needs the day beside each value to name
     *  it on the scrub read-out, and deriving the labels from a second call that re-applied this
     *  windowing — including the `size >= 2` fallback — would risk the two lists disagreeing. Charts
     *  drop mismatched selection labels SILENTLY, so that divergence would present as the read-out
     *  simply not working. One list, mapped twice at the call site, cannot desynchronise. */
    fun windowedTrend(range: StressRange): List<TrendPoint> {
        val days = range.days ?: return fullTrend
        val slice = fullTrend.takeLast(days)
        return if (slice.size >= 2) slice else fullTrend
    }

    companion object {
        /** Build from oldest→newest daily metrics plus any stored "stress" series.
         *  Returns null only when there is no usable signal at all. */
        fun build(days: List<DailyMetric>, stored: Map<String, Double>): StressModel? {
            // Carry (#543): today's own row is often vitals-less until the overnight is analyzed —
            // especially right after an app update relaunches and re-runs the pass — so score the NEWEST
            // day that actually carries usable signal (RHR/HRV, or a stored/imported stress value) instead
            // of calibrating, the same last-night carry every other Today vital uses. The predicate mirrors
            // the storedToday||derived gate below, so an imported stress-only latest day is still honored
            // (not skipped). Falls back to the last row when no day has any signal (cold start).
            val idx = days.indexOfLast {
                it.restingHr != null || it.avgHrv != null || stored.containsKey(it.day)
            }.let { if (it >= 0) it else days.size - 1 }
            if (idx < 0) return null   // no days at all
            val today = days[idx]

            // Baseline window: up to 30 days ending the day BEFORE the scored day, so it's measured
            // against its own recent past rather than itself.
            val baseline = if (idx > 0) days.subList(0, idx).takeLast(30) else emptyList()

            val rhrBase = baseline.mapNotNull { it.restingHr?.toDouble() }
            val hrvBase = baseline.mapNotNull { it.avgHrv }

            val meanRHR = mean(rhrBase)
            val sdRHR = std(rhrBase, meanRHR)
            val meanHRV = mean(hrvBase)
            val sdHRV = std(hrvBase, meanHRV)

            val rhrT = today.restingHr?.toDouble()
            val hrvT = today.avgHrv

            val derivedAvailable = (rhrT != null && meanRHR != null) || (hrvT != null && meanHRV != null)
            val storedToday = stored[today.day]
            if (storedToday == null && !derivedAvailable) return null

            val derivedToday: Double? = if (derivedAvailable) {
                squash(rawScore(rhrT, meanRHR, sdRHR, hrvT, meanHRV, sdHRV))
            } else {
                null
            }

            val s = storedToday ?: derivedToday ?: 1.5
            val usingStored = storedToday != null
            val band = StressBand.forScore(s)
            val rhrDelta = if (rhrT != null && meanRHR != null) rhrT - meanRHR else null
            val hrvDelta = if (hrvT != null && meanHRV != null) hrvT - meanHRV else null
            val explanation = explanation(band, rhrDelta, hrvDelta)

            // Full daily proxy history: stored value if present for the day, else the
            // z-score derivation against the SAME baseline so the line is comparable.
            val pts = ArrayList<TrendPoint>()
            for (d in days) {
                val v = stored[d.day]
                if (v != null) {
                    pts.add(TrendPoint(d.day, v.coerceIn(0.0, 3.0)))
                    continue
                }
                val dRHR = d.restingHr?.toDouble()
                val dHRV = d.avgHrv
                if ((dRHR == null || meanRHR == null) && (dHRV == null || meanHRV == null)) continue
                pts.add(TrendPoint(d.day, squash(rawScore(dRHR, meanRHR, sdRHR, dHRV, meanHRV, sdHRV))))
            }

            // "Calm time": share of the last 30 charted days that sat in the LOW band.
            val recent = pts.takeLast(30)
            val calmValue: String
            val calmCaption: String
            if (recent.isEmpty()) {
                calmValue = "—"
                calmCaption = "needs history"
            } else {
                val calm = recent.count { it.value < 1.0 }
                val pct = (calm.toDouble() / recent.size * 100).roundToInt()
                calmValue = "$pct%"
                calmCaption = "low-stress days · ${recent.size}d"
            }

            return StressModel(
                score = s,
                band = band,
                explanation = explanation,
                rhrToday = today.restingHr,
                hrvToday = hrvT,
                rhrDelta = rhrDelta,
                hrvDelta = hrvDelta,
                fullTrend = pts,
                calmTimeValue = calmValue,
                calmTimeCaption = calmCaption,
                usingStored = usingStored,
            )
        }

        // MARK: Stress math (pure helpers, ported from StressMath)

        private fun mean(xs: List<Double>): Double? =
            if (xs.isEmpty()) null else xs.sum() / xs.size

        /** Population standard deviation; 0 when there's no spread. */
        private fun std(xs: List<Double>, m: Double?): Double {
            if (m == null || xs.size <= 1) return 0.0
            val v = xs.sumOf { (it - m) * (it - m) } / xs.size
            return sqrt(v)
        }

        /** Combined autonomic z-score. RHR-up and HRV-down both push it positive. */
        private fun rawScore(
            rhrToday: Double?, meanRHR: Double?, sdRHR: Double,
            hrvToday: Double?, meanHRV: Double?, sdHRV: Double,
        ): Double {
            var sum = 0.0
            if (rhrToday != null && meanRHR != null && sdRHR > 0.0001) {
                sum += (rhrToday - meanRHR) / sdRHR        // up = stress
            }
            if (hrvToday != null && meanHRV != null && sdHRV > 0.0001) {
                sum += (meanHRV - hrvToday) / sdHRV        // down = stress
            }
            return sum
        }

        /** Logistic squash of the raw z-sum onto 0–3 (baseline 0 → 1.5). */
        private fun squash(raw: Double): Double =
            (3.0 / (1.0 + exp(-raw))).coerceIn(0.0, 3.0)

        private fun explanation(band: StressBand, rhrDelta: Double?, hrvDelta: Double?): String {
            val rhrUp = (rhrDelta ?: 0.0) > 1.0
            val hrvDn = (hrvDelta ?: 0.0) < -1.0
            val hrvUp = (hrvDelta ?: 0.0) > 1.0
            val rhrDn = (rhrDelta ?: 0.0) < -1.0
            return when (band) {
                StressBand.High -> when {
                    rhrUp && hrvDn -> "Resting HR is elevated and HRV is below your baseline, both classic signs of high activation. Prioritise rest, hydration and an easy day."
                    hrvDn -> "HRV has dropped well below your baseline, pointing to elevated stress or fatigue. Ease off and give your body time to recover."
                    rhrUp -> "Resting heart rate is running high versus your norm. Your body is under load today. Keep effort light."
                    else -> "Your autonomic markers are skewed toward stress today. Treat it as a recovery-focused day."
                }
                StressBand.Medium -> when {
                    rhrUp || hrvDn -> "Slightly off baseline (${if (rhrUp) "resting HR is a touch high" else "HRV is a little low"}), so you're moderately activated. Nothing alarming; just don't overreach."
                    else -> "You're sitting around your typical autonomic baseline: moderate stress, a normal, balanced day."
                }
                StressBand.Low -> when {
                    rhrDn && hrvUp -> "Resting heart rate is low and HRV is up. Your nervous system looks well-recovered and calm. A great day to push if you want to."
                    hrvUp -> "HRV is above baseline, a sign of a relaxed, well-recovered nervous system. Stress is low."
                    else -> "Resting heart rate and HRV are sitting at or below baseline: low physiological stress. You're in a calm, recovered state."
                }
            }
        }
    }
}
