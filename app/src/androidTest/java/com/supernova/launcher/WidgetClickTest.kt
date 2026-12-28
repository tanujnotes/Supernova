package com.supernova.launcher

import android.app.ActivityOptions
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.widget.SupernovaWidgetHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@SdkSuppress(minSdkVersion = 36)
class WidgetClickTest {
    @Test
    fun remoteViewsClickPassesLaunchOptionsThroughTheWidgetHost() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            var sent: Bundle? = null
            val recording = object : ContextWrapper(context) {
                override fun startIntentSender(
                    intent: IntentSender, fillInIntent: Intent?, flagsMask: Int, flagsValues: Int,
                    extraFlags: Int, options: Bundle?
                ) {
                    sent = options
                }
            }
            val host = SupernovaWidgetHost(recording, SupernovaWidgetHost.HOST_ID)
            val provider = AppWidgetManager.getInstance(context).installedProviders.firstOrNull()
            org.junit.Assume.assumeNotNull(provider)
            val widget = host.createView(recording, AppWidgetManager.INVALID_APPWIDGET_ID, checkNotNull(provider))
            val click = PendingIntent.getActivity(
                context, 519, Intent(context, SettingsActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            try {
                val views = RemoteViews(context.packageName, android.R.layout.simple_list_item_1)
                views.setOnClickPendingIntent(android.R.id.text1, click)
                val content = views.apply(widget.context, widget)
                assertTrue(content.findViewById<View>(android.R.id.text1).performClick())
                val expected = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                    .toBundle()
                val defaults = ActivityOptions.makeBasic().toBundle()
                @Suppress("DEPRECATION")
                val changed = expected.keySet().filter { expected.get(it) != defaults.get(it) }
                assertTrue(changed.isNotEmpty())
                @Suppress("DEPRECATION")
                for (key in changed) assertEquals(expected.get(key), checkNotNull(sent).get(key))
            } finally {
                click.cancel()
            }
        }
    }
}
