package com.noop.ui

import com.noop.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.analytics.HrvAnalyzer
import com.noop.analytics.HrvAnalyzerTrace
import com.noop.analytics.SpotHrvReading
import com.noop.ble.rrFollows
import com.noop.data.MetricSeriesRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Manual HRV snapshot — "Take an HRV reading" (#127). Kotlin parity twin of
 * Strand/Screens/HRVSnapshotView.swift.
 *
 * A short, deliberate seated capture: the user sits still and breathes normally while the strap's
 * live R-R intervals (the reliable 0x2A37 stream) accumulate for ~60 s. A WHOOP 5.0 sends them in bursts,
 * so a minute without enough of them goes on, for up to three minutes. We then run the full
 * HrvAnalyzer cleaning pipeline (range filter → Malik ectopic rejection → ≥MIN_BEATS) and surface the
 * headline RMSSD plus SDNN, mean HR and the beats used. Saving banks the RMSSD as a single point in
 * the generic metric series ("hrv_snapshot", source "manual-hrv") so it sits beside every other
 * source for the explorer/trends.
 *
 * The live ingest uses the shared [rrPackets] stream; the capture buffer is uncapped (unlike
 * Breathe's rolling 30) because the analysis wants every clean beat. The countdown display and the
 * ingest cutoff both derive from one monotonic clock.
 */
@Composable
fun HrvSnapshotScreen(
    viewModel: AppViewModel,
    source: SpotHrvReading.Source = SpotHrvReading.Source.UNKNOWN,
    onClose: () -> Unit,
) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(HrvPhase.Idle) }
    // Every R-R interval (ms) collected during the active capture window — uncapped on purpose; the
    // analyzer wants the whole window.
    // A pause between two bursts is a 0: no beat, and no difference is taken across it.
    val captureBuffer = remember { mutableStateOf<List<Int>>(emptyList()) }
    var secondsRemaining by remember { mutableIntStateOf(HRV_CAPTURE_SECONDS) }
    // Monotonic start of the active capture — the single time base for the countdown display, the
    // ingest cutoff, and the finish deadline. Null outside a capture.
    var captureStart by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    // Live RMSSD over the beats gathered so far (a running indicator while capturing; the final figure
    // comes from the cleaned HrvAnalyzer.analyzeRaw).
    var runningRmssd by remember { mutableStateOf<Double?>(null) }
    // The completed analysis (null until Done).
    var result by remember { mutableStateOf<HrvAnalyzer.HrvResult?>(null) }
    // Whether the just-finished snapshot has been saved (drives the Save button → "Saved").
    var saved by remember { mutableStateOf(false) }

    val bonded = live.bonded

    // Keep the live HR stream on for the duration of the reading (ref-counted with Live/Health/Breathe).
    DisposableEffect(Unit) {
        viewModel.requestRealtimeHr()
        onDispose { viewModel.releaseRealtimeHr() }
    }

    // Pull new R-R intervals into the capture buffer as they arrive. rrSeq-keyed: equal
    // consecutive packets both count (see LiveRrPackets.kt).
    LaunchedEffect(Unit) {
        var last: TimeSource.Monotonic.ValueTimeMark? = null
        viewModel.live
            .rrPackets()
            .collect { rr ->
                val follows = last?.let { rrFollows(it.elapsedNow().inWholeMilliseconds, rr) } ?: true
                last = TimeSource.Monotonic.markNow()
                if (phase != HrvPhase.Capturing) return@collect
                // Deadline gate: intervals on or after the last second stay out.
                val start = captureStart ?: return@collect
                if (!captureWindowOpen(start.elapsedNow().inWholeMilliseconds)) return@collect
                val merged = captureBuffer.value.let { if (follows || it.isEmpty()) it else it + 0 } + rr
                captureBuffer.value = merged
                runningRmssd = HrvAnalyzer.liveRmssd(merged)
            }
    }

    // Capture countdown — only ticks while capturing; on the deadline, run the cleaning analysis.
    // Derived from the monotonic clock: a late resume jumps to the correct remaining value instead
    // of stretching the window (the old per-callback decrement did).
    LaunchedEffect(phase) {
        if (phase != HrvPhase.Capturing) return@LaunchedEffect
        val start = captureStart ?: return@LaunchedEffect
        while (true) {
            val elapsedMs = start.elapsedNow().inWholeMilliseconds
            secondsRemaining = remainingCaptureSeconds(elapsedMs)
            if (captureComplete(captureBuffer.value, elapsedMs)) break
            delay(1000 - elapsedMs % 1000)   // sleep to the next whole-second boundary
        }
        // End the capture and run the full cleaning analysis over everything collected.
        val captureMs = start.elapsedNow().inWholeMilliseconds
        val raw = captureBuffer.value.map { it.toDouble() }
        // A capture whose collected beat time exceeds the wall clock it ran for held duplicated
        // beats (e.g. overlapping live sources) — refuse the number rather than publish it.
        if (HrvAnalyzer.spotCaptureOverCounted(raw.sum(), captureMs)) {
            result = HrvAnalyzer.HrvResult.empty(raw.size)
            phase = HrvPhase.Done
            return@LaunchedEffect
        }
        // HRV & Autonomic test mode (Test Centre Group G): when the mode is on, emit the cleaning trace
        // (nInput / nClean / rejected fraction, the range + Malik ectopic counts, the minBeats + spot
        // gates, RMSSD/SDNN/meanNN) tagged HRV. analyzeTrace returns the SAME HrvResult analyzeRaw would
        // (it reuses analyzeRaw verbatim), so the headline RMSSD is byte-identical with the trace on or off.
        // Zero cost when off: one SharedPreferences bool read and analyzeTrace is never called, so the plain
        // analyzeRaw path below runs untouched. Mirrors the macOS HRVSnapshotView wiring.
        result = if (com.noop.testcentre.TestCentre.from(context)
                .active(com.noop.testcentre.TestDomain.HRV)
        ) {
            val (traced, lines) = HrvAnalyzerTrace.analyzeTrace(
                raw, HrvAnalyzer.DEFAULT_SPOT_MAX_REJECTED_FRACTION, path = "spot",
            )
            for (line in lines) viewModel.ble.externalLog(line, com.noop.testcentre.TestDomain.HRV)
            traced
        } else {
            HrvAnalyzer.analyzeRaw(raw, HrvAnalyzer.DEFAULT_SPOT_MAX_REJECTED_FRACTION)
        }
        phase = HrvPhase.Done
    }

    // PERF (#707): lazy scaffold — each section is one `item { }`; the capture dial ticks `secondsRemaining`
    // each second during a capture, and a LazyColumn confines that tick's recomposition to the visible
    // items. Conditional sections use `if (cond) { item {} }` so a hidden result/hint adds no row. Order +
    // spacing identical (LazyColumn reproduces the eager `spacedBy(20.dp)`).
    LazyScreenScaffold(
        title = uiString(R.string.l10n_hrv_snapshot_screen_hrv_reading_a2cf71f3),
        subtitle = uiString(R.string.hs_subtitle),
    ) {
        item {
            Column(
                Modifier.fillMaxWidth().heroSurface(Aura.Hrv).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                CaptureDial(
                    fraction = if (phase == HrvPhase.Idle) null else captureFraction(phase, secondsRemaining).toDouble(),
                    value = dialValue(phase, runningRmssd, result),
                    sub = when {
                        phase != HrvPhase.Capturing -> null
                        secondsRemaining > 0 -> uiString(R.string.hs_left, secondsRemaining, captureBuffer.value.count { it > 0 })
                        else -> uiString(R.string.hs_collected, captureBuffer.value.count { it > 0 })
                    },
                )
                result?.takeIf { phase == HrvPhase.Done && it.rmssd != null }?.let { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Reading(uiString(R.string.l10n_hrv_snapshot_screen_sdnn_9ab9ee2a), formatHrv(r.sdnn, "%.0f") + " ms")
                        Reading(uiString(R.string.l10n_hrv_snapshot_screen_mean_hr_6c9272dd), formatHrv(meanHr(r.meanNN), "%.0f") + " bpm")
                        Reading(uiString(R.string.l10n_hrv_snapshot_screen_beats_12aafda0), "${r.nClean}")
                    }
                }
                Text(instruction(phase, bonded, result, waiting = secondsRemaining <= 0), style = NoopType.subhead, color = heroText, textAlign = TextAlign.Center)
            }
        }

        val r = result
        if (phase == HrvPhase.Done && r?.rmssd != null) item {
            AuraCta(uiString(if (saved) R.string.hs_saved else R.string.hs_save), Modifier.fillMaxWidth(), Icons.Filled.Download, enabled = !saved) {
                val row = MetricSeriesRow(
                    deviceId = HRV_SNAPSHOT_SOURCE_ID,
                    day = hrvDayKey(Date()),
                    key = HRV_SNAPSHOT_METRIC_KEY,
                    value = r.rmssd,
                )
                saved = true // optimistic — the write is local + idempotent
                scope.launch {
                    runCatching {
                        viewModel.repo.upsertMetricSeries(listOf(row))
                    }.onFailure { saved = false }
                }
            }
        }

        item {
            val capturing = phase == HrvPhase.Capturing
            AuraCta(
                primaryLabel(phase), Modifier.fillMaxWidth(),
                if (capturing) Icons.Filled.Stop else Icons.Filled.MonitorHeart, enabled = bonded || capturing,
            ) {
                secondsRemaining = HRV_CAPTURE_SECONDS
                runningRmssd = null
                if (capturing) {
                    phase = HrvPhase.Idle
                    captureStart = null
                } else {
                    captureBuffer.value = emptyList()
                    result = null
                    saved = false
                    captureStart = TimeSource.Monotonic.markNow()
                    phase = HrvPhase.Capturing
                }
            }
        }

        // Source-aware caveat (a 5/MG's R-R is optical PPG, noisier than a chest strap).
        item {
            NoopCard {
                Fold(uiString(R.string.hs_how)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            uiString(R.string.l10n_hrv_snapshot_screen_a_60_second_snapshot_of_your_35f03f7c),
                            style = NoopType.footnote, color = Palette.textTertiary,
                        )
                        Text(SpotHrvReading.caveatFor(source), style = NoopType.footnote, color = Palette.textTertiary)
                    }
                }
            }
        }
    }
}

// MARK: - Capture phase

private enum class HrvPhase { Idle, Capturing, Done }

// MARK: - Capture dial

/** A ring that fills over the minute, around the RMSSD so far. A null [fraction] is a reading not started. */
@Composable
private fun CaptureDial(fraction: Double?, value: String, sub: String?) {
    val a11y = if (sub != null) listOf(value, "ms", sub).joinToString(" ") else value
    Box(Modifier.size(250.dp).clearAndSetSemantics { contentDescription = a11y }, contentAlignment = Alignment.Center) {
        AuraDial(fraction, Modifier.matchParentSize())
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = AuraType.dot(72f), color = Palette.textPrimary, maxLines = 1, softWrap = false)
            Text("ms", style = NoopType.body, color = heroText)
            if (sub != null) Text(sub, style = NoopType.footnote, color = heroText, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun Reading(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = NoopType.footnote, color = heroText)
        Text(value, style = NoopType.title2, color = Palette.textPrimary, maxLines = 1)
    }
}

// MARK: - Pure view helpers (mirrors HRVSnapshotView)

/** Length of a capture in seconds. Mirrors HRVSnapshotView.captureSeconds. */
const val HRV_CAPTURE_SECONDS = 60

/** How long a capture may go on for a strap that has not sent enough beats after [HRV_CAPTURE_SECONDS]. */
const val HRV_CAPTURE_MAX_SECONDS = 180

/** Generic metric-series key for a manual HRV reading (matches Swift `HRVSnapshot.metricKey`). */
const val HRV_SNAPSHOT_METRIC_KEY = "hrv_snapshot"

/**
 * Source id this manual reading is stored under — its own source so it sits beside WHOOP / Apple for
 * the per-source explorer (matches Swift `HRVSnapshot.sourceId`).
 */
const val HRV_SNAPSHOT_SOURCE_ID = "manual-hrv"

/**
 * Whole seconds left for a monotonic elapsed time, never negative. Mirrors
 * HRVSnapshotView.remainingSeconds.
 */
fun remainingCaptureSeconds(elapsedMs: Long): Int =
    (HRV_CAPTURE_SECONDS - elapsedMs / 1000).coerceAtLeast(0L).toInt()

/** The ingest gate: intervals on or after the deadline stay out, however late the countdown coroutine runs. */
fun captureWindowOpen(elapsedMs: Long): Boolean = elapsedMs < HRV_CAPTURE_MAX_SECONDS * 1000L

/** Done after a minute that gives a number, otherwise as soon as there is one, at the latest at the deadline. */
internal fun captureComplete(beats: List<Int>, elapsedMs: Long): Boolean = !captureWindowOpen(elapsedMs) ||
    (remainingCaptureSeconds(elapsedMs) == 0 && SpotHrvReading.compute(beats) is SpotHrvReading.Outcome.Reading)

private fun captureFraction(phase: HrvPhase, secondsRemaining: Int): Float = when (phase) {
    HrvPhase.Idle -> 0f
    HrvPhase.Capturing -> (HRV_CAPTURE_SECONDS - secondsRemaining).toFloat() / HRV_CAPTURE_SECONDS.toFloat()
    HrvPhase.Done -> 1f
}

private fun dialValue(phase: HrvPhase, runningRmssd: Double?, result: HrvAnalyzer.HrvResult?): String =
    when (phase) {
        HrvPhase.Idle -> "—"
        HrvPhase.Capturing -> runningRmssd?.let { String.format(Locale.US, "%.0f", it) } ?: "…"
        HrvPhase.Done -> result?.rmssd?.let { String.format(Locale.US, "%.0f", it) } ?: "—"
    }

private fun primaryLabel(phase: HrvPhase): String = uiString(
    when (phase) {
        HrvPhase.Idle -> R.string.hs_take
        HrvPhase.Capturing -> R.string.hs_cancel
        HrvPhase.Done -> R.string.hs_again
    },
)

private fun instruction(phase: HrvPhase, bonded: Boolean, result: HrvAnalyzer.HrvResult?, waiting: Boolean): String = uiString(
    when {
        phase == HrvPhase.Capturing && waiting -> R.string.hs_waiting
        phase == HrvPhase.Capturing -> R.string.hs_running
        phase == HrvPhase.Done && result?.rmssd != null -> R.string.hs_done
        phase == HrvPhase.Done -> R.string.hs_noisy
        bonded -> R.string.hs_idle
        else -> R.string.hs_connect
    },
)

/** Format a nullable Double with a C-style format, em-dash for null. Shared with the tests. */
internal fun formatHrv(value: Double?, fmt: String): String =
    if (value == null) "—" else String.format(Locale.US, fmt, value)

/**
 * Mean heart rate (bpm) from the mean NN interval (ms): 60000 / meanNN. null when meanNN is missing
 * or non-positive. Mirrors HRVSnapshotView.meanHR.
 */
internal fun meanHr(meanNN: Double?): Double? =
    if (meanNN == null || meanNN <= 0) null else 60_000.0 / meanNN

/** The reading's local calendar day (yyyy-MM-dd) — the `day` of the metric store's natural key. */
private fun hrvDayKey(date: Date): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(date)
