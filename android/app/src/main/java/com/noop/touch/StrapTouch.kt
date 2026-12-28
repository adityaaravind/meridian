package com.noop.touch

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import com.noop.NoopApplication
import com.noop.R
import com.noop.alarm.SmartAlarmReceiver
import com.noop.alarm.SmartAlarmScheduler
import com.noop.analytics.HydrationGoal
import com.noop.analytics.HydrationStore
import com.noop.analytics.SleepMark
import com.noop.ble.LiveState
import com.noop.ble.WhoopModel
import com.noop.mind.MindPlayer
import com.noop.notif.CallAlertController
import com.noop.ui.ClockPrefs
import com.noop.ui.NoopPrefs
import com.noop.ui.ProfileStore
import com.noop.ui.UnitPrefs
import com.noop.ui.appLaunchIntent
import com.noop.ui.earliestStrapAlarmEpochSec
import com.noop.ui.logicalDayKeyNow
import com.noop.ui.phoneAlarmBuzzEpochSec
import com.noop.ui.resolveTodayRow
import com.noop.ui.strapAlarmEpochSec
import com.noop.ui.uiString
import com.noop.ui.waterDay
import com.noop.ui.waterDrink
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * How a buzz feels. The strap's motor has one strength, so a pattern is made of when it starts and how many
 * loops it runs: pairs of milliseconds and loops. No buzz may start while the one before it runs ([TouchTalk.busyMs]).
 */
enum class BuzzPattern(@StringRes val nameRes: Int, val steps: List<Pair<Int, Int>>) {
    One(R.string.buzz_one, listOf(0 to 1)),
    Two(R.string.buzz_two, listOf(0 to 1, 1200 to 1)),
    Three(R.string.buzz_three, listOf(0 to 1, 1200 to 1, 2400 to 1)),
    Long(R.string.buzz_long, listOf(0 to 4)),
    Heartbeat(R.string.buzz_heartbeat, listOf(0 to 1, 1200 to 1, 3400 to 1, 4600 to 1)),
    Rising(R.string.buzz_rising, listOf(0 to 1, 1200 to 2, 2900 to 4)),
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

/** What double taps on the strap do. Stored by name. The first ones are questions, answered as [TouchTalk] says a number. */
enum class DoubleTapAction(@StringRes val nameRes: Int, @StringRes val aboutRes: Int, val asks: Boolean = false) {
    NONE(R.string.tap_none, R.string.tap_none_about),
    HAPTIC_CLOCK(R.string.tap_clock, R.string.tap_clock_about, asks = true),
    ASK_SLEEP(R.string.tap_ask_sleep, R.string.tap_ask_sleep_about, asks = true),
    ASK_CHARGE(R.string.tap_ask_charge, R.string.tap_ask_ten, asks = true),
    ASK_EFFORT(R.string.tap_ask_effort, R.string.tap_ask_ten, asks = true),
    ASK_STEPS(R.string.tap_ask_steps, R.string.tap_ask_steps_about, asks = true),
    ASK_HEART(R.string.tap_ask_heart, R.string.tap_ask_heart_about, asks = true),
    DRINK(R.string.tap_drink, R.string.tap_drink_about),
    BREATHE(R.string.tap_breathe, R.string.tap_breathe_about),
    REST_TIMER(R.string.tap_timer, R.string.tap_timer_about),
    WORKOUT(R.string.tap_workout, R.string.tap_workout_about),
    MEDIA(R.string.tap_media, R.string.tap_media_about),
    SLEEP_MARK(R.string.tap_sleep, R.string.tap_sleep_about),
    MARK_MOMENT(R.string.tap_moment, R.string.tap_moment_about),
    BUZZ_BACK(R.string.tap_buzz, R.string.tap_buzz_about);

    companion object {
        /** An unknown or empty name means nothing was chosen. */
        fun fromRaw(raw: String?): DoubleTapAction = entries.firstOrNull { it.name == raw } ?: NONE

        /** The ones on offer. The last two only help to look into the strap itself; a choice made earlier still works. */
        val offered = entries - MARK_MOMENT - BUZZ_BACK

        /** One to four double taps, until the user chooses. */
        val usual = listOf(HAPTIC_CLOCK, ASK_SLEEP, ASK_CHARGE, DRINK)
    }
}

/**
 * Everything the strap does by touch: what a double tap starts, how each buzz feels, the wrist timer and the
 * buzz on the hour. One per process, so it also works while no screen of the app is open.
 */
object StrapTouch {
    private const val KEY_TAP = "noop.doubleTapAction"
    private const val SLOTS = 4
    private const val KEY_BUZZES = "touch.buzzes"

    /** How long after a double tap another one still belongs to it. */
    private const val TAP_WINDOW_MS = 1_800L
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
    private const val WAKE = "wake"
    private const val WAKE_FIRST = "wakeFirst"

    private const val STRAP_NEXT = "strapNext"

    /** A wake alarm buzzes this often, this many times: one minute. */
    internal const val WAKE_EVERY_MS = 6_000L
    private const val WAKE_TIMES = 10

    /** For so many turns it waits for a strap that is away: five minutes. After [WAKE_PATIENCE] of them the phone rings. */
    private const val WAKE_TURNS = 50
    private const val WAKE_PATIENCE = 5

    /** Longer than any pattern for the hour. */
    private const val AFTER_HOUR_MS = 6_000L
    private const val WATER_CHANNEL = "noop_water"
    private const val WATER_NOTE = 4401

    private lateinit var app: NoopApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs get() = NoopPrefs.of(app)

    private val _slots = MutableStateFlow(DoubleTapAction.usual)

    /** What one, two, three and four double taps in a row do. */
    val slots: StateFlow<List<DoubleTapAction>> = _slots
    private val _heard = MutableStateFlow<Heard?>(null)
    val heard: StateFlow<Heard?> = _heard
    private var counting: Job? = null
    private var count = 0

    private var saying: Job? = null
    private val guard = TapGuard()
    private val _silent = MutableStateFlow(false)

    /** Double taps get no answer for now: too many came in a row, or the user stopped the buzzing. */
    val silent: StateFlow<Boolean> = _silent
    private val _buzzes = MutableStateFlow(true)

    /** The one switch for every buzz of the strap but a wake alarm. */
    val buzzes: StateFlow<Boolean> = _buzzes
    private val _timerEnd = MutableStateFlow<Long?>(null)

    /** When the wrist timer ends, in milliseconds, or null when none runs. */
    val timerEnd: StateFlow<Long?> = _timerEnd

    /** Starts a workout or ends the one that runs. Set while the app is open, which a workout needs. */
    var workout: (() -> Unit)? = null

    /** While a strength session runs, every double tap belongs to it: one ends a set. */
    var set: (() -> Unit)? = null

    /** Runs at every app start, which includes after a boot. */
    fun start(app: NoopApplication) {
        this.app = app
        _slots.value = DoubleTapAction.usual.mapIndexed { i, usual -> prefs.getString(slotKey(i), null)?.let(DoubleTapAction::fromRaw) ?: usual }
        _buzzes.value = prefs.getBoolean(KEY_BUZZES, true)
        _timerEnd.value = prefs.getLong(KEY_TIMER_END, 0).takeIf { it > System.currentTimeMillis() }
        arm()
    }

    fun setBuzzes(on: Boolean) {
        _buzzes.value = on
        prefs.edit().putBoolean(KEY_BUZZES, on).apply()
        if (on) listenAgain() else hush()
    }

    /** Sets every alarm again: at a start, and when the phone's clock or time zone changed. */
    fun arm() {
        _timerEnd.value?.let { alarm(TIMER, it) }
        if (hourEvery != 0) armHour()
        if (water.every != 0) armWater()
        armWake()
    }

    private fun lock(name: String) = app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meridian:$name").apply { setReferenceCounted(false) }
    private val shortLock by lazy { lock("touch") }
    private val wakeLock by lazy { lock("wake") }

    /** Keeps the phone from falling asleep in the middle of a pattern. */
    private fun stayAwake(ms: Long) = shortLock.acquire(ms)

    /** The first slot keeps the name it had while there was only one. */
    private fun slotKey(i: Int) = if (i == 0) KEY_TAP else "touch.tap${i + 1}"

    /** [LiveState.taps] counts the strap's double taps, so two that arrive together are still two. */
    fun listen(state: Flow<LiveState>) {
        scope.launch {
            var seen: LiveState? = null
            state.collect { s ->
                val before = seen ?: s
                seen = s
                if (s.worn != before.worn) movedAt = SystemClock.uptimeMillis()
                repeat((s.taps - before.taps).coerceIn(0, SLOTS)) { tapped() }
            }
        }
    }

    /** When the strap was last put on or taken off, on the clock of [SystemClock.uptimeMillis]. */
    private var movedAt = 0L

    private fun meant() = TouchTalk.meant(SystemClock.uptimeMillis(), app.ble.quietAt, movedAt, app.ble.state.value.worn)

    /** Waits for another double tap only while one more would mean something. */
    private fun tapped() {
        if (waking?.isActive == true) return stopWaking()
        if (!meant()) return app.ble.externalLog("Double-tap ignored: the strap was buzzing, or was put on or taken off")
        set?.let { return it() }
        if (checkSilent()) {
            guard.hush(SystemClock.elapsedRealtime())
            return app.ble.externalLog("Double-tap ignored: silent until ten calm minutes have passed")
        }
        stayAwake(TAP_WINDOW_MS + 5_000)
        count = (count + 1).coerceAtMost(SLOTS)
        _heard.value = Heard(count)
        counting?.cancel()
        val last = _slots.value.drop(count).all { it == DoubleTapAction.NONE }
        counting = scope.launch {
            if (!last) delay(TAP_WINDOW_MS)
            val n = count
            count = 0
            // Taking the strap off taps it first and says so a moment later.
            if (!last && !app.ble.state.value.worn) return@launch
            val action = _slots.value[n - 1]
            if (action == DoubleTapAction.NONE) return@launch run(action, n)
            val onlyBuzzes = action == DoubleTapAction.BREATHE || (action.asks && action != DoubleTapAction.DRINK)
            if (onlyBuzzes && !_buzzes.value) return@launch app.ble.externalLog("Double-tap ignored: buzzing is off")
            if (!guard.answers(SystemClock.elapsedRealtime())) {
                checkSilent()
                return@launch app.ble.externalLog("Double-tap ignored: too many in a row, silent until ten calm minutes have passed")
            }
            run(action, n)
        }
    }

    fun choose(slot: Int, action: DoubleTapAction) {
        _slots.value = _slots.value.toMutableList().also { it[slot] = action }
        prefs.edit().putString(slotKey(slot), action.name).apply()
    }

    fun pattern(e: BuzzEvent): BuzzPattern = prefs.getString("touch.pattern.${e.name}", null).let { raw -> BuzzPattern.entries.firstOrNull { it.name == raw } } ?: e.usual
    fun setPattern(e: BuzzEvent, p: BuzzPattern) = prefs.edit().putString("touch.pattern.${e.name}", p.name).apply()

    fun play(e: BuzzEvent) = app.ble.play(pattern(e).steps)

    /** Plays [p] so the user can feel it: on the strap, or on the phone when no strap is connected. */
    fun feel(p: BuzzPattern) = feel(p.steps)

    fun feel(steps: List<Pair<Int, Int>>) {
        stayAwake((steps.lastOrNull()?.first ?: 0) + 5_000L)
        if (app.ble.state.value.bonded && _buzzes.value) return app.ble.play(steps)
        val wave = ArrayList<Long>()
        var at = 0L
        for ((start, loops) in steps) {
            wave += start - at
            wave += loops * 200L
            at = start + loops * 200L
        }
        app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(wave.toLongArray(), -1))
    }

    /** Ends whatever the strap is saying and what it was about to answer. A shaking wrist must not start it again, so double taps rest too. */
    fun hush() {
        guard.hush(SystemClock.elapsedRealtime())
        checkSilent()
        counting?.cancel()
        saying?.cancel()
        _heard.value = null
        waking?.cancel()
        count = 0
        app.ble.play(emptyList())
        app.ble.stopHaptics()
        CallAlertController.stopAll()
        app.getSystemService(Vibrator::class.java)?.cancel()
    }

    fun listenAgain() {
        guard.listenAgain()
        checkSilent()
    }

    /** Brings [silent] up to date, which ends by itself after a while. */
    fun checkSilent(): Boolean = guard.silent(SystemClock.elapsedRealtime()).also { _silent.value = it }

    /** Does what [taps] double taps do. */
    fun run(action: DoubleTapAction, taps: Int = 1) {
        _heard.value = Heard(taps, action)
        if (action != DoubleTapAction.NONE) app.ble.externalLog("Double-tap -> ${action.name}")
        when (action) {
            DoubleTapAction.NONE -> {}
            DoubleTapAction.BUZZ_BACK -> play(BuzzEvent.Reply)
            DoubleTapAction.HAPTIC_CLOCK, DoubleTapAction.ASK_SLEEP, DoubleTapAction.ASK_CHARGE, DoubleTapAction.ASK_EFFORT, DoubleTapAction.ASK_STEPS,
            DoubleTapAction.ASK_HEART, DoubleTapAction.DRINK -> saying = scope.launch {
                val (groups, text) = withContext(Dispatchers.IO) { runCatching { answer(action) }.getOrNull() } ?: (listOf(0) to uiString(R.string.touch_no_answer))
                _heard.value = Heard(taps, action, groups, text)
                feel(TouchTalk.steps(groups))
            }
            DoubleTapAction.BREATHE -> feel(TouchTalk.breathe)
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

    /** The answer to a question as numbers, and the same in words. Null when there is nothing to tell yet. */
    private suspend fun answer(action: DoubleTapAction): Pair<List<Int>, String>? {
        fun hours(minutes: Int) = uiString(R.string.touch_hours, minutes / 60, "%02d".format(minutes % 60))
        fun tens(score: Double) = (score / 10).roundToInt().let { listOf(it) to uiString(R.string.touch_of_ten, it) }
        val now = LocalTime.now()
        if (action == DoubleTapAction.HAPTIC_CLOCK) return TouchTalk.clock(now.hour * 60 + now.minute) to ClockPrefs.timeLabel(app, now.hour * 60 + now.minute)
        if (action == DoubleTapAction.ASK_HEART) return app.ble.state.value.let { it.heartRate.takeIf { _ -> it.connected && it.worn } }?.let { bpm -> listOf((bpm / 10.0).roundToInt()) to uiString(R.string.touch_bpm, bpm) }
        if (action == DoubleTapAction.DRINK) {
            NoopPrefs.setHydrationTracking(app, true)
            HydrationStore.log(app.repository, HydrationGoal.CUP_ML)
            return (HydrationStore.total(app.repository) / HydrationGoal.CUP_ML).roundToInt().let { listOf(it) to uiString(R.string.touch_glasses, it) }
        }
        val day = resolveTodayRow(app.repository.daysMerged(app.activeDeviceId), logicalDayKeyNow(), LocalDate.now().toString()) ?: return null
        return when (action) {
            DoubleTapAction.ASK_SLEEP -> day.totalSleepMin?.roundToInt()?.let { TouchTalk.hours(it) to hours(it) }
            DoubleTapAction.ASK_CHARGE -> day.recovery?.let(::tens)
            DoubleTapAction.ASK_EFFORT -> day.strain?.let(::tens)
            DoubleTapAction.ASK_STEPS -> day.steps?.let { listOf((it / 1000.0).roundToInt()) to uiString(R.string.touch_steps, it) }
            else -> null
        }
    }

    // MARK: - Wrist timer

    var timerMinutes: Int
        get() = prefs.getInt(KEY_TIMER_MIN, 2)
        set(v) = prefs.edit().putInt(KEY_TIMER_MIN, v).apply()

    fun startTimer() = setEnd(System.currentTimeMillis() + timerMinutes * 60_000L)
    fun stopTimer() = setEnd(null)

    /** The pause between two sets, on the same timer. */
    fun rest(seconds: Int?) = setEnd(seconds?.let { System.currentTimeMillis() + it * 1000L })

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
        val units = UnitPrefs.system(app)
        val strap = app.ble.state.value
        if (strap.bonded && strap.worn) play(BuzzEvent.Water)
        val notes = app.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(WATER_CHANNEL, uiString(R.string.touch_water), NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(app, 0, appLaunchIntent(app), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val cup = PendingIntent.getBroadcast(app, 7503, Intent(app, StrapTouchReceiver::class.java).setAction(CUP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            notes.notify(
                WATER_NOTE,
                NotificationCompat.Builder(app, WATER_CHANNEL).setSmallIcon(R.drawable.ic_stat_meridian).setContentTitle(uiString(R.string.water_note))
                    .setContentText(uiString(R.string.water_note_so_far, waterDay(total, units), waterDay(goal.toDouble(), units))).setContentIntent(open)
                    .addAction(0, uiString(R.string.water_note_cup, waterDrink(HydrationGoal.CUP_ML, units)), cup)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER).setAutoCancel(true).setTimeoutAfter(water.every * 60_000L).build(),
            )
        }
    }

    // MARK: - The phone's clock, which runs on while the app sleeps

    private fun alarm(what: String, at: Long?) {
        val alarms = app.getSystemService(AlarmManager::class.java) ?: return
        val fire = PendingIntent.getBroadcast(
            app, when (what) { TIMER -> 7500; HOUR -> 7501; WAKE -> 7504; WAKE_FIRST -> 7505; STRAP_NEXT -> 7506; else -> 7502 }, Intent(app, StrapTouchReceiver::class.java).setAction(what),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        alarms.cancel(fire)
        if (at == null) return
        if (SmartAlarmScheduler.canScheduleExact(app)) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, fire)
    }

    internal fun fired(what: String?) {
        val strap = app.ble.state.value
        stayAwake(10_000)
        when (what) {
            TIMER -> {
                setEnd(null)
                if (strap.bonded && _buzzes.value) play(BuzzEvent.Timer) else tellOnPhone()
            }
            HOUR -> {
                armHour()
                if (strap.bonded && strap.worn) play(BuzzEvent.Hour)
            }
            WATER -> {
                armWater()
                stayAwake(AFTER_HOUR_MS + 10_000)
                scope.launch(Dispatchers.IO) {
                    // Both can be due on the full hour, and one buzz would cut off the other.
                    if (hourEvery != 0) delay(AFTER_HOUR_MS)
                    runCatching { remindWater() }
                }
            }
            WAKE, WAKE_FIRST -> {
                armWake()
                // A 4.0 rings by itself and knows only one alarm: tell it the next one when this one is through.
                if (wakesFromPhone()) wake(alone = what == WAKE) else alarm(STRAP_NEXT, System.currentTimeMillis() + 120_000)
            }
            STRAP_NEXT -> armStrap()
            CUP -> {
                app.getSystemService(NotificationManager::class.java).cancel(WATER_NOTE)
                scope.launch(Dispatchers.IO) { runCatching { HydrationStore.log(app.repository, HydrationGoal.CUP_ML) } }
            }
        }
    }

    // MARK: - Waking up

    private var waking: Job? = null

    /** Whether the phone sends the wake buzz. A 4.0 keeps the alarm in the strap itself; on a 5.0 or MG that command is unproven. */
    fun wakesFromPhone(): Boolean = app.ble.state.value.whoop5Detected || app.persistedWhoopModelOrNull() == WhoopModel.WHOOP5_MG

    fun armWake() {
        alarm(WAKE, strapAlarmEpochSec(app)?.times(1000))
        alarm(WAKE_FIRST, phoneAlarmBuzzEpochSec(app)?.times(1000))
    }

    /** The strap's own alarm holds one moment, so of the two wake times it gets the earlier one. */
    fun armStrap() {
        val next = earliestStrapAlarmEpochSec(strapAlarmEpochSec(app), phoneAlarmBuzzEpochSec(app))
        if (next == null) app.ble.disableStrapAlarm() else app.ble.armStrapAlarm(next)
    }

    /** Buzzes for a minute or until a double tap. [alone]: no phone alarm follows, so the phone rings when the strap can't be felt. */
    private fun wake(alone: Boolean) {
        if (waking?.isActive == true) return
        wakeLock.acquire(WAKE_TURNS * WAKE_EVERY_MS + 5_000)
        waking = scope.launch {
            var buzzed = 0
            var turn = 0
            while (turn < WAKE_TURNS && buzzed < WAKE_TIMES) {
                val strap = app.ble.state.value
                if (strap.bonded) {
                    if (buzzed++ == 0) app.ble.externalLog("Wake alarm: buzzing the strap")
                    app.ble.play(BuzzPattern.Rising.steps, wake = true)
                }
                if (alone && turn == WAKE_PATIENCE && !(buzzed > 0 && strap.worn)) SmartAlarmReceiver.ring(app, uiString(R.string.alarm_strap_missed))
                turn++
                delay(WAKE_EVERY_MS)
            }
        }.also { it.invokeOnCompletion { if (wakeLock.isHeld) wakeLock.release() } }
    }

    fun stopWaking() {
        if (waking?.isActive != true) return
        waking?.cancel()
        app.ble.play(emptyList())
    }

    /** The timer ended with no strap to buzz. */
    private fun tellOnPhone() {
        val notes = app.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(CHANNEL, uiString(R.string.touch_timer), NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(app, 0, appLaunchIntent(app), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            notes.notify(
                NOTE,
                NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_meridian).setContentTitle(uiString(R.string.touch_timer_done))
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
