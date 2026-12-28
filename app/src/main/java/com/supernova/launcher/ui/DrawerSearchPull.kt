package com.supernova.launcher.ui

import kotlin.math.abs

// Count only the distance travelled after reaching an edge. A short list
// (including a single page) is at both edges for the whole gesture.
internal class DrawerSearchPull(private val threshold: Float) {
    private val top = Edge(direction = 1)
    private val bottom = Edge(direction = -1)
    private var armed = false
    var active = false
        private set

    fun start(enabled: Boolean) {
        cancel()
        active = enabled
    }

    fun update(x: Float, y: Float, atTop: Boolean, atBottom: Boolean) {
        if (!active) return
        val down = top.update(x, y, atTop)
        val up = bottom.update(x, y, atBottom)
        armed = down || up
    }

    fun release(): Boolean {
        val fire = armed
        cancel()
        return fire
    }

    fun cancel() {
        active = false
        armed = false
        top.anchored = false
        bottom.anchored = false
    }

    private inner class Edge(private val direction: Int) {
        var anchored = false
        private var anchorX = 0f
        private var anchorY = 0f

        fun update(x: Float, y: Float, atEdge: Boolean): Boolean {
            if (atEdge && !anchored) {
                anchorX = x
                anchorY = y
            }
            anchored = atEdge
            val distance = direction * (y - anchorY)
            return anchored && distance > threshold && distance > abs(x - anchorX)
        }
    }
}
