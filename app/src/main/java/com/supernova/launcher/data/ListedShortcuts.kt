package com.supernova.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.os.Looper
import android.os.UserHandle
import android.util.LruCache
import com.supernova.launcher.runLogged

// App shortcuts as menus, search and cards list them, their icons in their
// app's icon shape and badged for their profile. The icons are never to be
// stored: a home item's picture is shaped when it is drawn
// (AppCatalog.renderShortcutItem).
//
// A menu opening on the main thread gets a LateIcon on a cache miss. Search
// already runs on a worker, so it can publish the row with its icon ready.
internal class ListedShortcuts(
    private val context: Context,
    private val renderer: IconRenderer,
    private val badge: ProfileBadge,
    // Draws ahead of a warm, under the catalog's render lock.
    private val locked: (() -> Drawable) -> Drawable
) {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val drawn = LruCache<String, Drawable>(MAX_ICONS)

    // What a package publishes, dynamic or manifest; `flags` asks for more.
    // Only the default home app may ask: none, otherwise.
    fun of(packageName: String, user: UserHandle, flags: Int = 0): List<ShortcutInfo> {
        val query = LauncherApps.ShortcutQuery().setPackage(packageName).setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or flags
        )
        return runCatching { launcherApps.getShortcuts(query, user) }.getOrNull().orEmpty()
    }

    // Even a system-shaped shortcut can have padding inside its drawable.
    // Fit the artwork before the profile badge can affect its bounds.
    fun icon(shortcut: ShortcutInfo, shape: IconShape, customShape: CustomShapeSpec?): Drawable? {
        val key = "${shortcut.userHandle}/${shortcut.`package`}/${shortcut.id}|${shortcut.lastChangedTimestamp}|" +
            "$shape|${customShape?.encode()}|${renderer.reshapeLegacy}|${renderer.normalizeSize}|" +
            "${context.resources.displayMetrics.densityDpi}"
        // A copy: a menu and a list can show it at once, at different sizes.
        return drawn.get(key)?.let { it.constantState?.newDrawable(context.resources) ?: it }
            ?: published(shortcut)?.let { own ->
                drawIcon(own) {
                    val shaped = locked { renderer.renderShortcut(own, shape, customShape) }
                    badge.on(shaped, shortcut.userHandle).also { drawn.put(key, it) }
                }
            }
    }

    // As the app published it.
    fun published(shortcut: ShortcutInfo): Drawable? = runCatching {
        launcherApps.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
    }.getOrNull()

    fun clear() = drawn.evictAll()

    private fun drawIcon(fallback: Drawable, draw: () -> Drawable): Drawable {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return runLogged("render shortcut icon", draw).getOrDefault(fallback)
        }
        val late = LateIcon()
        IconThread.render(draw) { late.drawable = it ?: fallback }
        return late
    }

    private companion object {
        // About 100 KB each.
        const val MAX_ICONS = 32
    }
}
