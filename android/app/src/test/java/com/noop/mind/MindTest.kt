package com.noop.mind

import com.noop.analytics.BreathProtocolCatalog
import com.noop.ui.BreathGoal
import com.noop.ui.fullness
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MindTest {
    private val library = MindLibrary.parse(File("src/main/assets/mind/library.txt").readText())

    @Test
    fun everySessionIsCompleteAndReachable() {
        assertEquals(library.sessions.size, library.sessions.map { it.id }.distinct().size)
        library.courses.forEach { assertTrue(it.id, library.topic(it.id).size >= 5) }
        val shown = library.courses.map { it.id } + listOf("sos", "calm", "kindness", "energy", "focus", "winddown", "story")
        assertEquals(emptyList<String>(), library.sessions.filter { it.topic !in shown }.map { it.id })
        assertTrue(library.sessions.all { it.lines.size >= 5 && it.usual in it.lengths })
        Technique.entries.forEach { t -> assertTrue("$t has no session", library.sessions.any { it.technique == t }) }
    }

    @Test
    fun everyLengthLeavesQuietBetweenTheLinesAndEndsInTime() {
        for (s in library.sessions) for (guide in guides(s)) for (minutes in s.lengths) {
            val spoken = recorded(guide, s)
            val cues = MindLibrary.plan(s, minutes, spoken)
            val end = cues.last().let { it.startMs + spoken[it.line] }
            assertTrue("${s.id} $minutes ends at $end", end <= minutes * 60_000L - MindLibrary.TAIL_MS)
            cues.zipWithNext { a, b ->
                assertTrue("${s.id} $minutes: no quiet after '${a.text}'", b.startMs - a.startMs - spoken[a.line] >= 700)
            }
        }
    }

    private fun guides(s: Session) = if (s.topic == "story") listOf(Guide.Rowan) else Guide.pickable
    private fun folder(guide: Guide, s: Session) = File("src/main/assets/mind/voice/${guide.folder}/${s.id}")
    private fun recorded(guide: Guide, s: Session) = MindVoice.lengths(File(folder(guide, s), "ms.txt").readText())

    /** A changed script needs Tools/mind_voice/render.py again, or the guide says something else than the screen. */
    @Test
    fun everyLineIsRecordedByItsGuides() {
        for (s in library.sessions) for (guide in guides(s)) {
            val wanted = s.lines.indices.map { "$it.ogg" }.toSet() + "ms.txt"
            assertEquals("${guide.shown} ${s.id}", wanted, folder(guide, s).list().orEmpty().toSet())
            assertEquals("${guide.shown} ${s.id}", s.lines.size, recorded(guide, s).size)
        }
    }

    @Test
    fun aLongerSitAddsQuietNotSpeed() {
        val s = library.session("scan")!!
        val short = MindLibrary.plan(s, 10, null)
        val long = MindLibrary.plan(s, 20, null)
        assertEquals(short.map { it.text }, long.map { it.text })
        assertTrue(long.last().startMs > short.last().startMs * 1.8)
    }

    @Test
    fun daysInARowSurviveADayThatIsNotOver() {
        val today = LocalDate.of(2026, 12, 23)
        val two = mapOf("2026-12-22" to 5.0, "2026-12-21" to 3.0, "2026-12-19" to 9.0)
        assertEquals(2, PracticeStore.streak(two, today))
        assertEquals(3, PracticeStore.streak(two + ("2026-12-23" to 1.0), today))
        assertEquals(0, PracticeStore.streak(mapOf("2026-12-21" to 3.0), today))
    }

    @Test
    fun todayStartsWithTheBasicsAndTurnsToSleepAtNight() {
        val day = LocalDate.of(2026, 12, 23)
        val basics = library.topic("basics").map { it.id }
        assertEquals("basics-1", MindToday.pick(library, emptyList(), day, 9).id)
        assertEquals("basics-3", MindToday.pick(library, basics.take(2), day, 14).id)
        assertEquals("winddown", MindToday.pick(library, emptyList(), day, 23).topic)
        // Every day and hour finds a session.
        for (d in 0L..30L) for (h in 0..23) MindToday.pick(library, basics, day.plusDays(d), h)
    }

    @Test
    fun everyTechniqueSitsUnderExactlyOneGoal() {
        assertEquals(BreathProtocolCatalog.pickerProtocols.map { it.id }.sorted(), BreathGoal.entries.flatMap { it.ids }.sorted())
    }

    @Test
    fun theLungsFillAndEmptyOnceABreath() {
        val sigh = BreathProtocolCatalog.protocolById("cyclic_sigh")!!
        assertEquals(0f, fullness(sigh, 0), 0.01f)
        assertEquals(0.67f, fullness(sigh, 2_000), 0.02f)
        assertEquals(1f, fullness(sigh, 3_000), 0.01f)
        assertEquals(0f, fullness(sigh, 8_999), 0.01f)
        val box = BreathProtocolCatalog.protocolById("box_4_4_4_4")!!
        assertEquals(1f, fullness(box, 6_000), 0.01f)
        val twoBreaths = BreathProtocolCatalog.protocolById("nadi_shodhana")!!
        assertEquals(1f, fullness(twoBreaths, 4_000), 0.01f)
        assertEquals(1f, fullness(twoBreaths, 16_000), 0.01f)
    }

    @Test
    fun everySoundIsAudibleSteadyAndNeverClips() {
        val dump = System.getenv("MIND_WAV_DIR")
        val wrong = ArrayList<String>()
        for (bed in Bed.entries.filter { it != Bed.None }) {
            val sound = SoundBed(bed)
            val buffer = FloatArray(960 * 2)
            var peak = 0f
            var sum = 0.0
            val all = ArrayList<Float>()
            val seconds = 40
            repeat(seconds * RATE / 960) {
                sound.fill(buffer, 960)
                for (v in buffer) { peak = maxOf(peak, abs(v)); sum += v * v }
                if (dump != null) buffer.forEach { all += it }
            }
            val rms = sqrt(sum / (seconds * RATE * 2))
            println("$bed rms %.3f peak %.2f".format(rms, peak))
            if (dump != null) File(dump, "$bed.wav").writeBytes(waveFile(all.toFloatArray(), RATE, 2))
            if (rms !in 0.045..0.16 || peak > 1.3f) wrong += "$bed rms %.3f peak %.2f".format(rms, peak)
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun speechIsBroughtToTheRateOfThePlayer() {
        val stereo = ShortArray(48_000 * 2) { if (it % 2 == 1) 9_999 else if (it < 48_000) 16_384 else -16_384 }
        val read = MindVoice.resample(stereo, stereo.size, 2, 48_000)
        assertEquals(RATE, read.size)
        assertEquals(0.5f, read[100], 0.001f)
        assertEquals(-0.5f, read[RATE - 100], 0.001f)
    }

    private fun waveFile(samples: FloatArray, rate: Int, channels: Int): ByteArray {
        val b = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
            .put("data".toByteArray()).putInt(samples.size * 2)
        for (s in samples) b.putShort((s.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        return b.array()
    }
}
