package com.noop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.data.DailyMetric

/** How many days the completion strip shows (a week, ending today). */
private const val JOURNAL_STRIP_DAYS = 7

/**
 * JournalReminderCard — a persistent Today widget for the journal (#627).
 *
 * The Journal (behavioural logging that feeds Insights / "What Moves You") is otherwise only reachable
 * inside the Insights screen, which isn't a primary destination — easy to forget, and the only proactive
 * prompt today is the once-a-morning sleep sheet (PR #260) that a user skips whenever they don't open
 * Sleep. This surfaces, on Today where it can't be missed, a WHOOP-style strip of the last
 * [JOURNAL_STRIP_DAYS] days (filled = logged that day, today ringed) plus an always-present tap-through
 * to the journal — so it doubles as a reminder AND the "direct link to Insights" the report asked for.
 *
 * Opt-out via [NoopPrefs.journalReminderEnabled] (default ON — the same toggle also gates the morning
 * sleep sheet, so one switch silences both). Renders only for today (the call site gates
 * `selectedDayOffset == 0`) once the completion read returns. Read-only: it never writes a journal entry.
 * The whole card taps through to the journal; when today isn't logged yet the last line says so.
 *
 * iOS twin `JournalReminderCard.swift` is a fast-follow.
 */
@Composable
fun JournalReminderCard(
    viewModel: AppViewModel,
    days: List<DailyMetric>,
    onOpenJournal: () -> Unit,
) {
    val context = LocalContext.current
    // Read once — SharedPreferences isn't reactive; when off the whole card is invisible + inert.
    val enabled = remember { NoopPrefs.journalReminderEnabled(context) }
    if (!enabled) return

    // The N day keys the strip covers, oldest (left) → today (right). journalDayKey(n) = today − n days,
    // the same wake/cycle key the logging card writes under, so a filled cell == "logged that day".
    val dayKeys = remember { (JOURNAL_STRIP_DAYS - 1 downTo 0).map { journalDayKey(it.toLong()) } }
    val todayKey = dayKeys.last()

    // Which of those days have any journal entry. null = still loading / read error → render nothing.
    var loggedDays by remember { mutableStateOf<Set<String>?>(null) }
    // Re-query whenever Today's data refreshes (a resume/sync bumps `days`) so the strip and the "logged
    // today" state stay current after the user logs the journal and comes back. Mirrors AutoWorkoutNudge.
    LaunchedEffect(days) {
        loggedDays = runCatching {
            viewModel.repo.journal(JOURNAL_DEVICE_ID, dayKeys.first(), todayKey)
                .map { it.day }.toSet()
        }.getOrNull()
    }

    val logged = loggedDays ?: return
    val todayLogged = todayKey in logged
    val openLabel = uiString(R.string.l10n_journal_reminder_open_journal_bbd88cc1)

    val hasMissed = dayKeys.any { it != todayKey && it !in logged }
    val ink = inkOn(Aura.Dawn)
    // A tap beside the days opens today: no day is asked for, and none pending already means today (#656).
    AuraCard(Aura.Dawn, onOpen = onOpenJournal, openLabel = openLabel) {
        CardHead(uiString(R.string.l10n_journal_reminder_journal_57d7f743), Aura.Dawn, trailing = uiString(R.string.jr_count, dayKeys.count { it in logged }, JOURNAL_STRIP_DAYS))
        // Every day is its own button, so a missed one can still be filled in (#656).
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            dayKeys.forEachIndexed { i, key ->
                val off = (JOURNAL_STRIP_DAYS - 1 - i).toLong()
                val isLogged = key in logged
                val name = journalDayName(off)
                Box(
                    Modifier.weight(1f).height(48.dp).clip(Squircle(16.dp)).background(if (isLogged) ink.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.24f))
                        .then(if (off == 0L && !isLogged) Modifier.border(1.5.dp, ink, Squircle(16.dp)) else Modifier)
                        .clickable(role = Role.Button, onClickLabel = openLabel) { viewModel.requestJournalDay(off); onOpenJournal() }
                        .semantics { contentDescription = name; selected = isLogged },
                    contentAlignment = Alignment.Center,
                ) { Text(key.takeLast(2).toInt().toString(), style = NoopType.subhead, color = if (isLogged) Color.Black else ink) }
            }
        }
        Text(
            uiString(
                when {
                    !todayLogged -> R.string.l10n_journal_reminder_log_today_s_journal_cb33be3e
                    hasMissed -> R.string.l10n_journal_reminder_tap_a_day_to_catch_up_10d16728
                    else -> R.string.l10n_journal_reminder_logged_today_0071a46c
                },
            ),
            style = NoopType.subhead, color = ink.copy(alpha = 0.85f), modifier = Modifier.padding(top = 12.dp),
        )
    }
}
