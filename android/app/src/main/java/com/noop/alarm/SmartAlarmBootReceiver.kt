package com.noop.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-arms the guaranteed wake alarm after a device reboot (#207).
 *
 * AlarmManager schedules are cleared by a restart, so without this a phone that reboots overnight
 * would silently drop the alarm — exactly the failure the safety guarantee exists to prevent. On
 * BOOT_COMPLETED (and the OEM "quick boot" variant) we re-schedule the SAME persisted hard deadline
 * via [SmartAlarmScheduler.rearmPersisted], which no-ops if the alarm is disabled and moves on
 * to the next wake if that deadline passed while the phone was off. A new time zone or clock re-schedules too.
 */
class SmartAlarmBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED -> {
                val moved = intent.action == Intent.ACTION_TIMEZONE_CHANGED || intent.action == Intent.ACTION_TIME_CHANGED
                runCatching {
                    val store = SmartAlarmStore.from(context)
                    // An alarm is a moment, not a time of day: after a flight 07:00 is another moment.
                    if (!moved) SmartAlarmScheduler.rearmPersisted(context, store) else if (store.enabled) SmartAlarmScheduler.arm(context, store)
                }
                if (moved) runCatching { com.noop.touch.StrapTouch.arm() }
                // Re-schedule the (non-critical) wind-down nudge too — inexact repeating alarms are
                // cleared by a reboot on many OEMs, so re-arm from the user's earliest wake time.
                runCatching {
                    val wind = WindDownStore.from(context)
                    if (wind.enabled) {
                        val alarm = SmartAlarmStore.from(context)
                        // #1858: the per-day overrides go through here too. This is the ONE call site that
                        // reschedules without a user action, so dropping them here does not fail loudly —
                        // it quietly collapses seven weekday nudges back to one daily nudge on the default
                        // wake time, and stays that way until the user next edits a setting.
                        WindDownScheduler.schedule(context, wind, alarm.targetMinutes, alarm.targetOverrides)
                    }
                }
            }
        }
    }
}
