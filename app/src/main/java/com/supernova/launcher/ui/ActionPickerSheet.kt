package com.supernova.launcher.ui

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.withStyledAttributes
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.supernova.launcher.R
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.search.AppMatcher
import com.supernova.launcher.ui.settings.EnumLabels

// What the action picker hands back. A Legacy pick still has to run the
// app's own shortcut screen (ACTION_CREATE_SHORTCUT) for the intent it makes,
// which needs an activity result, so that part is the caller's.
sealed class ActionPick {
    data object None : ActionPick()
    data class Action(val action: GestureAction, val label: String) : ActionPick()
    data class Page(val index: Int, val label: String) : ActionPick()
    // A position in the folder the swiped icon stands for; index is 0-based.
    data class FolderItem(val index: Int, val label: String) : ActionPick()
    data class App(val app: LaunchableApp) : ActionPick()
    data class Shortcut(val app: LaunchableApp, val shortcutId: String, val label: String) : ActionPick()
    data class Legacy(val component: ComponentName, val label: String) : ActionPick()
    // Any exported activity of any app, as the add sheet's Activities row
    // places one: its launch intent, as an intent URI.
    data class Activity(val intentUri: String, val label: String) : ActionPick()
}

// The action picker for gestures and icon swipes: three tabs, each a list
// with icons - the launcher's own actions, every app (hidden ones too; an app
// kept out of the drawer is exactly the one a gesture should reach), and the
// apps' shortcut screens (a direct dial, a Maps route, a Gmail label).
class ActionPickerSheet private constructor(
    private val context: Context,
    private val viewModel: LauncherViewModel,
    private val actions: List<GestureAction>,
    private val lists: Lists,
    private val onPick: (ActionPick) -> Unit
) {

    enum class Lists {
        ALL,
        // Only the Apps list, with no tabs: a feed card's apps and shortcuts.
        APPS,
        // Only the given actions, with no tabs, no Nothing and no
        // Activities: the shortcut screen other apps open (#591).
        ACTIONS
    }

    // keys: what a search matches - the label, plus the app's name for a
    // shortcut screen.
    private class Row(
        val icon: () -> Drawable?,
        val label: CharSequence,
        val keys: List<String> = listOf(label.toString()),
        val onClick: () -> Unit
    )

    private val sheet = Sheets.open(context)
    private val adapter = RowAdapter(context.getColor(R.color.textPrimary))

    private fun picked(pick: ActionPick) {
        sheet.dismiss()
        onPick(pick)
    }

    private fun show(title: CharSequence): android.app.Dialog {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, context.dp(BOTTOM_PADDING_DP))
        }
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.sheet_handle, root, true)
        val heading = inflater.inflate(R.layout.sheet_title, root, false) as TextView
        heading.text = title
        root.addView(heading)
        val list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@ActionPickerSheet.adapter
        }
        val search = inflater.inflate(R.layout.sheet_picker_search, root, false) as EditText
        root.addView(search)
        if (lists != Lists.APPS) search.setHint(R.string.search_hint)
        if (lists != Lists.ALL) {
            showSearchable(root, search, list) { if (lists == Lists.APPS) appRows() else launcherRows() }
            return sheet
        }
        // The search sits over the tabs and narrows whichever one is showing;
        // a tab switch keeps the query. Each tab's rows are built once.
        val tabs = TabLayout(context).apply {
            tabMode = TabLayout.MODE_FIXED
            tabGravity = TabLayout.GRAVITY_FILL
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            setTabTextColors(context.getColor(R.color.textSecondary), context.getColor(R.color.textPrimary))
            setSelectedTabIndicatorColor(com.supernova.launcher.ui.theme.CustomAccent.of(this))
            addTab(newTab().setText(R.string.app_name))
            addTab(newTab().setText(R.string.picker_tab_apps))
            addTab(newTab().setText(R.string.picker_tab_shortcuts))
        }
        root.addView(tabs)
        val built = arrayOfNulls<List<Row>>(TAB_COUNT)
        val refilter = showSearchable(root, search, list) {
            val tab = tabs.selectedTabPosition.coerceAtLeast(0)
            built[tab] ?: rowsFor(tab).also { built[tab] = it }
        }
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = refilter()

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        return sheet
    }

    // Rows under a search field, as Select apps has: typing narrows the list
    // with the drawer's matching, clearing brings every row back. The
    // keyboard waits for a tap on the field, and the window shrinks over it
    // with the list, as the Activities picker's does. Returns the re-filter,
    // for when the rows themselves change (a tab switch).
    private fun showSearchable(
        root: LinearLayout,
        search: EditText,
        list: RecyclerView,
        rows: () -> List<Row>
    ): () -> Unit {
        val empty = FadingTextView(context).apply {
            setTextColor(context.getColor(R.color.textSecondary))
            textSize = LABEL_SP
            gravity = Gravity.CENTER
            val gutter = context.dp(ROW_GUTTER_DP)
            setPadding(gutter, 0, gutter, 0)
            visibility = View.GONE
        }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val frame = FrameLayout(context).apply {
            addView(list, FrameLayout.LayoutParams(match, match))
            addView(empty, FrameLayout.LayoutParams(match, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        val listHeight = context.dp(LIST_HEIGHT_DP)
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listHeight))
        val refilter = {
            val query = search.text?.toString()?.trim().orEmpty()
            val all = rows()
            adapter.rows = if (query.isEmpty()) all else AppMatcher.filterAny(all, query) { it.keys }
            list.scrollToPosition(0)
            empty.text = context.getString(R.string.widget_search_no_matches, query)
            empty.visibility = if (adapter.rows.isEmpty()) View.VISIBLE else View.GONE
        }
        search.doAfterTextChanged { refilter() }
        // The keyboard's Search key just puts it away: the list is the answer.
        search.setOnEditorActionListener { view, _, _ ->
            view.hideKeyboardForWindow()
            true
        }
        refilter()
        sheet.setContentView(root)
        fitAboveKeyboard(root, frame, listHeight)
        sheet.show()
        return refilter
    }

    private fun fitAboveKeyboard(root: View, frame: View, listHeight: Int) {
        sheet.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val parent = sheet.findViewById<View>(com.google.android.material.R.id.coordinator) ?: return
        parent.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top == oldBottom - oldTop) return@addOnLayoutChangeListener
            val chrome = root.height - frame.height
            val fits = (bottom - top - chrome - context.dp(KEYBOARD_GAP_DP))
                .coerceIn(context.dp(MIN_TYPING_LIST_DP), listHeight)
            if (frame.layoutParams.height != fits) frame.post { frame.updateLayoutParams { height = fits } }
        }
    }

    private fun rowsFor(tab: Int): List<Row> = when (tab) {
        0 -> launcherRows()
        1 -> appRows()
        else -> shortcutRows()
    }

    private fun launcherRows(): List<Row> {
        val none = Row({ null }, context.getString(R.string.swipe_none)) { picked(ActionPick.None) }
            .takeIf { lists == Lists.ALL }
        val offered = com.supernova.launcher.gesture.ActionShortcut.offered(
            actions, viewModel.appCatalog().hasPrivateSpace()
        )
        val actionRows = offered.map { action ->
            // A folder's own swipe picks a position inside it (the first
            // app); the payload leaves room for others.
            val folderItem = action == GestureAction.LAUNCH_FOLDER_ITEM
            val label = context.getString(EnumLabels.of(action))
            // The same shaped tile the action gets as a home icon.
            val tile = AppCompatResources.getDrawable(context, ActionIcons.of(action))
                ?.let { viewModel.appCatalog().renderActionTile(it) }
            Row({ tile }, label) {
                when {
                    folderItem -> picked(ActionPick.FolderItem(0, label))
                    action == GestureAction.JUMP_TO_PAGE ->
                        pickPage { index, pageLabel -> picked(ActionPick.Page(index, pageLabel)) }
                    else -> picked(ActionPick.Action(action, label))
                }
            }
        }
        // Last, as in the add sheet's launcher group: any app's exported
        // activity, picked from the same Activities list.
        val activities = (context as? ComponentActivity)?.takeIf { lists == Lists.ALL }?.let { host ->
            val tile = AppCompatResources.getDrawable(context, ActionIcons.of(GestureAction.LAUNCH_INTENT))
                ?.let { viewModel.appCatalog().renderActionTile(it) }
            Row({ tile }, context.getString(R.string.add_category_activities)) {
                ActivitiesPickerSheet.show(host, WidgetPickerIcons.of(viewModel.appCatalog())) { pick ->
                    val intent = Intent().setComponent(pick.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    picked(ActionPick.Activity(intent.toUri(Intent.URI_INTENT_SCHEME), pick.label))
                }
            }
        }
        return listOfNotNull(none) + actionRows + listOfNotNull(activities)
    }

    private fun appRows(): List<Row> =
        com.supernova.launcher.data.LabelOrder.sorted(viewModel.appsForPicking()) { it.label }.map { app ->
            Row({ viewModel.appCatalog().iconFor(app) }, app.label) { pickAppOrShortcut(app) }
        }

    // The app itself, or one of its own shortcuts when it has any.
    private fun pickAppOrShortcut(app: LaunchableApp) {
        val shortcuts = viewModel.appCatalog().appShortcuts(app.packageName, app.userSerial)
        if (shortcuts.isEmpty()) {
            picked(ActionPick.App(app))
            return
        }
        val names = shortcuts.map { (it.shortLabel ?: it.longLabel ?: it.id).toString() }
        MaterialAlertDialogBuilder(context)
            .setTitle(app.label)
            .setItems((listOf(app.label) + names).toTypedArray()) { _, which ->
                if (which == 0) {
                    picked(ActionPick.App(app))
                } else {
                    val label = "${app.label}: ${names[which - 1]}"
                    picked(ActionPick.Shortcut(app, shortcuts[which - 1].id, label))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .showTracked()
    }

    private fun shortcutRows(): List<Row> {
        val pm = context.packageManager
        val screens = runCatching { pm.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0) }
            .getOrDefault(emptyList())
            .filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
        return screens
            .map { info -> info to runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.activityInfo.name) }
            .let { labelled -> com.supernova.launcher.data.LabelOrder.sorted(labelled) { (_, label) -> label } }
            .map { (info, label) ->
                val component = ComponentName(info.activityInfo.packageName, info.activityInfo.name)
                val appName = runCatching { info.activityInfo.applicationInfo.loadLabel(pm).toString() }.getOrNull()
                Row({ runCatching { info.loadIcon(pm) }.getOrNull() }, label, listOfNotNull(label, appName)) {
                    picked(ActionPick.Legacy(component, label))
                }
            }
    }

    private fun pickPage(onPage: (Int, String) -> Unit) =
        PagePicker.show(context, viewModel.state.value.model.pageCount, onPage)

    private class RowAdapter(private val textColor: Int) : RecyclerView.Adapter<RowAdapter.Holder>() {

        // A tab switch replaces every row at once.
        @SuppressLint("NotifyDataSetChanged")
        var rows: List<Row> = emptyList()
            set(value) {
                field = value
                notifyDataSetChanged()
            }

        class Holder(val root: LinearLayout, val icon: ImageView, val label: TextView) : RecyclerView.ViewHolder(root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val context = parent.context
            val icon = ImageView(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            val label = FadingTextView(context).apply {
                textSize = LABEL_SP
                setTextColor(textColor)
                maxLines = 1
            }
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                // An app icon's shadow falls outside it.
                clipChildren = false
                clipToPadding = false
                minimumHeight = context.dp(ROW_MIN_HEIGHT_DP)
                val gutter = context.dp(ROW_GUTTER_DP)
                val inset = context.dp(ROW_INSET_DP)
                setPadding(gutter, inset, gutter, inset)
                context.withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackground)) {
                    background = getDrawable(0)
                }
                val side = context.dp(ICON_DP)
                addView(icon, LinearLayout.LayoutParams(side, side))
                addView(
                    label,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = context.dp(LABEL_GAP_DP)
                    }
                )
            }
            root.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            return Holder(root, icon, label)
        }

        override fun getItemCount(): Int = rows.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = rows[position]
            holder.label.text = row.label
            holder.icon.setImageDrawable(row.icon())
            holder.root.setOnClickListener { row.onClick() }
        }
    }

    companion object {
        private const val LIST_HEIGHT_DP = 440
        private const val BOTTOM_PADDING_DP = 8
        private const val ROW_MIN_HEIGHT_DP = 56
        private const val ROW_GUTTER_DP = 24
        private const val ROW_INSET_DP = 6
        private const val ICON_DP = 40
        private const val LABEL_GAP_DP = 20
        private const val LABEL_SP = 16f
        private const val KEYBOARD_GAP_DP = 24
        private const val MIN_TYPING_LIST_DP = 120
        private const val TAB_COUNT = 3

        fun show(
            context: Context,
            viewModel: LauncherViewModel,
            title: CharSequence,
            actions: List<GestureAction>,
            onPick: (ActionPick) -> Unit
        ) = ActionPickerSheet(context, viewModel, actions, Lists.ALL, onPick).show(title)

        // Apps alone, with icons: tapping one offers it or one of its own
        // shortcuts, as the gesture picker's Apps tab does.
        fun showApps(
            context: Context,
            viewModel: LauncherViewModel,
            title: CharSequence,
            onPick: (ActionPick) -> Unit
        ) = ActionPickerSheet(context, viewModel, emptyList(), Lists.APPS, onPick).show(title)

        // The given actions alone. Returns the sheet, so the caller can
        // tell a pick from the sheet just being closed.
        fun showActions(
            context: Context,
            viewModel: LauncherViewModel,
            title: CharSequence,
            actions: List<GestureAction>,
            onPick: (ActionPick) -> Unit
        ): android.app.Dialog = ActionPickerSheet(context, viewModel, actions, Lists.ACTIONS, onPick).show(title)
    }
}
