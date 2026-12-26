package com.noop.mind

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.noop.NoopApplication
import com.noop.R
import com.noop.ui.NoopPrefs
import com.noop.ui.appLaunchIntent
import com.noop.ui.uiString
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** One quiet reminder a day per practice. It stays silent on a day that already has practice on it. */
object PracticeReminder {
    private const val CHANNEL = "noop_practice"
    internal const val EXTRA = "practice"

    /** Minutes after midnight, or null when the reminder is off. */
    fun at(context: Context, p: Practice): Int? = NoopPrefs.of(context).getInt("mind.reminder.${p.key}", -1).takeIf { it >= 0 }

    fun set(context: Context, p: Practice, minuteOfDay: Int?) {
        NoopPrefs.of(context).edit().putInt("mind.reminder.${p.key}", minuteOfDay ?: -1).apply()
        schedule(context, p)
    }

    /** Runs at every app start, which includes after a boot. An alarm that is still waiting is left alone. */
    fun ensureScheduled(context: Context) = Practice.entries.forEach { p ->
        if (at(context, p) != null && intent(context, p, PendingIntent.FLAG_NO_CREATE) == null) schedule(context, p)
    }

    private fun intent(context: Context, p: Practice, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 7400 + p.ordinal, Intent(context, PracticeReminderReceiver::class.java).putExtra(EXTRA, p.name), PendingIntent.FLAG_IMMUTABLE or flag,
    )

    private fun schedule(context: Context, p: Practice) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val fire = intent(context, p, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        alarms.cancel(fire)
        val at = at(context, p) ?: return fire.cancel()
        val first = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, at / 60); set(Calendar.MINUTE, at % 60); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, first.timeInMillis, fire)
    }

    internal suspend fun fire(context: Context, p: Practice) {
        schedule(context, p)
        val repo = (context.applicationContext as NoopApplication).repository
        if ((PracticeStore.minutesByDay(repo, p)[PracticeStore.today()] ?: 0.0) > 0) return
        val notes = context.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(CHANNEL, uiString(R.string.mind_reminder), NotificationManager.IMPORTANCE_DEFAULT).apply { setShowBadge(false) })
        val open = PendingIntent.getActivity(context, 0, appLaunchIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            notes.notify(
                4390 + p.ordinal,
                NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_meridian)
                    .setContentTitle(uiString(if (p == Practice.Breathe) R.string.mind_reminder_breathe else R.string.mind_reminder_meditate))
                    .setContentIntent(open).setCategory(NotificationCompat.CATEGORY_REMINDER).setAutoCancel(true).build(),
            )
        }
    }
}

class PracticeReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = Practice.entries.firstOrNull { it.name == intent.getStringExtra(PracticeReminder.EXTRA) } ?: return
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { PracticeReminder.fire(context, p) } finally { done.finish() } }
    }
}
