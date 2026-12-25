package com.noop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.noop.R
import com.noop.mind.HeartBeats
import com.noop.mind.HeartDays
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How often the stored pulse is counted again while the card is on screen. */
private const val RECOUNT_MS = 20_000L

/**
 * Every heartbeat the strap has counted, since its first pulse. Between two counts of the stored pulse the
 * number goes on with the live pulse, so it moves while the heart beats. Opens the heart rate page.
 */
@Composable
internal fun HeartbeatCard(vm: AppViewModel, onOpen: () -> Unit) {
    val today = LocalDate.now()
    val strapId = vm.activeStrapId
    val live by vm.live.collectAsStateWithLifecycle()
    val bpm by rememberUpdatedState(live.heartRate?.takeIf { live.connected && live.worn })
    val owner = LocalLifecycleOwner.current
    val days by produceState<HeartDays?>(null, today, strapId) {
        // Only while someone can see it. Two weeks are counted on opening, then only the days that still grow.
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            value = withContext(Dispatchers.IO) { runCatching { HeartBeats.load(vm.repo, strapId, today, ZoneId.systemDefault()) }.getOrNull() } ?: value
            while (true) {
                delay(RECOUNT_MS)
                value = withContext(Dispatchers.IO) { runCatching { HeartBeats.load(vm.repo, strapId, today, ZoneId.systemDefault(), recount = 2) }.getOrNull() } ?: value
            }
        }
    }
    // Beats of the live pulse that the last count does not hold yet.
    var ahead by remember(today, strapId) { mutableDoubleStateOf(0.0) }
    val counted = days?.total
    var before by remember(today, strapId) { mutableStateOf<Double?>(null) }
    LaunchedEffect(counted) {
        if (counted != null) before?.let { ahead = (ahead - (counted - it)).coerceAtLeast(0.0) }
        before = counted
        while (counted != null) { delay(1000); ahead += (bpm ?: 0) / 60.0 }
    }
    val h = days ?: return
    val ink = inkOn(Aura.Heart)
    val fmt = remember { NumberFormat.getIntegerInstance(Locale.getDefault()) }
    fun number(beats: Double) = fmt.format(beats.roundToLong())
    AuraCard(preset = Aura.Heart, onOpen = onOpen, gap = 10.dp) {
        CardHead(uiString(R.string.hb_section), preset = Aura.Heart, arrow = true)
        val first = h.first
        if (first == null) {
            Text(uiString(R.string.hb_empty), style = NoopType.subhead, color = ink)
        } else {
            Column {
                AutoSizeValue(number(h.total + ahead), AuraType.dot(56f), ink)
                Text(uiString(R.string.hb_since, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(first)), style = NoopType.subhead, color = ink.copy(alpha = 0.8f))
            }
            if (first < today) Column {
                AutoSizeValue(number((h.beats[today] ?: 0.0) + ahead), AuraType.dot(32f), ink)
                Text(uiString(R.string.hb_today), style = NoopType.subhead, color = ink.copy(alpha = 0.8f))
            }
            val week = (6L downTo 0L).map { today.minusDays(it) }
            val beats = week.map { h.beats[it]?.takeIf { n -> n > 0 } }
            if (beats.count { it != null } >= 2) WeekBars(
                values = beats, names = week.map { it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) },
                lit = 6, top = beats.maxOf { it ?: 0.0 }, format = { "${(it / 1000).roundToLong()}k" }, ink = ink, modifier = Modifier.fillMaxWidth().height(120.dp),
            )
            Text(uiString(R.string.hb_note, durationText(h.seconds / 60)), style = NoopType.footnote, color = ink.copy(alpha = 0.75f))
        }
    }
}
