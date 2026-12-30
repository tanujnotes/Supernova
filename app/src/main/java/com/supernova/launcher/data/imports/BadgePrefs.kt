package com.supernova.launcher.data.imports

import com.supernova.launcher.data.BadgeLimits
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.ui.BadgePosition
import com.supernova.launcher.ui.BadgeStyle
import kotlin.math.roundToInt

// The badge appearance is stored as outline:background:text:diameter:radius.
// Android notification access is a separate choice on this phone.
internal class BadgePrefs(prefs: Map<String, String>) {
    val enabled = StoredFields.bool(prefs["unread_count"])
    private val style = when (prefs["unread_count_provider"]) {
        "NUMERIC", "TESLA" -> BadgeStyle.NUMERIC
        "COUNTLESS", "DYNAMIC" -> BadgeStyle.DYNAMIC
        "DOT", "DOTS" -> BadgeStyle.DOTS
        else -> null
    }
    private val position = BadgePosition.entries.find { it.name == prefs["unread_count_position"] }
    private val fields = prefs["unread_count_badge_style"]?.let(StoredFields::split).orEmpty()
    private val diameter = fields.getOrNull(DIAMETER)?.toIntOrNull()?.takeIf { it > 0 }
    private val radius = fields.getOrNull(RADIUS)?.toIntOrNull()?.takeIf { it >= 0 }

    private val roundness = if (diameter != null && radius != null) {
        ((radius * 2f / diameter).coerceAtMost(1f) * BadgeLimits.CORNER_ROUND).roundToInt()
    } else null

    fun appliedTo(base: LauncherPrefs): LauncherPrefs {
        return base.copy(
            badges = enabled ?: base.badges,
            badgeStyle = style?.name ?: base.badgeStyle,
            badgeCounts = style?.let { it == BadgeStyle.NUMERIC } ?: base.badgeCounts,
            badgePosition = position ?: base.badgePosition,
            badgeColor = color(BACKGROUND) ?: base.badgeColor,
            badgeTextColor = color(TEXT) ?: base.badgeTextColor,
            badgeOutline = color(OUTLINE)?.let { !it.startsWith("#00") } ?: base.badgeOutline,
            badgeScale = diameter?.let { Pref.badgeScale.clamped(it / MEDIUM) } ?: base.badgeScale,
            badgeCornerRadius = roundness ?: base.badgeCornerRadius
        )
    }

    private fun color(index: Int): String? {
        val field = fields.getOrNull(index)?.takeIf { ARGB.matches(it) } ?: return null
        return "#%08X".format(StoredFields.int(field))
    }

    private companion object {
        val ARGB = Regex("#[0-9a-fA-F]{1,8}")
        const val OUTLINE = 0
        const val BACKGROUND = 1
        const val TEXT = 2
        const val DIAMETER = 3
        const val RADIUS = 4
        const val MEDIUM = 14f
    }
}
