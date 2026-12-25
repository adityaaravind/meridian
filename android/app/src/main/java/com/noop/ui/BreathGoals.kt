package com.noop.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.noop.R
import com.noop.analytics.BreathPhase
import com.noop.analytics.BreathProtocol
import com.noop.analytics.BreathProtocolCatalog
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Why you breathe. Each goal has its own colour and its own techniques, the easiest first. */
enum class BreathGoal(@StringRes val title: Int, val preset: AuraPreset, val flow: FlowPreset, val ids: List<String>) {
    Focus(
        R.string.breath_goal_focus, Aura.Azure, FlowPreset(0x3FA0E8, 0x7BD8D0, 0x2A3AA8, 0x050A1C),
        listOf("box_4_4_4_4", "nadi_shodhana", "ujjayi", "coherence_5_5"),
    ),
    Relax(
        R.string.breath_goal_relax, Aura.Sage, FlowPreset(0x6FAE96, 0xC9D86A, 0x1F6A72, 0x04100E),
        listOf("relax_4_6", "deep_4_2_6", "diaphragmatic_4_2_6", "coherent_6_6", "qigong", "presence_regular"),
    ),
    Calm(R.string.breath_goal_calm, Aura.LampB, FlowPreset(0x8F94E8, 0xE5A8C8, 0x3A3A8A, 0x07071A), listOf("cyclic_sigh", "buteyko", "buteyko_reduced")),
    Sleep(R.string.breath_goal_sleep, Aura.Rest, FlowPreset(0x5A55C8, 0x8FA8FF, 0x1A1766, 0x03030E), listOf("long_exhale_4_8", "four_seven_eight")),
    Energy(
        R.string.breath_goal_energy, Aura.Orange, FlowPreset(0xE8702A, 0xF2C45A, 0x9A2F2A, 0x120503),
        listOf("bhastrika", "soma", "presence_mid", "kapalabhati", "tummo", "wim_hof", "presence_punching", "shamanic", "holotropic"),
    );

    companion object {
        private const val KEY_LAST = "breathe.lastTechnique"
        private const val KEY_LENGTH = "breathe.lastLength"

        fun of(id: String): BreathGoal = entries.first { id in it.ids }

        /** What fits the time of day, before there is a habit to go by. */
        fun forHour(hour: Int): BreathGoal = when (hour) {
            in 5..10 -> Energy
            in 11..16 -> Focus
            in 17..20 -> Relax
            else -> Sleep
        }

        /** The technique used last, or the first one for this time of day. */
        fun suggested(context: Context): String =
            NoopPrefs.of(context).getString(KEY_LAST, null)?.takeIf { id -> entries.any { id in it.ids } && BreathProtocolCatalog.protocolById(id) != null }
                ?: forHour(LocalTime.now().hour).let { if (it == Energy) Focus else it }.ids.first()

        /** How long the last session was set to, as the name of its choice. */
        fun lastLength(context: Context): String? = NoopPrefs.of(context).getString(KEY_LENGTH, null)

        fun remember(context: Context, id: String, length: String) =
            NoopPrefs.of(context).edit().putString(KEY_LAST, id).putString(KEY_LENGTH, length).apply()
    }
}

/** One technique as a card: its name, and one full breath drawn as dots. Up is in, down is out, level is holding. */
@Composable
internal fun TechniqueCard(p: BreathProtocol, preset: AuraPreset, chosen: Boolean, modifier: Modifier = Modifier, onPick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier.liquidPress(press).height(150.dp.forText).aura(preset, radius = Metrics.cardRadius)
            .clickable(press, indication = null, role = Role.RadioButton, onClick = onPick).semantics { selected = chosen }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(localizedBreathTitle(p.id), style = NoopType.headline, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        Canvas(Modifier.fillMaxWidth().height(34.dp)) { breathPattern(p, chosen) }
        Row(Modifier.fillMaxWidth()) {
            Text(
                if (p.stages.isEmpty()) uiString(R.string.l10n_breathe_screen_guided_k9l0m1n2) else p.stages.joinToString("-") { secondsShort(it.durationMs) },
                style = NoopType.captionNumber, color = Color.White.copy(alpha = 0.8f), maxLines = 2, modifier = Modifier.weight(1f),
            )
            Text(uiString(R.string.mind_minutes, p.recommendedDurationMs / 60_000), style = NoopType.captionNumber, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
        }
    }
}

private fun secondsShort(ms: Int): String = if (ms % 1000 == 0) "${ms / 1000}" else "%.1f".format(java.util.Locale.US, ms / 1000.0)

private fun DrawScope.breathPattern(p: BreathProtocol, chosen: Boolean) {
    val n = 26
    val top = 4 * density
    val bottom = size.height - 4 * density
    val total = p.cycleDurationMs
    for (i in 0 until n) {
        val level = if (total == 0) 0.5f + 0.4f * sin(i * 1.9f) else fullness(p, i * total / n)
        val x = 3 * density + (size.width - 6 * density) * i / (n - 1)
        drawCircle(if (chosen) Aura.Lime else Color.White, (if (chosen) 2.4f else 1.9f) * density, Offset(x, bottom + (top - bottom) * level), alpha = 0.95f)
    }
}

/** How full the lungs are [ms] into one breath of [p], from 0 to 1. */
internal fun fullness(p: BreathProtocol, ms: Int): Float {
    // The pattern repeats, so where it ends is where it starts. A last breath out leaves the lungs empty.
    val inTotal = p.stages.filter { it.type == BreathPhase.INHALE }.sumOf { it.durationMs }.coerceAtLeast(1)
    val breaths = p.stages.indices.count { p.stages[it].type == BreathPhase.INHALE && p.stages.getOrNull(it - 1)?.type != BreathPhase.INHALE }.coerceAtLeast(1)
    var level = if (p.stages.lastOrNull { it.type != BreathPhase.HOLD }?.type == BreathPhase.INHALE) 1f else 0f
    var at = 0
    for (s in p.stages) {
        val part = ((ms - at).toFloat() / s.durationMs).coerceIn(0f, 1f)
        val eased = (0.5f - 0.5f * cos(PI * part)).toFloat()
        val to = when (s.type) {
            BreathPhase.INHALE -> (level + s.durationMs * breaths / inTotal.toFloat()).coerceAtMost(1f)
            BreathPhase.EXHALE -> 0f
            else -> level
        }
        level += (to - level) * eased
        at += s.durationMs
        if (ms < at) break
    }
    return level
}
