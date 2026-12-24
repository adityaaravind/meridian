package com.noop.ui

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.noop.R
import com.noop.mind.Bed
import com.noop.mind.Session
import com.noop.mind.Technique
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@StringRes
internal fun techniqueName(t: Technique): Int = when (t) {
    Technique.Breath -> R.string.tech_breath
    Technique.BodyScan -> R.string.tech_body_scan
    Technique.Noting -> R.string.tech_noting
    Technique.Picture -> R.string.tech_picture
    Technique.Kindness -> R.string.tech_kindness
    Technique.Compassion -> R.string.tech_compassion
    Technique.OpenAwareness -> R.string.tech_open
    Technique.Question -> R.string.tech_question
    Technique.Sound -> R.string.tech_sound
    Technique.Movement -> R.string.tech_movement
    Technique.Story -> R.string.tech_story
}

@StringRes
internal fun bedName(b: Bed): Int = when (b) {
    Bed.None -> R.string.bed_none
    Bed.Rain -> R.string.bed_rain
    Bed.Waves -> R.string.bed_waves
    Bed.Stream -> R.string.bed_stream
    Bed.Wind -> R.string.bed_wind
    Bed.Fire -> R.string.bed_fire
    Bed.Night -> R.string.bed_night
    Bed.Train -> R.string.bed_train
    Bed.Brown -> R.string.bed_brown
    Bed.White -> R.string.bed_white
    Bed.Bowls -> R.string.bed_bowls
    Bed.Drift -> R.string.bed_drift
    Bed.Focus -> R.string.bed_focus
}

/** The card colour a topic keeps everywhere it shows up. */
internal fun topicPreset(topic: String): AuraPreset = when (topic) {
    "ease" -> Aura.Sage
    "calm" -> Aura.Wind
    "nights", "winddown", "story" -> Aura.Rest
    "attention", "focus" -> Aura.Azure
    "energy" -> Aura.Orange
    "kindness" -> Aura.Orchid
    "sos" -> Aura.LampB
    else -> Aura.Dawn
}

/** The moving colour behind a session while it plays. */
internal fun sessionFlow(s: Session?, bed: Bed): FlowPreset = when (s?.topic) {
    "ease", "calm" -> BreathGoal.Relax.flow
    "nights", "winddown", "story" -> BreathGoal.Sleep.flow
    "attention", "focus" -> BreathGoal.Focus.flow
    "energy" -> BreathGoal.Energy.flow
    "kindness" -> FlowPreset(0xD9569F, 0xF2A08A, 0x6A2A7A, 0x12040E)
    "sos" -> BreathGoal.Calm.flow
    null -> if (bed == Bed.Fire) BreathGoal.Energy.flow else if (bed.sleep) BreathGoal.Sleep.flow else FlowPreset(0xF09A78, 0x9A7BF0, 0x2A1658, 0x0A0616)
    else -> FlowPreset(0xF09A78, 0x9A7BF0, 0x2A1658, 0x0A0616)
}

/** A small picture in dots of what a technique does. [r] is half its width. */
internal fun DrawScope.techniqueArt(t: Technique, c: Offset, r: Float, turn: Float = 0f) {
    fun dot(x: Float, y: Float, size: Float, alpha: Float = 0.95f, color: Color = Color.White) =
        drawCircle(color, size * r / 22f, Offset(c.x + x * r, c.y + y * r), alpha = alpha)
    fun ring(x: Float, y: Float, radius: Float, n: Int, size: Float, alpha: Float = 0.9f) {
        for (i in 0 until n) { val a = 2 * PI.toFloat() * i / n + turn; dot(x + radius * cos(a), y + radius * sin(a), size, alpha) }
    }
    when (t) {
        Technique.Breath -> { ring(0f, 0f, 0.95f, 30, 0.9f, 0.45f); ring(0f, 0f, 0.62f, 20, 1.3f, 0.7f); ring(0f, 0f, 0.30f, 10, 1.7f); dot(0f, 0f, 2.6f, color = Aura.Lime) }
        Technique.BodyScan -> for (y in -4..4) for (x in -3..3) { val on = y == 0; dot(x * 0.24f, y * 0.24f, if (on) 2.4f else 1.1f, if (on) 1f else 0.5f, if (on) Aura.Lime else Color.White) }
        Technique.Noting -> for (y in -1..1) for (x in -3..3) { val on = x == 1 && y == 0; dot(x * 0.30f, y * 0.42f, if (on) 4.2f else 1.6f, if (on) 1f else 0.6f, if (on) Aura.Lime else Color.White) }
        Technique.Picture -> {
            // Two hills and a sun.
            for (i in -10..10) { val x = i / 10f; dot(x, 0.55f - 0.75f * maxOf(0f, 1 - abs(x + 0.35f) * 1.6f), 1.4f); dot(x, 0.60f - 0.45f * maxOf(0f, 1 - abs(x - 0.45f) * 1.9f), 1.1f, 0.6f) }
            dot(0.55f, -0.55f, 4f, color = Aura.Lime)
        }
        Technique.Kindness -> for (i in 0 until 34) {
            val a = 2 * PI.toFloat() * i / 34
            val s = sin(a)
            dot(0.058f * 16 * s * s * s, -0.058f * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)), if (i == 0) 3f else 1.5f, color = if (i == 0) Aura.Lime else Color.White)
        }
        Technique.Compassion -> { ring(-0.32f, 0f, 0.58f, 24, 1.3f); ring(0.32f, 0f, 0.58f, 24, 1.3f, 0.65f); dot(0f, 0f, 2.8f, color = Aura.Lime) }
        Technique.OpenAwareness -> for (k in 0 until 60) { val a = k * 2.39996f + turn; val d = kotlin.math.sqrt(k / 60f); dot(d * cos(a), d * sin(a), 0.7f + 1.4f * d, 1f - 0.6f * d, if (k == 0) Aura.Lime else Color.White) }
        Technique.Question -> for (k in 0 until 40) { val a = k * 0.36f + turn; val d = 0.95f - k * 0.0225f; dot(d * cos(a), d * sin(a), 1.7f - k * 0.02f, 1f - k * 0.015f, if (k == 39) Aura.Lime else Color.White) }
        Technique.Sound -> for (x in -5..5) { val h = (2 + 3 * abs(sin(x * 1.3f + 0.6f))).toInt(); for (y in -h..h) dot(x * 0.19f, y * 0.17f, 1.3f, 0.95f - 0.12f * abs(y), if (x == 0 && y == 0) Aura.Lime else Color.White) }
        Technique.Movement -> for (k in 0 until 5) { val x = if (k % 2 == 0) -0.28f else 0.28f; val y = 0.8f - k * 0.4f; for (j in 0..2) dot(x, y - j * 0.10f, 2.6f - j * 0.3f, 0.35f + 0.16f * k, if (k == 4) Aura.Lime else Color.White) }
        Technique.Story -> {
            // A crescent moon with three stars.
            for (i in 0 until 26) { val a = -0.9f + i * 0.17f + 1.2f; dot(0.75f * cos(a) - 0.1f, 0.75f * sin(a), 1.6f); if (i in 4..21) dot(0.55f * cos(a) + 0.12f, 0.55f * sin(a) - 0.04f, 1f, 0.6f) }
            dot(0.42f, -0.42f, 2.6f, color = Aura.Lime); dot(0.78f, -0.05f, 1.4f, 0.8f); dot(0.72f, -0.75f, 1.2f, 0.7f)
        }
    }
}

/** A sound as a field of dots: how loud it is over time, in its own rhythm. */
internal fun DrawScope.soundArt(b: Bed, c: Offset, r: Float, time: Float) {
    fun level(x: Float): Float = when (b) {
        Bed.None -> 0.05f
        Bed.Rain, Bed.White -> 0.35f + 0.35f * abs(sin(x * 37f + time * 2.1f) * cos(x * 23f - time))
        Bed.Waves -> 0.15f + 0.8f * (0.5f + 0.5f * sin(x * 3.2f - time * 0.6f))
        Bed.Stream -> 0.3f + 0.4f * abs(sin(x * 11f - time * 1.6f)) * (0.6f + 0.4f * sin(x * 5f))
        Bed.Wind -> 0.2f + 0.5f * (0.5f + 0.5f * sin(x * 2.1f - time * 0.4f)) * (0.7f + 0.3f * sin(x * 9f))
        Bed.Fire -> 0.2f + 0.7f * (1 - x * x) * (0.6f + 0.4f * abs(sin(x * 19f + time * 3f)))
        Bed.Night -> if (abs(sin(x * 6f - time * 0.8f)) > 0.8f) 0.75f else 0.12f
        Bed.Train -> if (((x * 3 - time * 0.5f) % 1f + 1f) % 1f < 0.34f) 0.8f else 0.25f
        Bed.Brown -> 0.55f + 0.2f * sin(x * 7f + time)
        Bed.Bowls -> maxOf(0.08f, 0.9f * kotlin.math.exp(-3f * (((x + 1) / 2 - time * 0.06f) % 1f + 1f) % 1f))
        Bed.Drift -> 0.35f + 0.25f * sin(x * 2.4f + time * 0.3f) + 0.15f * sin(x * 4.1f - time * 0.2f)
        Bed.Focus -> 0.5f + 0.3f * sin(x * 12f - time * 2f)
    }
    for (i in -7..7) {
        val h = (level(i / 7f) * 6).toInt().coerceIn(0, 6)
        for (y in -h..h) drawCircle(if (i == 0 && y == 0) Aura.Lime else Color.White, r / 17f, Offset(c.x + i * r / 7.4f, c.y + y * r / 8.5f), alpha = 1f - 0.11f * abs(y))
    }
}
