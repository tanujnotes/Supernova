package com.supernova.launcher.data

// A drawer folder copied to the home screen or the dock. The drawer folders
// inside it (#229) come along as folders inside the copy (#369), each with
// its name, icon and contents, to any depth (#420). One that several folders
// hold is copied into each: a home folder sits in one place only.
object FolderFromDrawer {
    // What the copy holds: what the group's card shows (its apps and folders,
    // in order), and in each folder what its own card shows. A folder already
    // on the way down, from a loop a backup brought in, is left out, and so
    // is one left with nothing in it.
    fun contents(group: DrawerGroup, shown: (DrawerGroup) -> List<GroupPick>): List<FolderCopy> =
        contents(group, setOf(group.id), shown)

    private fun contents(
        group: DrawerGroup,
        path: Set<String>,
        shown: (DrawerGroup) -> List<GroupPick>
    ): List<FolderCopy> = shown(group).mapNotNull { pick ->
        when (pick) {
            is GroupPick.App -> FolderCopy.App(pick.app)
            is GroupPick.Folder -> pick.group.takeIf { it.id !in path }
                ?.let { FolderCopy.Folder(it, contents(it, path + it.id, shown)) }
                ?.takeIf { it.contents.isNotEmpty() }
        }
    }

    // The contents as items of the placed folder, every level of them.
    fun items(folderId: String, contents: List<FolderCopy>, newId: () -> String): List<LauncherItem> =
        contents.flatMapIndexed { rank, copy ->
            val item = LauncherItem(
                id = newId(), itemType = ItemType.FOLDER, container = ContainerType.FOLDER,
                folderId = folderId, rank = rank
            )
            when (copy) {
                is FolderCopy.App -> listOf(
                    item.copy(
                        itemType = ItemType.APP,
                        label = copy.app.label,
                        packageName = copy.app.packageName,
                        className = copy.app.className,
                        userSerial = copy.app.userSerial
                    )
                )
                is FolderCopy.Folder ->
                    listOf(
                        copy.group.withIconOn(
                            item.copy(label = copy.group.name, hideLabel = copy.group.hideLabel)
                        )
                    ) + items(item.id, copy.contents, newId)
            }
        }
}

// One thing a drawer folder's copy holds: an app, or a folder with its own.
sealed interface FolderCopy {
    data class App(val app: LaunchableApp) : FolderCopy

    data class Folder(val group: DrawerGroup, val contents: List<FolderCopy>) : FolderCopy
}
