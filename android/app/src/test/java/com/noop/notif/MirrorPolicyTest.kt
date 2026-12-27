package com.noop.notif

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MirrorPolicyTest {
    @Test
    fun aNotificationThatCountsSecondsDoesNotBuzzEverySecond() {
        val p = MirrorPolicy()
        assertEquals(4, (0 until 60).count { p.mayBuzz("app", "k", onlyOnce = false, now = it * 1_000L) })
    }

    @Test
    fun silentUpdatesStaySilentAndANewOneBuzzes() {
        val p = MirrorPolicy()
        assertTrue(p.mayBuzz("app", "k", true, 0))
        assertFalse(p.mayBuzz("app", "k", true, 60_000))
        p.removed("k")
        assertTrue(p.mayBuzz("app", "k", true, 120_000))
    }

    @Test
    fun oneAppDoesNotHoldBackAnother() {
        val p = MirrorPolicy()
        assertTrue(p.mayBuzz("a", "1", false, 0))
        assertTrue(p.mayBuzz("b", "2", false, 100))
    }
}
