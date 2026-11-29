package com.supernova.launcher.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import com.supernova.launcher.runLogged

// The system's mark for another profile (work, a dual app) on a rendered
// icon.
//
// The system badges a copy of the icon cut to the icon's own size, which
// loses the shadow that falls outside it (ShadowedIconDrawable), or, when
// it can, draws on the icon's own bitmap, which the disk cache may be
// saving just then. So it badges an empty picture instead, and that goes
// over a copy of the icon's bitmap, where the icon is in it.
class ProfileBadge(private val context: Context) {

    // The icon as it is for this profile's own apps, or if badging fails.
    fun on(icon: Drawable, user: UserHandle): Drawable {
        if (user == Process.myUserHandle()) return icon
        return runLogged("badge icon for its profile") {
            when (icon) {
                is ShadowedIconDrawable ->
                    ShadowedIconDrawable(badged(icon.bitmap, icon.margin, user), icon.margin)
                is BitmapDrawable -> badged(icon.bitmap, 0, user).toDrawable(context.resources)
                else -> context.packageManager.getUserBadgedIcon(icon, user)
            }
        }.getOrNull() ?: icon
    }

    // margin: what `bitmap` has around the icon on every side.
    private fun badged(bitmap: Bitmap, margin: Int, user: UserHandle): Bitmap {
        val size = bitmap.width - 2 * margin
        val empty = createBitmap(size, size).toDrawable(context.resources)
        val badge = context.packageManager.getUserBadgedIcon(empty, user).toBitmap(size, size)
        return bitmap.copy(Bitmap.Config.ARGB_8888, true).also {
            Canvas(it).drawBitmap(badge, margin.toFloat(), margin.toFloat(), null)
        }
    }
}

// An app's own icon, with no profile's badge on it yet. With no density
// asked for, One UI hands over a dual app's flattened with its badge on: it
// was drawn as a legacy icon, small on a plate, and badged again. Asked for
// at one, it is the app's own.
fun LauncherActivityInfo.unbadgedIcon(context: Context): Drawable? =
    getIcon(if (user == Process.myUserHandle()) 0 else context.resources.displayMetrics.densityDpi)
