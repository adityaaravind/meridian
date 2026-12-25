package com.noop.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.noop.BuildConfig
import com.noop.R
import java.time.LocalDate

/** One thing that should work, as a question. [key] is what the maker reads, so it stays English and never changes. */
internal enum class CheckTopic(val key: String, @StringRes val question: Int) {
    Sleep("sleep times", R.string.ck_q_sleep),
    Heart("live heart rate", R.string.ck_q_heart),
    Sync("connection", R.string.ck_q_sync),
    Bed("bedtime", R.string.ck_q_bed),
    Charge("charge", R.string.ck_q_charge),
    Stress("stress", R.string.ck_q_stress),
    Touch("double tap", R.string.ck_q_touch),
    Alarm("alarm", R.string.ck_q_alarm),
    Workout("workouts", R.string.ck_q_workout),
    Journal("journal", R.string.ck_q_journal),
    Mind("meditation sound", R.string.ck_q_mind),
    Rest("rest timer", R.string.ck_q_rest),
}

internal enum class CheckAnswer(val key: String) { Yes("works"), No("does not work"), Unused("not used") }

internal data class CheckEntry(val day: String, val topic: CheckTopic, val answer: CheckAnswer)

/**
 * One question a day about whether the app does what it says. The answers stay on this phone: there is no server to
 * send them to. After a no, one button opens a note on GitHub with the answers in it, which the user reads, changes
 * and posts there, or closes.
 */
internal object CheckIn {
    private const val LOG = "checkin.log"
    private const val KEEP = 60
    const val ISSUES = "https://github.com/adityaaravind/meridian/issues/new"

    /**
     * Today's question: one of the three that have waited longest, the basic ones first, and another one tomorrow even
     * without an answer. What needs a night or a Charge is left out until there is one.
     */
    fun topic(day: LocalDate, night: Boolean, charge: Boolean, log: List<CheckEntry>): CheckTopic {
        val asked = log.associate { it.topic to it.day }
        val list = CheckTopic.entries.filter {
            when (it) {
                CheckTopic.Sleep, CheckTopic.Bed -> night
                CheckTopic.Charge -> charge
                else -> true
            }
        }.sortedBy { asked[it].orEmpty() }
        return list[Math.floorMod(day.toEpochDay(), 3L).toInt()]
    }

    fun decode(raw: String?): List<CheckEntry> = raw.orEmpty().lines().mapNotNull { line ->
        val p = line.split('|')
        if (p.size != 3) return@mapNotNull null
        CheckEntry(p[0], CheckTopic.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null, CheckAnswer.entries.firstOrNull { it.name == p[2] } ?: return@mapNotNull null)
    }

    fun encode(log: List<CheckEntry>): String = log.takeLast(KEEP).joinToString("\n") { "${it.day}|${it.topic.name}|${it.answer.name}" }

    fun log(context: Context): List<CheckEntry> = decode(NoopPrefs.of(context).getString(LOG, null))

    fun answer(context: Context, entry: CheckEntry) =
        NoopPrefs.of(context).edit().putString(LOG, encode(log(context).filter { it.day != entry.day } + entry)).apply()

    /** The note: what failed, the versions, and the last answer to every other question. Nothing measured is in it. */
    fun note(failed: CheckTopic, log: List<CheckEntry>, version: String, android: String): Pair<String, String> {
        val last = log.associate { it.topic to it.answer }.filterKeys { it != failed }
        return "Check-in: ${failed.key}" to buildString {
            append("**${failed.key}**: does not work as expected.\n\nWhat happened, and what should have happened instead?\n\n\n---\n")
            append("Meridian $version, Android $android\n")
            if (last.isNotEmpty()) append("Other answers: ").append(last.entries.joinToString(", ") { "${it.key.key} ${it.value.key}" }).append('\n')
        }
    }

    fun report(context: Context, failed: CheckTopic) {
        val (title, body) = note(failed, log(context), BuildConfig.VERSION_NAME, Build.VERSION.RELEASE)
        val to = Uri.parse(ISSUES).buildUpon().appendQueryParameter("title", title).appendQueryParameter("body", body).build()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, to)) }
    }
}

/** The question of the day on the Now page: three answers, then a thank you, and after a no a way to say more. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckInCard(night: Boolean, charge: Boolean) {
    val context = LocalContext.current
    val today = LocalDate.now()
    val log = remember(today) { CheckIn.log(context) }
    var given by remember(today) { mutableStateOf(log.lastOrNull { it.day == today.toString() }) }
    val topic = given?.topic ?: CheckIn.topic(today, night, charge, log)
    fun say(a: CheckAnswer) { given = CheckEntry(today.toString(), topic, a).also { CheckIn.answer(context, it) } }
    AuraCard(gap = 14.dp) {
        CardHead(uiString(R.string.ck_section))
        Text(uiString(topic.question), style = AuraType.dot(24f), color = Palette.textPrimary)
        val g = given
        if (g == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(uiString(R.string.live_yes)) { say(CheckAnswer.Yes) }
            QuietButton(uiString(R.string.live_no)) { say(CheckAnswer.No) }
            QuietButton(uiString(R.string.ck_unused)) { say(CheckAnswer.Unused) }
        } else {
            Text(
                uiString(if (g.answer == CheckAnswer.No) R.string.ck_sorry else R.string.ck_thanks), style = NoopType.subhead, color = Palette.textSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (g.answer == CheckAnswer.No) {
                QuietButton(uiString(R.string.ck_report)) { CheckIn.report(context, topic) }
                Text(uiString(R.string.ck_privacy), style = NoopType.footnote, color = Palette.textTertiary)
            }
        }
    }
}
