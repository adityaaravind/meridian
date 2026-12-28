package com.noop

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** `LocalDate.ofInstant` compiles, but exists only from Android 14 on; older phones crash with NoSuchMethodError. */
class OldAndroidCallsTest {
    @Test fun `no call that needs Android 14`() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val bad = Regex("""Local(Date|Time)\.ofInstant\(""")
        assertEquals(emptyList<String>(), root.walk().filter { it.extension == "kt" && bad.containsMatchIn(it.readText()) }.map { it.name }.toList())
    }
}
