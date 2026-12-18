package com.supernova.launcher.ui

import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AppReturnTest {
    private val app = LaunchableApp("test.app", "test.app.Main", "App")
    private val home = LauncherItem(
        "home", ItemType.APP, packageName = app.packageName, className = app.className
    )
    private val dock = home.copy(id = "dock", container = ContainerType.DOCK)
    private val both = listOf(home, dock)

    @Test
    fun duplicatedAppReturnsToTheCopyTapped() {
        for (source in both) {
            val route = AppReturn(app, source.id)
            assertEquals(listOf(source), both.filter(route::matches))
        }
    }

    @Test
    fun launchWithoutAnIconCannotAnimateHome() {
        assertNull(AppReturn.fromHome(app, null))
    }

    @Test
    fun recycledPlacementCannotRedirectToAnotherAppProfileOrShortcut() {
        val route = AppReturn(app, home.id)
        val replacements = listOf(
            home.copy(packageName = "other"),
            home.copy(className = "test.app.Other"),
            home.copy(userSerial = 10L),
            home.copy(itemType = ItemType.SHORTCUT)
        )
        for (other in replacements) {
            assertFalse(route.matches(other))
        }
    }
}
