package com.supernova.launcher.data

// A home or dock folder moved into the drawer, as a drawer folder (on the
// main list, or held by a tab) or as a tab of its own. Its apps become the
// group's members, and each folder inside it (#369) a drawer folder the group
// holds (#229), to any depth (#420). Anything a drawer group can't hold
// (shortcuts, contacts, activities, launcher actions) stays behind on the
// home screen, in its own folder while two or more are left, else in that
// folder's place.
object FolderToDrawer {
    // The items a drawer group can hold as apps: launchable apps, keyed as
    // the drawer keys them ("serial/package/class").
    private fun isMovable(item: LauncherItem): Boolean =
        item.itemType == ItemType.APP && item.packageName != null && item.className != null

    fun movable(items: List<LauncherItem>): List<LauncherItem> = items.filter(::isMovable)

    fun memberKey(item: LauncherItem): String = "${item.userSerial}/${item.packageName}/${item.className}"

    // The group's name: the folder's own, never blank ([unnamed] then) and
    // never a '|' (the storage separator). Another group may have it too.
    fun groupName(label: String, unnamed: String): String = label.trim().replace('|', '/').ifEmpty { unnamed }

    // The whole move on the home screen's side: its layout afterwards, the
    // groups for the drawer, and what its Undo needs. Null when the folder is
    // gone, or holds no app at any level.
    fun moved(
        current: LauncherModel,
        folderId: String,
        target: DrawerTarget,
        unnamed: String,
        newId: () -> String
    ): MovedFolder? {
        val type = if (target == DrawerTarget.OwnTab) DrawerGroupType.TAB else DrawerGroupType.FOLDER
        val groups = current.items.firstOrNull { it.id == folderId && it.itemType == ItemType.FOLDER }
            ?.let { Groups(current.items, unnamed, newId).of(it, type) }
        if (groups.isNullOrEmpty()) return null
        val after = homeAfterMove(current, folderId)
        val kept = after.items.associateBy { it.id }
        val leaves = NestedFolders.leaves(current.items, folderId)
        val move = FolderMove(
            items = current.items.filter { kept[it.id] != it },
            leftBehind = leaves.size - movable(leaves).size,
            groupIds = groups.mapTo(linkedSetOf()) { it.id }
        )
        return MovedFolder(after, groups, move)
    }

    private class Groups(
        private val items: List<LauncherItem>,
        private val unnamed: String,
        private val newId: () -> String
    ) {
        // The folder as a group, then the folders inside it as drawer
        // folders. A folder with no app at any level makes no group, as the
        // drawer would never show it. path: the folders on the way down, so a
        // loop in a damaged model ends.
        fun of(
            folder: LauncherItem,
            type: DrawerGroupType,
            path: Set<String> = setOf(folder.id)
        ): List<DrawerGroup> {
            val keys = linkedSetOf<String>()
            val inside = mutableListOf<DrawerGroup>()
            for (item in NestedFolders.members(items, folder.id).sortedBy { it.rank }) {
                if (isMovable(item)) {
                    keys.add(memberKey(item))
                } else if (item.itemType == ItemType.FOLDER && item.id !in path) {
                    val nested = of(item, DrawerGroupType.FOLDER, path + item.id)
                    if (nested.isEmpty()) continue
                    keys.add(TabFolders.keyOf(nested.first().id))
                    inside.addAll(nested)
                }
            }
            return if (keys.isEmpty()) emptyList() else listOf(group(folder, type, keys)) + inside
        }

        private fun group(folder: LauncherItem, type: DrawerGroupType, keys: Set<String>): DrawerGroup {
            val asFolder = type == DrawerGroupType.FOLDER
            val packIcon = asFolder && folder.customIconPack != null && folder.customIconName != null
            return DrawerGroup(
                name = groupName(folder.label, unnamed),
                members = keys,
                memberOrder = if (asFolder) keys.toList() else emptyList(),
                type = type,
                // As New tab and New folder start: the apps leave the main list.
                keepInMain = false,
                iconPack = folder.customIconPack.takeIf { packIcon },
                iconName = folder.customIconName.takeIf { packIcon },
                iconBase64 = folder.iconBase64.takeIf { asFolder && !packIcon },
                iconRaw = asFolder && folder.iconRaw,
                id = newId(),
                hideLabel = asFolder && folder.hideLabel
            )
        }
    }

    // The stored groups with the moved folder's added (its own first); the
    // tab it was put in holds it, and it holds the ones inside it.
    fun withGroupsAdded(
        stored: List<DrawerGroup>,
        added: List<DrawerGroup>,
        target: DrawerTarget
    ): List<DrawerGroup> {
        val holder = (target as? DrawerTarget.InTab)?.tab
        val held = stored.map { other ->
            if (other.id == holder && other.type == DrawerGroupType.TAB) {
                other.copy(members = other.members + TabFolders.keyOf(added.first().id))
            } else {
                other
            }
        }
        return held + added
    }

    // Undo's side of the drawer: the move's groups go, and their places in
    // any tab or folder.
    fun withGroupsRemoved(stored: List<DrawerGroup>, ids: Set<String>): List<DrawerGroup> =
        ids.fold(stored.filterNot { it.id in ids }, TabFolders::forgotten)

    // The home screen after the move: the moved apps go, at every level, and
    // each folder with nothing else in it. A folder something stayed behind
    // in keeps it, or gives way to it when only one is left - and so does a
    // folder the moved one was taken out of.
    fun homeAfterMove(current: LauncherModel, folderId: String): LauncherModel {
        val contents = NestedFolders.contents(current.items, folderId)
        val moved = movable(contents).mapTo(mutableSetOf()) { it.id }
        if (moved.isEmpty()) return current
        val folders = contents.filter { it.itemType == ItemType.FOLDER }.map { it.id } + folderId
        val emptied = folders.filter { id -> NestedFolders.leaves(current.items, id).all { it.id in moved } }
        val gone = moved + emptied
        val shrunk = current.items
            .filter { it.id in gone && it.container == ContainerType.FOLDER }
            .mapNotNullTo(mutableSetOf()) { it.folderId } - gone
        var next = current.copy(items = current.items.filterNot { it.id in gone })
        // Innermost first: a folder that gives way changes what its own
        // folder holds.
        shrunk.sortedByDescending { NestedFolders.holders(next.items, it).size }
            .forEach { next = LauncherRepository.withSparseFolderDissolved(next, it) }
        return next
    }
}

// Where a moved folder goes: a drawer folder on the main (All) list or held
// by a tab (its id), or a tab of its own.
sealed interface DrawerTarget {
    data object MainList : DrawerTarget

    data class InTab(val tab: String, val label: String = tab) : DrawerTarget

    data object OwnTab : DrawerTarget
}

// A move ready to be saved, both sides in one write.
class MovedFolder(val home: LauncherModel, val groups: List<DrawerGroup>, val move: FolderMove)

// One move, for its Undo: every home item it removed or changed, as it was,
// how many shortcuts stayed on the home screen, and the new groups' ids.
class FolderMove(val items: List<LauncherItem>, val leftBehind: Int, val groupIds: Set<String>)
