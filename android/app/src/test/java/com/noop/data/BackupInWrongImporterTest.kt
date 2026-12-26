package com.noop.data

import com.noop.ingest.CsvTable
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A backup chosen in another import is recognised, and never read as a table: that ran out of memory. */
class BackupInWrongImporterTest {
    private fun zip(vararg names: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> names.forEach { z.putNextEntry(ZipEntry(it)); z.write(ByteArray(5_000) { i -> i.toByte() }); z.closeEntry() } }
    }.toByteArray()

    private fun isBackup(bytes: ByteArray) = DataBackup.isBackup(ByteArrayInputStream(bytes))

    @Test
    fun aBackupIsToldFromAWhoopExport() {
        assertTrue(isBackup(zip("noop-backup.sqlite", "settings.json")))
        assertTrue(isBackup(zip("settings.json", "noop-backup.sqlite")))
        assertTrue(isBackup("SQLite format 3\u0000".toByteArray() + ByteArray(100)))
        assertFalse(isBackup(zip("sleeps.csv", "workouts.csv")))
        assertFalse(isBackup("Cycle start time,Recovery score %\n".toByteArray()))
        assertFalse(isBackup(ByteArray(0)))
    }

    @Test
    fun aBinaryFileIsAnEmptyTable() {
        assertTrue(CsvTable.fromData(zip("noop-backup.sqlite")).headers.isEmpty())
        assertTrue(CsvTable.fromData("Größe,Wert\n1,2\n".toByteArray()).rows.size == 1)
    }
}
