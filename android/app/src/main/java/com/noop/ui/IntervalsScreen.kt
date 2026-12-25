package com.noop.ui

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import kotlinx.coroutines.delay

internal enum class IntervalPhase(@StringRes val nameRes: Int) {
    Work(R.string.l10n_intervals_screen_work_00040bab), Rest(R.string.l10n_intervals_screen_rest_b79e5f48), Done(R.string.iv_done),
}

/** Where a session stands: the phase, its round and the seconds [left] in it. */
internal data class IntervalAt(val phase: IntervalPhase, val round: Int, val left: Int)

/** Seconds of work, seconds of rest and rounds, as last set. */
internal fun intervalSetup(context: Context) = NoopPrefs.of(context).run { Triple(getInt("intervals.work", 30), getInt("intervals.rest", 15), getInt("intervals.rounds", 8)) }

/** The last round has no rest after it. */
internal fun intervalTotal(work: Int, rest: Int, rounds: Int) = work * rounds + rest * (rounds - 1)

internal fun intervalAt(elapsed: Int, work: Int, rest: Int, rounds: Int): IntervalAt {
    if (elapsed >= intervalTotal(work, rest, rounds)) return IntervalAt(IntervalPhase.Done, rounds, 0)
    val round = elapsed / (work + rest) + 1
    val into = elapsed % (work + rest)
    return if (into < work) IntervalAt(IntervalPhase.Work, round, work - into) else IntervalAt(IntervalPhase.Rest, round, work + rest - into)
}

/** The buzzes for one step of the clock: three into work, one into rest, one for each of the last three seconds, five at the end. */
internal fun intervalBuzz(before: IntervalAt?, at: IntervalAt): Int = when {
    before?.phase != at.phase -> when (at.phase) { IntervalPhase.Work -> 3; IntervalPhase.Rest -> 1; IntervalPhase.Done -> 5 }
    at.left in 1..3 && before.left != at.left -> 1
    else -> 0
}

/**
 * Work, rest, repeat. The strap buzzes every change, so the phone can stay in a pocket; without a strap it is
 * a timer to look at. The time comes from the clock, not from counting ticks, so a sleeping phone does not slow it.
 */
@Composable
fun IntervalsScreen(vm: AppViewModel) {
    val live by vm.live.collectAsStateWithLifecycle()
    val bonded by rememberUpdatedState(live.bonded)
    val context = LocalContext.current
    val kept = remember { intervalSetup(context) }
    var work by rememberSaveable { mutableIntStateOf(kept.first) }
    var rest by rememberSaveable { mutableIntStateOf(kept.second) }
    var rounds by rememberSaveable { mutableIntStateOf(kept.third) }
    LaunchedEffect(work, rest, rounds) {
        NoopPrefs.of(context).edit().putInt("intervals.work", work).putInt("intervals.rest", rest).putInt("intervals.rounds", rounds).apply()
    }
    var elapsed by rememberSaveable { mutableIntStateOf(0) }
    var running by rememberSaveable { mutableStateOf(false) }
    val at = intervalAt(elapsed, work, rest, rounds)
    val total = intervalTotal(work, rest, rounds)
    val fresh = elapsed == 0 && !running

    val view = LocalView.current
    DisposableEffect(running) {
        // The buzzes must come on time with the screen off in a pocket too, so the processor stays awake.
        val awake = if (running) context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meridian:intervals") else null
        awake?.acquire((total - elapsed + 5) * 1000L)
        view.keepScreenOn = running
        onDispose {
            if (awake?.isHeld == true) awake.release()
            view.keepScreenOn = false
        }
    }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val from = SystemClock.elapsedRealtime() - elapsed * 1000L
        var before = if (elapsed == 0) null else intervalAt(elapsed, work, rest, rounds)
        while (true) {
            elapsed = ((SystemClock.elapsedRealtime() - from) / 1000).toInt().coerceAtMost(total)
            val next = intervalAt(elapsed, work, rest, rounds)
            val buzzes = intervalBuzz(before, next)
            if (buzzes > 0 && bonded) vm.buzz(buzzes, HapticPrefs.INTERVALS)
            before = next
            if (next.phase == IntervalPhase.Done) break
            delay(200)
        }
        running = false
    }

    LazyScreenScaffold(title = uiString(R.string.l10n_intervals_screen_interval_timer_1d703deb)) {
        item {
            val ink = inkOn(Aura.Magenta)
            AuraCard(Aura.Magenta) {
                CardHead(uiString(at.phase.nameRes), Aura.Magenta, trailing = uiString(R.string.iv_round, at.round, rounds))
                Text(playClock((if (at.phase == IntervalPhase.Done) total else at.left) * 1000L), style = AuraType.dot(96f), color = ink, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(24.dp).drawBehind { dotProgress(2 * density, size.width - 2 * density, size.height / 2, 48, elapsed / total.toFloat(), ink) })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(playClock(elapsed * 1000L), style = NoopType.footnote, color = ink.copy(alpha = 0.8f))
                    Text(playClock(total * 1000L), style = NoopType.footnote, color = ink.copy(alpha = 0.8f))
                }
                Text(uiString(if (live.bonded) R.string.iv_buzz else R.string.iv_no_strap), style = NoopType.subhead, color = ink.copy(alpha = 0.85f), modifier = Modifier.padding(top = 14.dp))
            }
        }
        item {
            AuraCta(
                uiString(if (running) R.string.iv_pause else if (at.phase == IntervalPhase.Done) R.string.iv_again else if (fresh) R.string.iv_start else R.string.iv_go_on), Modifier.fillMaxWidth(),
                if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            ) {
                if (at.phase == IntervalPhase.Done) elapsed = 0
                running = !running
            }
        }
        // While a session is under way its lengths stay as they are.
        item {
            NoopCard {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (fresh) {
                        CardHead(uiString(R.string.iv_set), trailing = playClock(total * 1000L))
                        Dial(uiString(IntervalPhase.Work.nameRes), playClock(work * 1000L), { work = (work - 5).coerceAtLeast(5) }, { work = (work + 5).coerceAtMost(600) })
                        Dial(uiString(IntervalPhase.Rest.nameRes), playClock(rest * 1000L), { rest = (rest - 5).coerceAtLeast(5) }, { rest = (rest + 5).coerceAtMost(600) })
                        Dial(uiString(R.string.l10n_intervals_screen_rounds_ceeac4ac), rounds.toString(), { rounds = (rounds - 1).coerceAtLeast(1) }, { rounds = (rounds + 1).coerceAtMost(30) })
                    } else {
                        CardHead(uiString(R.string.iv_set), trailing = "$rounds x ${playClock(work * 1000L)} / ${playClock(rest * 1000L)}")
                        Text(uiString(R.string.iv_locked), style = NoopType.subhead, color = Palette.textSecondary)
                        QuietButton(uiString(R.string.l10n_intervals_screen_reset_44c57abd)) { running = false; elapsed = 0 }
                    }
                }
            }
        }
    }
}
