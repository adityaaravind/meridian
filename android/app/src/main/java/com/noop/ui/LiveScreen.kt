package com.noop.ui

import androidx.compose.foundation.Canvas
import com.noop.analytics.HrvAnalyzer
import com.noop.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.noop.analytics.HrZones
import com.noop.analytics.SpotHrvReading
import com.noop.ble.LiveState
import com.noop.oura.OuraWearState
import com.noop.ble.WhoopModel

/**
 * Live — the real-time strap view + hardware-test surface. A big smoothed HR number,
 * a connection pill, a battery/last-event status grid, and connect/disconnect/buzz
 * controls. Ports LiveView.swift to Compose. Toggles the strap's real-time HR stream
 * on/off as the screen enters/leaves composition.
 */
@Composable
fun LiveScreen(viewModel: AppViewModel, onManageDevices: () -> Unit = {}) {
    val live by viewModel.live.collectAsStateWithLifecycle()
    // #628: the Oura ring's live wear/charge state (null for WHOOP / before evidence). Preferred by the
    // "Worn" stat below, so removing the ring or putting it on the charger flips it instead of lingering.
    val ouraWear by viewModel.ouraWearState.collectAsStateWithLifecycle()
    // #2075: the console must read out the ACTIVE device, not whichever LiveState field is populated.
    val activeIsWhoop by viewModel.activeIsWhoop.collectAsStateWithLifecycle()
    val ouraBatteryPct by viewModel.ouraBatteryPct.collectAsStateWithLifecycle()
    // #2305: a ring gets its own status line + reconnect in the slots the WHOOP picker / Connect row used
    // to fill regardless of the active device.
    val activeIsOura by viewModel.activeIsOura.collectAsStateWithLifecycle()
    val ringPhase by viewModel.ouraLinkPhase.collectAsStateWithLifecycle()
    val bpm by viewModel.bpm.collectAsStateWithLifecycle()
    val selectedModel by viewModel.selectedModel.collectAsStateWithLifecycle()
    // Active band name (MW-6) — names the band whose live data the console shows; falls back to "WHOOP".
    val activeDeviceName by viewModel.activeDeviceName.collectAsStateWithLifecycle()
    val activeWorkout by viewModel.activeWorkout.collectAsStateWithLifecycle()
    val lastWorkout by viewModel.lastWorkout.collectAsStateWithLifecycle()

    // Exercise-distance preference (#1913). Stored workout data remains SI.
    val context = LocalContext.current
    val unitSystem = UnitPrefs.distanceSystem(context)
    // Effort display scale (#268) — routes the live + saved workout Effort read-outs. Display-only.
    val effortScale = UnitPrefs.effortScale(context)
    // Same day-cycle gate as the liquid Today (LiquidScreenSky.kt): the time-of-day sky settles behind the
    // top content when the user hasn't opted out; otherwise the scaffold paints the plain dark canvas.
    val showDayCycleBackground = remember { NoopPrefs.showDayCycleBackground(context) }

    // The runtime Bluetooth permission gates scanning. If it isn't granted, the Connect button
    // REQUESTS it (rather than silently doing nothing), then connects once allowed. Shared with
    // Settings → Re-scan via rememberRequestScan so no entry point can forget the gate (issue #1).
    val requestConnect = rememberRequestScan { viewModel.connect() }

    // Keep the realtime HR stream on while this screen is visible (ref-counted in the ViewModel, so
    // navigating to Health Monitor — which also wants it — doesn't stop it). Refresh battery on bond.
    DisposableEffect(Unit) {
        viewModel.requestRealtimeHr()
        onDispose { viewModel.releaseRealtimeHr() }
    }
    LaunchedEffect(live.bonded) {
        if (live.bonded) viewModel.getBattery()
    }

    // Gated on the active device actually BEING a WHOOP (#2075). LiveState is one object every live
    // source writes into, so `connected && bonded` stays true for a bonded strap while an Oura ring is
    // the device on screen. That showed the WHOOP pill, the WHOOP charge and WHOOP-only controls under
    // the ring's name, and made the pill's own ring branch unreachable, because this one is tested first.
    val activeConnection = activeIsWhoop && live.connected && live.bonded

    // Live HR zone for the focal readout's colour world (presentation only — same shared HrZones model
    // the live-workout screen uses). 0 = below Zone 1 / no HR yet.
    val profile = remember { ProfileStore.from(context.applicationContext) }
    val zoneSet = remember(profile.hrMax, profile.hrZoneThresholds) { profile.hrZoneSet }
    val liveZone = bpm?.let { zoneSet.zoneNumber(it.toDouble()) } ?: 0

    // HR-zone coaching state, shown read-only here; the toggles live in Automations.
    val zoneCoaching by viewModel.zoneCoaching.collectAsStateWithLifecycle()
    val zone5Bpm = zoneSet.zones.firstOrNull { it.number == 5 }?.lower?.roundToInt() ?: 0

    // PERF (#707): the eager ScreenScaffold built (and accessibility-walked) every section up front; on a
    // live-ticking console that long column is what the Compose semantics copy hits each scroll frame.
    // Hoisting these two presentation-only sheet toggles out of the (now-lazy) content lambda — they were
    // shared across sibling sections — and rendering the sheets at body level (an overlay either way, so
    // appearance/behaviour-identical) lets the body migrate to LazyScreenScaffold below. Each former
    // top-level child becomes one `item { }` in the SAME order/spacing, so only on-screen sections compose
    // and semanticize. The live/bpm body reads are intentionally LEFT as-is (this screen's whole purpose is
    // the live readout); see the report note.
    var showSportPicker by remember { mutableStateOf(false) }
    var showHrvSnapshot by remember { mutableStateOf(false) }
    // Live workout mode (#238): the full-screen in-exercise overlay. Normally opened at workout START
    // (StartWorkoutSheet); this lets the Today "workout in progress" indicator re-open it for a session
    // already in flight by consuming the ViewModel's one-shot on appear (iOS parity:
    // LiveView.consumeActiveWorkoutRequest). Closing just hides it; the workout keeps recording.
    var showLiveWorkout by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // consumeActiveWorkoutRequest() returns true exactly once per raise, and only while a workout is
        // active, so a stale flag can never open an empty overlay.
        if (viewModel.consumeActiveWorkoutRequest()) showLiveWorkout = true
    }

    // GPS workout sport picker — the shared sheet (also used on the Workouts screen, #115). Rendered at
    // body level so it floats over Live as an overlay regardless of list position (unchanged behaviour).
    if (showSportPicker) {
        StartWorkoutSheet(vm = viewModel, onDismiss = { showSportPicker = false })
    }

    // Manual HRV snapshot (#127) — a still, seated 60s R-R reading. A plain full-screen Dialog so it floats
    // over Live; gated on a bonded connection (the reading needs the live R-R stream).
    if (showHrvSnapshot) {
        Dialog(
            onDismissRequest = { showHrvSnapshot = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // Tell the reading where its R-R is coming from so the caveat is honest: a WHOOP 5/MG derives
            // R-R from the optical pulse signal (noisier) while a WHOOP 4 / chest strap is electrical R-R.
            // Driven off the picked strap model.
            val hrvSource = when (selectedModel) {
                WhoopModel.WHOOP5_MG -> SpotHrvReading.Source.OPTICAL_PPG
                WhoopModel.WHOOP4 -> SpotHrvReading.Source.CHEST_STRAP
            }
            HrvSnapshotScreen(
                viewModel = viewModel,
                source = hrvSource,
                onClose = { showHrvSnapshot = false },
            )
        }
    }

    // The full-screen live-workout overlay (#238). A plain full-screen Dialog so it floats over Live, the
    // same idiom WorkoutStartSection uses; opened by the Today indicator's one-shot above (or a future
    // in-screen re-open). Guarded on an active workout so it never shows an empty overlay. Dismiss hides it;
    // End (inside) stops the workout.
    if (showLiveWorkout && activeWorkout != null) {
        Dialog(
            onDismissRequest = { showLiveWorkout = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            LiveWorkoutScreen(vm = viewModel, onClose = { showLiveWorkout = false })
        }
    }

    LazyScreenScaffold(
        title = uiString(R.string.l10n_breathe_screen_heart_rate_410aa15c),
        subtitle = "Current physiology, strap trust, and session controls",
        // LIQUID SKY BACKDROP (the pilot pattern — LiquidScreenSky.kt): the time-of-day liquid sky settles
        // behind the header + hero and the cards float over the flat canvas below. Reuses the shared
        // LiquidScreenSky() slot verbatim; when the day-cycle background is off, the scaffold paints the
        // plain surface instead (matching the liquid Today's showDayCycleBackground gate).
        topBackground = screenBackdropSlot(showDayCycleBackground),
        // Sky-behind-cards fills the viewport so the transparent cards reveal the sky the whole way
        // down (Today / Trends / Sleep / metric-detail parity - same two prefs, same two behaviours).
        fullBleedBackground = screenBackdropFullBleed(showDayCycleBackground),
    ) {

        // Console header — the pill + a connection-mode badge (+ a live SYNCING badge during a history
        // offload), with battery / worn / last-sync stats. Mirrors the macOS consoleHeader.
        item {
        ConsoleHeader(name = activeDeviceName ?: "WHOOP", onManageDevices = onManageDevices, live = live, activeConnection = activeConnection, ouraWear = ouraWear,
            activeIsWhoop = activeIsWhoop, ouraBatteryPct = ouraBatteryPct) {
            // The model is chosen before scanning, so the scan looks for one family. Only while nothing streams, and only
            // for WHOOP: a ring is never "connected and bonded" and would show it always (#2305).
            if (activeIsWhoop && !(live.connected && live.bonded)) {
                SegmentedPillControl(items = WhoopModel.entries.toList(), selection = selectedModel, label = { it.displayName }, onSelect = { viewModel.setSelectedModel(it) })
                // The strap bonds to one phone app at a time, so a scan finds nothing while the WHOOP app holds it (#130).
                if (selectedModel == WhoopModel.WHOOP5_MG) Text(uiString(R.string.l10n_live_screen_whoop_5_0_mg_pairs_with_b93143f2), style = NoopType.footnote, color = Palette.textSecondary)
            }
            live.statusNote?.let { Text(it, style = NoopType.footnote, color = Palette.textSecondary) }
            // The strap never says how much is left, so there is a count and no percentage (#93).
            if (live.backfilling) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = Palette.textPrimary)
                Text(if (live.syncChunksThisSession > 0) uiString(R.string.live_syncing_part, live.syncChunksThisSession) else uiString(R.string.live_syncing), style = NoopType.footnote, color = Palette.textSecondary)
            } else live.lastSyncError?.let { Text(it, style = NoopType.footnote, color = Palette.statusWarning) }
        }
        }

        // Primary Connect affordance, surfaced ABOVE the fold whenever there's no link — the real
        // Connect control otherwise lives far below, past the Signal Trust grid, so an offline user
        // saw only inert copy up top. Gated purely on `!live.connected`, so it disappears the instant
        // the radio connects. Mirrors the macOS offlineConnectCallout.
        // WHOOP only (#2305): under a ring this card named the ring over a button that ran a WHOOP
        // connect — the #2303 reporter's Re-scan ran a full 5/MG handshake with the ring active.
        if (activeIsWhoop && !live.connected) {
            item {
            OfflineConnectCallout(
                scanning = live.scanning,
                onConnect = { requestConnect() },
            )
            }
        }
        // The ring's own above-the-fold affordance: its link phase and a reconnect, shown until `auth OK`
        // — the same "no link yet" slot the WHOOP callout fills.
        if (activeIsOura && ringPhase != com.noop.ble.OuraLiveSource.LinkPhase.AUTHENTICATED) {
            item {
            RingConnectCallout(phase = ringPhase, onReconnect = { viewModel.reconnectOuraRing() })
            }
        }

        // Strap wiped its Bluetooth bond (firmware reset / official WHOOP app re-bond): show the forget+
        // re-pair steps in-app instead of looping a dead reconnect — parity with the macOS v1.73 banner.
        live.reconnectGuide?.let { guide ->
            item {
            NoopCard(tint = Palette.statusWarning) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CardHead(uiString(R.string.l10n_live_screen_can_t_connect_your_strap_s_cf78be83))
                    Text(guide, style = NoopType.footnote, color = Palette.textSecondary)
                }
            }
            }
        }

        // Body console — focal live HR VESSEL + live physiology (R-R thread, rolling RMSSD, frame/event).
        item {
        BodyConsole(live = live, bpm = bpm, activeConnection = activeConnection, zone = liveZone, hrMax = profile.hrMax,
            activeIsOura = activeIsOura, ringPhase = ringPhase)
        }

        // Signal Trust rail — one tile per signal that has to be current for the console to be trusted.
        item {
        SignalTrustRail(live = live, bpm = bpm, activeConnection = activeConnection,
            activeIsWhoop = activeIsWhoop, ouraBatteryPct = ouraBatteryPct, onRefresh = { viewModel.getBattery() })
        }

        // Max HR + the top-zone entry threshold (read-only; manage coaching in Automations).
        item {
        MaxHrZoneCard(hrMax = profile.hrMax, zone5Bpm = zone5Bpm, coachingOn = zoneCoaching)
        }

        // (The Start-workout sheet + HRV-snapshot Dialog were hoisted to the body above — they're overlays
        // that float regardless of list position, so this is appearance/behaviour-identical and keeps the
        // composable-only `remember`/Dialog out of the LazyListScope lambda.)

        // Manual workout — start/stop a session yourself; records HR + strain until you end it.
        // This block emits MULTIPLE siblings in its `else` branch (the actions Row, the last-workout note,
        // the HRV button), which in the old eager scaffold were spaced by the column's `spacedBy(20.dp)`.
        // Wrapping the whole block in one lazy item, they'd lose that inter-child spacing — so an explicit
        // `Column(spacedBy(20.dp))` inside the item reproduces the exact gaps (the if-branch's single card
        // is unaffected). Spacing to the neighbouring items is the LazyColumn's own `spacedBy(20.dp)`.
        item {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        val w = activeWorkout
        if (w != null) {
            var confirmingEnd by remember(w.startMs) { mutableStateOf(false) }
            var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
            LaunchedEffect(w.startMs) {
                while (true) { nowMs = System.currentTimeMillis(); delay(1000) }
            }
            val elapsedS = ActiveWorkoutClock.activeElapsedSeconds(
                startMs = w.startMs, pausedAtMs = w.pausedAtMs,
                pausedDurationMs = w.pausedDurationMs, nowMs = nowMs,
            )
            NoopCard(tint = Palette.effortColor) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(uiString(R.string.l10n_live_screen_w_sport_name_uppercase_e59bc678, w.sport.name.uppercase()), style = NoopType.overline, color = Palette.statusCritical)
                        // A frozen clock alone is ambiguous with a STALLED one, so say which it is. Reuses
                        // the string #1533 already localized rather than minting new copy for a tag.
                        if (w.pausedAtMs != null) {
                            Spacer(Modifier.width(Metrics.space8))
                            Text(uiString(R.string.workout_action_paused), style = NoopType.overline, color = Palette.textSecondary)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            // Shared clock: M:SS up to an hour, H:MM:SS past it (so a long session reads
                            // "1:30:00", not "90:00"), the same format the Today indicator uses.
                            elapsedClock(elapsedS),
                            style = NoopType.number(22f), color = Palette.textPrimary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                        StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_hr_f187928f), value = bpm?.toString() ?: "—",
                            accent = if (bpm == null) Palette.textPrimary else Palette.metricRose)
                        StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_avg_cdc93143), value = if (w.avgHr > 0) "${w.avgHr}" else "—")
                    }
                    // Two by two: four in a row broke the word Effort in the middle on a narrow phone.
                    Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                        StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_peak_c83dbbd3), value = if (w.peakHr > 0) "${w.peakHr}" else "—")
                        StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_effort_8c974bc6), value = UnitFormatter.effortDisplay(w.liveStrain, effortScale),
                            accent = Palette.strainColor(w.liveStrain))
                    }
                    if (w.gpsEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
                            StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_distance_42320809), value = liveDistance(w.distanceM, unitSystem))
                            StatTile(modifier = Modifier.weight(1f), label = uiString(R.string.l10n_live_screen_pace_7a9a6226), value = w.paceSecPerKm?.let { livePace(it, unitSystem) } ?: "—")
                        }
                    }
                    // The card used to offer End and nothing else, so the only IRREVERSIBLE control was the
                    // one reachable without opening the live overlay, while Pause — the reversible one —
                    // was not. One toggle: a paused session has exactly one sensible next action.
                    Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.toggleWorkoutPause() },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                if (w.pausedAtMs != null) uiString(R.string.workout_action_resume)
                                else uiString(R.string.workout_action_pause),
                                style = NoopType.captionNumber,
                            )
                        }
                        Button(
                            onClick = { confirmingEnd = true },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Palette.statusCritical, contentColor = Palette.surfaceBase,
                            ),
                        ) { Text(uiString(R.string.l10n_live_screen_end_workout_3e8d6238), style = NoopType.captionNumber) }
                    }
                }
            }
            if (confirmingEnd) {
                EndWorkoutConfirmationDialog(
                    onConfirm = {
                        confirmingEnd = false
                        viewModel.endWorkout()
                    },
                    onDismiss = { confirmingEnd = false },
                )
            }
        } else {
            // Both need a live link: a workout records the stream, and the reading (#127) needs R-R.
            Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap), modifier = Modifier.fillMaxWidth()) {
                val needs = uiString(R.string.live_needs_strap)
                HalfCard(
                    uiString(R.string.train_workout), uiString(R.string.live_record), if (activeConnection) uiString(R.string.train_workout_note) else needs,
                    Modifier.weight(1f), Aura.Effort, Icons.Filled.FitnessCenter, onOpen = if (activeConnection) ({ showSportPicker = true }) else null,
                )
                HalfCard(
                    uiString(R.string.live_hrv), uiString(R.string.live_hrv_value), if (activeConnection) uiString(R.string.live_hrv_note) else needs,
                    Modifier.weight(1f), Aura.Indigo, Icons.Filled.MonitorHeart, onOpen = if (activeConnection) ({ showHrvSnapshot = true }) else null,
                )
            }
            lastWorkout?.let { row ->
                val mins = ((row.durationS ?: 0.0) / 60).toInt()
                val parts = listOfNotNull(
                    "$mins min",
                    row.distanceM?.let { liveDistance(it, unitSystem) },
                    row.avgHr?.let { "$it avg bpm" },
                    row.strain?.let { "strain ${UnitFormatter.effortDisplay(it, effortScale)}" },
                )
                Text(
                    uiString(R.string.live_workout_saved_summary, row.sport, parts.joinToString(" · ")),
                    style = NoopType.footnote, color = Palette.textSecondary,
                )
                row.routePolyline?.let { RouteCanvas(it, modifier = Modifier.padding(top = 8.dp)) }
            }

        }
        }
        }

        // Connect, buzz and disconnect are the WHOOP path, so WHOOP only (#2305). A ring gets its own row.
        if (activeIsWhoop && live.connected) {
        item {
        NoopCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CardHead(uiString(R.string.live_strap))
                Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap), modifier = Modifier.fillMaxWidth()) {
                    // Offered only when the strap can hand over history; pressed without that it was refused in silence (#93).
                    if (live.bonded && live.historyReady) NoopButton(
                        uiString(if (live.backfilling) R.string.live_syncing else R.string.live_sync_now), modifier = Modifier.weight(1f), kind = NoopButtonKind.Secondary, enabled = !live.backfilling,
                    ) { viewModel.syncNow() }
                    // The confirmed sequence. A bare pattern write is dropped in silence by some straps (#921).
                    NoopButton(uiString(R.string.live_buzz), modifier = Modifier.weight(1f), kind = NoopButtonKind.Secondary, enabled = live.bonded) { viewModel.buzzStrapOnce() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Metrics.gap), modifier = Modifier.fillMaxWidth()) {
                    NoopButton(uiString(R.string.live_rescan), modifier = Modifier.weight(1f), kind = NoopButtonKind.Secondary, enabled = !live.scanning) { requestConnect() }
                    NoopButton(uiString(R.string.live_disconnect), modifier = Modifier.weight(1f), kind = NoopButtonKind.Secondary) { viewModel.disconnect() }
                }
            }
        }
        }
        } else if (activeIsOura) {
        item {
        RingControls(phase = ringPhase, streaming = live.connected && live.streamingLiveHR,
            onReconnect = { viewModel.reconnectOuraRing() })
        }
        }

        // Foolproof connection walkthrough — detects each blocker (WHOOP app, Bluetooth,
        // permission) and offers a one-tap fix. Hidden once the strap is bonded.
        if (!live.bonded) {
            item {
            ConnectionHelp(viewModel, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// MARK: - Console header

/**
 * Read-only Max-HR + top-zone card. Max HR is the age-based value from Settings; the Zone 5 entry
 * (≥ 90% of max) is where HR-zone coaching buzzes. Managing coaching lives in Automations.
 * Reimplemented from @cbarrado's PR #350.
 */
@Composable
private fun MaxHrZoneCard(hrMax: Int, zone5Bpm: Int, coachingOn: Boolean) {
    NumberRow(
        listOf(
            Triple(uiString(R.string.l10n_live_screen_max_hr_6acd9e07), "$hrMax", "bpm"),
            Triple(uiString(R.string.l10n_live_screen_top_zone_282d0f66), "$zone5Bpm+", if (coachingOn) uiString(R.string.l10n_live_screen_buzz_edbd47b2) else "bpm"),
        ),
    )
}

/** The strap in one card: its name, whether it is linked, and its state. Tapping opens Devices. */
@Composable
private fun ConsoleHeader(
    name: String,
    onManageDevices: () -> Unit,
    live: LiveState,
    activeConnection: Boolean,
    ouraWear: OuraWearState? = null,
    /** Resolved by the caller (#2075), so the charge below belongs to the device being named.
     *  NOT defaulted: a default would let a new call site silently fall back to WHOOP state, which is
     *  precisely the bug this fixes. */
    activeIsWhoop: Boolean,
    ouraBatteryPct: Int?,
    more: @Composable () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    NoopCard(
        Modifier.liquidPress(press).clickable(press, indication = null, onClickLabel = uiString(R.string.l10n_live_screen_manage_devices_e5c277ff), onClick = onManageDevices),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Badges row — pill + connection-mode badge + a live SYNCING badge during an offload.
            val (label, tone) = when {
                live.encryptedBond && live.backfilling -> uiString(R.string.recording_chip_title_connected) to StrandTone.Accent
                live.encryptedBond -> uiString(R.string.recording_chip_title_connected) to StrandTone.Positive
                live.bonded -> "Live HR (not fully paired)" to StrandTone.Warning
                ringStreaming(live) -> "Streaming" to StrandTone.Positive   // #56: trusted non-WHOOP stream
                live.connected -> "Connected" to StrandTone.Warning
                live.scanning -> "Searching…" to StrandTone.Warning
                else -> "Disconnected" to StrandTone.Critical
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Watch, contentDescription = null, tint = Palette.textPrimary, modifier = Modifier.size(22.dp))
                Text(name, style = NoopType.title2, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                StatePill(label, tone = tone, pulsing = live.bonded || live.scanning)
                if (live.backfilling) {
                    SourceBadge("SYNCING ${live.syncChunksThisSession}", tint = Palette.metricCyan)
                }
            }
            // Stats row — battery / worn / last-sync. Worn is only trustworthy on a live link.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                // The active device's own charge: a ring never shows the strap's number (#2075).
                HeaderStat(
                    uiString(R.string.live_battery), LiveConsoleReadout.batteryPercent(activeIsWhoop, live.batteryPct, ouraBatteryPct)?.let { "$it%" } ?: "--",
                    Modifier.weight(1f), charging = live.charging == true,
                )
                HeaderStat(uiString(R.string.live_worn), wornLabel(live, activeConnection, ouraWear), Modifier.weight(1f))
                HeaderStat(uiString(R.string.live_synced), lastSyncLabel(live), Modifier.weight(1f))
            }
            more()
        }
    }
}

/** A name with its value under it. Every column of the card is as wide as the next and starts at its left edge. */
@Composable
private fun HeaderStat(title: String, value: String, modifier: Modifier = Modifier, charging: Boolean = false) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AutoSizeValue(title, style = NoopType.footnote, color = Palette.textSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            AutoSizeValue(value, style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.weight(1f, fill = false))
            if (charging) Icon(Icons.Filled.Bolt, uiString(R.string.l10n_live_screen_charging_5f99fe21), tint = Palette.statusPositive, modifier = Modifier.size(14.dp))
        }
    }
}

// MARK: - Offline connect callout

/**
 * The above-the-fold primary Connect affordance, shown only while disconnected. Promotes the formerly-
 * inert "Scan and connect…" caption into an accent NoopCard with a real, full-width Connect button (the
 * same scan action the controls row uses below), so the offline state has an obvious action up top
 * instead of burying it past the Signal Trust grid. Mirrors the macOS offlineConnectCallout.
 */
@Composable
private fun OfflineConnectCallout(scanning: Boolean, onConnect: () -> Unit) {
    NoopCard(tint = Palette.accent) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.Bluetooth,
                    contentDescription = null,
                    tint = Palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(uiString(R.string.l10n_live_screen_start_a_live_stream_419bf5aa), style = NoopType.headline, color = Palette.textPrimary)
                    Text(
                        uiString(R.string.l10n_live_screen_scan_and_connect_to_start_a_3e27b47b),
                        style = NoopType.subhead,
                        color = Palette.textSecondary,
                    )
                }
            }
            Button(
                onClick = onConnect,
                modifier = Modifier.fillMaxWidth(),
                enabled = !scanning,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Palette.accent,
                    contentColor = Palette.surfaceBase,
                ),
            ) {
                Icon(
                    Icons.Filled.Bluetooth,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 4.dp).size(18.dp),
                )
                Text(
                    if (scanning) uiString(R.string.l10n_add_device_wizard_searching_1a6a5ba8) else uiString(R.string.lit_scan_connect),
                    style = NoopType.captionNumber,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

// MARK: - Ring controls (#2305)

/**
 * One line per ring link phase, shared by the console centrepiece caption, the above-the-fold callout and
 * the controls row so the three never disagree about what the ring is doing. Twin of Swift `LiveRingCopy`.
 */
private fun ringStatusCopy(phase: com.noop.ble.OuraLiveSource.LinkPhase, streaming: Boolean): String = when (phase) {
    com.noop.ble.OuraLiveSource.LinkPhase.DISCONNECTED -> uiString(R.string.l10n_live_screen_ring_not_connected_c2418ea8)
    com.noop.ble.OuraLiveSource.LinkPhase.CONNECTING -> uiString(R.string.l10n_live_screen_connecting_to_the_ring_af2900ea)
    com.noop.ble.OuraLiveSource.LinkPhase.AUTHENTICATING -> uiString(R.string.l10n_live_screen_connected_authenticating_fa9da040)
    com.noop.ble.OuraLiveSource.LinkPhase.AUTHENTICATED ->
        if (streaming) uiString(R.string.l10n_live_screen_live_heart_rate_is_flowing_from_f7f6c4fe)
        else uiString(R.string.l10n_live_screen_connected_waiting_for_live_heart_rate_01d216bb)
}

/** Drops the current ring link, if any, and connects again — `OuraLiveSource.reconnect()` through the
 *  coordinator, so it can only reach the ring that is the live source. Enabled in every phase: a ring
 *  parked in AUTHENTICATING (#2303) is exactly the case this exists for. */
@Composable
private fun RingReconnectButton(onReconnect: () -> Unit) {
    Button(
        onClick = onReconnect,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Palette.accent,
            contentColor = Palette.surfaceBase,
        ),
    ) {
        Icon(
            Icons.Filled.Refresh,
            contentDescription = null,
            modifier = Modifier.padding(end = 4.dp).size(18.dp),
        )
        Text(
            uiString(R.string.l10n_live_screen_reconnect_ring_3111ab8f),
            style = NoopType.captionNumber,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

/** The ring's above-the-fold card while it is not yet authenticated: the honest phase line and the only
 *  ring reconnect in the app. Same slot and shape as [OfflineConnectCallout], which is WHOOP-only. */
@Composable
private fun RingConnectCallout(phase: com.noop.ble.OuraLiveSource.LinkPhase, onReconnect: () -> Unit) {
    NoopCard(tint = Palette.accent) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.Bluetooth,
                    contentDescription = null,
                    tint = Palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(ringStatusCopy(phase, streaming = false), style = NoopType.headline, color = Palette.textPrimary)
                    Text(
                        uiString(R.string.l10n_live_screen_reconnect_drops_the_current_link_if_afc27801),
                        style = NoopType.subhead,
                        color = Palette.textSecondary,
                    )
                }
            }
            RingReconnectButton(onReconnect)
        }
    }
}

/** The ring's row in the controls slot: one primary action. No Buzz (the ring has no haptic) and no
 *  Disconnect (a stopped ring source would not reconnect for the night; Devices is where a ring is
 *  deactivated). */
@Composable
private fun RingControls(phase: com.noop.ble.OuraLiveSource.LinkPhase, streaming: Boolean, onReconnect: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap), modifier = Modifier.fillMaxWidth()) {
        Text(ringStatusCopy(phase, streaming), style = NoopType.footnote, color = Palette.textSecondary)
        RingReconnectButton(onReconnect)
    }
}

/** #56: a non-WHOOP live source (the Oura ring, and on Android any external HR source that drives
 *  [LiveState.streamingLiveHR]) that is connected and actively streaming live HR. It streams without a
 *  WHOOP encrypted bond, so `bonded`/`activeConnection` never trip — which left the console reading
 *  "stream not yet trusted" for a perfectly good stream. The status copy treats this as a trusted stream;
 *  the bond-only feature gates (buzz, alarm, HRV snapshot) keep keying off `activeConnection`. Twin of the
 *  iOS LiveView.ringStreaming. */
private fun ringStreaming(live: LiveState): Boolean = live.connected && live.streamingLiveHR

/** The "Worn" stat text. An Oura ring reports a precise live wear/charge state (live-HR presence + charger
 *  STATE + a removal watchdog), so prefer it — it flips to not-worn the moment the ring is off the finger
 *  or on the charger, unlike the WHOOP wrist boolean which lingers. WHOOP has no such signal ([ouraWear]
 *  stays null) so it keeps the wrist-event read. "—" off a live link; because an Oura ring streams WITHOUT
 *  bonding, a live stream counts as a link too (not just [activeConnection]). Mirrors iOS LiveView.wornNow
 *  (#628 / #218). */
private fun wornLabel(live: LiveState, activeConnection: Boolean, ouraWear: OuraWearState?): String {
    val liveLink = activeConnection || ringStreaming(live)
    return when {
        !liveLink -> "--"
        else -> uiString(if (if (ouraWear != null) ouraWear == OuraWearState.WORN else live.worn) R.string.live_yes else R.string.live_no)
    }
}

private fun connectionModeColor(live: LiveState, activeConnection: Boolean): Color = when {
    (activeConnection && live.encryptedBond) || ringStreaming(live) -> Palette.accent
    activeConnection || live.connected -> Palette.statusWarning
    else -> Palette.metricRose
}

private fun lastSyncLabel(live: LiveState): String =
    live.lastSyncAt?.let { relativeAgo(it) } ?: uiString(R.string.live_never)

// MARK: - Body console (focal HR ring + live physiology)

@Composable
private fun BodyConsole(
    live: LiveState, bpm: Int?, activeConnection: Boolean, zone: Int, hrMax: Int,
    activeIsOura: Boolean, ringPhase: com.noop.ble.OuraLiveSource.LinkPhase,
) {
    Column(verticalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        Box(Modifier.fillMaxWidth().heroSurface(Aura.Blaze).padding(horizontal = 24.dp, vertical = 26.dp)) {
            HeartReadout(live = live, bpm = bpm, activeConnection = activeConnection, zone = zone, hrMax = hrMax,
                activeIsOura = activeIsOura, ringPhase = ringPhase)
        }
        if (activeConnection || ringStreaming(live)) NoopCard { PhysiologyStack(live) }
    }
}

@Composable
private fun HeartReadout(
    live: LiveState, bpm: Int?, activeConnection: Boolean, zone: Int, hrMax: Int,
    activeIsOura: Boolean, ringPhase: com.noop.ble.OuraLiveSource.LinkPhase,
) {
    // Tint by the live HR zone when streaming, the Effort world otherwise — the workouts/live colour world
    // (UNCHANGED from the hand-drawn ring this replaced: same zone→colour math, same value-sampled tint).
    val tint = when {
        bpm == null -> Palette.textSecondary
        zone >= 1 -> Palette.hrZoneColor(zone)
        else -> Palette.effortColor
    }
    // The vessel fill: current bpm as a fraction of the age-based max HR (the same hrMax the zone model
    // above uses). Null bpm → empty vessel. Clamped 0..1 by LiquidVessel at the draw call.
    val fraction = bpm?.let { (it.toDouble() / hrMax.toDouble()) } ?: 0.0

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(uiString(R.string.l10n_breathe_screen_heart_rate_410aa15c), style = AuraType.cardTitle, color = Palette.textPrimary, modifier = Modifier.align(Alignment.Start))
        Box(Modifier.size(268.dp), contentAlignment = Alignment.Center) {
            val turned = pointerTurn(fraction.toFloat().coerceIn(0f, 1f).takeIf { bpm != null })
            Canvas(Modifier.matchParentSize()) {
                val lit = (turned * 40).roundToInt()
                tickRing(center, size.minDimension * 0.37f, size.minDimension * 0.48f, 40) { i ->
                    if (bpm != null && i == lit % 40) Tick(1f, Aura.Lime, 4f, 4f) else if (bpm != null && i < lit) Tick(0.95f, tint, 3f) else Tick(0.3f, Color.White, 3f)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (bpm != null) animatedValue(bpm.toDouble()).roundToInt().toString() else "—",
                    style = if (bpm != null) AuraType.dot(84f, square = true) else NoopType.number(56f), color = Palette.textPrimary, maxLines = 1,
                )
                Text("bpm", style = NoopType.body, color = heroText)
                if (zone >= 1) {
                    Text(
                        uiString(R.string.l10n_live_screen_zone_zone_b8e9c0f9, zone), style = NoopType.caption, color = Palette.textPrimary,
                        modifier = Modifier.padding(top = 8.dp).matteGlass(RoundedCornerShape(50), Color.White.copy(alpha = 0.1f)).padding(horizontal = 14.dp, vertical = 5.dp),
                    )
                }
            }
        }
        // A ring reads its OWN phase (#2305, #2304): `live.connected` is whichever source last wrote
        // it, and under a ring parked in the nonce handshake it read "Connected, waiting for a
        // streaming state" for an hour (#2303).
        (if (activeIsOura) ringStatusCopy(ringPhase, streaming = live.connected && live.streamingLiveHR) else signalTrustSummary(live, activeConnection))?.let {
            Text(it, style = NoopType.subhead, color = heroText, textAlign = TextAlign.Center)
        }
    }
}

/** The last heartbeats as bars: how long each one took, and how much they differ. */
@Composable
private fun PhysiologyStack(live: LiveState) {
    val steady = HrvAnalyzer.beatsFitPulse(live.rrRecent, live.heartRate)
    val beats = if (steady) live.rrRecent.takeLast(24) else emptyList()
    val rmssd = if (steady) rollingRMSSD(live.rrRecent) else null
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CardHead(uiString(R.string.live_beats), trailing = rmssd?.let { "HRV " + uiString(R.string.l10n_live_screen_rmssd_roundtoint_ms_9e6c0887, it.roundToInt()) })
        if (beats.size < 2) Text(uiString(R.string.live_beats_wait), style = NoopType.subhead, color = Palette.textSecondary)
        else {
            val tint = LocalGroup.current.tint
            val label = uiString(R.string.live_beat_ms, beats.last())
            Canvas(Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = label }) {
                // From a little under the shortest beat, so that a difference of a few hundredths of a second shows.
                val low = beats.min() - 60f
                val span = (beats.max() - low).coerceAtLeast(1f)
                val step = size.width / 24
                beats.forEachIndexed { i, ms ->
                    val h = size.height * ((ms - low) / span)
                    drawRoundRect(
                        if (i == beats.lastIndex) Aura.Lime else tint, Offset((24 - beats.size + i) * step + step * 0.2f, size.height - h),
                        Size(step * 0.6f, h), CornerRadius(step * 0.3f),
                    )
                }
            }
            Text(uiString(R.string.live_beats_note), style = NoopType.footnote, color = Palette.textSecondary)
        }
    }
}

// MARK: - Signal Trust rail

@Composable
private fun SignalTrustRail(
    live: LiveState,
    bpm: Int?,
    activeConnection: Boolean,
    activeIsWhoop: Boolean,
    ouraBatteryPct: Int?,
    onRefresh: () -> Unit,
) {
    val tiles = signalTiles(live, bpm, activeConnection, activeIsWhoop, ouraBatteryPct)
    FoldCard(uiString(R.string.l10n_live_screen_signal_trust_4a91fe00)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            tiles.forEach { tile ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(tile.title, style = NoopType.subhead, color = Palette.textPrimary)
                        Text(tile.detail, style = NoopType.footnote, color = Palette.textTertiary)
                    }
                    Text(tile.value, style = NoopType.headline, color = tile.tint, maxLines = 1)
                }
            }
            if (activeConnection) NoopButton(text = uiString(R.string.l10n_live_screen_refresh_56e3badc), leadingIcon = Icons.Filled.Refresh, kind = NoopButtonKind.Secondary) { onRefresh() }
        }
    }
}

private data class SignalTile(
    val title: String,
    val value: String,
    val detail: String,
    val tint: Color,
)

private fun signalTiles(
    live: LiveState,
    bpm: Int?,
    activeConnection: Boolean,
    activeIsWhoop: Boolean,
    ouraBatteryPct: Int?,
): List<SignalTile> = listOf(
    SignalTile(
        "Heart rate",
        bpm?.let { "$it bpm" } ?: "Missing",
        if (activeConnection || ringStreaming(live)) "Streaming now" else "No active stream",
        if (bpm == null) Palette.textTertiary else Palette.accent,
    ),
    SignalTile(
        "R-R intervals",
        if (live.rrRecent.isEmpty()) "Missing" else "${live.rrRecent.size} recent",
        rollingRMSSD(live.rrRecent)?.takeIf { HrvAnalyzer.beatsFitPulse(live.rrRecent, live.heartRate) }?.let { "RMSSD ${it.roundToInt()} ms" } ?: uiString(R.string.rr_more),
        if (live.rrRecent.isEmpty()) Palette.textTertiary else Palette.metricCyan,
    ),
    SignalTile(
        "Connection",
        when {
            activeConnection && live.encryptedBond -> "Encrypted"
            activeConnection -> "Partial"
            ringStreaming(live) -> "Streaming"
            live.connected -> "Connected"
            else -> "Offline"
        },
        when {
            activeConnection && live.encryptedBond -> "Controls unlocked"
            ringStreaming(live) -> "Live stream, no WHOOP bond"
            else -> "Standard HR is not a full bond"
        },
        connectionModeColor(live, activeConnection),
    ),
    SignalTile(
        "History sync",
        if (live.backfilling) "${live.syncChunksThisSession} chunks" else lastSyncLabel(live),
        when {
            live.lastSyncError != null -> live.lastSyncError
            live.backfilling -> "Offload in progress"
            live.lastSyncAt == null -> "No completed offload yet"
            else -> "Last offload completed"
        },
        if (live.backfilling) Palette.metricCyan else Palette.textSecondary,
    ),
    SignalTile(
        "Battery",
        LiveConsoleReadout.batteryPercent(activeIsWhoop, live.batteryPct, ouraBatteryPct)
            ?.let { "$it%" } ?: "Unknown",
        // "by strap" only when a strap is what reported it (#2075).
        if (live.charging == true) "Charging"
        else if (activeIsWhoop) "Last reported by strap" else "Last reported by the ring",
        batteryTint(
            LiveConsoleReadout.batteryPercent(activeIsWhoop, live.batteryPct, ouraBatteryPct)?.toDouble(),
        ),
    ),
    // Wear is only trustworthy on a live link: `worn` defaults true and is only updated by
    // WRIST_ON/OFF events, so while OFFLINE it would read a false-green "On wrist". Gate value + tint
    // on activeConnection (triage fix for PR#191, parity with the macOS Wear tile).
    SignalTile(
        "Wear state",
        if (activeConnection) (if (live.worn) "On wrist" else "Off wrist") else "Unknown",
        if (activeConnection) (if (live.worn) "Eligible for live physiology" else "Wear the strap for scoring") else "Connect to read wear state",
        when {
            !activeConnection -> Palette.textTertiary
            live.worn -> Palette.accent
            else -> Palette.statusWarning
        },
    ),
)

// MARK: - Pure helpers (shared by the body console + the trust rail)

private fun signalTrustSummary(live: LiveState, activeConnection: Boolean): String? = when {
    activeConnection && live.encryptedBond -> null // the card above already says so
    activeConnection -> "Live heart rate is flowing; full strap controls need an encrypted bond."
    live.connected -> "Connected, waiting for a streaming state."
    // The actionable "Scan and connect…" CTA now lives in the above-the-fold OfflineConnectCallout,
    // so this ring caption stays a calm empty-state descriptor rather than a competing CTA.
    else -> "Live heart rate appears here once a strap is connected."
}

/** HRV over the last minute or so of beats: twelve beats jumped from 32 to 84 ms within seconds on a real strap. */
private fun rollingRMSSD(rrRecent: List<Int>): Double? = HrvAnalyzer.liveRmssd(rrRecent)

private fun batteryTint(pct: Double?): Color = when {
    pct == null -> Palette.textTertiary
    pct <= 15 -> Palette.metricRose
    pct <= 30 -> Palette.statusWarning
    else -> Palette.accent
}

/**
 * Coarse relative-time label for the "History synced N ago" sync-status line. Pure + unit-tested
 * (RelativeAgoTest); [nowSec] is injectable for determinism. Buckets to just-now / min / h / d. (PR #85)
 */
internal fun relativeAgo(epochSec: Long, nowSec: Long = System.currentTimeMillis() / 1000L): String {
    val d = (nowSec - epochSec).coerceAtLeast(0)
    return when {
        d < 60L -> "just now"
        d < 3600L -> "${d / 60L} min ago"
        d < 86_400L -> "${d / 3600L} h ago"
        else -> "${d / 86_400L} d ago"
    }
}

/** Live workout distance from metres, 2-decimal precision, re-labelled to the active system (km / mi). */
private fun liveDistance(distanceM: Double, system: UnitSystem): String = when (system) {
    UnitSystem.METRIC -> java.lang.String.format(java.util.Locale.US, "%.2f km", distanceM / 1000.0)
    UnitSystem.IMPERIAL ->
        java.lang.String.format(java.util.Locale.US, "%.2f mi", UnitFormatter.kmToMiles(distanceM / 1000.0))
}

/** Live pace from seconds-per-km, re-labelled to minutes per km / per mile. A per-mile pace is per-km
 *  divided by miles-per-km (a mile is longer, so the time per unit is larger). */
private fun livePace(secPerKm: Double, system: UnitSystem): String {
    val sec = if (system == UnitSystem.IMPERIAL) secPerKm / UnitFormatter.MILES_PER_KILOMETER else secPerKm
    val unit = if (system == UnitSystem.IMPERIAL) "/mi" else "/km"
    return java.lang.String.format(java.util.Locale.US, "%d:%02d %s", (sec / 60).toInt(), (sec % 60).toInt(), unit)
}
