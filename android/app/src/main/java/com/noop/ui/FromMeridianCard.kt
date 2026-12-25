package com.noop.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.notif.Moment
import com.noop.notif.Nudge
import com.noop.notif.Wit

/** What Meridian itself says and how: the tone, a line of today as it will look, and a switch for each note. */
@Composable
internal fun FromMeridianCard(vm: AppViewModel) {
    val context = LocalContext.current
    var funny by remember { mutableStateOf(Wit.funny(context)) }
    var morning by remember { mutableStateOf(NoopPrefs.morningReportEnabled(context)) }
    var nudge by remember { mutableStateOf(Nudge.on(context)) }
    var workout by remember { mutableStateOf(NoopPrefs.postWorkoutReportEnabled(context)) }
    var effort by remember { mutableStateOf(NoopPrefs.strainTargetEnabled(context)) }
    val line = remember(funny) { Wit.title(context, Moment.Calm) }
    AuraCard(Aura.Magenta, gap = 16.dp) {
        CardHead(uiString(R.string.say_title), Aura.Magenta)
        Text(line, style = AuraType.dot(26f), color = Color.White)
        Text(uiString(R.string.say_calm_fact), style = NoopType.subhead, color = Color.White.copy(alpha = 0.85f))
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(uiString(R.string.say_funny), funny, Modifier.weight(1f)) { funny = true; Wit.setFunny(context, true) }
            Pill(uiString(R.string.say_plain), !funny, Modifier.weight(1f)) { funny = false; Wit.setFunny(context, false) }
        }
        AuraCta(uiString(R.string.say_try), Modifier.fillMaxWidth()) {
            // With notifications off nothing can show, so the button leads to the switch for them.
            if (!Nudge.sample(context)) runCatching {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
    }
    AuraCard(gap = 16.dp) {
        FormToggleRow(uiString(R.string.say_morning), uiString(R.string.say_morning_note), morning) { morning = it; NoopPrefs.setMorningReportEnabled(context, it) }
        FormToggleRow(uiString(R.string.say_nudge), uiString(R.string.say_nudge_note), nudge) { nudge = it; Nudge.setOn(context, it) }
        FormToggleRow(uiString(R.string.say_workout), uiString(R.string.say_workout_note), workout) {
            workout = it
            NoopPrefs.setPostWorkoutReportEnabled(context, it)
            // Sessions already in the list are old news.
            if (it) vm.seedWorkoutReportFrontier()
        }
        FormToggleRow(uiString(R.string.say_effort), uiString(R.string.say_effort_note), effort) { effort = it; NoopPrefs.setStrainTargetEnabled(context, it) }
        if (funny && Wit.readsDaily(context)) Text(uiString(R.string.say_fresh), style = NoopType.footnote, color = Palette.textTertiary)
    }
}
