package com.supernova.launcher.ui

// The page indicator's arithmetic, kept apart from the view so it can be
// tested. Positions are in pages: 1.25 is a quarter of the way from page 1 to
// page 2. Past the last page is the infinite-scroll wrap round to the first.
internal object PageIndicatorMath {

    // A scroll position as the gliding styles draw it. Once a wrap from the
    // last page is half done the mark comes in from before the first page, so
    // it slides off one end and on at the other rather than running back
    // across the whole row.
    fun wrapped(scroll: Float, pageCount: Int): Float {
        val last = (pageCount - 1).toFloat()
        return if (scroll > last + 0.5f) scroll - pageCount else scroll
    }

    // The current page's dot: half as big again as the others.
    const val CIRCLE_CURRENT_SCALE = 1.5f
    private const val DOT_RADIUS_DP = 4f
    // Launcher3's DOT_GAP_FACTOR: dot centres three radii apart.
    private const val DOT_SPACING_RADII = 3f
    // Room kept clear at each end once the dots shrink to fit.
    private const val DOT_EDGE_DP = 16f

    // How much the dots shrink, radius and spacing alike, so a row of
    // pageCount of them fits the room, with the bigger current dot's room at
    // the ends: 1 while they already fit (#453: many pages ran off the
    // screen's sides).
    fun dotFit(pageCount: Int, radius: Float, spacing: Float, room: Float): Float {
        val natural = (pageCount - 1) * spacing + 2f * radius * CIRCLE_CURRENT_SCALE
        return if (natural <= room || natural <= 0f) 1f else (room / natural).coerceAtLeast(0f)
    }

    // The DOTS row across a strip width wide, in pixels at a density: the
    // dots' radius, the first one's centre and the spacing between them,
    // shrunk to fit when there are many.
    data class DotRow(val radius: Float, val firstX: Float, val spacing: Float)

    fun dotRow(pageCount: Int, width: Float, density: Float): DotRow {
        val fullRadius = DOT_RADIUS_DP * density
        val fit = dotFit(pageCount, fullRadius, fullRadius * DOT_SPACING_RADII, width - 2f * DOT_EDGE_DP * density)
        val radius = fullRadius * fit
        val spacing = radius * DOT_SPACING_RADII
        return DotRow(radius, (width - (pageCount - 1) * spacing) / 2f, spacing)
    }

    // The page whose dot slot holds a point along the row (measured from the
    // row's start, in the drawing direction), or -1 past either end. A slot
    // is the spacing wide, centred on its dot.
    fun dotAt(along: Float, firstX: Float, spacing: Float, pageCount: Int): Int {
        if (spacing <= 0f) return -1
        val slot = (along - firstX) / spacing
        return if (slot < -0.5f || slot >= pageCount - 0.5f) -1 else (slot + 0.5f).toInt().coerceIn(0, pageCount - 1)
    }

    // The LINE style's left edge: a 1/pageCount share of the width, gliding
    // from the left end on the first page to the right end on the last.
    fun lineLeft(scroll: Float, pageCount: Int, width: Float): Float {
        if (pageCount <= 1) return 0f
        val segment = width / pageCount
        return wrapped(scroll, pageCount) / (pageCount - 1) * (width - segment)
    }
}
