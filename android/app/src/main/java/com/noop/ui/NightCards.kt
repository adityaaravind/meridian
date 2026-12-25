package com.noop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noop.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The two things around a night, side by side: when the next alarm rings, and the naps of the day on screen. */
@Composable
internal fun NightTiles(viewModel: AppViewModel, naps: Int, napMin: Double, onAlarms: () -> Unit, onNaps: () -> Unit) {
    val context = LocalContext.current
    val strapOn by viewModel.smartAlarmEnabled.collectAsStateWithLifecycle()
    val strapMinute by viewModel.smartAlarmMinutes.collectAsStateWithLifecycle()
    val next = remember(strapOn, strapMinute) { nextAlarmSec(context, strapOn, strapMinute).firstOrNull() }
    val ask = viewModel.pendingNaps().size
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Metrics.gap)) {
        HalfCard(
            uiString(R.string.night_alarm), next?.let { clockTimeLabel(it, ClockPrefs.uses24Hour(context)) } ?: uiString(R.string.night_alarm_off),
            next?.let { alarmDay(it) } ?: uiString(R.string.night_alarm_set), Modifier.weight(1f), Aura.Indigo, Icons.Outlined.Alarm, onOpen = onAlarms,
        )
        HalfCard(
            uiString(R.string.l10n_sleep_screen_naps_2f83e350), if (naps == 0) "0" else durationText(napMin),
            if (ask > 0) uiString(R.string.night_naps_check, ask) else if (naps == 0) uiString(R.string.night_naps_none) else uiString(R.string.night_naps_count, naps), Modifier.weight(1f), Aura.Indigo, Icons.Outlined.WbSunny, onOpen = onNaps,
        )
    }
}

/** "Today", "Tomorrow", or the day of the week an alarm rings on. */
private fun alarmDay(sec: Long): String {
    val day = Instant.ofEpochSecond(sec).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (day) {
        LocalDate.now() -> uiString(R.string.day_today)
        LocalDate.now().plusDays(1) -> uiString(R.string.day_tomorrow)
        else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).replaceFirstChar { it.uppercase() }
    }
}

/** The page before the first night: what each card will show, out of focus, and what it is waiting for. */
internal fun androidx.compose.foundation.lazy.LazyListScope.firstNight() {
    item {
        ExampleCard(uiString(R.string.night_first_title), uiString(R.string.night_first_body), steps = 0 to 1) {
            RestHero(RestNight(uiString(R.string.night_last), 84.0, 452.0, "11:08", "7:02", ""), 0, 0) {}
        }
    }
}

/** The cards under the first one, in the order they will have. */
internal fun androidx.compose.foundation.lazy.LazyListScope.firstNightDetail(m: SleepModel) {
    item { ExampleCard(uiString(R.string.l10n_sleep_screen_stage_breakdown_e9b714f9), uiString(R.string.night_stages_need)) { StagesHostCard(m) } }
    item { ExampleCard(uiString(R.string.rest_debt), uiString(R.string.night_debt_need)) { SleepDebtLedgerHostCard(m) } }
    item { ExampleCard(uiString(R.string.rest_vs_usual), uiString(R.string.night_usual_need)) { StagesVsTypicalHostCard(m) } }
}
