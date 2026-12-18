package com.supernova.launcher.ui

import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.os.Messenger
import android.os.ParcelUuid
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import androidx.core.os.BundleCompat
import androidx.core.view.children
import androidx.core.view.descendants
import com.supernova.launcher.R
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.databinding.ActivityLauncherBinding

// One successful launch, consumed on the next resume. Keep the placement ID
// instead of a View or screen coordinates: pages and dock slots can rebind.
internal class AppReturn(private val app: LaunchableApp, private val sourceId: String) {
    private var gesture: Gesture? = null
    private var systemGesture = false

    // Some system launchers send AOSP's GestureNavContract on a swipe Home.
    // This activity is exported. Accept only a well-formed request for the
    // app we just opened, and never pass a surface or icon image to a caller.
    fun readGesture(intent: Intent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || intent.action != Intent.ACTION_MAIN ||
            !intent.hasCategory(Intent.CATEGORY_HOME)
        ) return
        gesture = runCatching {
            val extras = intent.getBundleExtra(CONTRACT) ?: return@runCatching null
            // A mismatched component may be a different task reached through
            // Recents. Don't fly the last app's icon over that transition.
            systemGesture = true
            intent.removeExtra(CONTRACT)
            val component = BundleCompat.getParcelable(extras, Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java)
            val user = BundleCompat.getParcelable(extras, Intent.EXTRA_USER, UserHandle::class.java)
            val callback = BundleCompat.getParcelable(extras, CALLBACK, Message::class.java)
            val matches = component == ComponentName(app.packageName, app.className) && user != null
            if (matches && callback?.replyTo != null && callback.obj is ParcelUuid) {
                Gesture(user, callback.replyTo, callback.obj as ParcelUuid)
            } else null
        }.getOrNull()
    }

    // Back normally has no gesture callback. In that case return the same
    // visible icon for the launcher's part of the animation. Use only one
    // path so the icon stays at its usual size for a system-driven return.
    fun landingIcon(binding: ActivityLauncherBinding, items: List<LauncherItem>): View? {
        val icon = target(binding, items) ?: return null
        val request = gesture
        if (request != null) {
            gesture = null
            val users = binding.root.context.getSystemService(UserManager::class.java)
            if (users?.getUserForSerialNumber(app.userSerial) == request.user) {
                request.send(icon.screenRect())
            }
        }
        return icon.takeUnless { systemGesture }
    }

    private fun target(binding: ActivityLauncherBinding, items: List<LauncherItem>): View? {
        if (items.none(::matches)) return null
        val page = binding.workspacePager.currentWorkspaceCanvas()
        val tiles = (page?.children ?: emptySequence()) + binding.dockBar.descendants
        val tile = tiles.firstOrNull {
            it.getTag(R.id.tag_item_id) == sourceId && it.alpha > 0f && it.isShown
        }
        return tile?.findViewById<View>(R.id.icon)?.takeIf {
            it.isShown && it.alpha > 0f && it.getGlobalVisibleRect(Rect())
        }
    }

    internal fun matches(item: LauncherItem): Boolean =
        item.id == sourceId && item.itemType == ItemType.APP && item.userSerial == app.userSerial &&
            item.packageName == app.packageName && item.className == app.className

    private class Gesture(val user: UserHandle, val receiver: Messenger, val token: ParcelUuid) {
        fun send(bounds: Rect) {
            val reply = Message.obtain().apply {
                obj = token
                data = Bundle().apply { putParcelable(POSITION, RectF(bounds)) }
            }
            // The gesture may already have ended or its receiver gone away.
            runCatching { receiver.send(reply) }
        }
    }

    companion object {
        // Only workspace and dock tiles carry a placement ID. Drawer and
        // search results can show the same app without owning its home icon.
        fun fromHome(app: LaunchableApp, anchor: View?): AppReturn? {
            val id = anchor?.getTag(R.id.tag_item_id) as? String ?: return null
            return AppReturn(app, id)
        }

        private const val CONTRACT = "gesture_nav_contract_v1"
        private const val CALLBACK = "android.intent.extra.REMOTE_CALLBACK"
        private const val POSITION = "gesture_nav_contract_icon_position"
    }
}
