package com.supernova.launcher.ui

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.provider.CalendarContract
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.widget.ImageViewCompat
import com.supernova.launcher.R
import com.supernova.launcher.SettingsActivity
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.runLogged
import kotlin.math.roundToInt

// The buttons at a search bar's right end. The home bar and the drawer field
// offer the same ones and draw them the same way; each keeps its own list
// (the home bar's config chips, the drawer's drawerActionButtons pref), in
// the order the buttons were turned on.
object SearchBarButtons {

    // How both bars' settings pages list them.
    val ROWS = listOf(
        SearchBarChip.DATE, SearchBarChip.ASSISTANT, SearchBarChip.PLAY_STORE,
        SearchBarChip.VOICE, SearchBarChip.SETTINGS
    )

    // Sized like the magnifier on the left: a 36dp box with 8dp of padding
    // leaves its 20dp.
    const val BUTTON_DP = 36
    private const val BUTTON_PAD_DP = 8

    // Every search bar's icons (the magnifier and the buttons) sit a little
    // back from the bar's text colour: 80% of it.
    private const val ICON_ALPHA = 0xCC

    fun iconTint(color: Int): Int = androidx.core.graphics.ColorUtils.setAlphaComponent(color, ICON_ALPHA)

    @StringRes
    fun label(chip: SearchBarChip): Int = when (chip) {
        SearchBarChip.VOICE -> R.string.search_bar_chip_voice
        SearchBarChip.ASSISTANT -> R.string.search_bar_chip_assistant
        SearchBarChip.DATE -> R.string.search_bar_chip_date
        // Any store the phone has, not the Play Store alone (AppStores, #357).
        SearchBarChip.PLAY_STORE -> R.string.search_bar_chip_store
        SearchBarChip.SETTINGS -> R.string.settings
    }

    // The date is text, so it has no icon.
    @DrawableRes
    private fun icon(chip: SearchBarChip): Int? = when (chip) {
        SearchBarChip.VOICE -> R.drawable.ic_mic
        SearchBarChip.ASSISTANT -> R.drawable.ic_assistant
        SearchBarChip.DATE -> null
        SearchBarChip.PLAY_STORE -> R.drawable.ic_play_store
        SearchBarChip.SETTINGS -> R.drawable.ic_tab_settings
    }

    // The drawer's stored list ("PLAY_STORE,SETTINGS"); unknown names drop.
    fun decode(raw: String): List<SearchBarChip> =
        raw.split(',').mapNotNull { SearchBarChip.fromName(it.trim()) }.distinct()

    fun encode(chips: List<SearchBarChip>): String = chips.joinToString(",") { it.name }

    // A list with one button turned on (added at the end) or off.
    fun toggled(chips: List<SearchBarChip>, chip: SearchBarChip, on: Boolean): List<SearchBarChip> {
        val without = chips.filterNot { it == chip }
        return if (on) without + chip else without
    }

    // A button for a bar: an icon in [color], or the date as text in it.
    // With no onClick it is a picture only (the settings previews).
    fun view(context: Context, chip: SearchBarChip, color: Int, onClick: (() -> Unit)?): View {
        val pad = context.dp(BUTTON_PAD_DP)
        val iconRes = icon(chip)
        val view = if (iconRes == null) {
            DateChip(context).apply {
                textSize = DATE_SP
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(context.dp(DATE_PAD_DP), pad, context.dp(DATE_PAD_DP), pad)
                setTextColor(color)
                text = dateText(context)
            }
        } else {
            ImageView(context).apply {
                setImageResource(iconRes)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(pad, pad, pad, pad)
                ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(iconTint(color)))
            }
        }
        if (onClick == null) {
            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else {
            view.contentDescription = context.getString(label(chip))
            view.background = borderlessRipple(context)
            view.setOnClickListener { onClick() }
        }
        return view
    }

    fun dateText(context: Context): String = com.supernova.launcher.AppFormat.date(
        context,
        System.currentTimeMillis(),
        com.supernova.launcher.AppFormat.MONTH_DAY
    )

    // What a tap on [anchor] does. Each is blind-started: a missing handler
    // just no-ops. With [prefs] the store button can offer a menu of stores.
    fun run(anchor: View, chip: SearchBarChip, prefs: LauncherPrefs?) {
        val context = anchor.context
        when (chip) {
            SearchBarChip.VOICE -> VoiceSearch.start(context)
            // Same as the ASSISTANT gesture action.
            SearchBarChip.ASSISTANT -> AssistantLaunch.start(context)
            // The documented "open calendar at a day" deep link.
            SearchBarChip.DATE -> {
                val uri = CalendarContract.CONTENT_URI.buildUpon()
                    .appendPath("time")
                    .also { ContentUris.appendId(it, System.currentTimeMillis()) }
                    .build()
                runLogged("open link") { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
            SearchBarChip.PLAY_STORE -> AppStores.open(anchor, prefs)
            SearchBarChip.SETTINGS -> context.startActivity(Intent(context, SettingsActivity::class.java))
        }
    }

    private fun borderlessRipple(context: Context) =
        TypedValue().takeIf {
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }?.resourceId?.takeIf { it != 0 }?.let { AppCompatResources.getDrawable(context, it) }

    private const val DATE_SP = 14f
    private const val DATE_PAD_DP = 6
}

// Lines a bar's date up with its magnifier (#609): when the date is the
// last thing at the bar's end, its last letter ends as far from that end
// as the magnifier's ink starts from the other, whatever the bar's own
// paddings. [bar] runs start to end with the magnifier, [magnifierPx]
// wide, first; call it once its paddings and buttons are in place. A date
// with a button after it keeps its usual padding.
fun alignSearchBarDate(bar: ViewGroup, magnifierPx: Int) {
    val last = (bar.childCount - 1 downTo 0).map(bar::getChildAt).firstOrNull { it.visibility != View.GONE }
    val inset = bar.paddingStart + (magnifierPx * MAGNIFIER_INK).roundToInt() - bar.paddingEnd
    for (index in 0 until bar.childCount) {
        val chip = bar.getChildAt(index) as? DateChip ?: continue
        chip.endInk = if (chip === last) inset else null
    }
}

// ic_search's lens starts 3 units into its 24-unit box.
private const val MAGNIFIER_INK = 3f / 24f

// The date button. With [endInk] set, its end padding is whatever puts the
// ink of its last letter that far from its end, so the inset is measured to
// the letter rather than the text's advance; it follows the text, which
// changes at midnight.
private class DateChip(context: Context) : AppCompatTextView(context) {

    var endInk: Int? = null
        set(value) {
            if (field == value) return
            field = value
            if (value == null) setPaddingRelative(paddingStart, paddingTop, paddingStart, paddingBottom)
            requestLayout()
        }

    private val bounds = Rect()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        endInk?.let { ink ->
            setPaddingRelative(paddingStart, paddingTop, (ink - endBearing()).coerceAtLeast(0), paddingBottom)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    // The gap between the text's advance and its ink at the end side.
    private fun endBearing(): Int {
        val value = text?.toString().orEmpty()
        if (value.isEmpty()) return 0
        paint.getTextBounds(value, 0, value.length, bounds)
        return if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            bounds.left
        } else {
            (paint.measureText(value) - bounds.right).roundToInt()
        }
    }
}
