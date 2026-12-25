package com.noop.ble

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import com.noop.NoopApplication
import com.noop.ui.NoopPrefs

/**
 * Keeps the search for a lost strap going while the phone sleeps.
 *
 * The reconnect timers in [WhoopBleClient] run on a Handler, and a Handler stands still while the phone
 * sleeps: a three second wait can take hours at night. So the phone stays awake for the first tries, and
 * an alarm wakes it for another try for as long as the strap is away.
 *
 * Call it from the main thread only.
 */
internal class LinkKeeper(private val context: Context) {

    // Null in plain unit tests, where Android gives out no services.
    private val lock: PowerManager.WakeLock? by lazy {
        context.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meridian:reconnect")
            ?.apply { setReferenceCounted(false) }
    }
    private val alarms: AlarmManager? get() = context.getSystemService(AlarmManager::class.java)

    /** When the strap went away, on the clock that also counts sleep, or null while it is here. */
    private var lostAt: Long? = null

    /** The strap is away and the next try is planned. */
    fun lost() {
        if (!NoopPrefs.backgroundConnection(context)) return
        val now = SystemClock.elapsedRealtime()
        val since = lostAt ?: now.also { lostAt = it }
        runCatching {
            lock?.acquire(TRY_MS)
            alarms?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, now + nextWakeMs(now - since), wake())
        }
    }

    /** The strap is back. Stay awake just long enough to finish the handshake. */
    fun linked() {
        lostAt = null
        runCatching {
            alarms?.cancel(wake())
            if (lock?.isHeld == true) lock?.acquire(HANDSHAKE_MS)
        }
    }

    /** The user disconnected, or Bluetooth is off: nothing to wait for. */
    fun stopped() {
        lostAt = null
        runCatching {
            alarms?.cancel(wake())
            if (lock?.isHeld == true) lock?.release()
        }
    }

    private fun wake(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, LinkWakeReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        /** One direct attempt lasts up to 30 seconds, and the longest wait between the first three is 12. */
        private const val TRY_MS = 45_000L
        private const val HANDSHAKE_MS = 15_000L
        private const val MINUTE = 60_000L

        /** Every 10 minutes for the first two hours, which is about as often as a sleeping phone allows. Then every 30, for a strap left at home. */
        fun nextWakeMs(awayMs: Long): Long = if (awayMs < 120 * MINUTE) 10 * MINUTE else 30 * MINUTE
    }
}

/** The alarm of [LinkKeeper]. */
class LinkWakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as NoopApplication).ble.tryNow("wake-up timer")
    }
}

/** Brings the connection back after the phone restarts or the app updates, without waiting for the app to be opened. */
class LinkRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!NoopPrefs.backgroundConnection(context) || NoopPrefs.lastDevice(context) == null) return
        WhoopConnectionService.start(context, WhoopConnectionService.ACTION_RESUME)
    }
}
