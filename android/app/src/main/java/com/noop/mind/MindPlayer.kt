package com.noop.mind

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.PowerManager
import com.noop.NoopApplication
import com.noop.ui.NoopPrefs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PlayKind { Guided, Timer, Sound }

/** What is on now. [totalMs] is null for a sound that plays until it is stopped. */
data class Playing(
    val kind: PlayKind, val title: String, val session: Session?, val totalMs: Long?, val bellEveryMs: Long? = null,
    val bed: Bed, val posMs: Long = 0, val running: Boolean = true, val line: String? = null,
    val finished: Boolean = false, val skips: Int = 0,
)

/**
 * Plays a meditation: the guide's voice, a background sound and the bells, mixed on one thread. One per
 * process, so a session carries on when its screen is left. [MindService] keeps it alive in the background.
 */
object MindPlayer {
    private val state = MutableStateFlow<Playing?>(null)
    val now: StateFlow<Playing?> = state

    private const val FRAMES = 960
    private const val FADE_OUT_MS = 20_000L
    private const val KEY_VOICE_LEVEL = "mind.level.voice"
    private const val KEY_BED_LEVEL = "mind.level.bed"

    @Volatile var voiceLevel = 0.85f
        private set
    @Volatile var bedLevel = 0.5f
        private set
    @Volatile private var seekTo = -1L
    private var worker: Thread? = null
    private var focus: AudioFocusRequest? = null
    private lateinit var app: NoopApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Object()

    fun load(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext as NoopApplication
        voiceLevel = NoopPrefs.of(app).getFloat(KEY_VOICE_LEVEL, 0.85f)
        bedLevel = NoopPrefs.of(app).getFloat(KEY_BED_LEVEL, 0.5f)
    }

    fun levels(voice: Float = voiceLevel, bed: Float = bedLevel) {
        voiceLevel = voice
        bedLevel = bed
        NoopPrefs.of(app).edit().putFloat(KEY_VOICE_LEVEL, voice).putFloat(KEY_BED_LEVEL, bed).apply()
    }

    fun guided(context: Context, session: Session, minutes: Int, bed: Bed = session.sound) {
        load(context)
        MindShelf(app).played(session.id)
        begin(Playing(PlayKind.Guided, session.title, session, minutes * 60_000L, bed = bed))
    }

    fun timer(context: Context, title: String, minutes: Int, bellEvery: Int?, bed: Bed) {
        load(context)
        begin(Playing(PlayKind.Timer, title, null, minutes * 60_000L, bellEvery?.let { it * 60_000L }, bed))
    }

    fun sound(context: Context, title: String, bed: Bed, minutes: Int?) {
        load(context)
        begin(Playing(PlayKind.Sound, title, null, minutes?.let { it * 60_000L }, bed = bed))
    }

    @Synchronized private fun begin(p: Playing) {
        close()
        seekTo = -1
        early.clear()
        late.clear()
        state.value = p
        takeFocus()
        MindService.start(app)
        worker = Thread({ play(p) }, "mind-audio").apply { start() }
    }

    fun setRunning(on: Boolean) {
        if (on) takeFocus()
        state.update { it?.takeIf { p -> !p.finished }?.copy(running = on) ?: it }
        synchronized(gate) { gate.notifyAll() }
    }

    fun toggle() = state.value?.let { setRunning(!it.running) }

    fun skip(ms: Long) {
        val p = state.value ?: return
        val end = p.totalMs ?: return
        seekTo = (p.posMs + ms).coerceIn(0, (end - 1_000).coerceAtLeast(0))
        // A paused player still shows where it will go on.
        state.update { it?.copy(posMs = seekTo, skips = it.skips + 1) }
    }

    /** Ends a sound or a silent sit in [minutes] from now, or never. A guided session has its own length. */
    fun endIn(minutes: Int?) = state.update { p ->
        if (p == null || p.finished || p.kind == PlayKind.Guided) p else p.copy(totalMs = minutes?.let { p.posMs + it * 60_000L }, skips = p.skips + 1)
    }

    fun bed(bed: Bed) = state.update { it?.copy(bed = bed) }

    private val early = ArrayList<Int>()
    private val late = ArrayDeque<Int>()

    /** The strap's heart rate while a session runs: the first minute against the last readings. */
    fun heart(bpm: Int) {
        val p = state.value?.takeIf { it.running } ?: return
        if (p.posMs < 60_000) early += bpm
        late += bpm
        if (late.size > 45) late.removeFirst()
    }

    /** Heart rate at the start and at the end, or null when the strap sent too little to compare. */
    fun heartChange(): Pair<Int, Int>? {
        if (early.size < 10 || late.size < 10 || (state.value?.posMs ?: 0) < 150_000) return null
        return early.average().roundToInt() to late.average().roundToInt()
    }

    /** Ends the session. What was sat so far still counts. */
    @Synchronized fun stop() {
        close()
        state.value = null
        MindService.stop(app)
    }

    /** The finished card has been read. */
    fun clearFinished() { if (state.value?.finished == true) stop() }

    private fun close() {
        val t = worker ?: return
        worker = null
        t.interrupt()
        synchronized(gate) { gate.notifyAll() }
        if (t !== Thread.currentThread()) t.join(600)
        giveFocus()
    }

    private fun bank(p: Playing, heardMs: Long, complete: Boolean) {
        if (p.kind == PlayKind.Sound) return
        if (complete) p.session?.let { MindShelf(app).finished(it.id) }
        scope.launch { runCatching { PracticeStore.log(app.repository, Practice.Meditate, (heardMs / 1000).toInt()) } }
    }

    // MARK: - The mixing thread

    private fun play(first: Playing) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        val voice = first.session?.let { MindVoice(app, Guide.of(app, it), it) }
        val cues = first.session?.let { MindLibrary.plan(it, (first.totalMs!! / 60_000).toInt(), voice?.lengths) }.orEmpty()
        val asleep = first.kind == PlayKind.Sound || first.session?.topic in SLEEP_TOPICS
        val awake = (app.getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "noop:mind")
        awake.setReferenceCounted(false)
        val awakeMs = 12 * 3_600_000L
        awake.acquire(awakeMs)
        val track = try {
            openTrack()
        } catch (_: Exception) {
            // The phone has no free audio track: end quietly instead of taking the app down.
            awake.release()
            voice?.release()
            stop()
            return
        }
        var heard = 0L
        var complete = false
        try {
            val out = ShortArray(FRAMES * 2)
            val back = FloatArray(FRAMES * 2)
            val old = FloatArray(FRAMES * 2)
            var bedOn = first.bed
            var bed = SoundBed(bedOn)
            var leaving: SoundBed? = null
            var cross = 1f
            var bell: FloatArray? = null
            var bellAt = 0
            val strike = SoundBed.bell()
            var speech: FloatArray? = null
            var speechAt = 0
            val room = Room()
            var duck = 1f
            var level = 0f
            var pos = 0L
            var next = 0
            var opened = asleep
            var closed = asleep
            var shownSecond = -1L
            track.play()
            while (!Thread.interrupted()) {
                val p = state.value ?: break
                if (!p.running && level <= 0f) {
                    track.pause()
                    // A forgotten pause must not keep the phone awake.
                    awake.release()
                    synchronized(gate) { while (state.value?.running == false) gate.wait() }
                    if (Thread.interrupted()) break
                    awake.acquire(awakeMs)
                    track.play()
                    continue
                }
                if (seekTo >= 0) {
                    pos = seekTo
                    seekTo = -1
                    speech = null
                    closed = asleep || (p.totalMs != null && pos >= p.totalMs - 7_500)
                    next = cues.indexOfFirst { it.startMs >= pos }.let { if (it < 0) cues.size else it }
                    state.update { it?.copy(line = null) }
                }
                if (p.bed != bedOn) { leaving = bed; bedOn = p.bed; bed = SoundBed(bedOn); cross = 0f }

                val total = p.totalMs
                if (!opened && pos >= 900) { opened = true; bell = strike; bellAt = 0 }
                // The timer can be moved while it runs, so the last bell may be due again.
                if (!asleep && (total == null || pos < total - 7_500)) closed = false
                if (total != null && !closed && pos >= total - 7_500) { closed = true; bell = strike; bellAt = 0 }
                p.bellEveryMs?.let { every ->
                    if (total != null && pos / every != (pos - STEP_MS) / every && pos > STEP_MS && pos < total - 10_000) { bell = strike; bellAt = 0 }
                }
                if (next < cues.size && speech == null) {
                    // Asked for as soon as the line before it is over, so it is ready in time.
                    val said = voice?.samples(cues[next].line)
                    if (said != null && pos >= cues[next].startMs) {
                        speech = said
                        speechAt = 0
                        val text = cues[next].text
                        state.update { it?.copy(line = text) }
                        next++
                    }
                }

                bed.fill(back, FRAMES)
                leaving?.let { gone ->
                    gone.fill(old, FRAMES)
                    for (i in 0 until FRAMES * 2) {
                        val k = (cross + i / (2f * RATE * 1.5f)).coerceAtMost(1f)
                        back[i] = back[i] * k + old[i] * (1 - k)
                    }
                    cross += FRAMES / (RATE * 1.5f)
                    if (cross >= 1f) leaving = null
                }
                val ending = if (total != null && asleep) ((total - pos) / FADE_OUT_MS.toFloat()).coerceIn(0f, 1f) else if (total != null) ((total - pos) / 6_000f).coerceIn(0f, 1f) else 1f
                for (i in 0 until FRAMES) {
                    level = (level + (if (p.running) 1f else -1f) / (RATE * if (p.running) 1.2f else 0.35f)).coerceIn(0f, 1f)
                    val s = speech
                    val word = if (s != null && speechAt < s.size) s[speechAt++] else 0f
                    duck += ((if (s != null) 0.55f else 1f) - duck) / (RATE * 0.5f)
                    val said = room.add(word) * voiceLevel * 1.25f
                    val b = bell
                    val rung = if (b != null && bellAt < b.size) b[bellAt].also { bellAt += 2 } else 0f
                    val under = bedLevel * duck * ending
                    out[2 * i] = pcm((back[2 * i] * under + said + rung) * level)
                    out[2 * i + 1] = pcm((back[2 * i + 1] * under + said + rung) * level)
                }
                if (speech.let { it != null && speechAt >= it.size }) speech = null
                if (bell.let { it != null && bellAt >= it.size }) bell = null
                if (track.write(out, 0, out.size) < 0) break
                if (p.running) { pos += STEP_MS; heard += STEP_MS }
                // Twice a second is enough for a clock, and keeps the screen from redrawing at 25 a second.
                if (pos / 500 != shownSecond) {
                    shownSecond = pos / 500
                    val at = pos
                    state.update { it?.copy(posMs = at) }
                }
                if (total != null && pos >= total) { complete = true; break }
            }
        } catch (_: InterruptedException) {
            // Stopped while paused.
        } finally {
            runCatching { track.stop() }
            track.release()
            if (awake.isHeld) awake.release()
            voice?.release()
            bank(first, heard, complete)
        }
        if (complete) {
            state.update { it?.copy(finished = true, running = false, posMs = it.totalMs ?: 0, line = null) }
            giveFocus()
            MindService.stop(app)
            // A sound or a story that ran out while someone sleeps needs no closing card.
            if (asleep) state.value = null
        }
    }

    private const val STEP_MS = FRAMES * 1000L / RATE
    val SLEEP_TOPICS = setOf("nights", "winddown", "story")

    private fun pcm(v: Float): Short {
        // Rounds off peaks instead of clipping them.
        val x = v.coerceIn(-1.5f, 1.5f)
        return ((x - x * x * x * 0.148f) * 32_000f).toInt().toShort()
    }

    /** A small warm room around the voice, so it does not sound like it comes out of a tin. */
    private class Room {
        private val taps = intArrayOf(431, 709, 1_153, 1_789)
        private val line = FloatArray(4096)
        private var at = 0
        private var soft = 0f
        private var low = 0f
        fun add(x: Float): Float {
            soft += (x - soft) * 0.72f
            low += (x - low) * 0.06f
            val dry = soft + low * 0.25f
            var wet = 0f
            for (k in taps.indices) wet += line[(at - taps[k]) and 4095]
            line[at] = dry * 0.5f + wet * 0.17f
            at = (at + 1) and 4095
            return dry + wet * 0.10f
        }
    }

    private fun openTrack(): AudioTrack {
        val format = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder().setAudioAttributes(ATTRIBUTES).setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(least, FRAMES * 4 * 12)).setTransferMode(AudioTrack.MODE_STREAM).build()
    }

    private val ATTRIBUTES = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    private fun audio() = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun takeFocus() {
        if (focus != null) return
        val ask = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(ATTRIBUTES)
            // Another app or a call wants the speaker: wait, and let the listener decide when to go on.
            .setOnAudioFocusChangeListener { change -> if (change < 0 && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { setRunning(false); giveFocus() } }
            .build()
        focus = ask
        audio().requestAudioFocus(ask)
    }

    private fun giveFocus() {
        focus?.let { audio().abandonAudioFocusRequest(it) }
        focus = null
    }
}
