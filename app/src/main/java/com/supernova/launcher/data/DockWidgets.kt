package com.supernova.launcher.data

import kotlin.math.abs

// Dock ranks count whole slots from the start of each page. A widget owns
// its first rank and every slot up to the end of its span, on one row.
internal object DockWidgets {
    fun width(item: LauncherItem): Int {
        val units = if (item.halfCells) 2 else 1
        return if (item.spanY in 1..units) (item.spanX + units - 1) / units else 0
    }

    fun covers(model: LauncherModel, rank: Int): Boolean = model.items.any {
        it.container == ContainerType.DOCK && it.itemType == ItemType.WIDGET && rank in it.rank until it.rank + it.spanX
    }

    // Keep neighbours in order. Try each split around the drop, pushing
    // only as far as necessary, and use the one that moves them least.
    fun place(model: LauncherModel, widget: LauncherItem, rank: Int, count: Int): LauncherModel? {
        val width = width(widget)
        if (rank < 0 || width !in 1..count || rank % count + width > count) return null
        val base = rank - rank % count
        val page = base until base + count
        val others = model.items.filter {
            it.container == ContainerType.DOCK && it.id != widget.id && it.rank in page
        }.sortedBy { it.rank }
        val shifts = (0..others.size).mapNotNull { split(others, it, rank, width, page) }.minByOrNull { moved ->
            others.sumOf { abs((moved[it.id] ?: it.rank) - it.rank) }
        }
        return shifts?.let { applyShifts(model, widget, rank, width, it) }
    }

    private fun applyShifts(
        model: LauncherModel, widget: LauncherItem, rank: Int, width: Int, shifts: Map<String, Int>
    ): LauncherModel {
        val docked = widget.copy(
            container = ContainerType.DOCK, rank = rank, folderId = null,
            workspaceX = null, workspaceY = null, cellX = 0, cellY = 0,
            spanX = width, spanY = 1, halfCells = false
        )
        val items = model.items.map {
            if (it.id == widget.id) docked else shifts[it.id]?.let { rank -> it.copy(rank = rank) } ?: it
        }
        return model.copy(items = if (model.items.any { it.id == widget.id }) items else items + docked)
    }

    private fun split(
        others: List<LauncherItem>, at: Int, rank: Int, width: Int, page: IntRange
    ): Map<String, Int>? {
        val moved = mutableMapOf<String, Int>()
        var edge = rank
        for (i in at - 1 downTo 0) {
            val item = others[i]
            edge = minOf(item.rank, edge - item.spanX)
            if (edge < page.first) return null
            if (edge != item.rank) moved[item.id] = edge
        }
        edge = rank + width
        for (i in at until others.size) {
            val item = others[i]
            val start = maxOf(edge, item.rank)
            edge = start + item.spanX
            if (start != item.rank) moved[item.id] = start
        }
        return moved.takeIf { edge <= page.last + 1 }
    }

    fun room(model: LauncherModel, id: String, rank: Int, width: Int, count: Int): WorkspaceGeometry.ResizeRoom {
        val base = rank - rank % count
        var left = base
        var right = base + count
        for (item in model.items) {
            if (item.container != ContainerType.DOCK || item.id == id || item.rank !in base until base + count) continue
            if (item.rank < rank) left = maxOf(left, item.rank + item.spanX) else right = minOf(right, item.rank)
        }
        return WorkspaceGeometry.ResizeRoom(rank - left, 0, right - rank - width, 0)
    }

    fun resized(
        model: LauncherModel, widget: LauncherItem, rect: WorkspaceGeometry.CellRect, count: Int
    ): LauncherModel? {
        val base = widget.rank - widget.rank % count
        val rank = base + rect.left.toInt()
        val width = (rect.right - rect.left).toInt()
        val inRow = rect.top == 0f && rect.bottom == 1f && rect.left >= 0 && rect.right <= count
        val whole = rect.left == rect.left.toInt().toFloat() && rect.right == rect.right.toInt().toFloat()
        val room = room(model, widget.id, rank, width, count)
        val fits = width >= 1 && room.left >= 0 && room.right >= 0
        if (!inRow || !whole || !fits) return null
        return model.copy(items = model.items.map {
            if (it.id == widget.id) it.copy(rank = rank, spanX = width) else it
        })
    }
}

// Undo reserves complete runs as it puts the removed items back.
internal class DockSpace(model: LauncherModel, private val slots: Int, private val count: Int = slots) {
    private val taken = model.items.filter { it.container == ContainerType.DOCK }
        .flatMapTo(mutableSetOf()) { it.rank until it.rank + it.spanX }

    fun reserve(item: LauncherItem): Int? {
        fun fits(rank: Int) = rank in 0 until slots && rank % count + item.spanX <= count &&
            (rank until rank + item.spanX).none { it in taken }
        val rank = item.rank.takeIf(::fits) ?: (0 until slots).firstOrNull(::fits) ?: return null
        taken.addAll(rank until rank + item.spanX)
        return rank
    }
}
