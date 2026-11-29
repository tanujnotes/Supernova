package com.supernova.launcher.ui

import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.AppIconSource
import com.supernova.launcher.data.AppOverride
import com.supernova.launcher.data.GalleryIconCodec
import com.supernova.launcher.data.IconSearch
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.databinding.SheetAppEditBinding
import com.supernova.launcher.databinding.SheetIconPickerBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The Edit sheet for an app: rename, hide label, shape, style and a custom
// icon from any installed pack or a gallery photo. From the drawer it saves
// the app's AppOverride, keyed by app identity; for an app placed on the home
// screen, the dock or in a folder it saves that copy's own (AppItemEdits).
object AppEditSheet {

    // A placed shortcut - a pinned app shortcut, a picked activity - edits
    // its own name, hidden label, icon, shape and style, saved on the item
    // rather than the app: a shortcut used to open its app's sheet, so
    // renaming it renamed the app everywhere. `originalLabel` is the name
    // Reset puts back, when it is known.
    class ShortcutEdit(
        val label: String,
        val edit: AppOverride,
        val originalLabel: String?,
        // The shortcut's icon drawn with an edit, for the preview.
        val preview: ((AppOverride) -> android.graphics.drawable.Drawable?)? = null,
        val onSave: (label: String, edit: AppOverride) -> Unit
    )

    fun show(
        context: Context,
        scope: CoroutineScope,
        viewModel: LauncherViewModel,
        // Null only with shortcut, for one with no app behind it.
        app: LaunchableApp?,
        // Host-provided photo picker (the ActivityResult launcher must be
        // registered on the activity); null hides the photo options.
        pickPhoto: PhotoPicker? = null,
        // Per-item swipe editing. Non-null only when editing a placed
        // workspace item: `swipeLabels` reads the current up/down labels and
        // `onEditSwipe` opens the host picker, calling back with the chosen
        // label (null = cleared) so the row can refresh without racing the
        // async model write.
        swipeLabels: ((down: Boolean) -> String?)? = null,
        onEditSwipe: ((down: Boolean, onPicked: (String?) -> Unit) -> Unit)? = null,
        shortcut: ShortcutEdit? = null,
        // Opened from the drawer: the sheet also lists the drawer tabs and
        // folders to put the app in.
        fromDrawer: Boolean = false,
        // A placed copy of `app`: the edit is that copy's own.
        placed: com.supernova.launcher.data.LauncherItem? = null
    ) {
        if (app == null && shortcut == null) return
        val binding = SheetAppEditBinding.inflate(LayoutInflater.from(context))
        val dialog = com.supernova.launcher.ui.Sheets.open(context)
        dialog.setContentView(binding.root)

        val rawLabel = shortcut?.label ?: app?.let(viewModel::rawLabelOf).orEmpty()
        val current = shortcut?.edit ?: openingEdit(viewModel, app, placed, rawLabel)

        dressForPreview(context, viewModel, dialog, binding)
        if (viewModel.state.value.prefs.labsShowComponent && app != null && shortcut == null) {
            binding.editComponent.text = "${app.packageName}/${app.className}"
            binding.editComponent.visibility = android.view.View.VISIBLE
        }
        binding.hideLabelSwitch.isChecked = current.hideLabel
        // The whole row toggles it, as the sheet's other switch rows do.
        binding.hideLabelRow.setOnClickListener { binding.hideLabelSwitch.toggle() }

        // The name with no edit: shown when the field is cleared, and saved
        // when it's left empty or matches.
        val defaultLabel = shortcut?.let { it.originalLabel ?: it.label } ?: rawLabel
        binding.editLabelLayout.placeholderText = defaultLabel
        // The field opens on the name shown now, the user's own or the
        // app's, as a folder's does, so a small change is a small edit.
        binding.editLabel.setText(shortcut?.label ?: current.customLabel ?: defaultLabel)
        val draft = AppEditDraft(binding, scope, viewModel, defaultLabel, saved = current)
        draft.preview = shortcut?.preview ?: app?.let { a -> { edit -> viewModel.appCatalog().previewIcon(a, edit) } }
        draft.bind()
        bindIconRow(scope, viewModel, draft, pickPhoto, app)

        if (swipeLabels != null && onEditSwipe != null) {
            // Track the labels locally: the picker commits asynchronously, so
            // re-reading model state right after a pick would still be stale;
            // the picker hands back the chosen label directly instead.
            var upLabel = swipeLabels(false)
            var downLabel = swipeLabels(true)
            fun render() {
                val none = context.getString(R.string.swipe_none)
                binding.swipeUpValue.text = upLabel ?: none
                binding.swipeDownValue.text = downLabel ?: none
            }
            binding.swipeUpRow.visibility = android.view.View.VISIBLE
            binding.swipeDownRow.visibility = android.view.View.VISIBLE
            render()
            binding.swipeUpRow.setOnClickListener {
                onEditSwipe(false) { picked -> upLabel = picked; render() }
            }
            binding.swipeDownRow.setOnClickListener {
                onEditSwipe(true) { picked -> downLabel = picked; render() }
            }
        }

        if (shortcut != null) {
            binding.resetButton.setOnClickListener { draft.reset(AppOverride()) }
            binding.saveButton.setOnClickListener {
                // A shortcut's name is saved on the item, not in the edit.
                shortcut.onSave(draft.typedLabel.ifEmpty { defaultLabel }, draft.edit().copy(customLabel = null))
                dialog.dismiss()
            }
            dialog.show()
            return
        }
        // From here on an app is being edited.
        app ?: return

        val groups = DrawerGroupsPick.forSheet(context, viewModel, app, fromDrawer, binding)

        // Reset clears the icon and name edits in the sheet, not the groups:
        // those are where the app lives, as Select apps sets them. Like
        // every other change it lands with Save, so a stray tap costs nothing.
        // A placed copy with no edit of its own draws the drawer's icon.
        binding.resetButton.setOnClickListener {
            draft.reset(if (placed != null) viewModel.overrideFor(app) else AppOverride())
        }

        binding.saveButton.setOnClickListener {
            save(viewModel, app, placed, draft.edit().takeUnless { it.isEmpty() })
            groups?.save()
            dialog.dismiss()
        }

        dialog.show()
    }

    // The preview names the item, so the sheet has no title of its own;
    // Cancel closes it without saving. Its
    // card is a hole through the sheet (WallpaperWell); what shows through
    // it is the launcher's window, so the launcher's own content fades out
    // while the sheet is up, leaving that window showing only the wallpaper,
    // and the sheet doesn't dim it. The sheet covers nearly the whole
    // screen, so nothing is lost; the content comes back as it closes.
    private fun dressForPreview(
        context: Context,
        viewModel: LauncherViewModel,
        dialog: android.app.Dialog,
        binding: SheetAppEditBinding
    ) {
        binding.editTitle.visibility = android.view.View.GONE
        binding.cancelButton.setOnClickListener { dialog.dismiss() }
        dialog.window?.let { window ->
            window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
            window.setDimAmount(0f)
        }
        val home = context.findActivity()?.findViewById<android.view.View>(android.R.id.content) ?: return
        fun fade(alpha: Float) {
            home.animate().alpha(alpha).setInterpolator(Motion.OUT)
                .setDuration(Animations.duration(viewModel.state.value.prefs, HOME_FADE_MS))
        }
        fade(0f)
        dialog.setOnDismissListener { fade(1f) }
    }

    private fun Context.findActivity(): android.app.Activity? {
        var current: Context? = this
        while (current is android.content.ContextWrapper) {
            if (current is android.app.Activity) return current
            current = current.baseContext
        }
        return null
    }

    private const val HOME_FADE_MS = 150L

    // A placed copy's edit is its own; the drawer's is the app's. Null resets.
    private fun save(
        viewModel: LauncherViewModel,
        app: LaunchableApp,
        placed: com.supernova.launcher.data.LauncherItem?,
        edit: AppOverride?
    ) {
        if (placed != null) {
            viewModel.setItemAppEdit(placed, app, edit)
        } else {
            viewModel.setAppOverride(app) { edit ?: AppOverride() }
        }
    }

    // An app's edit as its Edit opens. A placed copy's: its own name (the
    // one it was placed with, when that isn't the app's), its hidden label,
    // and its own icon or the drawer's. Else the drawer's.
    private fun openingEdit(
        viewModel: LauncherViewModel,
        app: LaunchableApp?,
        item: com.supernova.launcher.data.LauncherItem?,
        rawLabel: String
    ): AppOverride {
        if (item == null) return app?.let(viewModel::overrideFor) ?: AppOverride()
        val shown = viewModel.overrideFor(item) ?: AppOverride()
        return shown.copy(customLabel = shown.customLabel ?: item.label.takeIf { it.isNotEmpty() && it != rawLabel })
    }

    // One row for the icon, wherever it comes from: Default, another app's
    // icon, a photo or an icon pack. A pick lands in the draft, and the
    // preview shows it at once.
    private fun bindIconRow(
        scope: CoroutineScope,
        viewModel: LauncherViewModel,
        draft: AppEditDraft,
        pickPhoto: PhotoPicker?,
        // The app behind the item: a pack's own icons for it lead its grid.
        app: LaunchableApp?
    ) {
        val context = draft.binding.root.context
        draft.binding.iconRow.setOnClickListener {
            val onPhoto = pickPhoto?.let { picker ->
                { fromFiles: Boolean ->
                    picker(fromFiles) { uri ->
                        if (uri == null) return@picker
                        // Crop + encode off the main thread; the sheet stays
                        // open and commits the result with Save like every
                        // other field.
                        scope.launch {
                            val encoded = withContext(Dispatchers.IO) {
                                GalleryIconCodec.encode(context.applicationContext, uri)
                            }
                            if (encoded == null) {
                                Toast.makeText(context, R.string.photo_load_failed, Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            draft.photo = encoded
                            draft.pack = null
                            draft.icon = null
                            draft.refresh()
                        }
                    }
                }
            }
            IconPickerSheet.show(
                context, scope, viewModel, onPickPhoto = onPhoto, forApp = app
            ) { pack, name ->
                draft.pack = pack
                draft.icon = name
                // A pack icon (or a reset to default) replaces any photo.
                draft.photo = null
                draft.refresh()
            }
        }
    }
}

// A photo source (gallery or files), then the picked image's uri, or null.
typealias PhotoPicker = (fromFiles: Boolean, onPicked: (android.net.Uri?) -> Unit) -> Unit

// Source -> icon-grid picker; used for per-app icons and folder icons. The
// sources: Default, every installed app's own icon, a photo, each icon pack.
object IconPickerSheet {

    // Three callers, each passing only what it has; the optional pair has defaults.
    @Suppress("LongParameterList")
    fun show(
        context: Context,
        scope: CoroutineScope,
        viewModel: LauncherViewModel,
        // When set, photo entries (gallery, files) hand the source back.
        onPickPhoto: ((fromFiles: Boolean) -> Unit)? = null,
        // The app being edited, if any: each pack's grid opens with that
        // pack's own icons for it.
        forApp: LaunchableApp? = null,
        // A folder's apps (#255): their own icons lead the App icons grid,
        // and their pack icons lead each pack's grid.
        folderApps: List<LaunchableApp> = emptyList(),
        onPick: (pack: String?, name: String?) -> Unit
    ) {
        val leaders = forApp?.let(::listOf) ?: folderApps
        scope.launch {
            val packs = viewModel.availableIconPacks()
            // Each entry pairs its label with the action tapping it runs.
            // App icons come first after Default: the built-in source.
            val entries = buildList<Pair<String, () -> Unit>> {
                add(context.getString(R.string.option_default) to { onPick(null, null) })
                add(
                    context.getString(R.string.icon_source_apps) to { showAppGrid(context, viewModel, leaders, onPick) }
                )
                if (onPickPhoto != null) {
                    add(context.getString(R.string.photo_from_gallery) to { onPickPhoto(false) })
                    add(context.getString(R.string.photo_from_files) to { onPickPhoto(true) })
                }
                packs.forEach { pack ->
                    add(pack.label to { scope.showGrid(context, viewModel, pack.packageName, leaders, onPick) })
                }
            }
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.change_icon)
                .setItems(entries.map { it.first }.toTypedArray()) { _, which -> entries[which].second() }
                .setNegativeButton(R.string.cancel, null)
                .showTracked()
        }
    }

    private fun CoroutineScope.showGrid(
        context: Context,
        viewModel: LauncherViewModel,
        packPackage: String,
        leaders: List<LaunchableApp>,
        onPick: (String?, String?) -> Unit
    ) {
        launch {
            val names = viewModel.packDrawableNames(packPackage)
            val matches = withContext(Dispatchers.Default) {
                leaders.flatMap { app ->
                    viewModel.appCatalog().packMatches(packPackage, app.packageName, app.className)
                }.distinct()
            }
            if (names.isEmpty() && matches.isEmpty()) {
                Toast.makeText(context, R.string.no_icons_in_pack, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val featured = matches.takeIf { it.isNotEmpty() }?.let {
                Featured(leaders.singleOrNull()?.label, it)
            }
            showIconGrid(context, viewModel, IconGrid(packPackage, names, featured = featured), onPick)
        }
    }

    // Every installed app's own icon, A-Z by the app's name, unlabelled
    // (a long press names one). A work profile's copy of an app looks
    // the same, so each app shows once; private space apps stay off the
    // home screen, so they aren't offered. A folder's apps lead, in the
    // folder's order (#255).
    private fun showAppGrid(
        context: Context,
        viewModel: LauncherViewModel,
        leaders: List<LaunchableApp>,
        onPick: (String?, String?) -> Unit
    ) {
        val apps = appChoices(viewModel)
        val lead = leaders.filterNot { it.privateSpace }.distinctBy { "${it.packageName}/${it.className}" }
        val featured = lead.takeIf { it.isNotEmpty() }?.let {
            Featured(it.singleOrNull()?.label, it.map(AppIconSource::nameFor))
        }
        val grid = IconGrid(
            AppIconSource.PACK, apps.map(AppIconSource::nameFor), apps.map { it.label }, featured
        )
        showIconGrid(context, viewModel, grid, onPick)
    }

    private fun appChoices(viewModel: LauncherViewModel): List<LaunchableApp> =
        viewModel.state.value.apps
            .filterNot { it.privateSpace }
            .distinctBy { "${it.packageName}/${it.className}" }

    // What the icon row shows for a pick from a grid: the pack drawable's
    // name, or the name of the app whose icon it is.
    fun pickLabel(viewModel: LauncherViewModel, pack: String?, name: String): String {
        val source = AppIconSource.appOf(name)?.takeIf { AppIconSource.isAppIcon(pack) } ?: return name
        return viewModel.state.value.apps.firstOrNull {
            it.packageName == source.packageName && it.className == source.className &&
                it.userSerial == source.userSerial
        }?.label ?: source.packageName
    }

    // One grid's icons: a pack's drawables, or the app icons by name.
    private class IconGrid(
        val packPackage: String,
        val names: List<String>,
        // Read out and shown on a long press; null for a pack's drawables.
        val labels: List<String>? = null,
        // The pack's own icons for the app being edited, on their own row(s)
        // above the whole pack.
        val featured: Featured? = null
    )

    // `appLabel` keeps the row through a search for the app's name: packs
    // rarely name a drawable after the app ("Gmail" is not "gmail" in many).
    // A folder's row (no one app's name) shows only with no search.
    private class Featured(val appLabel: String?, val names: List<String>)

    // What the grid shows: one icon (its index into IconGrid.names, or -1
    // for a featured icon outside that list's order), or an empty gap that
    // fills the rest of a row.
    private sealed interface Cell {
        data class Icon(val name: String, val index: Int) : Cell
        data class Gap(val span: Int) : Cell
    }

    // The grid's cells for the indices a search kept. With something
    // featured, and no search or one for the app's name: the app's own
    // icons, then the rest from the start of the next row.
    private fun cells(grid: IconGrid, indices: List<Int>, query: String): List<Cell> {
        val all = indices.map { Cell.Icon(grid.names[it], it) }
        val featured = grid.featured?.takeIf {
            val label = it.appLabel
            query.isBlank() || (label != null && IconSearch.words(label).contains(IconSearch.words(query)))
        } ?: return all
        return buildList {
            featured.names.forEach { add(Cell.Icon(it, -1)) }
            val rest = featured.names.size % GRID_COLUMNS
            if (rest != 0 && all.isNotEmpty()) add(Cell.Gap(GRID_COLUMNS - rest))
            addAll(all)
        }
    }

    private fun showIconGrid(
        context: Context,
        viewModel: LauncherViewModel,
        grid: IconGrid,
        onPick: (String?, String?) -> Unit
    ) {
        val binding = SheetIconPickerBinding.inflate(LayoutInflater.from(context))
        val dialog = com.supernova.launcher.ui.Sheets.open(context)
        dialog.setContentView(binding.root)
        val adapter = IconChoiceAdapter(viewModel, grid) { name ->
            onPick(grid.packPackage, name)
            dialog.dismiss()
        }
        dialog.setOnDismissListener { adapter.close() }
        adapter.show(cells(grid, grid.names.indices.toList(), query = ""))
        binding.iconGrid.layoutManager = androidx.recyclerview.widget.GridLayoutManager(context, GRID_COLUMNS).apply {
            spanSizeLookup = object : androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int = adapter.spanAt(position)
            }
        }
        binding.iconGrid.adapter = adapter
        // Filters as you type; a scan of names only, so a pack of
        // thousands keeps up. The sheet sits above the keyboard.
        binding.iconSearch.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty()
            val kept = IconSearch.filter(grid.names, grid.labels, query)
            adapter.show(cells(grid, kept, query))
            binding.iconGrid.scrollToPosition(0)
        }
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
    }

    private const val GRID_COLUMNS = 5

    private class IconChoiceAdapter(
        private val viewModel: LauncherViewModel,
        private val grid: IconGrid,
        private val onPick: (String) -> Unit
    ) : androidx.recyclerview.widget.RecyclerView.Adapter<IconChoiceAdapter.Holder>() {

        class Holder(val view: android.view.View) :
            androidx.recyclerview.widget.RecyclerView.ViewHolder(view)

        // The cells on show: titles and icons, or a search's matches.
        private var shown: List<Cell> = emptyList()

        // Icons are decoded off the main thread, a few at a time, and put in
        // as they come: a pack of large art took the sheet's first frame
        // hostage to every icon on it, and scrolling stuttered (#288).
        private val decoder = java.util.concurrent.Executors.newFixedThreadPool(DECODERS) { task ->
            Thread(task, "icon-picker").apply { isDaemon = true }
        }
        private val decoded = android.util.LruCache<String, android.graphics.drawable.Drawable>(DECODED_KEPT)
        private val main = android.os.Handler(android.os.Looper.getMainLooper())

        fun close() {
            decoder.shutdownNow()
        }

        @android.annotation.SuppressLint("NotifyDataSetChanged")
        fun show(cells: List<Cell>) {
            shown = cells
            notifyDataSetChanged()
        }

        fun spanAt(position: Int): Int = (shown.getOrNull(position) as? Cell.Gap)?.span ?: 1

        override fun getItemViewType(position: Int): Int = if (shown[position] is Cell.Gap) TYPE_GAP else TYPE_ICON

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Holder {
            if (viewType == TYPE_GAP) return Holder(android.view.View(parent.context))
            return Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_icon_choice, parent, false))
        }

        override fun getItemCount(): Int = shown.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            when (val cell = shown[position]) {
                is Cell.Gap -> Unit
                is Cell.Icon -> bindIcon(holder.view as android.widget.ImageView, cell)
            }
        }

        private fun bindIcon(view: android.widget.ImageView, cell: Cell.Icon) {
            // Lazy per-bind decode: the RecyclerView only materializes what
            // scrolls into view, so a 3,000-icon pack stays tractable.
            view.tag = cell.name
            // A copy: the same icon can show twice, in the app's matches
            // and in the list.
            val ready = decoded.get(cell.name)
            view.setImageDrawable(ready?.constantState?.newDrawable() ?: ready)
            if (ready == null) decode(view, cell.name)
            val label = grid.labels?.getOrNull(cell.index)
            view.contentDescription = label ?: view.context.getString(R.string.app_icon)
            view.tooltipText = label
            view.setOnClickListener { onPick(cell.name) }
        }

        private fun decode(view: android.widget.ImageView, name: String) {
            val catalog = viewModel.appCatalog()
            runCatching {
                decoder.execute {
                    // A cell scrolled past before its turn came needs nothing.
                    if (view.tag != name) return@execute
                    val icon = catalog.packDrawable(grid.packPackage, name) ?: return@execute
                    main.post {
                        decoded.put(name, icon)
                        if (view.tag == name) view.setImageDrawable(icon.constantState?.newDrawable() ?: icon)
                    }
                }
            }
        }

        private companion object {
            const val TYPE_ICON = 0
            const val TYPE_GAP = 1

            // Threads decoding the picker's icons.
            const val DECODERS = 2

            // Decoded icons kept, a few screens' worth, for scrolling back.
            const val DECODED_KEPT = 200
        }
    }
}
