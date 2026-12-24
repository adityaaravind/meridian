package com.noop.mind

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import com.noop.ui.NoopPrefs
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** The people who speak. Their lines are recorded in assets/mind/voice by Tools/mind_voice/render.py. */
enum class Guide(val shown: String) {
    Iris("Iris"), Cole("Cole"),

    /** Tells the bedtime stories, and nothing else. */
    Rowan("Rowan");

    val folder = name.lowercase()

    companion object {
        private const val KEY = "mind.guide"
        val pickable = listOf(Iris, Cole)

        fun chosen(context: Context): Guide = NoopPrefs.of(context).getString(KEY, null).let { name -> pickable.firstOrNull { it.name == name } } ?: Iris
        fun choose(context: Context, guide: Guide) = NoopPrefs.of(context).edit().putString(KEY, guide.name).apply()
        fun of(context: Context, session: Session): Guide = if (session.topic == "story") Rowan else chosen(context)
    }
}

/** One session in one voice, read a line ahead so the player never waits for it. */
class MindVoice(private val context: Context, private val guide: Guide, private val session: Session) {
    private val reader = Executors.newSingleThreadExecutor()
    private var held: Pair<Int, Future<FloatArray>>? = null

    /** How long each line is, in milliseconds, or null when the recording is missing. */
    val lengths: List<Long>? = runCatching { lengths(context.assets.open("${path(guide, session.id)}/ms.txt").bufferedReader().readText()) }
        .getOrNull()?.takeIf { it.size == session.lines.size }

    /** Line [index] as mono samples at [RATE], or null while it is still being read. An unreadable line is empty. */
    fun samples(index: Int): FloatArray? {
        val at = held?.takeIf { it.first == index } ?: (index to reader.submit<FloatArray> { decode(context.assets.openFd("${path(guide, session.id)}/$index.ogg")) }).also { held = it }
        return if (at.second.isDone) runCatching { at.second.get() }.getOrDefault(FloatArray(0)) else null
    }

    fun release() { reader.shutdownNow() }

    companion object {
        private fun path(guide: Guide, id: String) = "mind/voice/${guide.folder}/$id"
        fun lengths(text: String): List<Long> = text.trim().split(",").map { it.toLong() }

        /** Lets a guide introduce the way they speak. */
        fun sample(context: Context, guide: Guide): MediaPlayer? = runCatching {
            context.assets.openFd("${path(guide, "basics-1")}/1.ogg").use { file ->
                MediaPlayer().apply { setDataSource(file.fileDescriptor, file.startOffset, file.length); prepare(); start() }
            }
        }.getOrNull()

        private fun decode(file: AssetFileDescriptor): FloatArray {
            val source = MediaExtractor()
            file.use { source.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val format = source.getTrackFormat(0)
            source.selectTrack(0)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var pcm = ShortArray(RATE * 20)
                var size = 0
                var fed = false
                while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
                    if (!fed) codec.dequeueInputBuffer(5_000).takeIf { it >= 0 }?.let { i ->
                        val n = source.readSampleData(codec.getInputBuffer(i)!!, 0)
                        fed = n < 0
                        codec.queueInputBuffer(i, 0, n.coerceAtLeast(0), source.sampleTime.coerceAtLeast(0), if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        source.advance()
                    }
                    val o = codec.dequeueOutputBuffer(info, 5_000)
                    if (o < 0) continue
                    val part = codec.getOutputBuffer(o)!!.asShortBuffer()
                    val n = info.size / 2
                    if (size + n > pcm.size) pcm = pcm.copyOf(maxOf(pcm.size * 2, size + n))
                    part.get(pcm, size, n)
                    size += n
                    codec.releaseOutputBuffer(o, false)
                }
                val out = codec.outputFormat
                return resample(pcm, size, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT), out.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            } finally {
                codec.release()
                source.release()
            }
        }

        /** The first channel of [pcm] at [RATE]. Phones decode to 48 kHz whatever the file was made at. */
        fun resample(pcm: ShortArray, size: Int, channels: Int, rate: Int): FloatArray {
            val frames = size / channels
            return FloatArray((frames.toLong() * RATE / rate).toInt()) { i ->
                val pos = i.toDouble() * rate / RATE
                val k = pos.toInt()
                val a = pcm[k * channels] / 32768f
                val b = pcm[(k + 1).coerceAtMost(frames - 1) * channels] / 32768f
                a + (b - a) * (pos - k).toFloat()
            }
        }
    }
}
