package com.noop.ui

import androidx.compose.ui.graphics.Brush
import com.noop.R
import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.noop.analytics.LiveSessionEngine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.min
import kotlin.math.roundToInt

// The pace coach: a heart rate range for today, the heart rate now, and where it stands in between. The strap
// buzzes when it leaves the range, so the screen does not have to be watched.
//
// Presented from Today as a full-screen Dialog (the same idiom the live-workout overlay and the Charge
// breakdown sheet use). Dismissing the dialog does NOT end the session — [LiveSessionRunner.active] keeps
// the guardian coaching (wrist-first) and Today's entry card becomes the way back in. The RUNNER owns the
// realtime-HR arming (start/end), so this screen deliberately does not touch requestRealtimeHr itself.

/** Session goal the outer in-band arc fills toward (display-only; nothing ends at the hour). */
private const val IN_BAND_GOAL_SEC: Double = 3600.0

/** What today's range is made from: Charge, resting heart rate (the latest known one, else 60) and maximum heart rate. */
internal fun liveSessionConfig(vm: AppViewModel, context: Context): LiveSessionEngine.Config {
    val today = vm.today.value
    // recentDays runs from oldest to newest.
    val restingHr = today?.restingHr ?: vm.recentDays.value.lastOrNull { it.restingHr != null }?.restingHr ?: 60
    return LiveSessionEngine.Config(restingHr.toDouble(), ProfileStore.from(context.applicationContext).hrMax.toDouble(), today?.recovery)
}

/**
 * Begin a Live Session (or return the one already running). Builds the recovery-gated
 * [LiveSessionEngine.Config] from the SAME sources the rest of the app reads — today's Charge
 * (recovery) and resting HR from the merged daily metrics (latest known resting HR as the fallback,
 * 60 bpm only when the app has never seen one), HR-max from the user's profile (manual override or
 * Tanaka) — and wires the runner's side effects to the existing app-wide singletons: the BLE live bpm,
 * the strap buzz, the repository upsert, and the ref-counted realtime-HR stream. The tick runs on the
 * app-wide [AppViewModel]'s viewModelScope, so navigating away never kills the guardian.
 */
fun startOrResumeLiveSession(vm: AppViewModel, context: Context): LiveSessionRunner {
    val runner = LiveSessionRunner(
        config = liveSessionConfig(vm, context),
        deviceId = vm.activeStrapId,
        scope = vm.viewModelScope,
        readBpm = { vm.live.value.heartRate },
        buzz = { loops -> vm.buzz(loops, HapticPrefs.LIVE_SESSION) },
        persist = { row -> vm.repo.upsertLiveSession(row) },
        realtimeHr = { arm -> if (arm) vm.requestRealtimeHr() else vm.releaseRealtimeHr() },
    )
    // begin() is replace-guarded: an in-flight session is returned as-is and the fresh runner (which has
    // no side effects until started) is simply dropped, so a double-tap can never fork two sessions.
    return LiveSessionRunner.begin(runner)
}

/**
 * The full-screen Live Session surface. Renders the ACTIVE runner ([LiveSessionRunner.active]) — the
 * session itself belongs to the app, not to this dialog — and flips to the summary when the snapshot
 * reports ended (End tap here, or the runner's stale auto-end). If there is no active session (cleared
 * elsewhere, process restart), it closes out rather than showing an empty guardian.
 */
@Composable
fun LiveSessionScreen(vm: AppViewModel, onClose: () -> Unit) {
    val active by LiveSessionRunner.active.collectAsStateWithLifecycle()
    val runner = active
    LaunchedEffect(runner == null) { if (runner == null) onClose() }
    if (runner == null) return

    val snap by runner.snapshot.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize().background(Palette.surfaceBase)) {
        if (snap.ended) {
            LiveSessionSummary(
                vm = vm,
                runner = runner,
                snap = snap,
                onDone = {
                    LiveSessionRunner.clear(runner)
                    onClose()
                },
            )
        } else {
            LiveSessionBody(runner = runner, snap = snap, onEnd = { runner.end() })
        }
    }
}

// MARK: - The session under way

@Composable
private fun LiveSessionBody(runner: LiveSessionRunner, snap: LiveSessionRunner.Snapshot, onEnd: () -> Unit) {
    val out = snap.output
    val stale = out?.status == LiveSessionEngine.Status.STALE
    val band = out?.band ?: runner.band
    val line = uiString(
        when {
            out == null || out.status == LiveSessionEngine.Status.WARMUP -> R.string.pace_warm
            stale -> R.string.pace_lost
            out.position == LiveSessionEngine.Position.ABOVE -> R.string.pace_above
            out.position == LiveSessionEngine.Position.BELOW -> R.string.pace_below
            else -> R.string.pace_in
        },
    )
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(uiString(R.string.train_guided), style = NoopType.title1, color = Palette.textPrimary, modifier = Modifier.fillMaxWidth())
        PaceRing(out?.position, stale, out != null, ((out?.inBandSeconds ?: 0.0) / IN_BAND_GOAL_SEC).coerceIn(0.0, 1.0).toFloat(), out?.smoothedBpm?.roundToInt()?.takeIf { !stale })
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(uiString(R.string.pace_stay, band.floorBpm.roundToInt(), band.ceilingBpm.roundToInt()), style = NoopType.title2, color = Palette.textPrimary, textAlign = TextAlign.Center)
            Text(line, style = NoopType.subhead, color = Palette.textSecondary, textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
            StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.pace_time), value = elapsedClock(snap.elapsedSec.toLong()), accent = Palette.textPrimary)
            StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.pace_in_range), value = elapsedClock((out?.inBandSeconds ?: 0.0).toLong()), accent = PACE_IN)
        }
        NoopCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(uiString(R.string.pace_buzz), style = NoopType.subhead, color = Palette.textPrimary)
                val charge = runner.config.charge
                Text(if (charge == null) uiString(R.string.pace_charge_none) else uiString(R.string.pace_charge, charge.roundToInt()), style = NoopType.footnote, color = Palette.textSecondary)
            }
        }
        AuraCta(uiString(R.string.l10n_live_session_screen_end_session_8c0f4c33), Modifier.fillMaxWidth(), onClick = onEnd)
    }
}

/** In range is lime, above is red, below is dim, no signal is grey. */
private val PACE_IN = Aura.Lime

/** The heart rate in a disc that breathes while it is in range. The ring around it fills with the time spent there, up to an hour. */
@Composable
private fun PaceRing(position: LiveSessionEngine.Position?, stale: Boolean, settled: Boolean, inBandFraction: Float, bpm: Int?) {
    val target = when {
        stale -> Palette.textTertiary
        !settled || position == LiveSessionEngine.Position.BELOW -> PACE_IN.copy(alpha = 0.30f)
        position == LiveSessionEngine.Position.ABOVE -> Palette.statusCritical
        else -> PACE_IN
    }
    val ringColor by animateColorAsState(target, animationSpec = tween(600), label = "pace")
    val still = rememberPoseStill()
    Box(Modifier.size(280.dp).semantics(mergeDescendants = true) {}, contentAlignment = Alignment.Center) {
        // The breath runs only while it shows, so a still ring costs nothing.
        val breath = if (!stale && settled && position == LiveSessionEngine.Position.IN_BAND && !still) rememberInfiniteTransition(label = "breath").animateFloat(
            0f, 1f, infiniteRepeatable(tween(2_600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
        ).value else 0f
        RingCanvas(ringColor, breath, inBandFraction, arcColor = if (stale) ringColor else PACE_IN)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(bpm?.toString() ?: "--", style = AuraType.dot(72f), color = Palette.textPrimary, maxLines = 1)
            Text("bpm", style = NoopType.subhead, color = Palette.textSecondary)
        }
    }
}

@Composable
private fun RingCanvas(
    ringColor: Color,
    breath: Float,
    inBandFraction: Float,
    arcColor: Color,
) {
    val ink = Palette.textPrimary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val r = min(size.width, size.height) / 2f
        val lit = (inBandFraction * 72).roundToInt()
        tickRing(center, r * 0.87f, r * 0.97f, 72) { i ->
            if (i < lit) Tick(1f, arcColor, 2.2f) else Tick(0.26f, ink, 1.7f)
        }
        // The state colour glows from the rim of the disc inwards, and the disc swells with the breath.
        val disc = r * (0.70f + 0.04f * breath)
        drawCircle(
            Brush.radialGradient(
                0.35f to ringColor.copy(alpha = ringColor.alpha * 0.05f), 0.92f to ringColor.copy(alpha = ringColor.alpha * (0.6f + 0.3f * breath)), 1f to ringColor,
                center = center, radius = disc,
            ),
            disc, center,
        )
    }
}

// MARK: - The end-of-session summary

@Composable
private fun LiveSessionSummary(
    vm: AppViewModel,
    runner: LiveSessionRunner,
    snap: LiveSessionRunner.Snapshot,
    onDone: () -> Unit,
) {
    val inBandSec = snap.output?.inBandSeconds ?: 0.0
    // Counted from the stored rows: end() has already saved this session. No number shows until they are read.
    var count by remember { mutableStateOf<Int?>(null) }
    var streak by remember { mutableStateOf(0) }
    LaunchedEffect(runner) {
        val rows = runCatching { vm.repo.recentLiveSessions(runner.deviceId, 365) }.getOrDefault(emptyList()).filter { it.endTs != null }
        count = rows.size
        val zone = ZoneId.systemDefault()
        streak = liveSessionStreakDays(rows.map { Instant.ofEpochSecond(it.startTs).atZone(zone).toLocalDate() }, LocalDate.now(zone))
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(Metrics.gap),
    ) {
        Text(uiString(R.string.train_guided), style = NoopType.title1, color = Palette.textPrimary, modifier = Modifier.padding(bottom = 8.dp))
        val ink = inkOn(Aura.Ember)
        AuraCard(Aura.Ember) {
            CardHead(uiString(R.string.pace_time), Aura.Ember)
            Text(elapsedClock(snap.elapsedSec.toLong()), style = AuraType.dot(64f), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
            Text(uiString(liveSessionVerdict(inBandSec, snap.belowSec, snap.aboveSec)), style = NoopType.subhead, color = ink.copy(alpha = 0.85f))
            // An early end nobody asked for says why.
            if (snap.endedAutomatically) Text(uiString(R.string.l10n_live_session_screen_the_strap_signal_was_gone_for_57a2fead), style = NoopType.footnote, color = ink.copy(alpha = 0.85f), modifier = Modifier.padding(top = 10.dp))
        }
        NoopCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CardHead(uiString(R.string.pace_where))
                val parts = listOf(snap.belowSec, inBandSec, snap.aboveSec)
                WeekBars(
                    parts, listOf(R.string.pace_low, R.string.pace_in_range, R.string.pace_high).map { uiString(it) }, 1, parts.max().coerceAtLeast(60.0),
                    { elapsedClock(it.toLong()) }, Modifier.fillMaxWidth().height(170.dp), Palette.textPrimary,
                )
                Text(
                    if (snap.pushCount + snap.easeCount == 0) uiString(R.string.pace_no_buzz) else uiString(R.string.pace_buzzes, snap.pushCount, snap.easeCount),
                    style = NoopType.subhead, color = Palette.textSecondary,
                )
            }
        }
        count?.let { n ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.pace_count), value = n.toString(), accent = Palette.textPrimary)
                StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.pace_streak), value = streak.toString(), accent = Palette.textPrimary)
            }
        }
        AuraCta(uiString(R.string.l10n_live_session_screen_done_e9b450d1), Modifier.fillMaxWidth(), onClick = onDone)
    }
}
