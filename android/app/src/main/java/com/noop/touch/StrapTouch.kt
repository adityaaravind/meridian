package com.noop.touch

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.noop.NoopApplication
import com.noop.R
import com.noop.alarm.SmartAlarmScheduler
import com.noop.analytics.HydrationGoal
import com.noop.analytics.HydrationStore
import com.noop.analytics.SleepMark
import com.noop.mind.MindPlayer
import com.noop.ui.ClockPrefs
import com.noop.ui.NoopPrefs
import com.noop.ui.ProfileStore
import com.noop.ui.appLaunchIntent
import com.noop.ui.logicalDayKeyNow
import com.noop.ui.resolveTodayRow
import com.noop.ui.uiString
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * How a buzz feels. The strap's motor has one strength, so a pattern is made of when it starts and how many
 * loops it runs: pairs of milliseconds and loops. Closer than 600 ms, two buzzes blend into one on the wrist.
 */
enum class BuzzPattern(@StringRes val nameRes: Int, val steps: List<Pair<Int, Int>>) {
    One(R.string.buzz_one, listOf(0 to 1)),
    Two(R.string.buzz_two, listOf(0 to 1, 650 to 1)),
    Three(R.string.buzz_three, listOf(0 to 1, 650 to 1, 1300 to 1)),
    Long(R.string.buzz_long, listOf(0 to 4)),
    Heartbeat(R.string.buzz_heartbeat, listOf(0 to 1, 600 to 1, 1900 to 1, 2500 to 1)),
    Rising(R.string.buzz_rising, listOf(0 to 1, 900 to 2, 2200 to 4)),
}

/** The moments with a pattern of their own. */
enum class BuzzEvent(@StringRes val nameRes: Int, val usual: BuzzPattern) {
    Timer(R.string.touch_timer, BuzzPattern.Rising),
    TopZone(R.string.buzz_on_zone, BuzzPattern.Three),
    Sitting(R.string.buzz_on_sitting, BuzzPattern.Heartbeat),
    Hour(R.string.touch_hour, BuzzPattern.Two),
    Water(R.string.touch_water, BuzzPattern.Long),
    Reply(R.string.buzz_on_reply, BuzzPattern.One),
}

/** What a double tap on the strap does. Stored by name. */
enum class DoubleTapAction(@StringRes val nameRes: Int, @StringRes val aboutRes: Int) {
    NONE(R.string.tap_none, R.string.tap_none_about),
    MEDIA(R.string.tap_media, R.string.tap_media_about),
    REST_TIMER(R.string.tap_timer, R.string.tap_timer_about),
    WORKOUT(R.string.tap_workout, R.string.tap_workout_about),
    HAPTIC_CLOCK(R.string.tap_clock, R.string.tap_clock_about),
    SLEEP_MARK(R.string.tap_sleep, R.string.tap_sleep_about),
    MARK_MOMENT(R.string.tap_moment, R.string.tap_moment_about),
    BUZZ_BACK(R.string.tap_buzz, R.string.tap_buzz_about);

    companion object {
        /** An unknown or empty name means nothing was chosen. */
        fun fromRaw(raw: String?): DoubleTapAction = entries.firstOrNull { it.name == raw } ?: NONE
    }
}

/**
 * Everything the strap does by touch: what a double tap starts, how each buzz feels, the wrist timer and the
 * buzz on the hour. One per process, so it also works while no screen of the app is open.
 */
object StrapTouch {
    private const val KEY_TAP = "noop.doubleTapAction"
    private const val KEY_TIMER_MIN = "touch.timerMinutes"
    private const val KEY_TIMER_END = "touch.timerEnd"
    private const val KEY_HOUR_EVERY = "touch.hourEvery"
    private const val KEY_HOUR_FROM = "touch.hourFrom"
    private const val KEY_HOUR_TO = "touch.hourTo"
    private const val CHANNEL = "noop_timer"
    private const val NOTE = 4400
    private const val TIMER = "timer"
    private const val HOUR = "hour"
    private const val WATER = "water"
    private const val CUP = "cup"
    private const val WATER_CHANNEL = "noop_water"
    private const val WATER_NOTE = 4401

    private lateinit var app: NoopApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs get() = NoopPrefs.of(app)

    private val _action = MutableStateFlow(DoubleTapAction.NONE)
    val action: StateFlow<DoubleTapAction> = _action
    private val _timerEnd = MutableStateFlow<Long?>(null)

    /** When the wrist timer ends, in milliseconds, or null when none runs. */
    val timerEnd: StateFlow<Long?> = _timerEnd

    /** Starts a workout or ends the one that runs. Set while the app is open, which a workout needs. */
    var workout: (() -> Unit)? = null

    /** Runs at every app start, which includes after a boot. */
    fun start(app: NoopApplication) {
        this.app = app
        _action.value = DoubleTapAction.fromRaw(prefs.getString(KEY_TAP, null))
        _timerEnd.value = prefs.getLong(KEY_TIMER_END, 0).takeIf { it > System.currentTimeMillis() }
        _timerEnd.value?.let { alarm(TIMER, it) }
        if (hourEvery != 0) armHour()
        if (water.every != 0) armWater()
    }

    /** [taps] counts the strap's double taps, so two in a row are two. */
    fun listen(taps: Flow<Int>) {
        scope.launch { taps.distinctUntilChanged().drop(1).collect { run(_action.value) } }
    }

    fun choose(action: DoubleTapAction) {
        _action.value = action
        prefs.edit().putString(KEY_TAP, action.name).apply()
    }

    fun pattern(e: BuzzEvent): BuzzPattern = prefs.getString("touch.pattern.${e.name}", null).let { raw -> BuzzPattern.entries.firstOrNull { it.name == raw } } ?: e.usual
    fun setPattern(e: BuzzEvent, p: BuzzPattern) = prefs.edit().putString("touch.pattern.${e.name}", p.name).apply()

    fun play(e: BuzzEvent) = app.ble.play(pattern(e).steps)

    /** Plays [p] so the user can feel it: on the strap, or on the phone when no strap is connected. */
    fun feel(p: BuzzPattern) {
        if (app.ble.state.value.bonded) return app.ble.play(p.steps)
        val wave = ArrayList<Long>()
        var at = 0L
        for ((start, loops) in p.steps) {
            wave += start - at
            wave += loops * 200L
            at = start + loops * 200L
        }
        app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(wave.toLongArray(), -1))
    }

    /** Does what a double tap does. */
    fun run(action: DoubleTapAction) {
        if (action != DoubleTapAction.NONE) app.ble.externalLog("Double-tap -> ${action.name}")
        when (action) {
            DoubleTapAction.NONE -> {}
            DoubleTapAction.BUZZ_BACK -> play(BuzzEvent.Reply)
            DoubleTapAction.HAPTIC_CLOCK -> app.ble.buzzTimeNow(is24h = ClockPrefs.uses24Hour(app))
            DoubleTapAction.MEDIA -> {
                // Our own session first; without one, whatever app plays on the phone.
                if (MindPlayer.now.value?.finished == false) MindPlayer.toggle()
                else app.getSystemService(AudioManager::class.java)?.let { audio ->
                    for (way in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(way, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                }
                play(BuzzEvent.Reply)
            }
            DoubleTapAction.REST_TIMER -> {
                if (_timerEnd.value == null) startTimer() else stopTimer()
                play(BuzzEvent.Reply)
            }
            // The workout buzzes by itself when it starts and when it is saved.
            DoubleTapAction.WORKOUT -> workout?.invoke()
            DoubleTapAction.MARK_MOMENT -> {
                app.ble.externalLog("Moment marked @ ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())}")
                play(BuzzEvent.Reply)
            }
            DoubleTapAction.SLEEP_MARK -> {
                val mark = SleepMark.nowDefault()
                app.ble.externalLog(mark.logLine())
                play(BuzzEvent.Reply)
                // The same series the mark on the Night page writes to.
                scope.launch(Dispatchers.IO) { runCatching { app.repository.upsertMetricSeries(listOf(mark.metricPoint("my-whoop"))) } }
            }
        }
    }

    // MARK: - Wrist timer

    var timerMinutes: Int
        get() = prefs.getInt(KEY_TIMER_MIN, 2)
        set(v) = prefs.edit().putInt(KEY_TIMER_MIN, v).apply()

    fun startTimer() = setEnd(System.currentTimeMillis() + timerMinutes * 60_000L)
    fun stopTimer() = setEnd(null)

    private fun setEnd(at: Long?) {
        _timerEnd.value = at
        prefs.edit().putLong(KEY_TIMER_END, at ?: 0).apply()
        alarm(TIMER, at)
    }

    // MARK: - A buzz on the hour

    /** Minutes between buzzes, 60 or 30, or 0 when off. */
    val hourEvery: Int get() = prefs.getInt(KEY_HOUR_EVERY, 0)
    val hourFrom: Int get() = prefs.getInt(KEY_HOUR_FROM, 9 * 60)
    val hourTo: Int get() = prefs.getInt(KEY_HOUR_TO, 21 * 60)

    fun setHour(every: Int = hourEvery, from: Int = hourFrom, to: Int = hourTo) {
        prefs.edit().putInt(KEY_HOUR_EVERY, every).putInt(KEY_HOUR_FROM, from).putInt(KEY_HOUR_TO, to).apply()
        armHour()
    }

    private fun armHour() = alarm(HOUR, if (hourEvery == 0) null else nextChime(Instant.now(), ZoneId.systemDefault(), hourEvery, hourFrom, hourTo).toEpochMilli())

    // MARK: - Water

    /** Minutes between reminders, or 0 when off, and the minutes of the day they run from and to. */
    data class Water(val every: Int, val from: Int, val to: Int)

    val water: Water get() = Water(prefs.getInt("touch.waterEvery", 0), prefs.getInt("touch.waterFrom", 9 * 60), prefs.getInt("touch.waterTo", 21 * 60))

    fun setWater(w: Water) {
        prefs.edit().putInt("touch.waterEvery", w.every).putInt("touch.waterFrom", w.from).putInt("touch.waterTo", w.to).apply()
        // A reminder needs the total it counts towards.
        if (w.every != 0) NoopPrefs.setHydrationTracking(app, true)
        armWater()
    }

    private fun armWater() = water.let { w -> alarm(WATER, if (w.every == 0) null else nextChime(Instant.now(), ZoneId.systemDefault(), w.every, w.from, w.to).toEpochMilli()) }

    /** Quiet once the day's goal is reached. */
    private suspend fun remindWater() {
        val total = HydrationStore.total(app.repository)
        // The same day the Hydration page takes its effort from, so both name one goal.
        val effort = resolveTodayRow(app.repository.daysMerged(app.activeDeviceId), logicalDayKeyNow(), LocalDate.now().toString())?.strain
        val goal = HydrationGoal.dailyGoalMl(ProfileStore.from(app).sex, effort)
        if (total >= goal) return
        val strap = app.ble.state.value
        if (strap.bonded && strap.worn) play(BuzzEvent.Water)
        val notes = app.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(WATER_CHANNEL, uiString(R.string.touch_water), NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(app, 0, appLaunchIntent(app), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cup = PendingIntent.getBroadcast(app, 7503, Intent(app, StrapTouchReceiver::class.java).setAction(CUP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            notes.notify(
                WATER_NOTE,
                NotificationCompat.Builder(app, WATER_CHANNEL).setSmallIcon(R.drawable.ic_stat_heart).setContentTitle(uiString(R.string.water_note))
                    .setContentText(uiString(R.string.water_note_so_far, total / 1000, goal / 1000.0)).setContentIntent(open)
                    .addAction(0, uiString(R.string.water_note_cup, HydrationGoal.CUP_ML), cup)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER).setAutoCancel(true).setTimeoutAfter(water.every * 60_000L).build(),
            )
        }
    }

    // MARK: - The phone's clock, which runs on while the app sleeps

    private fun alarm(what: String, at: Long?) {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val fire = PendingIntent.getBroadcast(
            app, when (what) { TIMER -> 7500; HOUR -> 7501; else -> 7502 }, Intent(app, StrapTouchReceiver::class.java).setAction(what),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.cancel(fire)
        if (at == null) return
        if (SmartAlarmScheduler.canScheduleExact(app)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
    }

    internal fun fired(what: String?) {
        val strap = app.ble.state.value
        when (what) {
            TIMER -> {
                setEnd(null)
                if (strap.bonded) play(BuzzEvent.Timer) else tellOnPhone()
            }
            HOUR -> {
                armHour()
                if (strap.bonded && strap.worn) play(BuzzEvent.Hour)
            }
            WATER -> {
                armWater()
                scope.launch(Dispatchers.IO) { runCatching { remindWater() } }
            }
            CUP -> {
                app.getSystemService(NotificationManager::class.java).cancel(WATER_NOTE)
                scope.launch(Dispatchers.IO) { runCatching { HydrationStore.log(app.repository, HydrationGoal.CUP_ML) } }
            }
        }
    }

    /** The timer ended with no strap to buzz. */
    private fun tellOnPhone() {
        val notes = app.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(CHANNEL, uiString(R.string.touch_timer), NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(app, 0, appLaunchIntent(app), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            notes.notify(
                NOTE,
                NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_heart).setContentTitle(uiString(R.string.touch_timer_done))
                    .setContentIntent(open).setCategory(NotificationCompat.CATEGORY_ALARM).setAutoCancel(true).setTimeoutAfter(120_000).build(),
            )
        }
    }
}

/** The next full or half hour after [now] between the minutes [from] and [to] of a day, both included. A span may pass midnight. */
internal fun nextChime(now: Instant, zone: ZoneId, every: Int, from: Int, to: Int): Instant {
    var at = now.atZone(zone).truncatedTo(ChronoUnit.HOURS)
    repeat(2 * 24 * 60 / every + 2) {
        val minute = at.hour * 60 + at.minute
        val inside = if (from <= to) minute in from..to else minute >= from || minute <= to
        if (inside && at.toInstant() > now) return at.toInstant()
        at = at.plusMinutes(every.toLong())
    }
    // The span holds no full hour, such as 09:10 to 09:50: look again in a day.
    return now.plus(1, ChronoUnit.DAYS)
}

class StrapTouchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Held for as long as the longest pattern plays, so the phone does not fall asleep in the middle.
        val done = goAsync()
        StrapTouch.fired(intent.action)
        CoroutineScope(Dispatchers.Default).launch {
            delay(3_500)
            done.finish()
        }
    }
}
