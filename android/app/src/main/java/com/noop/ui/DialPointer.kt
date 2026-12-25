package com.noop.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.noop.R
import kotlin.math.abs

/** Clicks in one full turn of a pointer. */
private const val CLICKS = 36

/**
 * Turns a dial's pointer from the top to [target] (0..1) the first time it has one, clicking like a crown.
 * Later readings move it on without a sound, so a live value never keeps clicking. A null [target] waits at
 * the top. Another [key] starts over. With motion switched off the pointer stands at its reading at once.
 */
@Composable
internal fun pointerTurn(target: Float?, key: Any? = Unit, sound: Boolean = true): Float {
    val still = rememberPoseStill()
    val context = LocalContext.current
    var arrived by rememberSaveable(key) { mutableStateOf(false) }
    val at = remember(key) { Animatable(if (arrived || still) target ?: 0f else 0f) }
    LaunchedEffect(at, target, still) {
        val to = target ?: 0f
        if (still) {
            at.snapTo(to)
        } else {
            val clicks = sound && !arrived && to > 0f
            if (clicks) DialSound.load(context)
            var last = (at.value * CLICKS).toInt()
            at.animateTo(to, tween(if (arrived) 900 else 1400, easing = Motion.easeOut)) {
                val now = (value * CLICKS).toInt()
                if (clicks && now != last) DialSound.click(context)
                last = now
            }
            if (clicks) DialSound.land(context)
        }
        if (target != null) arrived = true
    }
    return at.value
}

/** The clicks of a turning pointer. Silent whenever the phone is on silent or vibrate. */
private object DialSound {
    /** Several dials can turn at once; together they still sound like one. */
    private const val GAP_MS = 30L
    private var pool: SoundPool? = null
    private var tick = 0
    private var land = 0
    private var lastMs = 0L

    fun load(context: Context) {
        if (pool != null) return
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attributes).build().also {
            tick = it.load(context.applicationContext, R.raw.dial_tick, 1)
            land = it.load(context.applicationContext, R.raw.dial_land, 1)
        }
    }

    fun click(context: Context) = play(context, tick, 0.35f)

    fun land(context: Context) = play(context, land, 0.6f)

    private fun play(context: Context, id: Int, volume: Float) {
        val now = SystemClock.uptimeMillis()
        if (abs(now - lastMs) < GAP_MS) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        lastMs = now
        pool?.play(id, volume, volume, 1, 0, 1f)
    }
}
