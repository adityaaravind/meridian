package com.noop.mind

import android.content.Context
import com.noop.analytics.HydrationStore
import com.noop.data.MetricSeriesRow
import com.noop.data.WhoopRepository
import com.noop.ui.NoopPrefs
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow

/** The two daily practices that have a card on Home. */
enum class Practice(val key: String, val defaultGoal: Int) {
    Breathe("breathe_min", 5),
    Meditate("meditate_min", 10),
}

/** Minutes practised per local day, banked in the generic metric series beside water and mood. On this phone only. */
object PracticeStore {
    private const val SOURCE = "noop-practice"

    /** Shorter than this is a false start and does not count. */
    const val MIN_SECONDS = 30
    val GOALS = listOf(3, 5, 10, 15, 20, 30)

    /** Bumped on every write, so Home's cards refresh at once. */
    val mutationSeq = MutableStateFlow(0)

    fun today(): String = HydrationStore.dayKey()

    suspend fun log(repo: WhoopRepository, practice: Practice, seconds: Int, day: String = today()) {
        if (seconds < MIN_SECONDS) return
        val before = repo.metricSeries(SOURCE, practice.key, day, day).firstOrNull()?.value ?: 0.0
        repo.upsertMetricSeries(listOf(MetricSeriesRow(SOURCE, day, practice.key, before + seconds / 60.0)))
        mutationSeq.value += 1
    }

    /** Every day with practice on it, as minutes. */
    suspend fun minutesByDay(repo: WhoopRepository, practice: Practice): Map<String, Double> =
        repo.metricSeries(SOURCE, practice.key, "0000-01-01", "9999-12-31").associate { it.day to it.value }

    /** Days in a row up to today. A day that is not over yet does not break the row. */
    fun streak(minutes: Map<String, Double>, today: LocalDate): Int {
        fun did(d: LocalDate) = (minutes[d.toString()] ?: 0.0) > 0
        var day = if (did(today)) today else today.minusDays(1)
        var n = 0
        while (did(day)) { n++; day = day.minusDays(1) }
        return n
    }

    fun goal(context: Context, practice: Practice): Int = NoopPrefs.of(context).getInt("mind.goal.${practice.key}", practice.defaultGoal)
    fun setGoal(context: Context, practice: Practice, minutes: Int) {
        NoopPrefs.of(context).edit().putInt("mind.goal.${practice.key}", minutes).apply()
        mutationSeq.value += 1
    }
}
