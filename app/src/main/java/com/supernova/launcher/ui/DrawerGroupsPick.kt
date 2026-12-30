package com.supernova.launcher.ui

import android.content.Context
import android.view.View
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupType
import com.supernova.launcher.data.GroupPick
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.databinding.SheetAppEditBinding
import com.supernova.launcher.ui.settings.groups.NewGroupSheet

// The Edit sheet's Drawer groups row for an app opened from the drawer: the
// drawer tabs and folders, ticked where the app is in one, so a long-press
// can put an app in a folder without going through the folder's Select
// apps (#169). The ticks are held until the sheet's Save, which writes only
// the groups that changed.
class DrawerGroupsPick(
    private val context: Context,
    private val viewModel: LauncherViewModel,
    private val app: LaunchableApp,
    only: DrawerGroupType? = null
) {
    private val groups = listed(viewModel.drawerGroups()).filter { only == null || it.type == only }
    private val saved = groups.map { viewModel.isPicked(GroupPick.App(app), it) }.toBooleanArray()
    private val ticks = saved.copyOf()

    fun bind(binding: SheetAppEditBinding) {
        if (groups.isEmpty()) return
        binding.drawerGroupsRow.visibility = View.VISIBLE
        render(binding)
        binding.drawerGroupsRow.setOnClickListener {
            showTicks { pending ->
                pending.copyInto(ticks)
                render(binding)
            }
        }
    }

    // The tick list, one row per drawer tab and folder. OK hands back the
    // ticks; Cancel leaves everything as it was. No message under the
    // title: an AlertDialog with one shows it instead of the list.
    private fun showTicks(onOk: (BooleanArray) -> Unit) {
        val labels = groups.map { group ->
            val type = context.getString(
                if (group.type == DrawerGroupType.TAB) R.string.group_type_tab else R.string.folder
            )
            "${group.name} · $type"
        }.toTypedArray()
        val pending = ticks.copyOf()
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.drawer_groups)
            .setMultiChoiceItems(labels, pending) { _, which, checked -> pending[which] = checked }
            .setPositiveButton(android.R.string.ok) { _, _ -> onOk(pending) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        // The tick list's order, as the Drawer groups page lists them: the
        // tabs in the tab bar's order, then the folders in theirs (#571).
        // Tabs and folders share one stored order, so the drawer's own list
        // had them interleaved.
        fun listed(groups: List<DrawerGroup>): List<DrawerGroup> =
            groups.filter { it.type == DrawerGroupType.TAB } + groups.filter { it.type == DrawerGroupType.FOLDER }

        // Only for an app opened from the drawer; a private space app has
        // no drawer groups.
        fun forSheet(
            context: Context,
            viewModel: LauncherViewModel,
            app: LaunchableApp,
            fromDrawer: Boolean,
            binding: SheetAppEditBinding
        ): DrawerGroupsPick? =
            if (!fromDrawer || app.privateSpace) null
            else DrawerGroupsPick(context, viewModel, app).also { it.bind(binding) }

        // The drawer menu's Drawer groups row (#533): the same tick list,
        // saved on OK, with no Edit sheet in between.
        fun pickNow(context: Context, viewModel: LauncherViewModel, app: LaunchableApp) {
            val pick = DrawerGroupsPick(context, viewModel, app)
            if (pick.groups.isEmpty()) return
            pick.pickAndSave()
        }

        // A hidden tab can't be opened. With a separate Work tab, drawer
        // folders show only personal apps. Offer only reachable destinations.
        fun moveAction(
            context: Context,
            viewModel: LauncherViewModel,
            app: LaunchableApp,
            close: () -> Unit
        ): IconAction {
            val only = when {
                !viewModel.drawerTabBarShown() -> DrawerGroupType.FOLDER
                app.work && viewModel.workTabActive() -> DrawerGroupType.TAB
                else -> null
            }
            val label = when (only) {
                DrawerGroupType.FOLDER -> R.string.a11y_move_to_folder
                DrawerGroupType.TAB -> R.string.a11y_move_to_tab
                null -> R.string.a11y_move_to_group
            }
            return IconAction(R.id.a11y_move_to_group, label) {
                close()
                val pick = DrawerGroupsPick(context, viewModel, app, only)
                if (pick.groups.isEmpty()) {
                    val move = NewGroupSheet.Move(app, fixedType = only != null)
                    NewGroupSheet.show(context, viewModel, only ?: DrawerGroupType.FOLDER, move) {}
                } else {
                    pick.pickAndSave()
                }
            }
        }
    }

    private fun pickAndSave() {
        showTicks { pending ->
            pending.copyInto(ticks)
            save()
        }
    }

    fun save() {
        groups.indices.filter { ticks[it] != saved[it] }.forEach { i ->
            viewModel.setGroupMembership(groups[i].id, mapOf(GroupPick.App(app) to ticks[i]))
        }
    }

    private fun render(binding: SheetAppEditBinding) {
        val names = groups.indices.filter { ticks[it] }.map { groups[it].name }
        binding.drawerGroupsValue.text =
            if (names.isEmpty()) context.getString(R.string.option_none) else names.joinToString(", ")
    }
}
