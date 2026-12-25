package com.noop.ui

import com.noop.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every Meridian version ships with its own notes, and only Meridian versions are listed. */
class AppChangelogTest {

    @Test
    fun theNewestNotesBelongToTheVersionBeingBuilt() {
        assertEquals(BuildConfig.VERSION_NAME.substringBefore('-'), AppChangelog.CURRENT_VERSION)
    }
}
