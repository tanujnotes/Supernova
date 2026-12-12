package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.supernova.launcher.data.AppCatalog
import com.supernova.launcher.data.ItemType
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherItem
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.databinding.ItemIconBinding

class FolderMemberAdapter(
    private val appCatalog: AppCatalog,
    private val showLabels: Boolean,
    private val labelPrefs: LauncherPrefs? = null,
    // folderIconScale (or iconScale when folderMatchDesktop), resolved by the
    // caller like the drawer's scale. FolderPopup widens its cells with it.
    val iconScale: Float = 1f,
    private val onClick: (LauncherItem) -> Unit,
    private val onLongPress: (View, LauncherItem) -> Unit
) : RecyclerView.Adapter<FolderMemberAdapter.MemberViewHolder>() {

    private val items = mutableListOf<LauncherItem>()

    // The host's notification badge, as on the home screen and in the
    // drawer; set before the first bind.
    var decorateIcon: (Drawable?, LauncherItem) -> Drawable? = { icon, _ -> icon }

    // A member shortcut's own stored picture, as the home screen draws it;
    // null falls back to its app's icon. Set before the first bind.
    var shortcutIcon: (LauncherItem) -> Drawable? = { null }

    // Tile width in px, set by FolderPopup from the grid width and column
    // count. A fixed width (not match_parent) keeps horizontal paging at
    // `columns` tiles per page; 0 falls back to match_parent.
    var cellWidthPx: Int = 0

    // A home or dock folder's member swipes (#224): the host attaches its
    // icon-swipe listener to each tile it binds. Unset elsewhere (drawer
    // folders, the private space), where tiles have no swipes.
    var attachSwipe: ((View, LauncherItem) -> Unit)? = null

    // A member's menu rows a screen reader also gets as actions on its tile
    // (IconActions), given the tile they act from.
    var actions: (View, LauncherItem) -> List<IconAction> = { _, _ -> emptyList() }

    // Where a tile's views come from: FolderPopup has some ready.
    var newTile: (ViewGroup) -> ItemIconBinding = { parent ->
        ItemIconBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    }

    // A folder inside was touched or let go of (IconTileLayout.onTouched).
    var onFolderTouched: ((LauncherItem, Boolean) -> Unit)? = null

    // Rebinds the members in place (a badge moved), keeping the list.
    fun refreshIcons() = notifyItemRangeChanged(0, itemCount)

    fun submit(list: List<LauncherItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    // The member being moved inside the folder (FolderReorderDrag): its tile
    // is the empty place the picture will settle into, whichever view
    // happens to hold it.
    var hiddenItemId: String? = null

    val members: List<LauncherItem> get() = items.toList()

    fun positionOf(itemId: String): Int = items.indexOfFirst { it.id == itemId }

    // One member to a new place; the others shift toward the gap, animated.
    fun move(from: Int, to: Int) {
        val reordered = FolderReorderMath.moved(items, from, to)
        if (reordered === items) return
        items.clear()
        items.addAll(reordered)
        notifyItemMoved(from, to)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MemberViewHolder {
        val binding = newTile(parent)
        PressScale.attachIcon(binding.icon)
        // Fill the grid cell so the tile centres in it; the shared item_icon
        // layout wraps its content for the workspace and dock.
        binding.root.layoutParams = binding.root.layoutParams.apply {
            width = if (cellWidthPx > 0) cellWidthPx else ViewGroup.LayoutParams.MATCH_PARENT
        }
        // The grid stretches every tile in a row to the tallest one, and
        // item_icon centres its content: a one-line label's icon sat lower
        // than a two-line neighbour's (#346). Icons share the row's top and
        // labels hang below them, as in the dock.
        binding.root.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        return MemberViewHolder(binding)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: MemberViewHolder, position: Int) {
        holder.bind(items[position])
    }

    inner class MemberViewHolder(private val binding: ItemIconBinding) : RecyclerView.ViewHolder(binding.root) {
        // The box item_icon declares, before a bind has sized it.
        private val baseIconPx = binding.icon.layoutParams.width

        // Only clears a recycled tile's touch listener; the swipe listener
        // attachSwipe sets leaves clicks to the click listener.
        @SuppressLint("ClickableViewAccessibility")
        fun bind(item: LauncherItem) {
            binding.root.alpha = if (item.id == hiddenItemId) 0f else 1f
            bindName(item)
            labelPrefs?.let { LabelStyler.apply(binding.label, it, onWallpaper = false, context = LabelContext.FOLDER) }
            binding.label.visibility =
                if (showLabels && ownEdit(item)?.hideLabel != true) View.VISIBLE else View.GONE
            binding.icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            // Sized, not scaled, as on the desktop: scaleX/scaleY drew a big
            // icon out past its box, where the tile's padding cut it square
            // and the label, drawn after it, covered its bottom. The tile now
            // measures what it draws, so the label sits below the icon. The
            // box stays inside the tile, so more columns than the icons fit
            // shrink them instead of clipping them.
            var box = (baseIconPx * iconScale).toInt()
            val room = cellWidthPx - binding.root.paddingLeft - binding.root.paddingRight
            if (cellWidthPx > 0 && room > 0) box = box.coerceAtMost(room)
            binding.icon.updateLayoutParams { width = box; height = box }
            val app = item.packageName?.let { pkg ->
                item.className?.let { cls -> LaunchableApp(pkg, cls, item.label, item.userSerial) }
            }
            binding.icon.setImageDrawable(
                (shortcutIcon(item) ?: app?.let { appCatalog.iconFor(it, item.appEdit) })
                    ?.let { decorateIcon(it, item) }
                    ?: binding.root.context.getDrawable(com.supernova.launcher.R.drawable.ic_folder)
            )
            // The shown badge's count, said with the name bindName set.
            binding.root.redescribeIcon(binding.icon.drawable)
            binding.icon.foreground = swipeMark(item)
            binding.root.onTouched = if (opensOnTap(item)) {
                { down -> onFolderTouched?.invoke(item, down) }
            } else {
                null
            }
            binding.root.setOnClickListener { onClick(item) }
            binding.root.setOnLongClickListener {
                onLongPress(it, item)
                true
            }
            // A recycled tile drops the last member's swipe first.
            binding.root.setOnTouchListener(null)
            attachSwipe?.invoke(binding.root, item)
            IconActions.attach(binding.root) { actions(binding.root, item) }
        }

        // A member's own Edit, as on the home screen (overrideFor): a
        // shortcut's, or an app copy's. Its Hide label went unread for a
        // shortcut, and a drawer folder's apps carry the drawer's (#493).
        private fun ownEdit(item: LauncherItem) =
            if (item.itemType == ItemType.SHORTCUT) item.shortcutEdit else item.appEdit

        // The label, and what a screen reader says even when it is hidden or
        // blank: a folder inside says "folder" too (#602). An app's own name
        // is from its Edit here.
        private fun bindName(item: LauncherItem) {
            val own = ownEdit(item)?.customLabel
            val name = own ?: item.label
            binding.label.text = own ?: item.shownLabel
            binding.root.describeIcon(name, item.itemType == ItemType.FOLDER, icon = null)
        }

        // A folder opens on a tap, unless it is swipe-to-open: its tap opens
        // its first app, as on home.
        private fun opensOnTap(item: LauncherItem) = item.itemType == ItemType.FOLDER && !item.swipeToOpen

        // The same mark a home icon with a swipe shows, in the folder's
        // label color.
        private fun swipeMark(item: LauncherItem): Drawable? {
            val swipes = item.swipeAction != null || item.swipeActionDown != null ||
                (item.itemType == ItemType.FOLDER && item.swipeToOpen)
            if (!swipes || attachSwipe == null || labelPrefs?.iconSwipeIndicator == false) return null
            return SwipeIndicatorDrawable(binding.root.resources.displayMetrics.density, binding.label.currentTextColor)
        }
    }
}
