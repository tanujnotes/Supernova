package com.supernova.launcher.data

internal object DockIcons {
    fun swapIntoDock(current: LauncherModel, moving: LauncherItem, rank: Int): LauncherModel {
        val swapTarget = current.items.firstOrNull {
            it.container == ContainerType.DOCK && it.rank == rank && it.id != moving.id
        }
        // The icon in the slot trades places with the one dropped on it,
        // wherever that came from: another dock slot, a page cell (free
        // now), or a folder, whose place it takes. Only the page cell is
        // the dragged item's page and cell; a dock or folder item's are
        // left over from long ago and may overlap or no longer exist.
        if (swapTarget != null && moving.container == ContainerType.FOLDER &&
            !(moving.folderId?.let { NestedFolders.canHold(current.items, it, swapTarget) } ?: false)
        ) {
            // The slot's folder can't go where the item came from (into
            // itself): leave both where they are.
            return current
        }
        val moved = current.copy(
            items = current.items.map {
                when {
                    it.id == moving.id -> it.copy(
                        container = ContainerType.DOCK,
                        workspaceX = null,
                        workspaceY = null,
                        rank = rank,
                        folderId = null
                    )
                    it.id == swapTarget?.id -> displaced(it, moving)
                    else -> it
                }
            }
        )
        // Out of a folder into an empty slot leaves the folder an app
        // short. A trade puts the slot's icon in the app's place, and
        // the folder stays as full as it was.
        return if (moving.container == ContainerType.FOLDER && swapTarget == null) {
            LauncherRepository.withSparseFolderDissolved(moved, moving.folderId)
        } else {
            moved
        }
    }

    private fun displaced(item: LauncherItem, moving: LauncherItem) = when (moving.container) {
        ContainerType.DOCK -> item.copy(rank = moving.rank)
        ContainerType.FOLDER -> item.copy(
            container = ContainerType.FOLDER,
            folderId = moving.folderId,
            workspaceX = null,
            workspaceY = null,
            rank = moving.rank
        )
        else -> item.copy(
            container = ContainerType.WORKSPACE,
            page = moving.page,
            cellX = moving.cellX,
            cellY = moving.cellY,
            workspaceX = moving.workspaceX,
            workspaceY = moving.workspaceY,
            rank = 0,
            folderId = null
        )
    }
}
