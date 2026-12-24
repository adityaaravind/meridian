package com.noop.alarm

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What a reboot does to the wake alarm, against a real [AlarmManager] slot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = Application::class)
class SmartAlarmRearmTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val store = SmartAlarmStore.from(context)
    private val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)

    /** Phone off during Saturday's alarm: Sunday's must still be set when it comes back on. */
    @Test fun aDeadlineMissedWhileThePhoneWasOffArmsTheNextOne() {
        val now = System.currentTimeMillis()
        store.enabled = true
        store.scheduledDeadlineMs = now - 60_000L
        SmartAlarmScheduler.rearmPersisted(context, store)

        val next = alarms.nextScheduledAlarm!!.triggerAtTime
        assertTrue("next alarm must be ahead", next > now)
        assertEquals(next, store.scheduledDeadlineMs)
    }

    @Test fun aDeadlineStillAheadIsKeptExactly() {
        val deadline = System.currentTimeMillis() + 3_600_000L
        store.enabled = true
        store.scheduledDeadlineMs = deadline
        SmartAlarmScheduler.rearmPersisted(context, store)
        assertEquals(deadline, alarms.nextScheduledAlarm!!.triggerAtTime)
    }

    @Test fun aDisabledAlarmStaysOff() {
        store.enabled = false
        store.scheduledDeadlineMs = System.currentTimeMillis() - 60_000L
        SmartAlarmScheduler.rearmPersisted(context, store)
        assertNull(alarms.nextScheduledAlarm)
    }

    @Test fun blockedNotificationsMeanTheAlarmCannotBeHeard() {
        val mgr = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        assertTrue(SmartAlarmScheduler.canNotify(context))
        mgr.setNotificationsEnabled(false)
        assertFalse(SmartAlarmScheduler.canNotify(context))
    }
}
