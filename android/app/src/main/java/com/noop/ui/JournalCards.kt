package com.noop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noop.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Short names for the questions the journal starts with. The stored question itself never changes. */
private val SHORT_NAMES = mapOf(
    "Did you drink any alcohol?" to R.string.jr_q_alcohol,
    "Did you have caffeine late in the day?" to R.string.jr_q_caffeine,
    "Did you view a screen in bed?" to R.string.jr_q_screen,
    "Did you eat close to bedtime?" to R.string.jr_q_late_meal,
    "Did you feel stressed?" to R.string.jr_q_stress,
    "Did you use a sauna?" to R.string.jr_q_sauna,
    "Did you share your bed?" to R.string.jr_q_bed,
    "Did you feel sick or ill?" to R.string.jr_q_sick,
    "Did you take magnesium?" to R.string.jr_q_magnesium,
    "Did you read before bed?" to R.string.jr_q_read,
).mapKeys { normJournalKey(it.key) }

/** What a question is called on screen: the user's own name for it, else its short name, else the question. */
internal fun journalName(question: String, items: List<JournalCatalogItem>): String {
    val key = normJournalKey(question)
    return items.firstOrNull { normJournalKey(it.canonical) == key }?.displayName ?: SHORT_NAMES[key]?.let { uiString(it) } ?: question
}

/** More questions than this are shown under the name of their group. */
private const val GROUPED_FROM = 14

/** One tap says yes, the next says no, the third takes the answer back. */
internal fun nextAnswer(now: Boolean?): Boolean? = when (now) {
    null -> true
    true -> false
    false -> null
}

internal fun journalGroupName(group: JournalGroup): String = uiString(
    when (group) {
        JournalGroup.Nutrition -> R.string.jr_g_nutrition
        JournalGroup.Supplements -> R.string.jr_g_supplements
        JournalGroup.Lifestyle -> R.string.jr_g_lifestyle
        JournalGroup.Health -> R.string.jr_g_health
        JournalGroup.Behaviour -> R.string.jr_g_behaviour
        JournalGroup.Other -> R.string.jr_g_other
    },
)

/** The day a journal page is for, [daysBack] from today. */
internal fun journalDayName(daysBack: Long): String = when (daysBack) {
    -1L -> uiString(R.string.day_tomorrow)
    0L -> uiString(R.string.day_today)
    1L -> uiString(R.string.today_day_yesterday)
    else -> LocalDate.now().minusDays(daysBack).format(DateTimeFormatter.ofPattern("EEEE d MMM", Locale.getDefault()))
}

/**
 * One day of the journal: the week on top, then every question as something to tap. [written] holds the days that
 * have an answer and [before] the answers of the day before, which are only copied when the user asks for it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun JournalDayCard(
    items: List<JournalCatalogItem>, answers: Map<String, Boolean>, numbers: Map<String, Double>, before: Map<String, Boolean>,
    dayOffset: Long, written: Set<String>, onDay: (Long) -> Unit, onAnswers: (Map<String, Boolean>) -> Unit, onNumber: (String, Double) -> Unit,
    onClear: (String) -> Unit, onEdit: () -> Unit,
) = NoopCard {
    val shown = items.filter { !it.hidden }
    val open = shown.filter { !it.kind.isNumeric && it.canonical !in answers }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CardHead(journalDayName(dayOffset), trailing = uiString(R.string.jr_count, shown.count { it.canonical in answers }, shown.size))
        DayStrip(dayOffset, written, onDay)
        Text(
            uiString(if (dayOffset == 0L) R.string.jr_about_today else if (dayOffset < 0) R.string.jr_about_next else R.string.jr_about_past),
            style = NoopType.subhead, color = Palette.textSecondary,
        )
        // A short list reads faster as one block; only a long one is split up by group.
        val sorted = shown.sortedWith(compareBy({ JournalGroup.displayOrder.indexOf(it.group) }, { it.sortIndex }, { it.display }))
        (if (sorted.size > GROUPED_FROM) sorted.groupBy { it.group }.toList() else listOf(null to sorted)).forEach { (group, list) ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (group != null) Text(journalGroupName(group), style = NoopType.footnote, color = Palette.textSecondary, modifier = Modifier.semantics { heading() })
                val (counted, asked) = list.partition { it.kind.isNumeric }
                if (asked.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    asked.forEach { item ->
                        AnswerChip(journalName(item.canonical, items), answers[item.canonical]) {
                            when (val next = nextAnswer(answers[item.canonical])) {
                                null -> onClear(item.canonical)
                                else -> onAnswers(mapOf(item.canonical to next))
                            }
                        }
                    }
                }
                counted.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(journalName(item.canonical, items), style = NoopType.body, color = Palette.textPrimary, modifier = Modifier.weight(1f))
                        JournalNumericField(item, numbers[item.canonical], { onNumber(item.canonical, it) }, { onClear(item.canonical) })
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val copied = before.filterKeys { q -> open.any { it.canonical == q } }
            if (answers.isEmpty() && copied.isNotEmpty()) QuietButton(uiString(R.string.jr_same)) { onAnswers(copied) }
            if (answers.isNotEmpty() && open.isNotEmpty()) QuietButton(uiString(R.string.jr_rest_no)) { onAnswers(open.associate { it.canonical to false }) }
            QuietButton(uiString(R.string.jr_edit), onEdit)
        }
    }
}

/** The last days and tomorrow. A day with answers is filled, the one on screen stands out. */
@Composable
private fun DayStrip(dayOffset: Long, written: Set<String>, onDay: (Long) -> Unit) {
    val tint = LocalGroup.current.tint
    Row(Modifier.fillMaxWidth()) {
        for (back in JOURNAL_BACKFILL_DAYS.toLong() downTo -1L) {
            val date = LocalDate.now().minusDays(back)
            val on = back == dayOffset
            val done = date.toString() in written
            val name = journalDayName(back)
            val state = uiString(if (done) R.string.jr_day_done else R.string.jr_day_empty)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.Tab) { onDay(back) }
                    .semantics(mergeDescendants = true) { contentDescription = name; stateDescription = state }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = NoopType.footnote, color = Palette.textSecondary)
                Box(
                    Modifier.size(36.dp).then(
                        if (on) Modifier.bead(tint) else Modifier.clip(CircleShape).background(if (done) tint.copy(alpha = 0.38f) else Palette.textPrimary.copy(alpha = 0.06f)),
                    ),
                    contentAlignment = Alignment.Center,
                ) { Text(date.dayOfMonth.toString(), style = NoopType.footnote, color = if (on) Color.White else Palette.textPrimary) }
            }
        }
    }
}

/** A question as one tap target that shows its answer. */
@Composable
private fun AnswerChip(name: String, answer: Boolean?, onTap: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val ink = Palette.textPrimary
    val state = uiString(when (answer) { true -> R.string.jr_yes; false -> R.string.jr_no; null -> R.string.jr_open })
    Row(
        Modifier.heightIn(min = 48.dp).clip(shape)
            .then(
                when (answer) {
                    true -> Modifier.bead(LocalGroup.current.tint)
                    false -> Modifier.border(1.dp, ink.copy(alpha = 0.22f), shape)
                    null -> Modifier.background(ink.copy(alpha = 0.09f))
                },
            )
            .clickable(role = Role.Button, onClick = onTap).semantics(mergeDescendants = true) { stateDescription = state }.padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (answer != null) Icon(if (answer) Icons.Filled.Check else Icons.Filled.Close, null, tint = if (answer) Color.White else ink.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
        Text(name, style = NoopType.subhead, color = when (answer) { true -> Color.White; false -> ink.copy(alpha = 0.55f); null -> ink }, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A small button for something that is not the main thing on its card. */
@Composable
internal fun QuietButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.heightIn(min = 48.dp).clip(shape).border(1.dp, Palette.textPrimary.copy(alpha = 0.35f), shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { AutoSizeValue(text, style = NoopType.subhead, color = Palette.textPrimary) }
}

/** Rename, regroup, retype, hide or add questions. */
@Composable
internal fun JournalEditSheet(
    items: List<JournalCatalogItem>, onDismiss: () -> Unit, onAdd: (String, JournalKind, JournalGroup) -> Unit, onRename: (String, String) -> Unit,
    onGroup: (String, JournalGroup) -> Unit, onKind: (String, JournalKind) -> Unit, onRemove: (String) -> Unit, onRestore: (String) -> Unit,
) = NoopBottomSheet(onDismiss) {
    var renaming by remember { mutableStateOf<JournalCatalogItem?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(uiString(R.string.jr_edit), style = NoopType.title2, color = Palette.textPrimary, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
        JournalAddRow(onAdd)
        Text(uiString(R.string.jr_edit_note), style = NoopType.footnote, color = Palette.textSecondary)
        JournalGroup.displayOrder.forEach { group ->
            val list = items.filter { it.group == group }.sortedWith(compareBy({ it.sortIndex }, { it.display }))
            if (list.isEmpty()) return@forEach
            Text(journalGroupName(group), style = NoopType.footnote, color = Palette.textSecondary, modifier = Modifier.padding(top = 6.dp).semantics { heading() })
            list.forEach { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(journalName(item.canonical, items), style = NoopType.body, color = if (item.hidden) Palette.textTertiary else Palette.textPrimary, modifier = Modifier.weight(1f))
                    if (item.hidden) QuietButton(uiString(R.string.jr_restore)) { onRestore(item.canonical) }
                    else JournalItemEditControls(item, { renaming = item }, { onGroup(item.canonical, it) }, { onKind(item.canonical, it) }, { onRemove(item.canonical) })
                }
            }
        }
    }
    renaming?.let { item -> JournalRenameDialog(item, { renaming = null }) { onRename(item.canonical, it); renaming = null } }
}

/** One of the two numbers a [CompareRow] sets against each other. */
internal class Side(val name: String, val value: Double?, val text: String)

/** The days with something against the days without it: two bars with their numbers, and what that means. */
@Composable
internal fun CompareRow(name: String, tag: String?, a: Side, b: Side, sentence: String, full: Double? = null) {
    val top = full ?: (maxOf(a.value ?: 0.0, b.value ?: 0.0) * 1.1)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = NoopType.headline, color = Palette.textPrimary, modifier = Modifier.weight(1f))
            if (tag != null) Text(tag, style = NoopType.footnote, color = Palette.textSecondary, maxLines = 1)
        }
        SideBar(a, top, Aura.Lime.takeIf { !Palette.isLight } ?: Palette.textPrimary)
        SideBar(b, top, Palette.textPrimary.copy(alpha = 0.45f))
        Text(sentence, style = NoopType.subhead, color = Palette.textSecondary)
    }
}

@Composable
private fun SideBar(s: Side, top: Double, color: Color) {
    val part = animatedValue(if (s.value == null || top <= 0) 0.0 else (s.value / top).coerceIn(0.02, 1.0)).toFloat()
    val foot = Palette.textPrimary.copy(alpha = 0.08f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AutoSizeValue(s.name, style = NoopType.footnote, color = Palette.textSecondary, modifier = Modifier.width(72.dp))
        Canvas(Modifier.weight(1f).height(16.dp)) {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(foot, cornerRadius = round)
            if (part > 0f) drawRoundRect(color, size = Size((size.width * part).coerceAtLeast(size.height), size.height), cornerRadius = round)
        }
        AutoSizeValue(s.text, style = AuraType.dot(20f), color = Palette.textPrimary, modifier = Modifier.width(76.dp))
    }
}

/** How closely two numbers move together, as dots out of ten. [clear] is false while it could still be chance. */
@Composable
internal fun LinkRow(name: String, r: Double, days: Int, clear: Boolean) {
    val strength = abs(r)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = NoopType.headline, color = Palette.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(uiString(if (!clear) R.string.link_none else if (strength >= 0.6) R.string.link_strong else R.string.link_some), style = NoopType.footnote, color = Palette.textSecondary)
        }
        LiquidTube(if (clear) strength else 0.0, if (Palette.isLight) Palette.textPrimary else Aura.Lime, height = 10.dp)
        Text(uiString(if (!clear) R.string.link_flat else if (r > 0) R.string.link_up else R.string.link_down, days), style = NoopType.subhead, color = Palette.textSecondary)
    }
}

/** A thin line between rows that share a card. */
@Composable
internal fun RowLine() = Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.textPrimary.copy(alpha = 0.08f)))

/** A whole number without its ".0". */
internal fun plainNumber(v: Double): String = if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else "%.1f".format(v)
