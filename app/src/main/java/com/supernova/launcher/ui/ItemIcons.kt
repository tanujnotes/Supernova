package com.supernova.launcher.ui

import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Process
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.toDrawable
import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.ArtUse
import com.supernova.launcher.data.ContainerType
import com.supernova.launcher.data.CustomShapeSpec
import com.supernova.launcher.data.IconThread
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.GalleryIconCodec
import com.supernova.launcher.data.GroupPick
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.isLargeIcon
import com.supernova.launcher.gesture.ActionShortcut
import com.supernova.launcher.notification.BadgeTarget
import com.supernova.launcher.notification.SupernovaNotificationListener
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId

// The icons the launcher draws beyond an app's own: a folder's preview (or
// the picture or pack icon picked for it), a shortcut's stored picture, and
// the notification badge over any of them. One place for the home screen,
// the dock, the drawer and the folders opened from them, so the appearance
// settings (shape, outline, badge style) apply the same everywhere. Reads
// the settings as they stand at each call.
class ItemIcons(private val context: Context, private val viewModel: LauncherViewModel) {

    // Dynamic badges' pictures, rendered once per notification.
    private val badgeFaces by lazy { BadgeFaces(context.applicationContext) }

    // A home, dock or folder item's: an app shortcut's counts only the
    // notifications about it (#388).
    fun withBadge(icon: Drawable?, item: LauncherItem): Drawable? =
        withBadge(icon, item.packageName, item.className, item.userSerial, item.shortcutId)

    // The badge, over the icon greyed first when the app is paused
    // (PausedIcon): every caller (home, dock, drawer, folders) gets both.
    fun withBadge(
        icon: Drawable?,
        packageName: String?,
        className: String?,
        userSerial: Long,
        shortcutId: String? = null
    ): Drawable? {
        val shown = PausedIcon.of(icon, viewModel.state.value, userSerial, packageName)
        val prefs = viewModel.state.value.prefs
        val badges = SupernovaNotificationListener.badgeState.value
        val target = packageName
            ?.takeIf { prefs.badges && badgeAllowed(prefs, it, className, userSerial) }
            ?.let { badgeTarget(it, userSerial, shortcutId) }
        val count = target?.let(badges::count) ?: 0
        if (shown == null || packageName == null || count <= 0) return shown
        // The icon's dominant color, computed and cached at render time: what
        // Dots are colored with and what a picture-less Dynamic badge falls
        // back to. Before the first render the badge color stands in.
        val iconColor = viewModel.appCatalog().dominantColorFor(userSerial, packageName, className)
        val face = if (BadgeStyle.effective(prefs) == BadgeStyle.DYNAMIC) {
            target?.let(badges::face)?.let {
                badgeFaces.bitmapFor(it, iconColor ?: BadgeDrawable.DEFAULT_BADGE_COLOR)
            }
        } else {
            null
        }
        return BadgeLook(prefs, context.resources.displayMetrics.density).wrap(shown, count, iconColor, face)
    }

    // Per-app badge filter: an empty set badges everything.
    private fun badgeAllowed(
        prefs: LauncherPrefs,
        packageName: String,
        className: String?,
        userSerial: Long
    ): Boolean = prefs.badgeApps.isEmpty() || "$userSerial/$packageName/${className.orEmpty()}" in prefs.badgeApps

    private fun badgeTarget(packageName: String, userSerial: Long, shortcutId: String?): BadgeTarget {
        val user = viewModel.appCatalog().userForSerial(userSerial) ?: Process.myUserHandle()
        return BadgeTarget("${user.hashCode()}/$packageName", shortcutId)
    }

    // Summed unread count over a folder's members, honoring the badge
    // allowlist; 0 unless folder badges are on.
    fun folderBadgeCount(folder: LauncherItem): Int {
        val prefs = viewModel.state.value.prefs
        if (!prefs.badges || !prefs.folderBadges) return 0
        val targets = viewModel.folderLeaves(folder.id).mapNotNull { member ->
            member.packageName
                ?.takeIf { badgeAllowed(prefs, it, member.className, member.userSerial) }
                ?.let { badgeTarget(it, member.userSerial, member.shortcutId) }
        }
        return SupernovaNotificationListener.badgeState.value.sum(targets)
    }

    // Wraps an icon in a badge with a known count. Folders have no single
    // app, so a Dynamic badge is a dot in the badge color there.
    fun badgeDrawable(icon: Drawable, count: Int): Drawable =
        BadgeLook(viewModel.state.value.prefs, context.resources.displayMetrics.density).wrap(icon, count)

    // A drawer folder's icon with its members' summed count, when folder
    // badges are on.
    fun withFolderBadge(
        icon: Drawable,
        members: List<LaunchableApp>
    ): Drawable {
        val prefs = viewModel.state.value.prefs
        if (!prefs.badges || !prefs.folderBadges) return icon
        val targets = members.mapNotNull { app ->
            if (badgeAllowed(prefs, app.packageName, app.className, app.userSerial)) {
                badgeTarget(app.packageName, app.userSerial, null)
            } else {
                null
            }
        }
        val count = SupernovaNotificationListener.badgeState.value.sum(targets)
        return if (count > 0) badgeDrawable(icon, count) else icon
    }

    // An app's icon for a bind on the main thread: from the cache, or null
    // with its render queued on the icon thread. Folder previews, drawer
    // folders and the drawer's top row rendered their misses right on the
    // main thread - after a restart, or once the cache had dropped them.
    fun cachedOrLater(app: LaunchableApp, edit: AppOverride? = null, late: LateIcons): Drawable? =
        viewModel.appCatalog().cachedIcon(app, edit) ?: run {
            late.add(app, edit)
            null
        }

    // The icons a bind found missing; start() renders them on the icon
    // thread and runs onReady (main thread) once they are in the cache, for
    // the caller to draw again.
    class LateIcons {
        private val wanted = mutableListOf<Pair<LaunchableApp, AppOverride?>>()

        fun add(app: LaunchableApp, edit: AppOverride?) {
            wanted += app to edit
        }

        // True when there was anything to render.
        fun start(catalog: com.supernova.launcher.data.AppCatalog, onReady: () -> Unit): Boolean {
            IconThread.renderAll(catalog, wanted.toList(), onReady)
            return wanted.isNotEmpty()
        }
    }

    // A custom icon is fitted to the icon shape like any other, unless its
    // Edit has Reshape off: then it is drawn as it is. With `onLate`, member
    // icons not yet rendered leave their place empty and render off the main
    // thread; onLate runs once they are in, for the caller to draw it again.
    // pendingAsNull: null instead of a preview with gaps while members are
    // still to come, for a caller with an older picture to show meanwhile.
    fun folderPreviewDrawable(
        folder: LauncherItem,
        onLate: (() -> Unit)? = null,
        pendingAsNull: Boolean = false
    ): Drawable? {
        customFolderIcon(
            folder.iconBase64, folder.customIconPack, folder.customIconName, folder.iconRaw,
            use = if (folder.isLargeIcon) ArtUse.LARGE_FOLDER else ArtUse.FOLDER
        )
            ?.let { return it }
        val late = onLate?.let { LateIcons() }
        val first = if (folder.swipeToOpen) viewModel.folderFirstMember(folder.id) else null
        val icon = if (first != null) {
            firstItemCover(first, onLate, late)
        } else {
            composedFolderIcon(
                previewMembers(viewModel.folderMembers(folder.id)).mapNotNull { member ->
                    if (member.itemType == ItemType.FOLDER) {
                        innerFolderIcon(member, onLate, late)
                    } else {
                        pausedMember(member, previewMemberIcon(member, onLate, late))
                    }
                },
                large = folder.isLargeIcon,
                defaultColor = folderPlate(folder.container)
            )
        }
        val pending = onLate != null && late?.start(viewModel.appCatalog(), onLate) == true
        return if (pending && pendingAsNull) null else icon
    }

    // A folder inside the previewed one (#369) takes its place as its own
    // icon, drawn from its apps alone: its own folders leave empty places,
    // so a preview never goes more than a level deeper.
    private fun innerFolderIcon(folder: LauncherItem, onLate: (() -> Unit)?, late: LateIcons?): Drawable =
        customFolderIcon(
            folder.iconBase64, folder.customIconPack, folder.customIconName, folder.iconRaw, use = ArtUse.FOLDER
        ) ?: composedFolderIcon(
            previewMembers(viewModel.folderMembers(folder.id)).mapNotNull { member ->
                if (member.itemType == ItemType.FOLDER) {
                    emptySlot()
                } else {
                    pausedMember(member, previewMemberIcon(member, onLate, late))
                }
            }
        )

    // A swipe-to-open folder's tap opens its first item, so with no icon of
    // its own it looks like that item: its icon as it would show on home
    // (pack, mask and its own Edit), with no folder plate (#474). A copy,
    // since a caller may size it and the cache's instance is shared.
    private fun firstItemCover(first: LauncherItem, onLate: (() -> Unit)?, late: LateIcons?): Drawable? {
        val icon = if (first.itemType == ItemType.FOLDER) {
            innerFolderIcon(first, onLate, late)
        } else {
            pausedMember(first, previewMemberIcon(first, onLate, late))
        }
        return icon?.let { it.constantState?.newDrawable(context.resources)?.mutate() ?: it }
    }

    private fun pausedMember(member: LauncherItem, icon: Drawable?): Drawable? =
        PausedIcon.of(icon, viewModel.state.value, member.userSerial, member.packageName)

    // One member's place in a folder preview: rendered now without `late`,
    // else from the cache or an empty place while it renders.
    private fun previewMemberIcon(member: LauncherItem, onLate: (() -> Unit)?, late: LateIcons?): Drawable? {
        val shortcut = member.itemType == ItemType.SHORTCUT
        val look = when {
            !shortcut -> null
            onLate == null -> ShortcutLook(intentItemIcon(member))
            else -> shortcutLook(member, onLate)
        }
        return when {
            shortcut && look == null -> emptySlot()
            look?.icon != null -> look.icon
            else -> appMemberIcon(member, late)
        }
    }

    // A member's app icon (a shortcut's app, for one with no icon of its own).
    private fun appMemberIcon(member: LauncherItem, late: LateIcons?): Drawable? {
        val app = member.packageName?.let { pkg ->
            member.className?.let { LaunchableApp(pkg, it, member.label, member.userSerial) }
        } ?: return null
        return if (late == null) {
            viewModel.appCatalog().iconFor(app, member.appEdit)
        } else {
            cachedOrLater(app, member.appEdit, late) ?: emptySlot()
        }
    }

    // A folder inside it (#229) takes its place in the preview as its own
    // icon, drawn from its apps alone (nested false): a preview never goes
    // deeper. `onLate` as for folderPreviewDrawable.
    fun drawerFolderIcon(
        group: DrawerGroup,
        members: List<LaunchableApp>,
        nested: Boolean = true,
        onLate: (() -> Unit)? = null
    ): Drawable {
        // A drawer folder's icon is built once for what it draws from: a tab
        // switch built every folder's icon again, its plate painted afresh.
        // Its plate and outline colors come from the resolved style, which
        // the dark or light theme and the wallpaper's palette move too.
        val state = viewModel.state.value
        val styles = Styles.resolve(context, state.prefs)
        val folderLook = styles.of(SurfaceId.FOLDER)
        val drawerPlate = defaultPlate(styles.of(SurfaceId.DRAWER).surface)
        val key = "${group.hashCode()}|${members.hashCode()}|$nested|${state.iconGeneration}|" +
            "${state.prefs.hashCode()}|${state.pausedApps.hashCode()}|" +
            "${viewModel.drawerGroups().hashCode()}|${folderLook.surface}|${folderLook.accent}|$drawerPlate"
        drawerFolderIcons.get(key)?.let { return it }
        val late = onLate?.let { LateIcons() }
        val icon = drawerFolderIcon(group, members, nested, late, drawerPlate)
        val pending = onLate != null && late?.start(viewModel.appCatalog(), onLate) == true
        // One with members still to come is built again when they are.
        if (!pending) drawerFolderIcons.put(key, icon)
        return icon
    }

    private val drawerFolderIcons = android.util.LruCache<String, Drawable>(DRAWER_FOLDER_ICONS)

    private fun drawerFolderIcon(
        group: DrawerGroup,
        members: List<LaunchableApp>,
        nested: Boolean,
        late: LateIcons?,
        drawerPlate: Int
    ): Drawable =
        customFolderIcon(group.iconBase64, group.iconPack, group.iconName, group.iconRaw, use = ArtUse.FOLDER)
            ?: composedFolderIcon(
                previewMembers(
                    viewModel.drawerFolderContents(group, members, nested)
                ).mapNotNull { pick ->
                    when (pick) {
                        is GroupPick.App -> PausedIcon.of(
                            if (late == null) {
                                viewModel.appCatalog().iconFor(pick.app)
                            } else {
                                cachedOrLater(pick.app, late = late) ?: emptySlot()
                            },
                            viewModel.state.value, pick.app.userSerial, pick.app.packageName
                        )
                        is GroupPick.Folder ->
                            drawerFolderIcon(
                                pick.group, viewModel.drawerFolderApps(pick.group), false, late, drawerPlate
                            )
                    }
                },
                defaultColor = drawerPlate
            )

    // A member's place in a preview while its icon renders.
    private fun emptySlot(): Drawable = android.graphics.Color.TRANSPARENT.toDrawable()

    // The members a folder's preview draws: the window's own order, picked
    // as the window lays them out (FolderPreviewPick). The dense styles
    // (3x3, dense ring) show up to nine.
    private fun <T> previewMembers(members: List<T>): List<T> {
        val prefs = viewModel.state.value.prefs
        val columns = FolderPopup.columnsFor(
            context, members.size, prefs.folderColumns, prefs.folderMode == FolderMode.IMMERSIVE,
            if (prefs.folderMatchDesktop) prefs.iconScale else prefs.folderIconScale
        )
        return FolderPreviewPick.shown(
            members, columns, prefs.folderPreviewStyle, prefs.folderPrioritizeFirst, PREVIEW_MEMBERS
        )
    }

    fun customFolderIcon(
        photo: String?,
        pack: String?,
        name: String?,
        raw: Boolean,
        use: ArtUse = ArtUse.SHORTCUT
    ): Drawable? {
        val catalog = viewModel.appCatalog()
        val picture = photo?.takeIf { it.isNotEmpty() }
            ?.let { GalleryIconCodec.decode(it) }
        return when {
            picture != null -> (if (raw) null else catalog.renderPickedPicture(picture, use))
                ?: picture.toDrawable(context.resources)
            pack == null || name == null -> null
            raw -> catalog.packDrawable(pack, name)
            else -> catalog.renderPackDrawable(pack, name, use)
        }
    }

    // A wallpaper read crosses into the system. Share it across folder binds.
    private var wallpaper: Int? = null

    fun onWallpaperChanged(color: Int?) {
        wallpaper = color
    }

    private fun defaultPlate(surface: Int): Int = FolderIconDrawable.defaultPlate(surface) {
        wallpaper ?: FolderIconDrawable.wallpaperColor(context).also { wallpaper = it }
    }

    private fun folderPlate(container: ContainerType): Int {
        val prefs = viewModel.state.value.prefs
        val surface = when {
            container == ContainerType.DOCK && prefs.dockBgStyle != DockBgStyle.NONE -> SurfaceId.DOCK
            container == ContainerType.FOLDER -> SurfaceId.FOLDER
            else -> return defaultPlate(0)
        }
        return defaultPlate(Styles.resolve(context, prefs).of(surface).surface)
    }

    // The one FolderIconDrawable factory: workspace/dock previews and drawer
    // folder entries all run through it so the folder-icon appearance prefs
    // (shape, outline, clip, window color) apply everywhere.
    private fun composedFolderIcon(
        icons: List<Drawable>,
        large: Boolean = false,
        defaultColor: Int = defaultPlate(0)
    ): Drawable {
        val prefs = viewModel.state.value.prefs
        val resolvedFolder = Styles.resolve(context, prefs).of(SurfaceId.FOLDER)
        return FolderIconDrawable(
            // The preview draws members at mini-cell bounds. The cache hands
            // out shared instances, and a Drawable has exactly one bounds -
            // mutating the shared one shrinks the same icon in the drawer.
            icons.take(PREVIEW_MEMBERS).map { icon ->
                icon.constantState?.newDrawable(context.resources)?.mutate() ?: icon
            },
            viewModel.appCatalog().folderIconSize(large),
            style = prefs.folderPreviewStyle,
            plateColor = FolderIconDrawable.plateColor(
                prefs.folderMatchWindowColor, prefs.folderPlateColor, resolvedFolder.surface, defaultColor
            ),
            shape = FolderIconDrawable.plateShape(prefs.folderIconShape, prefs),
            customSpec = CustomShapeSpec.decode(prefs.iconShapeCustom),
            outlineColor = if (prefs.folderIconOutline) resolvedFolder.accent else 0,
            outlineWidthPx = 2f * context.resources.displayMetrics.density,
            prioritizeFirst = prefs.folderPrioritizeFirst,
            glass = FolderIconDrawable.glassFor(prefs),
            shadow = prefs.iconShadow
        )
    }

    // A shortcut's icon (intentItemIcon) for a bind on the main thread: from
    // a cache, or null while it renders on the icon thread, when `onLate`
    // runs. Decoding and drawing its stored picture on every page bind used
    // the main thread. `icon` null: the shortcut has none of its own, and
    // the app's stands in.
    class ShortcutLook(val icon: Drawable?)

    private val shortcutLooks = android.util.LruCache<String, ShortcutLook>(SHORTCUT_LOOKS)

    fun shortcutLook(item: LauncherItem, onLate: () -> Unit): ShortcutLook? {
        val key = listOf(
            item.id, viewModel.state.value.iconGeneration, item.iconBase64?.hashCode(), item.shortcutEdit,
            item.customIconPack, item.customIconName, item.iconRaw, item.intentUri
        ).joinToString("|")
        shortcutLooks.get(key)?.let { return it }
        IconThread.renderAll(
            listOf {
                val look = ShortcutLook(intentItemIcon(item))
                shortcutLooks.put(key, look)
                // Non-null, so onLate runs for a shortcut with no icon too.
                look.icon ?: emptySlot()
            },
            onLate
        )
        return null
    }

    // Icon for a SHORTCUT item carrying an intentUri: a launcher-action tile by
    // action, or the snapshot icon activities/legacy shortcuts stored. Null for
    // a plain app shortcut, which falls back to the app's own icon. An icon
    // picked in the shortcut's Edit, or its picture in the shape and style
    // picked there, outranks both, drawn as an app's is.
    fun intentItemIcon(item: LauncherItem): Drawable? {
        val catalog = viewModel.appCatalog()
        if (item.shortcutEdit != null) {
            val own = item.iconBase64?.takeIf { it.isNotEmpty() }?.let { GalleryIconCodec.decode(it) }
            catalog.renderShortcutIcon(item, own)?.let { return it }
        }
        item.intentUri?.let { uri ->
            ActionShortcut.decode(uri)?.let { binding ->
                customFolderIcon(item.iconBase64, item.customIconPack, item.customIconName, item.iconRaw)
                    ?.let { return it }
                AppCompatResources.getDrawable(context, ActionIcons.of(binding.action))?.let {
                    return catalog.renderActionTile(it)
                }
            }
        }
        val stored = item.iconBase64?.takeIf { it.isNotEmpty() }
            ?.let { GalleryIconCodec.decode(it) } ?: return null
        return if (item.shortcutId != null) {
            catalog.renderShortcutItem(item, stored)
        } else {
            catalog.renderThemedDrawable(stored.toDrawable(context.resources))
        }
    }

    private companion object {
        // The dense preview styles (3x3, dense ring) show up to nine members.
        const val PREVIEW_MEMBERS = 9

        // Drawer folder icons kept, across tabs.
        const val DRAWER_FOLDER_ICONS = 32

        // Shortcut icons kept: a few home screens' worth.
        const val SHORTCUT_LOOKS = 128
    }
}
