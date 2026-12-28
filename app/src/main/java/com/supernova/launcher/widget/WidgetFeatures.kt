package com.supernova.launcher.widget

import android.appwidget.AppWidgetProviderInfo

// What a provider's widgetFeatures flags mean for adding and editing its
// widgets. The flags are read from the provider's XML on every release
// minSdk covers, but some named constants only exist from API 31.
object WidgetFeatures {
    private const val RECONFIGURABLE = 0x1
    private const val HIDE_FROM_PICKER = 0x2
    private const val CONFIGURATION_OPTIONAL = 0x4

    // A configure screen is skipped when the widget says setup is optional
    // (it must also be reconfigurable for that to count): the widget works
    // as placed, and a configure screen that fails or is backed out of
    // would otherwise take the widget with it.
    fun needsSetup(info: AppWidgetProviderInfo): Boolean =
        needsSetup(info.configure != null, info.widgetFeatures)

    fun needsSetup(hasConfigure: Boolean, features: Int): Boolean =
        hasConfigure && !(features and RECONFIGURABLE != 0 && features and CONFIGURATION_OPTIONAL != 0)

    // Placed widgets that offer their settings screen again.
    fun reconfigurable(info: AppWidgetProviderInfo): Boolean =
        reconfigurable(info.configure != null, info.widgetFeatures)

    fun reconfigurable(hasConfigure: Boolean, features: Int): Boolean =
        hasConfigure && features and RECONFIGURABLE != 0

    // Providers can ask to stay out of pickers (older variants kept only so
    // already-placed copies keep working).
    fun listable(info: AppWidgetProviderInfo): Boolean = listable(info.widgetFeatures)

    fun listable(features: Int): Boolean = features and HIDE_FROM_PICKER == 0

    // The picker already excludes hidden providers. Firefox's current search
    // bars declare only home_screen, with the same classes across channels.
    fun fitsSearchBar(info: AppWidgetProviderInfo): Boolean =
        fitsSearchBar(info.widgetCategory, info.provider.packageName, info.provider.className)

    fun fitsSearchBar(category: Int, packageName: String, className: String): Boolean =
        category and AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX != 0 ||
            (category and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
                packageName in firefoxPackages && className in firefoxSearchBars)

    private val firefoxPackages = setOf("org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix")
    private val firefoxSearchBars = setOf(
        "org.mozilla.fenix.widget.glance.SearchBarWidgetReceiver",
        "org.mozilla.fenix.widget.glance.SearchBarWithLensWidgetReceiver",
        "org.mozilla.fenix.widget.glance.CompactSearchBarWidgetReceiver"
    )
}
