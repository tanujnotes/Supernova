package com.supernova.launcher.data

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PackageBroadcastsTest {

    private fun change(
        action: String?,
        packageName: String? = "app",
        replacing: Boolean = false,
        archival: Boolean = false
    ) = PackageBroadcasts.changeOf(action, packageName, replacing, archival, serial = 10L)

    @Test
    fun aNewAppIsAddedAndAnUninstalledOneRemoved() {
        assertEquals(AppChange.Added("app", 10L), change(Intent.ACTION_PACKAGE_ADDED))
        assertEquals(AppChange.Removed("app", 10L), change(Intent.ACTION_PACKAGE_REMOVED))
    }

    @Test
    fun anUpdateNeitherRemovesTheAppNorAddsItAgain() {
        assertNull(change(Intent.ACTION_PACKAGE_REMOVED, replacing = true))
        assertEquals(
            AppChange.Updated(10L, listOf("app")),
            change(Intent.ACTION_PACKAGE_ADDED, replacing = true)
        )
    }

    @Test
    fun anArchivedAppStays() {
        assertEquals(
            AppChange.Updated(10L, listOf("app")),
            change(Intent.ACTION_PACKAGE_REMOVED, replacing = true, archival = true)
        )
    }

    @Test
    fun aChangedAppIsUpdated() {
        assertEquals(AppChange.Updated(10L, listOf("app")), change(Intent.ACTION_PACKAGE_CHANGED))
    }

    @Test
    fun suspensionsNeedNoPackage() {
        assertEquals(AppChange.Suspension, change(Intent.ACTION_PACKAGES_SUSPENDED, packageName = null))
        assertEquals(AppChange.Suspension, change(Intent.ACTION_PACKAGES_UNSUSPENDED, packageName = null))
    }

    @Test
    fun anythingElseIsLeftAlone() {
        assertNull(change(Intent.ACTION_PACKAGE_ADDED, packageName = null))
        assertNull(change(Intent.ACTION_PACKAGE_RESTARTED))
        assertNull(change(null))
    }
}
