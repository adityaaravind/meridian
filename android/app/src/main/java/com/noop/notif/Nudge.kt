package com.noop.notif

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.noop.NoopApplication
import com.noop.R
import com.noop.analytics.HydrationGoal
import com.noop.analytics.HydrationStore
import com.noop.mind.Practice
import com.noop.mind.PracticeStore
import com.noop.ui.JOURNAL_DEVICE_ID
import com.noop.ui.NoopPrefs
import com.noop.ui.ProfileStore
import com.noop.ui.UnitPrefs
import com.noop.ui.logicalDayKeyNow
import com.noop.ui.resolveTodayRow
import com.noop.ui.stepGoal
import com.noop.ui.uiString
import com.noop.ui.waterDay
import com.noop.ui.storyNote
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What is known in the afternoon. [walk] and [water] are how much of the day's aim is done, null when it cannot be said. */
internal class Afternoon(val awayDays: Int, val walk: Double?, val water: Double?, val calm: Boolean, val written: Boolean)

/**
 * One note a day at most, about something today's plan still has open. Nothing open means no note, and on a Sunday
 * it is the story of the week instead. On weekends it comes at midday: in a trial with 1,255 people that was when a
 * notification brought the most of them back (Bidargaddi et al. 2018, doi 10.2196/10123).
 */
object Nudge {
    private const val ON = "say.nudge"
    private const val LAST = "say.lastNudge"
    private const val OPENED = "say.openedMs"
    private const val NOTE = 4221
    private const val REQUEST = 7420
    private val WORKDAY = LocalTime.of(17, 30)
    private val WEEKEND = LocalTime.of(12, 30)

    /** After this long without opening the app the note is about coming back, on these days only, then it stops for good. */
    private val AWAY_DAYS = setOf(2, 5, 14)

    /** Steps read longer ago than this say too little about today to talk about. */
    private const val FRESH_SEC = 2 * 3600L

    fun on(context: Context): Boolean = NoopPrefs.of(context).getBoolean(ON, true)

    fun setOn(context: Context, on: Boolean) {
        NoopPrefs.of(context).edit().putBoolean(ON, on).apply()
        schedule(context)
    }

    fun opened(context: Context) = NoopPrefs.of(context).edit().putLong(OPENED, System.currentTimeMillis()).apply()

    /** What to say, if anything. [last] is what was said the time before, so the same thing never comes twice in a row. */
    internal fun choose(a: Afternoon, last: Moment?, today: LocalDate): Moment? {
        if (a.awayDays >= AWAY_DAYS.min()) return Moment.Away.takeIf { a.awayDays in AWAY_DAYS }
        val open = buildList {
            if (a.walk != null && a.walk < 0.5) add(Moment.Walk)
            if (a.water != null && a.water < 0.5) add(Moment.Water)
            if (!a.calm) add(Moment.Calm)
            if (!a.written) add(Moment.Journal)
        } - setOfNotNull(last)
        return if (open.isEmpty()) null else open[Math.floorMod(today.toEpochDay(), open.size.toLong()).toInt()]
    }

    private fun weekend(day: LocalDate) = day.dayOfWeek >= DayOfWeek.SATURDAY

    internal fun next(now: LocalDateTime): LocalDateTime =
        listOf(now.toLocalDate(), now.toLocalDate().plusDays(1)).map { it.atTime(if (weekend(it)) WEEKEND else WORKDAY) }.first { it > now }

    /** Runs at every app start, which includes after a boot. An alarm that is still waiting is left alone. */
    fun ensureScheduled(context: Context) {
        if (on(context) && intent(context, PendingIntent.FLAG_NO_CREATE) == null) schedule(context)
    }

    private fun intent(context: Context, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, REQUEST, Intent(context, NudgeReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or flag)

    private fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val fire = intent(context, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        alarms.cancel(fire)
        if (!on(context)) return fire.cancel()
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(LocalDateTime.now()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), fire)
    }

    internal suspend fun fire(context: Context) {
        schedule(context)
        val prefs = NoopPrefs.of(context)
        if (!on(context) || !prefs.getBoolean(NoopPrefs.KEY_ONBOARDED, false)) return
        val app = context.applicationContext as NoopApplication
        val repo = app.repository
        val now = System.currentTimeMillis()
        val day = PracticeStore.today()
        val days = repo.daysMerged(app.activeDeviceId)
        val row = resolveTodayRow(days, logicalDayKeyNow(), LocalDate.now().toString())
        val steps = row?.steps?.takeIf { now / 1000 - (app.ble.state.value.lastSyncAt ?: 0L) < FRESH_SEC }
        val goal = stepGoal(days.filter { it.day < day }.mapNotNull { it.steps })
        val drunk = HydrationStore.total(repo)
        val waterGoal = HydrationGoal.dailyGoalMl(ProfileStore.from(context).sex, row?.strain)
        // Water is only worth a word to someone who writes it down.
        val logsWater = HydrationStore.history(repo).any { it.second > 0 }
        val a = Afternoon(
            awayDays = ((now - prefs.getLong(OPENED, now)) / 86_400_000L).toInt(),
            walk = steps?.let { it / goal.toDouble() },
            water = if (logsWater) drunk / waterGoal else null,
            calm = Practice.entries.any { (PracticeStore.minutesByDay(repo, it)[day] ?: 0.0) > 0 },
            // At midday there is no day to write down yet.
            written = weekend(LocalDate.now()) || repo.journal(JOURNAL_DEVICE_ID, day, day).isNotEmpty(),
        )
        if (LocalDate.now().dayOfWeek == DayOfWeek.SUNDAY && a.awayDays < AWAY_DAYS.min()) {
            val story = storyNote(context, repo, app.activeDeviceId)
            if (story != null) {
                Say.post(context, NOTE, Wit.title(context, Moment.Week), story.second, heard = true, story = story.first)
                return
            }
        }
        val m = choose(a, Moment.entries.firstOrNull { it.key == prefs.getString(LAST, null) }, LocalDate.now()) ?: return
        val fact = when (m) {
            Moment.Walk -> uiString(R.string.say_walk_fact, "%,d".format(steps), "%,d".format(goal))
            Moment.Water -> UnitPrefs.system(context).let { uiString(R.string.say_water_fact, waterDay(drunk, it), waterDay(waterGoal.toDouble(), it)) }
            Moment.Calm -> uiString(R.string.say_calm_fact)
            Moment.Journal -> uiString(R.string.say_journal_fact)
            else -> uiString(R.string.say_away_fact)
        }
        if (Say.post(context, NOTE, Wit.title(context, m), fact, heard = true)) prefs.edit().putString(LAST, m.key).apply()
    }

    /** The button in the settings: a note as it will look, about a thing that is true at any time. */
    fun sample(context: Context): Boolean {
        val m = if (LocalDate.now().toEpochDay() % 2 == 0L) Moment.Calm else Moment.Journal
        return Say.post(context, NOTE, Wit.title(context, m), uiString(if (m == Moment.Calm) R.string.say_calm_fact else R.string.say_journal_fact), heard = true)
    }
}

class NudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { Nudge.fire(context) } finally { done.finish() } }
    }
}
