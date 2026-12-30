package com.supernova.launcher.ui

import android.app.WallpaperManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.view.View
import androidx.core.content.edit
import com.supernova.launcher.data.DeviceProfile

// Android's multi-crop wallpaper starts the cover at the middle of the inner
// screen's visible crop. The extra width to scroll over is all on one side,
// so sending 0.5 again moves the subject away from the middle (#708).
internal enum class FoldWallpaper {
    OTHER, COVER, INNER;

    // Extra width on the inner display moves the origin of the cover crop.
    // Keep the framed image intact when there are no pages to scroll across.
    fun needsParallax(pages: Int): Boolean = pages > 1 || this != INNER

    fun offset(fallback: Float, framedId: Int, currentId: Int, rtl: Boolean): Float =
        when {
            this != COVER || framedId <= 0 || currentId != framedId -> fallback
            rtl -> 1f
            else -> 0f
        }

    companion object {
        private const val FILE = "fold_wallpaper"
        private const val HOME_ID = "home_id"

        fun screen(context: Context): FoldWallpaper = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM -> OTHER
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) -> OTHER
            DeviceProfile.isWide(context) -> INNER
            else -> COVER
        }

        // Only our own framed images have a known crop. A replacement from the
        // system picker or a live wallpaper must keep its normal offsets.
        fun remember(context: Context, flags: Int, id: Int) {
            if (flags and WallpaperManager.FLAG_SYSTEM != 0 && id > 0 && screen(context) != OTHER) {
                context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putInt(HOME_ID, id) }
            }
        }

        fun fixedOffset(context: Context, manager: WallpaperManager, fallback: Float): Float {
            val screen = screen(context)
            if (screen != COVER) return fallback
            val id = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(HOME_ID, 0)
            val rtl = Resources.getSystem().configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
            return screen.offset(fallback, id, manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM), rtl)
        }
    }
}
