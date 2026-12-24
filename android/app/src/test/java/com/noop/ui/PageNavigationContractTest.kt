package com.noop.ui

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Back leads to where you came from. A page opened from You or from a room is pushed on the stack; opening it
 * like a room would clear the stack, and Back would land on Now. Only the bar switches rooms, and that keeps
 * each room's state. This reads the source, like [ResolvedSeriesCallSiteAuditTest].
 */
class PageNavigationContractTest {

    /** Locate AppRoot.kt from Gradle, IDE, or repository-root test working directories. */
    private fun appRootSource(): File? {
        val userDir = File(System.getProperty("user.dir") ?: ".")
        return listOf(
            File(userDir, "src/main/java/com/noop/ui/AppRoot.kt"),
            File(userDir, "app/src/main/java/com/noop/ui/AppRoot.kt"),
            File(userDir, "android/app/src/main/java/com/noop/ui/AppRoot.kt"),
        ).firstOrNull { it.isFile }
    }

    @Test
    fun pagesArePushedAndRoomsAreSwitched() {
        val sourceFile = appRootSource()
        assumeTrue("AppRoot.kt not reachable from ${System.getProperty("user.dir")}", sourceFile != null)
        val source = sourceFile!!.readText().replace(Regex("\\s+"), " ")

        assertTrue("Now is the only way to You", source.contains("onOpenSettings = { nav.navigate(Destination.More.route) }"))
        assertTrue("You must push its pages", source.contains("onUpdates = { showUpdatesInbox = true }) { nav.navigate(it.route) }"))
        assertTrue("The doors of a room must push their pages", source.contains("onOpen = { nav.openFromCard(it) }"))
        assertTrue("The bar must keep each room's state", source.contains("if (room.dest.route != currentRoute) nav.navigateTopLevel(room.dest.route)"))
        val switched = Regex("navigateTopLevel\\(Destination\\.(\\w+)\\.route\\)").findAll(source).map { it.groupValues[1] }.toSet()
        val rooms = Room.entries.map { it.dest.name }.toSet()
        assertTrue("Opened like a room, so Back skips a page: ${switched - rooms}", rooms.containsAll(switched))
    }
}
