package com.noop.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.CaffeineActiveEstimate
import com.noop.analytics.CaffeineDecay
import com.noop.analytics.CaffeineIntake
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID
import kotlin.math.roundToInt

// MARK: - Caffeine window (#526) — pure persistence helpers + the Insights logging card.
//
// Faithful Kotlin twin of Strand/Screens/CaffeineLogCard.swift + the CaffeineLogStore persistence.
// OPT-IN, manual-first: the user logs a caffeine intake (time + OPTIONAL mg) and NOOP shows a rough,
// on-device "still active" hint from a ~5–6 h half-life decay. Nothing leaves the device. The decay math
// + honesty rules live in com.noop.analytics.CaffeineDecay (cross-platform parity). Reuses the journal's
// SharedPreferences + showToast (Toast) patterns.

private const val CAFFEINE_PREFS = "noop_prefs"
private const val CAFFEINE_KEY = "noop.caffeineIntakes"
/** Drop intakes older than this many hours on load — well past the decay horizon, so the estimate is
 *  unchanged but the stored blob can't grow without bound. Matches Swift CaffeineLogStore.retentionHours. */
private const val CAFFEINE_RETENTION_HOURS = 48.0

/** Load the user's logged caffeine intakes, pruning anything past the retention horizon. */
internal fun loadCaffeineIntakes(context: Context, nowEpochSec: Long = System.currentTimeMillis() / 1000L): List<CaffeineIntake> {
    val raw = context.getSharedPreferences(CAFFEINE_PREFS, Context.MODE_PRIVATE).getString(CAFFEINE_KEY, "") ?: ""
    if (raw.isBlank()) return emptyList()
    val cutoff = nowEpochSec - (CAFFEINE_RETENTION_HOURS * 3600).toLong()
    return runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val at = o.optLong("at", Long.MIN_VALUE)
            if (at == Long.MIN_VALUE || at < cutoff) return@mapNotNull null
            CaffeineIntake(
                id = o.optString("id", UUID.randomUUID().toString()),
                atEpochSec = at,
                mg = if (o.has("mg") && !o.isNull("mg")) o.optDouble("mg") else null,
            )
        }.sortedByDescending { it.atEpochSec }
    }.getOrDefault(emptyList())
}

private fun saveCaffeineIntakes(context: Context, intakes: List<CaffeineIntake>) {
    val arr = JSONArray()
    for (i in intakes) {
        val o = JSONObject()
        o.put("id", i.id)
        o.put("at", i.atEpochSec)
        if (i.mg != null) o.put("mg", i.mg) else o.put("mg", JSONObject.NULL)
        arr.put(o)
    }
    context.getSharedPreferences(CAFFEINE_PREFS, Context.MODE_PRIVATE)
        .edit().putString(CAFFEINE_KEY, arr.toString()).apply()
}

/** Sanitise a user-entered mg into a stored value: blank/invalid/negative → null (unknown, not garbage);
 *  absurdly large → clamped. Honest: unknown amount is better than a wrong amount. Mirrors Swift. */
internal fun sanitiseCaffeineMg(input: String?): Double? {
    val v = input?.trim()?.toDoubleOrNull() ?: return null
    if (!v.isFinite() || v <= 0) return null
    return minOf(v, 2000.0)
}

/** Append a logged intake (newest-first) and persist. Returns the new list. */
internal fun addCaffeineIntake(context: Context, atEpochSec: Long, mgInput: String?): List<CaffeineIntake> {
    val intake = CaffeineIntake(UUID.randomUUID().toString(), atEpochSec, sanitiseCaffeineMg(mgInput))
    val next = (listOf(intake) + loadCaffeineIntakes(context)).sortedByDescending { it.atEpochSec }
    saveCaffeineIntakes(context, next)
    return next
}

internal fun removeCaffeineIntake(context: Context, id: String): List<CaffeineIntake> {
    val next = loadCaffeineIntakes(context).filterNot { it.id == id }
    saveCaffeineIntakes(context, next)
    return next
}

// MARK: - Cutoff window (PR#566, mvanhorn) — local-time helpers over the pure CaffeineDecay math.

/** Minutes since local midnight for an epoch-seconds timestamp — so an intake's clock time can be
 *  compared against the cutoff. Pure given a fixed clock; uses the device timezone. */
internal fun localMinutesOfDay(epochSec: Long): Int {
    val cal = Calendar.getInstance().apply { timeInMillis = epochSec * 1000L }
    return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
}

/** True when [intake] was logged after the caffeine cutoff for [bedtimeMinutes] (so it's likely still
 *  active at bedtime). Delegates the decay math to [CaffeineDecay.isPastCutoff]; only the clock mapping
 *  lives here. */
internal fun isIntakePastCutoff(intake: CaffeineIntake, bedtimeMinutes: Int): Boolean =
    CaffeineDecay.isPastCutoff(localMinutesOfDay(intake.atEpochSec), bedtimeMinutes)

// MARK: - The caffeine card on the journal page

/** How much caffeine is likely still at work, hour by hour, and one tap to log a drink. Opt-in: nothing is assumed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CaffeineLogCard() = NoopCard {
    val context = LocalContext.current
    var intakes by remember { mutableStateOf(loadCaffeineIntakes(context)) }
    var mg by rememberSaveable { mutableIntStateOf(0) }
    var nudge by remember { mutableStateOf(NoopPrefs.caffeineCutoffEnabled(context)) }
    var bed by remember { mutableIntStateOf(NoopPrefs.caffeineBedtimeMinutes(context)) }
    val now = System.currentTimeMillis() / 1000L
    val estimate = CaffeineActiveEstimate.compute(intakes, now)
    val left = estimate.totalRemainingMg?.takeIf { estimate.hasActive }
    val cutoff = CaffeineDecay.cutoffMinutesSinceMidnight(bed)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            CardHead(uiString(R.string.l10n_caffeine_log_caffeine_22859fa3))
            AutoSizeValue(if (left != null) "${left.roundToInt()} mg" else uiString(if (estimate.hasActive) R.string.caf_some else R.string.caf_none), style = AuraType.dot(44f), color = Palette.textPrimary, modifier = Modifier.padding(top = 4.dp))
            Text(uiString(if (estimate.hasActive) R.string.caf_note else R.string.caf_none_note), style = NoopType.subhead, color = Palette.textSecondary)
        }
        if (left != null) {
            val known = intakes.filter { it.mg != null }
            val hours = (0..8 step 2).toList()
            WeekBars(
                hours.map { h -> CaffeineDecay.totalRemainingMg(known.map { it.mg!! to (now + h * 3600L - it.atEpochSec) / 3600.0 }) },
                hours.map { h -> if (h == 0) uiString(R.string.caf_now) else ClockPrefs.timeLabel(context, localMinutesOfDay(now + h * 3600L)) },
                0, left, { it.roundToInt().toString() }, Modifier.fillMaxWidth().height(130.dp), Palette.textPrimary,
            )
        }
        RowLine()
        Dial(uiString(R.string.caf_amount), if (mg == 0) "--" else "$mg", { mg = if (mg <= 20) 0 else mg - 20 }) { mg = if (mg == 0) 80 else (mg + 20).coerceAtMost(600) }
        Text(uiString(R.string.caf_when), style = NoopType.footnote, color = Palette.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (h in 0..3) Pill(if (h == 0) uiString(R.string.caf_now) else uiString(R.string.caf_ago, h), false) {
                intakes = addCaffeineIntake(context, System.currentTimeMillis() / 1000L - h * 3600L, if (mg == 0) null else mg.toString())
                mg = 0
            }
        }
        intakes.forEach { intake ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(caffeineIntakeLabel(intake, context), style = NoopType.body, color = Palette.textPrimary)
                    if (nudge && isIntakePastCutoff(intake, bed)) Text(
                        uiString(R.string.l10n_caffeine_log_after_your_clocklabel_cutoffminutes_cutoff_may_3c023900, ClockPrefs.timeLabel(context, cutoff)), style = NoopType.footnote, color = Palette.statusWarning,
                    )
                }
                QuietButton(uiString(R.string.l10n_caffeine_log_remove_e963907d)) { intakes = removeCaffeineIntake(context, intake.id) }
            }
        }
        RowLine()
        val name = uiString(R.string.l10n_caffeine_log_late_caffeine_nudge_6b2ff690)
        ControlRow(name) { BeadSwitch(nudge, name, { nudge = it; NoopPrefs.setCaffeineCutoffEnabled(context, it) }) }
        if (nudge) {
            ControlRow(uiString(R.string.l10n_caffeine_log_bedtime_e3cb8bd6)) { TimeChip(bed, uiString(R.string.l10n_caffeine_log_bedtime_e3cb8bd6)) { bed = it; NoopPrefs.setCaffeineBedtimeMinutes(context, it) } }
            Text(
                uiString(R.string.l10n_caffeine_log_have_your_last_caffeine_by_about_16b09033, ClockPrefs.timeLabel(context, cutoff), ClockPrefs.timeLabel(context, bed)),
                style = NoopType.subhead, color = Palette.textSecondary,
            )
        }
    }
}

/** "2:30 PM, 80 mg", in the clock the user reads. */
private fun caffeineIntakeLabel(intake: CaffeineIntake, context: Context): String =
    ClockPrefs.timeLabel(context, localMinutesOfDay(intake.atEpochSec)) + (intake.mg?.let { ", ${it.roundToInt()} mg" } ?: "")
