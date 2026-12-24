package com.noop.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** A restore must leave one complete database at every point, so these run on real SQLite files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RestoreSwapTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val live = context.getDatabasePath(WhoopDatabase.DB_NAME)

    @After fun close() { WhoopDatabase.close() }

    /** Write [note] into the live store through Room, leaving it in the WAL. */
    private fun writeLive(note: String) {
        WhoopDatabase.get(context).openHelper.writableDatabase.apply {
            execSQL("CREATE TABLE IF NOT EXISTS marker (note TEXT)")
            execSQL("DELETE FROM marker")
            execSQL("INSERT INTO marker VALUES ('$note')")
        }
    }

    private fun liveNote(): String =
        SQLiteDatabase.openDatabase(live.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("SELECT note FROM marker", null).use { it.moveToFirst(); it.getString(0) }
        }

    /** A finished copy of the live store holding [note]. */
    private fun backupOf(note: String): File {
        writeLive(note)
        WhoopDatabase.close()
        return File(context.cacheDir, "backup.sqlite").also { live.copyTo(it, overwrite = true) }
    }

    @Test fun restoreReplacesTheLiveStoreAndLeavesNoStagedCopy() {
        val backup = backupOf("from backup")
        writeLive("current")

        val result = DataBackup.importFrom(context, Uri.fromFile(backup))

        assertEquals(DataBackup.ImportResult.NeedsRestart, result)
        assertEquals("from backup", liveNote())
        assertFalse(DataBackup.stagedDatabase(context).exists())
    }

    /** Whatever stops the swap, the current store keeps its newest rows. */
    @Test fun aSwapThatCannotHappenLeavesTheCurrentStoreComplete() {
        writeLive("current")
        assertThrows(IOException::class.java) {
            WhoopDatabase.replaceFile(context, File(live.path + ".missing"))
        }
        WhoopDatabase.close()
        assertEquals("current", liveNote())
        assertFalse(File(live.path + ".missing").exists())
    }
}
