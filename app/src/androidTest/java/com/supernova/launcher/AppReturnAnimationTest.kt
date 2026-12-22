package com.supernova.launcher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelUuid
import android.os.Process
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.os.BundleCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.databinding.ItemIconBinding
import com.supernova.launcher.ui.AppReturn
import com.supernova.launcher.ui.IconLanding
import com.supernova.launcher.ui.LaunchPrelude
import com.supernova.launcher.ui.screenRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AppReturnAnimationTest {
    @Test
    fun drawerAndSearchResultsCannotAnimateAMatchingHomeIcon() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val app = LaunchableApp("test.app", "test.app.Main", "App")
            val result = FrameLayout(context)
            assertNull(AppReturn.fromHome(app, result))
            val tile = FrameLayout(context)
            tile.setTag(R.id.tag_item_id, "home")
            val returning = requireNotNull(AppReturn.fromHome(app, tile))
            val home = LauncherItem("home", ItemType.APP, packageName = app.packageName, className = app.className)
            assertTrue(returning.matches(home))
            assertFalse(returning.matches(home.copy(id = "copy")))
        }
    }

    @Test
    fun liftingAndClearingAnIconPreservesHomeTransforms() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = FrameLayout(InstrumentationRegistry.getInstrumentation().targetContext)
            root.layout(0, 0, 1080, 2400)
            root.scaleX = 0.95f
            root.scaleY = 0.95f
            root.alpha = 0.9f
            val icon = FrameLayout(root.context)
            root.addView(icon)
            val snapshot = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888)
            val transition = LaunchPrelude(root)
            transition.liftIcon(icon, RectF(60f, 200f, 210f, 350f), snapshot, 280f, 1f)
            assertEquals(0.95f, root.scaleX)
            assertEquals(0.95f, root.scaleY)
            assertEquals(0.9f, root.alpha)
            transition.clear()
            assertEquals(1f, icon.alpha)
            assertEquals(0.95f, root.scaleX)
            assertEquals(0.95f, root.scaleY)
            assertEquals(0.9f, root.alpha)
        }
    }

    @Test
    fun backSettlesTheIconInPlaceAndRestoresItsScaleOnInterruption() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = FrameLayout(InstrumentationRegistry.getInstrumentation().targetContext)
            root.layout(0, 0, 1080, 2400)
            val icon = FrameLayout(root.context)
            root.addView(icon)
            icon.layout(870, 252, 1021, 403)
            icon.alpha = 0.8f
            val landing = IconLanding(icon)
            landing.place(0f)
            assertEquals(1.1f, icon.scaleX, 0.001f)
            assertEquals(icon.scaleX, icon.scaleY)
            landing.place(0.5f)
            assertEquals(1.05f, icon.scaleX, 0.001f)
            assertEquals(0f, icon.translationX)
            assertEquals(0f, icon.translationY)
            assertEquals(0.8f, icon.alpha, 0.001f)
            landing.place(1f)
            assertEquals(1f, icon.scaleX)
            assertEquals(1f, icon.scaleY)
            icon.scaleX = 0.95f
            icon.scaleY = 0.95f
            val transition = LaunchPrelude(root)
            transition.settleIcon(1f) { icon }
            root.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(1f, root.scaleX)
            assertEquals(1f, root.scaleY)
            assertEquals(1f, root.alpha)
            assertEquals(0.8f, icon.alpha, 0.001f)
            transition.finishReturn()
            assertEquals(0.95f, icon.scaleX, 0.001f)
            assertEquals(0.95f, icon.scaleY, 0.001f)
            assertEquals(0.8f, icon.alpha, 0.001f)
            assertFalse(transition.isBusy)
        }
    }

    @Test
    fun cancelledOrMissingIconLeavesHomeIdle() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = FrameLayout(InstrumentationRegistry.getInstrumentation().targetContext)
            val transition = LaunchPrelude(root)
            transition.settleIcon(1f) { error("Cancelled return must not run") }
            transition.finishReturn()
            root.viewTreeObserver.dispatchOnPreDraw()
            var measured = false
            transition.settleIcon(1f) {
                measured = root.scaleX == 1f
                null
            }
            root.viewTreeObserver.dispatchOnPreDraw()
            assertTrue(measured)
            assertEquals(1f, root.scaleX)
            assertEquals(1f, root.scaleY)
            assertEquals(1f, root.alpha)
            assertFalse(transition.isBusy)
        }
    }

    // Exercise the protocol with a local Messenger on phones that never
    // send it. Attach a test dock without touching the user's home layout.
    @Test
    @SdkSuppress(minSdkVersion = 30)
    fun gestureGetsOnlyTheVisibleIconBoundsAndOriginalTokenOnce() {
        val replies = LinkedBlockingQueue<Pair<Any?, RectF?>>()
        val receiver = Messenger(Handler(Looper.getMainLooper()) {
            val bounds = BundleCompat.getParcelable(it.data, "gesture_nav_contract_icon_position", RectF::class.java)
            replies.add(it.obj to bounds)
            true
        })
        val token = ParcelUuid(UUID.randomUUID())
        val callback = Message.obtain().apply {
            obj = token
            replyTo = receiver
        }
        val component = ComponentName("test.app", "test.app.Main")
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).apply {
            putExtra("gesture_nav_contract_v1", Bundle().apply {
                putParcelable(Intent.EXTRA_COMPONENT_NAME, component)
                putParcelable(Intent.EXTRA_USER, Process.myUserHandle())
                putParcelable("android.intent.extra.REMOTE_CALLBACK", callback)
            })
        }
        ActivityScenario.launch(SettingsActivity::class.java).use { scenario ->
            lateinit var binding: ActivityLauncherBinding
            lateinit var icon: ItemIconBinding
            lateinit var expected: RectF
            scenario.onActivity { activity ->
                binding = ActivityLauncherBinding.inflate(activity.layoutInflater)
                icon = ItemIconBinding.inflate(activity.layoutInflater, binding.dockBar, true)
                icon.root.setTag(R.id.tag_item_id, "dock")
                val match = ViewGroup.LayoutParams.MATCH_PARENT
                activity.addContentView(binding.root, ViewGroup.LayoutParams(match, match))
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val serial = activity.appGraph.catalog.ownSerial
                val app = LaunchableApp(component.packageName, component.className, "App", serial)
                val items = listOf(LauncherItem(
                    "dock", ItemType.APP, packageName = app.packageName, className = app.className, userSerial = serial
                ))
                expected = RectF(icon.icon.screenRect())
                assertFalse(expected.isEmpty)
                val returning = AppReturn(app, "dock")
                returning.readGesture(home)
                repeat(2) { assertNull(returning.landingIcon(binding, items)) }
                val back = AppReturn(app, "dock")
                assertSame(icon.icon, back.landingIcon(binding, items))
                val other = items.single().copy(id = "other")
                assertNull(AppReturn(app, other.id).landingIcon(binding, items + other))
                icon.root.visibility = android.view.View.GONE
                assertNull(AppReturn(app, "dock").landingIcon(binding, items))
            }
            assertEquals(token to expected, replies.poll(2, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            assertTrue(replies.isEmpty())
        }
    }
}
