package com.supernova.launcher.data

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable

// How wide an icon pack's typical icon is, as a share of its canvas: what
// Normalize icon size sizes the whole pack by (#458), so the pack keeps the
// proportions its designer gave its circles, tiles and odd shapes. Fitting
// each icon on its own drew the pack's circles 13% wider than its tiles and
// shrank a tile with a hand sticking out of it.
object PackArtBox {

    // How many of a pack's icons are measured: enough that a few odd ones
    // don't move the middle.
    const val SAMPLES = 24

    // The side the samples are drawn at to measure them: a pixel is half a
    // percent.
    private const val MEASURE_SIDE = 192

    // Below half opacity doesn't count: a soft shadow round the art isn't
    // part of its size.
    private const val ALPHA_MIN = 127

    // Fewer square icons than this and the round ones are counted too.
    private const val MIN_SQUARE = 3

    // A few of the names, spread over the whole list.
    fun spread(names: List<String>, count: Int = SAMPLES): List<String> {
        if (names.size <= count) return names
        val step = names.size / count.toFloat()
        return List(count) { names[(it * step).toInt()] }
    }

    // The typical width of the drawables; null when none can be measured.
    // An adaptive icon is drawn as one, not as the pack's art.
    fun of(drawables: List<Drawable>): Float? = typical(
        drawables.filter { it !is AdaptiveIconDrawable }
            .mapNotNull { runCatching { IconNormalizer.footprint(it, MEASURE_SIDE, ALPHA_MIN) }.getOrNull() }
    )

    // The middle width of the square ones; with too few of those, of all of
    // them, a round one counted as the square it matches by the guidelines.
    fun typical(footprints: List<IconNormalizer.Footprint>): Float? {
        if (footprints.isEmpty()) return null
        val square = footprints.filter { !it.round }.map { it.box }
        val boxes = square.takeIf { it.size >= MIN_SQUARE }
            ?: footprints.map { if (it.round) it.box / IconNormalizer.roundAllowance else it.box }
        return boxes.sorted()[boxes.size / 2]
    }
}
