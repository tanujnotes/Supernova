package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import kotlin.math.roundToInt

// Samsung's own blur behind a view (One UI's SemBlurInfo, in window mode):
// what lies behind the launcher's window, the wallpaper, blurred inside the
// view's bounds and rounded by the corners given. One UI turns Android's
// cross-window blur off, flagships included, so WindowBlur and FolderBlur
// get nothing there; this is the blur One UI's own apps use.
//
// It isn't in Android's SDK: it is looked up once, reflectively, and is off
// wherever a part of it is missing or a call throws. One UI itself refuses
// window mode on a model without its 3D surface transition feature, with
// "This model doesn't support window blur!" in the log (the Galaxy A32), so
// that feature is read first and nothing is offered without it. Nor while
// the phone's Reduce transparency and blur is on.
//
// Window mode swaps the view's background for Android's own
// BackgroundBlurDrawable, filled with the colour given, and clearing it
// leaves the view with no background: it goes on a view whose background is
// its to replace. A changing radius is a new apply: that keeps the view's
// drawable and moves its radius, while One UI's semSetBlurRadius puts back
// the radius of the info already set (One UI 8.5). One UI logs each apply,
// so a radius that follows a gesture moves in steps (stepped).
// One UI's own classes, reached on purpose and only where they are found.
@SuppressLint("PrivateApi")
object SamsungBlur {

    private const val TAG = "SamsungBlur"
    private const val BLUR_MODE_WINDOW = 0
    private const val WINDOW_BLUR_FEATURE = "SEC_FLOATING_FEATURE_GRAPHICS_SUPPORT_3D_SURFACE_TRANSITION_FLAG"
    private const val REDUCE_TRANSPARENCY = "accessibility_reduce_transparency"
    // Places in the radii given to apply.
    private const val TOP_LEFT = 0
    private const val TOP_RIGHT = 1
    private const val BOTTOM_RIGHT = 2
    private const val BOTTOM_LEFT = 3
    private const val RADIUS_STEP_PX = 8

    // SemBlurInfo.Builder's calls.
    private class Builder(
        val new: Constructor<*>,
        val setRadius: Method,
        val setColor: Method,
        val setCorners: Method,
        val build: Method
    )

    private class Api(val builder: Builder, val setInfo: Method)

    // Set once a call throws: the rest of the session goes without.
    @Volatile
    private var broken = false

    private val api: Api? by lazy {
        runCatching {
            val info = Class.forName("android.view.SemBlurInfo")
            val builder = Class.forName("android.view.SemBlurInfo\$Builder")
            val int = Int::class.javaPrimitiveType
            val float = Float::class.javaPrimitiveType
            Api(
                builder = Builder(
                    new = builder.getConstructor(int),
                    setRadius = builder.getMethod("setRadius", int),
                    setColor = builder.getMethod("setBackgroundColor", int),
                    setCorners = builder.getMethod("setBackgroundCornerRadius", float, float, float, float),
                    build = builder.getMethod("build")
                ),
                setInfo = View::class.java.getMethod("semSetBlurInfo", info)
            )
        }.onFailure { Log.i(TAG, "No SemBlurInfo: $it") }.getOrNull()
    }

    // The feature semSetBlurInfo checks, read where One UI reads it from: its
    // own copy of it (ViewRune) is blocked to apps (A32, One UI 5.1).
    private val modelBlurs: Boolean by lazy {
        val blurs = runCatching {
            val features = Class.forName("com.samsung.android.feature.SemFloatingFeature")
            val instance = features.getMethod("getInstance").invoke(null)
            features.getMethod("getBoolean", String::class.java).invoke(instance, WINDOW_BLUR_FEATURE) as Boolean
        }.getOrDefault(false)
        Log.i(TAG, "Window blur on this model: $blurs")
        blurs
    }

    fun isSupported(context: Context): Boolean =
        !broken && api != null && modelBlurs &&
            runCatching { Settings.System.getInt(context.contentResolver, REDUCE_TRANSPARENCY, 0) }
                .getOrDefault(0) == 0

    // Blurs behind view, radiusPx strong, under color. radiiPx: top left,
    // top right, bottom right, bottom left.
    fun apply(view: View, radiusPx: Int, color: Int, radiiPx: FloatArray): Boolean {
        val api = api?.takeUnless { broken } ?: return false
        return call {
            val calls = api.builder
            val builder = calls.new.newInstance(BLUR_MODE_WINDOW)
            calls.setRadius.invoke(builder, radiusPx)
            calls.setColor.invoke(builder, color)
            // One UI's order: top left, top right, bottom left, bottom right.
            calls.setCorners.invoke(
                builder, radiiPx[TOP_LEFT], radiiPx[TOP_RIGHT], radiiPx[BOTTOM_LEFT], radiiPx[BOTTOM_RIGHT]
            )
            api.setInfo.invoke(view, calls.build.invoke(builder))
        }
    }

    // radiusPx to the step below it, but never to 0 from above 0.
    fun stepped(radiusPx: Int): Int =
        if (radiusPx <= 0) 0 else (radiusPx / RADIUS_STEP_PX * RADIUS_STEP_PX).coerceAtLeast(1)

    // Takes the blur, and with it the view's background, off.
    fun clear(view: View) {
        val api = api?.takeUnless { broken } ?: return
        call { api.setInfo.invoke(view, null) }
    }

    private inline fun call(block: () -> Unit): Boolean =
        runCatching(block).onFailure {
            broken = true
            Log.w(TAG, "SemBlurInfo failed, off from now on", it)
        }.isSuccess

    // A blur on one view that keeps the view's alpha: Android's blur draws
    // at full strength under a view fading out (the dock, as the drawer or
    // the feed comes in) and only goes when the view stops drawing. So
    // before each frame its radius follows the view's alpha, and at none
    // the blur is off, the view's background with it.
    class Follow(private val view: View) {

        private var radiusPx = 0
        private var color = 0
        private var radiiPx = FloatArray(0)
        // What the view was last given; -1 before anything was.
        private var shown = -1
        private val listener = ViewTreeObserver.OnPreDrawListener {
            sync()
            true
        }
        private var listening = false

        // radiusPx 0 takes it off, background and all.
        fun set(radiusPx: Int, color: Int, radiiPx: FloatArray) {
            if (radiusPx <= 0) {
                stop()
                return
            }
            this.radiusPx = radiusPx
            this.color = color
            this.radiiPx = radiiPx
            shown = -1
            sync()
            if (!listening) {
                view.viewTreeObserver.addOnPreDrawListener(listener)
                listening = true
            }
        }

        fun stop() {
            val observer = view.viewTreeObserver
            if (listening && observer.isAlive) observer.removeOnPreDrawListener(listener)
            listening = false
            if (shown > 0) clear(view)
            shown = -1
            radiusPx = 0
        }

        private fun sync() {
            val radius = stepped((radiusPx * view.alpha.coerceIn(0f, 1f)).roundToInt())
            if (radius == shown) return
            shown = radius
            if (radius == 0) clear(view) else apply(view, radius, color, radiiPx)
        }
    }
}
