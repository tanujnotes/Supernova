package com.supernova.launcher.widget

import android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
import android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFeaturesTest {

    private val reconfigurable = 0x1
    private val hideFromPicker = 0x2
    private val optional = 0x4

    @Test
    fun hiddenWidgetsStayOutOfThePickerEvenWithOtherFeatures() {
        assertTrue(WidgetFeatures.listable(reconfigurable))
        assertFalse(WidgetFeatures.listable(reconfigurable or hideFromPicker))
    }

    @Test
    fun declaredSearchBoxesStillFitWithOtherCategories() {
        val categories = WIDGET_CATEGORY_HOME_SCREEN or WIDGET_CATEGORY_SEARCHBOX
        assertTrue(WidgetFeatures.fitsSearchBar(categories, "example", "example.Widget"))
    }

    @Test
    fun firefoxSearchBarsFitDespiteDeclaringOnlyHomeScreen() {
        val widgets = listOf(
            "SearchBarWidgetReceiver",
            "SearchBarWithLensWidgetReceiver",
            "CompactSearchBarWidgetReceiver"
        )
        for (pkg in listOf("org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix")) {
            for (widget in widgets) {
                val receiver = "org.mozilla.fenix.widget.glance.$widget"
                assertTrue("$pkg/$receiver", WidgetFeatures.fitsSearchBar(WIDGET_CATEGORY_HOME_SCREEN, pkg, receiver))
            }
        }
    }

    @Test
    fun firefoxExceptionRequiresBothPackageAndExactHomeScreenReceiver() {
        val receiver = "org.mozilla.fenix.widget.glance.SearchBarWidgetReceiver"
        assertFalse(WidgetFeatures.fitsSearchBar(WIDGET_CATEGORY_HOME_SCREEN, "example", receiver))
        assertFalse(WidgetFeatures.fitsSearchBar(WIDGET_CATEGORY_HOME_SCREEN, "org.mozilla.firefox", receiver + "Old"))
        assertFalse(WidgetFeatures.fitsSearchBar(0, "org.mozilla.firefox", receiver))
    }

    @Test
    fun noConfigureScreenNeedsNoSetup() {
        assertFalse(WidgetFeatures.needsSetup(hasConfigure = false, features = 0))
        assertFalse(WidgetFeatures.reconfigurable(hasConfigure = false, features = reconfigurable))
    }

    @Test
    fun plainConfigureScreenIsRequired() {
        assertTrue(WidgetFeatures.needsSetup(hasConfigure = true, features = 0))
        assertTrue(WidgetFeatures.needsSetup(hasConfigure = true, features = reconfigurable))
    }

    @Test
    fun optionalSetupCountsOnlyWhenReconfigurable() {
        assertFalse(WidgetFeatures.needsSetup(hasConfigure = true, features = reconfigurable or optional))
        assertFalse(
            WidgetFeatures.needsSetup(hasConfigure = true, features = reconfigurable or optional or hideFromPicker)
        )
        // Optional alone leaves no way back to the settings, so setup still runs.
        assertTrue(WidgetFeatures.needsSetup(hasConfigure = true, features = optional))
    }

    @Test
    fun settingsAreOfferedAgainForReconfigurableWidgets() {
        assertTrue(WidgetFeatures.reconfigurable(hasConfigure = true, features = reconfigurable))
        assertFalse(WidgetFeatures.reconfigurable(hasConfigure = true, features = 0))
        assertTrue(WidgetFeatures.reconfigurable(hasConfigure = true, features = reconfigurable or optional))
        assertFalse(WidgetFeatures.reconfigurable(hasConfigure = true, features = optional))
    }
}
