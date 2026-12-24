package com.noop.mind

import android.content.Context
import com.noop.ui.NoopPrefs
import java.time.LocalDate

/** What a session trains. */
enum class Technique { Breath, BodyScan, Noting, Picture, Kindness, Compassion, OpenAwareness, Question, Sound, Movement, Story }

data class Line(val text: String, val quiet: Int, val optional: Boolean)

data class Session(
    val id: String, val title: String, val about: String, val technique: Technique, val topic: String,
    val lengths: List<Int>, val usual: Int, val sound: Bed, val lines: List<Line>,
)

data class Course(val id: String, val title: String, val about: String)

/** One spoken line and the moment it starts. [line] is its place in [Session.lines]. */
data class Cue(val startMs: Long, val text: String, val line: Int)

/** The guided sessions in assets/mind/library.txt. The file explains its own format. */
class MindLibrary(val courses: List<Course>, val sessions: List<Session>) {
    private val byId = sessions.associateBy { it.id }
    fun session(id: String): Session? = byId[id]
    fun topic(topic: String): List<Session> = sessions.filter { it.topic == topic }

    companion object {
        @Volatile private var loaded: MindLibrary? = null

        fun get(context: Context): MindLibrary = loaded ?: synchronized(this) {
            loaded ?: parse(context.assets.open("mind/library.txt").bufferedReader().readText()).also { loaded = it }
        }

        fun parse(text: String): MindLibrary {
            val courses = ArrayList<Course>()
            val sessions = ArrayList<Session>()
            var lines = ArrayList<Line>()
            for (raw in text.lineSequence()) {
                val row = raw.trim()
                when {
                    row.isEmpty() || row.startsWith("#") -> Unit
                    row.startsWith("@course ") -> row.removePrefix("@course ").split("|").map { it.trim() }.let { courses += Course(it[0], it[1], it[2]) }
                    row.startsWith("@ ") -> {
                        val f = row.removePrefix("@ ").split("|").map { it.trim() }
                        lines = ArrayList()
                        val lengths = f[5].split(",")
                        sessions += Session(
                            f[0], f[1], f[2], named(f[3]), f[4], lengths.map { it.removeSuffix("*").toInt() },
                            lengths.first { it.endsWith("*") }.removeSuffix("*").toInt(), Bed.named(f[6]), lines,
                        )
                    }
                    else -> {
                        val optional = row.startsWith("+ ")
                        val rest = if (optional) row.drop(2) else row
                        val quiet = if (rest.startsWith("~")) rest[1].digitToInt() else 1
                        lines += Line(if (rest.startsWith("~")) rest.substringAfter(' ') else rest, quiet, optional)
                    }
                }
            }
            return MindLibrary(courses, sessions)
        }

        private fun named(s: String): Technique = Technique.entries.first { it.name.equals(s.replace(" ", ""), ignoreCase = true) }

        /** The bell before the first word, and after the last. */
        const val LEAD_MS = 6_000L
        const val TAIL_MS = 9_000L

        /** Only for a line without a recording: about 12 characters a second. */
        private fun speechMs(text: String): Long = 500L + text.length * 1000L / 12

        /** In a story the next sentence follows soon, and the sound carries on alone afterwards. */
        private const val STORY_QUIET_MS = 2_200L

        /**
         * Spreads the lines of [s] over [minutes]: more minutes means more quiet between them, never faster speech.
         * [lengths] is how long the guide takes for each line.
         */
        fun plan(s: Session, minutes: Int, lengths: List<Long>?): List<Cue> {
            fun spoken(i: Int) = lengths?.get(i) ?: speechMs(s.lines[i].text)
            val room = minutes * 60_000L - LEAD_MS - TAIL_MS
            val all = s.lines.indices.toList()
            val lines = if (minutes >= 10 || all.sumOf(::spoken) < room / 2) all else all.filter { !s.lines[it].optional }
            val quiet = (room - lines.sumOf(::spoken)).coerceAtLeast(0)
            val unit = (quiet / lines.sumOf { s.lines[it].quiet }.coerceAtLeast(1)).let { if (s.technique == Technique.Story) minOf(it, STORY_QUIET_MS) else it }
            var at = LEAD_MS
            return lines.map { i -> Cue(at, s.lines[i].text, i).also { at += spoken(i) + unit * s.lines[i].quiet } }
        }
    }
}

/** What has been listened to and what is marked as a favourite. Plain id lists in preferences. */
class MindShelf(context: Context) {
    private val prefs = NoopPrefs.of(context)
    private fun read(key: String) = prefs.getString(key, "").orEmpty().split(",").filter { it.isNotEmpty() }
    private fun write(key: String, ids: List<String>) = prefs.edit().putString(key, ids.joinToString(",")).apply()

    val favourites: List<String> get() = read("mind.favourites")
    val done: List<String> get() = read("mind.done")
    val recent: List<String> get() = read("mind.recent")

    fun toggleFavourite(id: String) = write("mind.favourites", if (id in favourites) favourites - id else listOf(id) + favourites)
    fun played(id: String) = write("mind.recent", (listOf(id) + (recent - id)).take(6))
    fun finished(id: String) = write("mind.done", (done - id) + id)

    companion object {
        /** The next part of a course: the first one not finished yet, or its first part once all are done. */
        fun next(parts: List<Session>, done: Collection<String>): Session = parts.firstOrNull { it.id !in done } ?: parts.first()
    }
}

/** The one session to offer now. */
object MindToday {
    private val MORNING = listOf("morning", "gratitude", "walk")
    private val DAY = listOf("reset", "scan", "river", "metta", "tension", "forgive", "bowls", "sit")
    private val EVENING = listOf("wind-down", "sleep-breath")

    /** The basics come first, one new part a day. After that the pick follows the hour and changes daily. */
    fun pick(library: MindLibrary, done: Collection<String>, day: LocalDate, hour: Int): Session {
        if (hour >= 21 || hour < 4) return of(library, EVENING, day)
        val basics = library.topic("basics")
        if (basics.any { it.id !in done }) return MindShelf.next(basics, done)
        return of(library, if (hour < 11) MORNING else DAY, day)
    }

    private fun of(library: MindLibrary, ids: List<String>, day: LocalDate) = library.session(ids[Math.floorMod(day.toEpochDay(), ids.size.toLong()).toInt()])!!
}
