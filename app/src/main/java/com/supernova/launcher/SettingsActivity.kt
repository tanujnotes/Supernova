package com.supernova.launcher

import androidx.core.content.edit
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.toColorInt
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.data.CornerCut
import com.supernova.launcher.data.CustomIcons
import com.supernova.launcher.data.CustomShapeSpec
import com.supernova.launcher.data.DrawerGroup
import com.supernova.launcher.data.DrawerGroupType
import com.supernova.launcher.data.IconShape
import com.supernova.launcher.data.LaunchableApp
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.LockMethod
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.TabFolders
import com.supernova.launcher.databinding.ActivitySettingsBinding
import com.supernova.launcher.databinding.DialogCustomShapeBinding
import com.supernova.launcher.databinding.DialogDesktopGridBinding
import com.supernova.launcher.databinding.DialogFolderIconBinding
import com.supernova.launcher.databinding.ItemIconPackChoiceBinding
import com.supernova.launcher.databinding.ItemIconShapeBinding
import com.supernova.launcher.databinding.SheetIconPackBinding
import com.supernova.launcher.databinding.SheetIconShapeBinding
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.gesture.GestureDefaults
import com.supernova.launcher.gesture.HomeButtonAction
import com.supernova.launcher.notification.SupernovaNotificationListener
import com.supernova.launcher.ui.Animations
import com.supernova.launcher.ui.ChoiceMenu
import com.supernova.launcher.ui.FolderIconDrawable
import com.supernova.launcher.ui.FolderPreviewStyle
import com.supernova.launcher.ui.LabelStyler
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.Steppers
import com.supernova.launcher.ui.WindowBlur
import com.supernova.launcher.ui.dp
import com.supernova.launcher.ui.followLauncherAnimations
import com.supernova.launcher.ui.reason
import com.supernova.launcher.ui.settings.ColorPick
import com.supernova.launcher.ui.settings.ColorSheet
import com.supernova.launcher.ui.settings.EnumLabels
import com.supernova.launcher.ui.settings.PreviewController
import com.supernova.launcher.ui.settings.PreviewKind
import com.supernova.launcher.ui.settings.SettingItem
import com.supernova.launcher.ui.settings.SettingsAdapter
import com.supernova.launcher.ui.settings.SettingsCatalogue
import com.supernova.launcher.ui.settings.SettingsSearchIndex
import com.supernova.launcher.ui.settings.SettingsSection
import com.supernova.launcher.ui.settings.StylePickerSheet
import com.supernova.launcher.ui.settings.SurfaceOpacity
import com.supernova.launcher.ui.textSizeOf
import com.supernova.launcher.ui.theme.PaletteSourceMode
import com.supernova.launcher.ui.theme.Styles
import com.supernova.launcher.ui.theme.SurfaceId
import com.supernova.launcher.ui.theme.ThemeEngine
import com.supernova.launcher.widget.SupernovaWidgetHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private enum class Tab { SETTINGS, STYLE }

    private lateinit var binding: ActivitySettingsBinding
    private val viewModel: LauncherViewModel by viewModels { LauncherViewModel.Factory(appGraph) }
    // Folder icons for a tab's Select apps.
    private val itemIcons by lazy { com.supernova.launcher.ui.ItemIcons(this, viewModel) }

    // The Drawer groups page, in place of the list while it is open; made
    // on its first showing.
    private var groupsPane: com.supernova.launcher.ui.settings.groups.DrawerGroupsPane? = null

    // The group whose page was open before a recreate, to open again.
    private var restoredGroup: String? = null

    // A drawer folder's icon, from its page under Drawer groups: the gallery
    // and file pickers its Edit sheet asks for. Registered up front; the
    // sheet's callback is parked here until one answers.
    private var photoPickCallback: ((android.net.Uri?) -> Unit)? = null
    private val pickPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            photoPickCallback?.invoke(uri)
            photoPickCallback = null
        }
    private val pickPhotoFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            photoPickCallback?.invoke(uri)
            photoPickCallback = null
        }
    private lateinit var adapter: SettingsAdapter

    // The settings row last tapped, and so what a choice menu opens under.
    // The card list the catalogue was last built from; a change rebuilds the
    // Cards section (its rows are the cards).
    private var renderedFeedCards: List<com.supernova.launcher.feed.FeedCard>? = null

    // Held as a field rather than threaded through SettingsCatalogue.Actions:
    // every action there is a plain () -> Unit, and the adapter reports the
    // row immediately before running one, so this is always the row whose
    // action is executing.
    private var menuAnchor: View? = null

    // Where in that row the finger went down, in window coordinates. A row
    // runs the full width of the screen with its current value at the far
    // end, so the menu opens from the touch rather than from the row's edge:
    // press the value and the menu appears beside the value.
    private var menuTouchX = 0f
    private lateinit var sections: List<SettingsSection>
    private lateinit var styleSection: SettingsSection
    // The cards under the root list's and the Style tab's rows.
    private lateinit var groupCards: com.supernova.launcher.ui.settings.SettingsGroupDecoration
    private lateinit var stickyLabels: com.supernova.launcher.ui.settings.StickyGroupLabels

    private var currentTab = Tab.SETTINGS

    // null = the section list; non-null = inside that section.
    private var currentSection: SettingsSection? = null
    private lateinit var previews: PreviewController
    // The one view living in previewPane; created on first use.
    private var paneView: com.supernova.launcher.ui.settings.preview.SettingsPreviewView? = null
    // The drawer's Background blur on the preview: the window blurs the
    // wallpaper under it, which only the pane's hole lets through.
    private val windowBlur by lazy { WindowBlur(window) }
    private val previewBlur by lazy { windowBlur.source() }
    private var previewNeedsBlur = false
    private var windowEntered = false

    // A picker sheet over the blurred preview leaves the blur be (DialogDims).
    private val dialogDims by lazy { com.supernova.launcher.ui.DialogDims(window) { windowBlur.isBlurring } }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) dialogDims.onFocusLost()
    }
    // The accent colour this activity was themed with (ThemeEngine.
    // applySettingsAccent); a different one recreates it, but not while a
    // style sheet is open, which the recreate would close mid-pick.
    private var appliedAccent: Int = 0
    // Likewise the Settings style's Text (#281), null when unset.
    private var appliedText: Int? = null
    private var stylePickerOpen = false

    // Header search over the whole catalogue; the index resolves lazily on
    // first activation so plain settings visits never build it.
    private var searchActive = false
    // The Style tab was opened from its row in the Settings list, so Back
    // returns there rather than closing Settings.
    private var styleFromList = false
    private val searchIndex by lazy { SettingsSearchIndex.build(this, viewModel) }

    private val requestHomeRoleLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        render()
    }

    private val backup = com.supernova.launcher.ui.BackupTransfer(this, { viewModel })

    // The Permissions page: a grant or refusal shows on the row at once. A
    // refusal that comes back at once came without a dialog: the system
    // won't ask again, and only App info can grant it now. One the user
    // gave in the dialog is left at that.
    private var labsRequestedAt = 0L
    private val labsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val noDialog = android.os.SystemClock.elapsedRealtime() - labsRequestedAt < NO_DIALOG_MS
            if (noDialog && results.isNotEmpty() && results.values.none { it }) openOwnAppInfo()
            render()
        }

    private fun manageLabsPermission(permission: com.supernova.launcher.ui.settings.LabsPermission) {
        val granted = permission.granted(this)
        when (permission) {
            com.supernova.launcher.ui.settings.LabsPermission.NOTIFICATIONS ->
                com.supernova.launcher.ui.PermissionPrompts.openNotificationAccessWithHelp(this)
            // On: straight to the system screen to turn it off. Off: the
            // disclosure first.
            com.supernova.launcher.ui.settings.LabsPermission.ACCESSIBILITY -> if (granted) {
                com.supernova.launcher.ui.PermissionPrompts.openAccessibilitySettings(this)
            } else {
                com.supernova.launcher.ui.PermissionPrompts.explainAccessibility(this)
            }
            com.supernova.launcher.ui.settings.LabsPermission.DEVICE_ADMIN -> if (granted) {
                // The app can give up its own admin; asking first, since
                // the lock method that needs it stops working.
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.device_admin_off_title)
                    .setMessage(R.string.device_admin_off_message)
                    .setPositiveButton(R.string.turn_off) { _, _ ->
                        getSystemService(android.app.admin.DevicePolicyManager::class.java)
                            ?.removeActiveAdmin(SupernovaDeviceAdmin.component(this))
                        // The admin goes a moment after the call returns.
                        binding.root.postDelayed({ render() }, 500)
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            } else {
                runLogged("ask for device admin") {
                    startActivity(
                        Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, SupernovaDeviceAdmin.component(this))
                            .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.lock_admin_explanation))
                    )
                }
            }
            // A runtime permission can only be taken back in App info.
            else -> if (granted) {
                openOwnAppInfo()
            } else {
                labsRequestedAt = android.os.SystemClock.elapsedRealtime()
                labsPermissionLauncher.launch(permission.runtime)
            }
        }
    }

    private fun openOwnAppInfo() {
        runLogged("open app details") {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.fromParts("package", packageName, null))
            )
        }
    }

    // Labs' Export icons: the zip goes wherever the picker says.
    private val exportIconsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            runLogged("export icons") {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use {
                        com.supernova.launcher.data.IconExporter.export(this@SettingsActivity, it)
                    } ?: error("no output stream")
                }
            }.onSuccess { count ->
                Toast.makeText(
                    this@SettingsActivity,
                    resources.getQuantityString(R.plurals.labs_icons_exported, count, count),
                    Toast.LENGTH_SHORT
                ).show()
            }.onFailure {
                Toast.makeText(
                    this@SettingsActivity,
                    getString(R.string.labs_export_icons_failed, it.reason(this@SettingsActivity)),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // Contacts search is useless without the permission: a denied request
    // flips the pref back off so the toggle reflects reality.
    // What saves the pick waiting on an app's shortcut screen (the action
    // picker's Shortcuts tab): a gesture's, or the Home button's.
    private var pendingShortcutPick: ((GestureBinding) -> Unit)? = null

    private val createGestureShortcut =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val save = pendingShortcutPick ?: return@registerForActivityResult
            pendingShortcutPick = null
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val created = result.data?.let { com.supernova.launcher.ui.CreatedShortcuts.read(this, it) }
            val binding = when (created) {
                is com.supernova.launcher.ui.CreatedShortcut.Pinned ->
                    GestureBinding(GestureAction.LAUNCH_SHORTCUT, payload = created.target, label = created.label)
                is com.supernova.launcher.ui.CreatedShortcut.Legacy ->
                    GestureBinding(GestureAction.LAUNCH_INTENT, payload = created.intentUri, label = created.label)
                null -> {
                    Toast.makeText(this, R.string.shortcut_unusable, Toast.LENGTH_SHORT).show()
                    return@registerForActivityResult
                }
            }
            save(binding)
        }

    // The test badge's notification, on Android 13+ where posting one is a
    // runtime permission.
    private val requestPostNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                postTestBadge()
            } else {
                Toast.makeText(this, R.string.badge_test_blocked, Toast.LENGTH_LONG).show()
            }
        }

    private val requestContactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                viewModel.set(Pref.searchContacts, false)
                Toast.makeText(this, R.string.contacts_permission_needed, Toast.LENGTH_LONG).show()
            }
        }

    // The feed's calendar/contacts card toggles follow the same contract:
    // denial flips the pref back off so the toggle reflects reality.
    private val requestFeedCalendarPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                viewModel.set(Pref.feedShowCalendar, false)
                Toast.makeText(this, R.string.calendar_permission_needed, Toast.LENGTH_LONG).show()
            }
        }

    private val requestFeedContactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                viewModel.set(Pref.feedShowContacts, false)
                Toast.makeText(this, R.string.contacts_permission_feed_needed, Toast.LENGTH_LONG).show()
            }
        }

    // The group page (or null, the groups list) a drawer menu opened, while
    // the activity came from one; unset for any other way in.
    private var drawerLanding: String? = null
    private var cameFromDrawer = false

    private fun landedFromDrawer(): Boolean =
        cameFromDrawer && onGroupsPage() && groupsPane?.editing == drawerLanding

    // Back with the keyboard up only takes the keyboard down; the next Back
    // leaves the page. The callback can sit above the keyboard's own: it is
    // re-registered whenever search turns it on, after the keyboard opened.
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (hideKeyboardIfShown()) return
            navigateBack()
        }
    }

    private fun hideKeyboardIfShown(): Boolean {
        val shown = ViewCompat.getRootWindowInsets(binding.root)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        if (shown) hideSearchKeyboard()
        return shown
    }

    // Takes the keyboard down from whichever search field has it; the query
    // and its results stay.
    private fun hideSearchKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        listOf(binding.rootSearchInput, binding.settingsSearchInput).forEach { field ->
            if (field.hasFocus()) field.clearFocus()
        }
        imm?.hideSoftInputFromWindow(binding.root.windowToken, 0)
    }

    private fun navigateBack() {
        val parent = currentSection?.title?.let(subPageParents::get)
        when {
            searchActive -> setSearchActive(false)
            // Opened from a drawer tab's or folder's menu: back from the
            // page it landed on goes back to the drawer (#247).
            landedFromDrawer() -> finish()
            // The Style tab opened from its row in the list: back to that
            // row, as from any section.
            styleFromList && currentTab == Tab.STYLE && currentSection == null -> {
                selectTab(Tab.SETTINGS)
                scrollRootTo(R.string.style_tab)
            }
            // From a group's own page back to the groups.
            onGroupsPage() && groupsPane?.handleBack() == true -> Unit
            // Back onto the row that opened the page, not the top.
            parent != null -> navigateTo(parent, currentSection?.title ?: 0, flash = false)
            else -> {
                val left = currentSection?.title
                currentSection = null
                render()
                // The root list comes back on the section just left.
                left?.let(::scrollRootTo)
            }
        }
    }

    private var navBottom = 0
    private var navButtonsBottom = 0
    private var listBottomPadding = 0

    // A section page has no tab bar to take the navigation bar. Navigation
    // buttons get a strip of their own under the page (the root's padding),
    // so rows never scroll behind them (#322); a gesture handle has the rows
    // run under it and the list only keeps its last row clear of it. The
    // keyboard is left to cover the list: a drag on the list takes it down.
    private fun applyListBottomPadding() {
        val covered = if (binding.settingsTabs.isVisible) 0 else navBottom - navButtonsBottom
        val padding = listBottomPadding + covered
        if (binding.settingsRecycler.paddingBottom != padding) {
            binding.settingsRecycler.updatePadding(bottom = padding)
        }
    }

    // Half the width landscape has beyond the capped content column, or 0
    // in portrait / when the window is already narrower than the cap.
    private fun contentGutter(bars: androidx.core.graphics.Insets): Int {
        val available = resources.displayMetrics.widthPixels - bars.left - bars.right
        return com.supernova.launcher.ui.WideScreen.gutterPx(this, available)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.supernova.launcher.ui.DialogDims.drawDims(theme)
        appliedAccent = ThemeEngine.applySettingsAccent(this, viewModel.state.value.prefs)
        appliedText = com.supernova.launcher.ui.theme.CustomAccent.settingsText(this, viewModel.state.value.prefs)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        // Edge-to-edge, like the launcher window: the toolbar takes the status
        // bar and the tab bar takes the navigation bar, so the background runs
        // to both edges.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Reaches into the cutout in landscape; the inset listener below
        // unions displayCutout() so content still clears the notch.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams
                .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        // The Home screen page shows its preview icons on the real wallpaper:
        // its PreviewPane clears to whatever is under the
        // window, so the window has to be see-through and show the wallpaper
        // under itself. That holds for the whole visit rather than switching
        // on with the page, so the wallpaper is already up when the page
        // opens instead of being asked back as it draws. Everywhere else the
        // screen's own background covers it.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        // Without this the system paints its own scrim over a transparent nav
        // bar, which would sit on top of the tab bar's extended background.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // Dark clock and buttons over the light surfaces, light ones over the
        // dark; the theme's windowLightStatusBar does not survive the
        // edge-to-edge setup above on every device, so it is set here too.
        val lightBars = resources.getBoolean(R.bool.lightSystemBars)
        WindowCompat.getInsetsController(window, binding.root).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
        // The status bar inset goes on the root, not on the toolbar: the root
        // list hides the toolbar and shows its own big header instead, which
        // would otherwise ride up under the clock. The side insets go on the
        // children instead, so the tab bar's own background still reaches the
        // window edges past a landscape cutout. Each child's design padding is
        // captured first, because insets are re-applied on every change and
        // setPadding is absolute, not additive.
        val sideInsetViews = listOf(
            binding.settingsToolbar, binding.previewFrame, binding.rootTitle, binding.rootSearch,
            binding.settingsRecycler, binding.groupsPane, binding.settingsTabs
        )
        val basePadding = sideInsetViews.map { Triple(it.paddingLeft, it.paddingRight, it.paddingBottom) }
        listBottomPadding = binding.settingsRecycler.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // tappableElement() is the 3-button bar's height and 0 for a
            // gesture handle, which taps pass through.
            val buttons = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
                .coerceAtMost(bars.bottom)
            val tabsShown = binding.settingsTabs.isVisible
            view.updatePadding(top = bars.top, bottom = if (tabsShown) 0 else buttons)
            // Wide-screen gutter (landscape, or a tablet in either
            // orientation): the content column is capped and centred, see
            // WideScreen. The tab bar is excluded - its background is meant
            // to reach both window edges.
            val gutter = contentGutter(bars)
            sideInsetViews.forEachIndexed { index, child ->
                val (left, right, bottom) = basePadding[index]
                val column = if (child === binding.settingsTabs) 0 else gutter
                child.updatePadding(
                    left = left + bars.left + column,
                    right = right + bars.right + column
                )
                if (child === binding.settingsTabs) {
                    child.updatePadding(bottom = bottom + bars.bottom)
                }
                // Section pages have no tab bar to take the navigation bar,
                // so the Drawer groups page keeps clear of a gesture handle
                // itself; the root's padding already lifts it over buttons.
                if (child === binding.groupsPane) {
                    child.updatePadding(bottom = bottom + if (tabsShown) 0 else bars.bottom - buttons)
                }
            }
            navBottom = bars.bottom
            navButtonsBottom = buttons
            applyListBottomPadding()
            insets
        }
        // A finger drag on the list takes the keyboard down, as in the
        // drawer and home search, so the results under it can be read.
        binding.settingsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) hideKeyboardIfShown()
            }
        })
        previews = PreviewController(viewModel)
        previews.onShown = ::showPreviewBlur
        adapter = SettingsAdapter(previews)
        adapter.onRowTapped = { menuAnchor = it }
        adapter.onShowRow = ::showRow

        val actions = SettingsCatalogue.Actions(
            pickColor = { pick, onPick ->
                val prefs = viewModel.state.value.prefs
                val palette = com.supernova.launcher.ui.theme.PaletteFactory.resolve(
                    this, prefs.paletteSource, prefs.paletteSeed,
                    com.supernova.launcher.ui.theme.ThemeEngine.accentColor(this, prefs.accentColor)
                )
                ColorSheet(this, palette, pick).show(onPick)
            },
            pickChoice = {
                if (it.preview != null) {
                    com.supernova.launcher.ui.settings.MotionChoiceSheet.show(this, viewModel, it)
                } else {
                    val extras = MenuExtras(swatches = it.swatches)
                    showChoice(getString(it.title), it.labels, it.selected, extras, it.onPick)
                }
            },
            pickIconPack = ::showIconPackPicker,
            pickIconShape = ::showIconShapePicker,
            resetCustomIcons = ::confirmResetCustomIcons,
            resetHiddenLabels = ::confirmResetHiddenLabels,
            confirmDrawerKeyboard = ::confirmDrawerKeyboard,
            exportIcons = { exportIconsLauncher.launch("super-launcher-icons.zip") },
            managePermission = ::manageLabsPermission,
            clearIconCache = {
                viewModel.clearIconCache()
                Toast.makeText(this, R.string.labs_icon_cache_cleared, Toast.LENGTH_SHORT).show()
            },
            pickDesktopGrid = ::showDesktopGridDialog,
            editSearchChips = ::showSearchChipsEditor,
            pickDrawerGrid = ::showDrawerGridDialog,
            editFolderIcon = ::showFolderIconEditor,
            editBadgedApps = ::showBadgedAppsPicker,
            postTestBadge = ::postTestBadge,
            editThemeSchedule = ::showThemeScheduleEditor,
            showLicense = {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.about_license)
                    .setMessage(R.string.about_license_text)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            },
            showWhatsNew = {
                MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.about_whats_new_title, SupernovaApp.versionLabel(this).orEmpty()))
                    .setMessage(
                        com.supernova.launcher.ui.settings.AboutLinks.releaseNotes(this)
                            ?: getString(R.string.about_whats_new_none)
                    )
                    .setPositiveButton(R.string.ok, null)
                    .show()
            },
            openPaletteDialog = ::showPaletteSourcePicker,
            editSearchUrl = ::promptSearchUrl,
            openStylePicker = { surfaceId ->
                stylePickerOpen = true
                StylePickerSheet.show(this, viewModel, surfaceId) {
                    stylePickerOpen = false
                    recreateForAccent(viewModel.state.value.prefs)
                }
            },
            showAutoBackups = ::showAutoBackups,
            editGesture = { gesture ->
                showActionPicker(getString(EnumLabels.of(gesture)), GestureDefaults.pickerActions) {
                    viewModel.setGestureBinding(gesture, it)
                }
            },
            editHomeButton = {
                showActionPicker(getString(R.string.home_button_action), HomeButtonAction.choices, ::saveHomeButton)
            },
            pickLockMethod = ::showLockMethodPicker,
            editHiddenApps = ::showHiddenAppsPicker,
            exportBackup = backup::pickExportFile,
            importBackup = backup::pickImportFile,
            shareBackup = ::shareBackup,
            resetToDefaults = ::confirmResetToDefaults,
            quickStart = {
                // Re-run mode: the wizard skips its gate writes and just
                // finishes back here.
                startActivity(
                    Intent(this, com.supernova.launcher.onboarding.OnboardingActivity::class.java)
                        .putExtra(com.supernova.launcher.onboarding.OnboardingActivity.EXTRA_RERUN, true)
                )
            },
            restartLauncher = ::confirmRestart,
            showCrashLog = ::showCrashLog,
            onBadgesEnabled = {
                com.supernova.launcher.ui.PermissionPrompts
                    .explainNotificationAccess(this, R.string.notification_access_badges)
            },
            onPopupNotificationsEnabled = {
                com.supernova.launcher.ui.PermissionPrompts
                    .explainNotificationAccess(this, R.string.notification_access_popup)
            },
            explainAccessibility = { com.supernova.launcher.ui.PermissionPrompts.explainAccessibility(this) },
            requestDeviceAdmin = ::launchDeviceAdminRequest,
            onSearchContactsEnabled = {
                if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    requestContactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
                }
            },
            editPopupRows = ::showPopupRowsDialog,
            onFeedCalendarEnabled = ::requestFeedCalendarIfNeeded,
            onFeedContactsEnabled = ::requestFeedContactsIfNeeded,
            editCard = { card ->
                com.supernova.launcher.ui.CustomCardEditorSheet
                    .show(this, viewModel, card, undoAnchor = binding.settingsTabs.takeIf { it.isVisible })
            },
            openNotificationAccess = {
                com.supernova.launcher.ui.PermissionPrompts.openNotificationAccessWithHelp(this)
            },
            // Add card: the add sheet. A widget is bound by the launcher, so
            // that choice goes back to the feed and picks one there.
            addCard = {
                com.supernova.launcher.ui.FeedAddSheet.show(
                    this, viewModel,
                    onWidget = {
                        startActivity(
                            Intent(this, LauncherActivity::class.java)
                                .putExtra(LauncherActivity.EXTRA_ADD_FEED_WIDGET, true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    onShortcuts = {
                        com.supernova.launcher.ui.CustomCardEditorSheet
                            .show(this, viewModel, null, undoAnchor = binding.settingsTabs.takeIf { it.isVisible })
                    },
                    requestCalendar = ::requestFeedCalendarIfNeeded,
                    requestContacts = ::requestFeedContactsIfNeeded
                )
            },
            openSection = { title -> navigateTo(title, 0) }
        )
        sections = SettingsCatalogue.sections(context = this, viewModel = viewModel, actions = actions)
        styleSection = SettingsCatalogue.styleSection(context = this, viewModel = viewModel, actions = actions)
        renderedFeedCards = viewModel.state.value.model.feedCards
        // A recreate (a theme or accent change) stays on the same page. The
        // tab bar restores its own selection, and the list has to agree.
        savedInstanceState?.let { state ->
            currentTab = if (state.getString(STATE_TAB) == Tab.STYLE.name) Tab.STYLE else Tab.SETTINGS
            val sectionTitle = state.getInt(STATE_SECTION, 0)
            currentSection = sections.firstOrNull { it.title == sectionTitle && sectionTitle != 0 }
            restoredGroup = state.getString(STATE_GROUP)
            // Where it was on the page, too. The list and the app bar bring
            // back their own scroll, which a first showing of the page would
            // reset to the top.
            shownPage = currentTab to currentSection?.title
            // That scroll is a row position, so the accordions open then are
            // opened again before the first render lays the rows out.
            state.getIntArray(STATE_OPEN_ACCORDIONS)?.let { adapter.openAccordions = it }
        }
        // A fresh open brings back the sections left open last time (#254).
        if (savedInstanceState == null) adapter.openAccordions = loadOpenAccordions()

        binding.settingsRecycler.layoutManager = LinearLayoutManager(this)
        binding.settingsRecycler.adapter = adapter
        groupCards = com.supernova.launcher.ui.settings.SettingsGroupDecoration(this, adapter)
        binding.settingsRecycler.addItemDecoration(groupCards)
        stickyLabels = com.supernova.launcher.ui.settings.StickyGroupLabels(this, adapter)
        binding.settingsRecycler.addItemDecoration(stickyLabels)
        // Watched rather than consumed: the row's own click listener still
        // runs, this only remembers where the press landed so the menu it
        // opens can appear there.
        binding.settingsRecycler.addOnItemTouchListener(
            object : androidx.recyclerview.widget.RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(
                    rv: androidx.recyclerview.widget.RecyclerView,
                    e: android.view.MotionEvent
                ): Boolean {
                    if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        // Into window coordinates, which is what the menu
                        // places itself in; the list is not always at x = 0.
                        val location = IntArray(2)
                        rv.getLocationInWindow(location)
                        menuTouchX = e.x + location[0]
                    }
                    return false
                }
            }
        )
        binding.backButton.setOnClickListener {
            if (searchActive || currentSection != null) navigateBack() else finish()
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        binding.settingsSearchButton.setOnClickListener { setSearchActive(!searchActive) }
        binding.settingsSearchInput.doAfterTextChanged {
            if (searchActive) render()
        }
        // The pill searches in place: a query turns the list into results and
        // emptying it brings the list back, with the keyboard left up for the
        // next try. Leaving search for good (back, a result) goes through
        // setSearchActive(false).
        binding.rootSearchInput.doAfterTextChanged { text ->
            val hasQuery = !text.isNullOrBlank()
            if (hasQuery || searchActive) {
                searchActive = hasQuery
                render()
            }
        }
        binding.rootSearchInput.setOnEditorActionListener { view, actionId, _ ->
            if (actionId != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(view.windowToken, 0)
            true
        }
        // The pill around the field (its magnifier, its ends) focuses it too.
        binding.rootSearchPill.setOnClickListener {
            binding.rootSearchInput.requestFocus()
            getSystemService(InputMethodManager::class.java)?.showSoftInput(binding.rootSearchInput, 0)
        }
        binding.tabSettings.setOnClickListener { selectTab(Tab.SETTINGS) }
        binding.tabStyle.setOnClickListener { selectTab(Tab.STYLE) }
        // Each pill clips its press ripple to its own rounded shape.
        binding.tabSettings.clipToOutline = true
        binding.tabStyle.clipToOutline = true

        applySettingsSurface(viewModel.state.value.prefs)
        render()

        // A recreate keeps the intent it was opened with, deep link and all,
        // but it has moved on from there: it restores its own page instead.
        if (savedInstanceState == null) handleDeepLink(intent)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    // The Cards section's rows ARE the cards: a save, delete
                    // or pin from the editor rebuilds the catalogue so the
                    // list under the sheet is current when it closes.
                    if (state.model.feedCards != renderedFeedCards) {
                        renderedFeedCards = state.model.feedCards
                        val shownTitle = currentSection?.title
                        sections = SettingsCatalogue.sections(
                            context = this@SettingsActivity, viewModel = viewModel, actions = actions
                        )
                        if (shownTitle != null) {
                            currentSection = sections.firstOrNull { it.title == shownTitle }
                        }
                        // An open section shows its new rows. The root keeps
                        // its rows (#460): they look their section up by
                        // title when tapped, so a cold start's late cards
                        // never leave the Cards row on the stale, empty one.
                        if (!searchActive) render()
                    }
                    binding.settingsRecycler.followLauncherAnimations(state.prefs)
                    adapter.updatePrefs(state.prefs)
                    groupsPane?.refresh()
                    bindPreviewPane(currentSection)
                    applySettingsSurface(state.prefs)
                    // Night mode recreates activities on its own; an accent
                    // change has to ask, and only when it really changed.
                    ThemeEngine.applyMode(this@SettingsActivity, state.prefs)
                    recreateForAccent(state.prefs)
                }
            }
        }
    }

    private fun recreateForAccent(prefs: LauncherPrefs) {
        if (stylePickerOpen) return
        val accent = com.supernova.launcher.ui.theme.CustomAccent.settingsAccent(this, prefs)
            ?: ThemeEngine.accentColor(this, prefs.accentColor)
        val text = com.supernova.launcher.ui.theme.CustomAccent.settingsText(this, prefs)
        if (accent != appliedAccent || text != appliedText) {
            appliedAccent = accent
            appliedText = text
            recreate()
        }
    }

    // The SETTINGS surface falls back to the theme background when unstyled.
    // The pages' cards stand out from it: the theme's surface colour
    // over the theme background, else the styled surface lifted toward white
    // (a lot on a light one, a touch on a dark one).
    private fun applySettingsSurface(prefs: LauncherPrefs) {
        val resolved = Styles.resolve(this, prefs).of(SurfaceId.SETTINGS)
        val surface = resolved.surface
        pageSurface = surface
        binding.root.setBackgroundColor(surface)
        // The clock sits on this background: dark icons on a light one, like
        // a yellow Background in dark mode (#281).
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars =
            androidx.core.graphics.ColorUtils.calculateLuminance(surface or OPAQUE) > HALF
        groupCards.cardColor = when {
            surface == getColor(R.color.background) -> getColor(R.color.surface)
            androidx.core.graphics.ColorUtils.calculateLuminance(surface or OPAQUE) > HALF ->
                androidx.core.graphics.ColorUtils.blendARGB(surface, android.graphics.Color.WHITE, CARD_LIFT_LIGHT)
            else -> androidx.core.graphics.ColorUtils.blendARGB(surface, android.graphics.Color.WHITE, CARD_LIFT_DARK)
        }
        groupCards.dividerColor = getColor(R.color.settingsPageDivider)
        // Labels stuck to the top sit on the page colour, opaque so the
        // cards scroll under them unseen.
        stickyLabels.pageColor = androidx.core.graphics.ColorUtils.compositeColors(
            surface,
            getColor(R.color.background) or OPAQUE
        )
        binding.settingsRecycler.invalidateItemDecorations()
        groupsPane?.cardColor = groupCards.cardColor
        styleTabBar(surface, resolved.text)
    }

    // The page colour the navigation bar sits on where the tab bar is hidden.
    private var pageSurface = 0

    // The theme's tab colours, kept for the selected tab's accent.
    private val themeTabColors by lazy { binding.tabSettings.textColors }

    // The Settings/Style bar takes the settings colours too (#364): a
    // styled background gives it the cards' shade, and the tab that isn't
    // current the settings text. Unstyled, it keeps the theme's own shade.
    private fun styleTabBar(surface: Int, text: Int) {
        val plate = if (surface == getColor(R.color.background)) getColor(R.color.settingsNav) else groupCards.cardColor
        ((binding.settingsTabs.background?.mutate() as? android.graphics.drawable.LayerDrawable)
            ?.getDrawable(0) as? android.graphics.drawable.GradientDrawable)?.setColor(plate)
        val selected = themeTabColors.getColorForState(intArrayOf(android.R.attr.state_selected), 0)
        val idle = androidx.core.graphics.ColorUtils.setAlphaComponent(text, TAB_TEXT_ALPHA)
        val colors = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_selected), intArrayOf()),
            intArrayOf(selected, idle)
        )
        for (tab in listOf(binding.tabSettings, binding.tabStyle)) {
            tab.setTextColor(colors)
            androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(tab, colors)
        }
        tabPlate = plate
        applyNavButtons()
    }

    private var tabPlate = 0

    // The navigation buttons read against what they sit on: the tab bar on
    // the two root lists, the page on a section (#364).
    private fun applyNavButtons() {
        val under = if (binding.settingsTabs.isVisible) tabPlate else pageSurface
        WindowCompat.getInsetsController(window, binding.root).isAppearanceLightNavigationBars =
            androidx.core.graphics.ColorUtils.calculateLuminance(under or OPAQUE) > HALF
    }

    override fun onResume() {
        super.onResume()
        // The default-home row depends on role state that can change while
        // the activity is backgrounded.
        render()
    }

    // A retained task's dim layer can sit above Settings during the
    // return from Home. Blur only after the window is back in place.
    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        windowEntered = true
        updatePreviewBlur()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TAB, currentTab.name)
        currentSection?.let { outState.putInt(STATE_SECTION, it.title) }
        groupsPane?.editing?.let { outState.putString(STATE_GROUP, it) }
        outState.putIntArray(STATE_OPEN_ACCORDIONS, adapter.openAccordions)
    }

    override fun onStop() {
        windowEntered = false
        updatePreviewBlur()
        super.onStop()
        saveOpenAccordions()
    }

    // The open Advanced sections and nested switches, kept across launches.
    // Stored by resource name: the ids can change from one build to the next.
    private fun saveOpenAccordions() {
        val pairs = adapter.openAccordions
        val names = (0 until pairs.size / 2).mapNotNull { i ->
            val page = if (pairs[2 * i] == 0) "" else resourceName(pairs[2 * i]) ?: return@mapNotNull null
            val title = resourceName(pairs[2 * i + 1]) ?: return@mapNotNull null
            "$page/$title"
        }
        runCatching {
            getSharedPreferences(UI_STATE_PREFS, MODE_PRIVATE).edit {
                putStringSet(KEY_OPEN_ACCORDIONS, names.toSet())
            }
        }
    }

    private fun loadOpenAccordions(): IntArray {
        val names = runCatching {
            getSharedPreferences(UI_STATE_PREFS, MODE_PRIVATE).getStringSet(KEY_OPEN_ACCORDIONS, null)
        }.getOrNull().orEmpty()
        return names.flatMap { entry ->
            val page = entry.substringBefore('/')
            val pageId = if (page.isEmpty()) 0 else stringId(page)
            val titleId = stringId(entry.substringAfter('/'))
            if (pageId == null || titleId == null) emptyList() else listOf(pageId, titleId)
        }.toIntArray()
    }

    private fun resourceName(id: Int): String? = runCatching { resources.getResourceEntryName(id) }.getOrNull()

    @android.annotation.SuppressLint("DiscouragedApi")
    private fun stringId(name: String): Int? =
        resources.getIdentifier(name, "string", resources.getResourcePackageName(R.string.advanced))
            .takeIf { it != 0 }

    private fun requestFeedCalendarIfNeeded() {
        if (checkSelfPermission(android.Manifest.permission.READ_CALENDAR) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestFeedCalendarPermission.launch(android.Manifest.permission.READ_CALENDAR)
        }
    }

    private fun requestFeedContactsIfNeeded() {
        if (checkSelfPermission(android.Manifest.permission.READ_CONTACTS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestFeedContactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
        }
    }

    // Pages opened from a row on another page rather than from the root,
    // and the page that row is on: back returns there.
    private val subPageParents = mapOf(
        R.string.desktop_search_bar to R.string.settings_section_home,
        R.string.drawer_search_bar to R.string.settings_section_drawer,
        R.string.drawer_groups to R.string.settings_section_drawer
    )

    // The Drawer groups page is the pane's, not the list's. A search from
    // its toolbar shows results in the list, and Back returns to the pane.
    private fun onGroupsPage(): Boolean =
        currentSection?.title == R.string.drawer_groups && !searchActive && currentTab == Tab.SETTINGS

    private fun showGroupsPane(visible: Boolean) {
        binding.settingsRecycler.isVisible = !visible
        if (!visible) {
            // Left for another page, it opens on the groups next time.
            val stays = currentSection?.title == R.string.drawer_groups
            groupsPane?.let { it.show(false, it.editing.takeIf { stays }) }
            return
        }
        val pane = groupsPane ?: com.supernova.launcher.ui.settings.groups.DrawerGroupsPane(
            this, binding.groupsPane, viewModel, itemIcons,
            onTitleChanged = ::applyGroupsTitle,
            editFolderIcon = { group ->
                if (group.type == com.supernova.launcher.data.DrawerGroupType.TAB) {
                    com.supernova.launcher.ui.TabIconPicker.show(this, lifecycleScope, viewModel, group, ::pickPhoto)
                } else {
                    com.supernova.launcher.ui.FolderEditSheet
                        .showDrawerFolder(this, lifecycleScope, viewModel, group, ::pickPhoto)
                }
            },
            // Up to the page above, on the row, flashed as a search landing is.
            openTabBarSetting = { navigateTo(R.string.settings_section_drawer, R.string.drawer_tab_bar) }
        ).also {
            groupsPane = it
            it.cardColor = groupCards.cardColor
        }
        pane.show(true, restoredGroup ?: pane.editing)
        restoredGroup = null
    }

    // A group's own page goes by the group's name.
    private fun applyGroupsTitle() {
        if (onGroupsPage()) binding.settingsTitle.text = groupsPane?.title ?: getString(R.string.drawer_groups)
    }

    private fun pickPhoto(fromFiles: Boolean, onPicked: (android.net.Uri?) -> Unit) {
        photoPickCallback = onPicked
        runLogged("open photo picker") {
            if (fromFiles) {
                pickPhotoFileLauncher.launch(arrayOf("image/*"))
            } else {
                pickPhotoLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
        }.onFailure { Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show() }
    }

    private fun render() {
        binding.tabSettings.isSelected = currentTab == Tab.SETTINGS
        binding.tabStyle.isSelected = currentTab == Tab.STYLE
        val section = currentSection
        backCallback.isEnabled = section != null || searchActive || (styleFromList && currentTab == Tab.STYLE)

        applyHeader(section)
        showGroupsPane(onGroupsPage())

        // Search mode replaces whatever list was showing with flat results;
        // the rows are plain Rows, so the ordinary adapter renders them. Each
        // new query starts its results from the top.
        if (searchActive) {
            // Results span every section, so a section's pinned preview goes.
            bindPreviewPane(section)
            adapter.submit(searchResultItems(), viewModel.state.value.prefs)
            binding.settingsRecycler.scrollToPosition(0)
            return
        }

        if (currentTab == Tab.STYLE) {
            // A section's pinned preview stays behind with it.
            bindPreviewPane(null)
            adapter.submit(styleSection.items, viewModel.state.value.prefs, page = styleSection.title, tiled = true)
            return
        }

        if (section != null) binding.settingsTitle.text = getString(section.title)
        applyGroupsTitle()

        val items = if (section == null) {
            rootItems()
        } else {
            // The pinned pane owns the preview (F2); the list keeps the rest.
            // That holds while the preview is hidden too: the Dock page opened
            // with the dock off would otherwise show it twice once the dock
            // is turned on, in the pane and as a row (#445).
            bindPreviewPane(section)
            section.items.filterNot { it is SettingItem.Preview }
        }
        if (section == null) bindPreviewPane(null)
        adapter.submit(items, viewModel.state.value.prefs, page = section?.title ?: 0, tiled = section == null)
    }

    // The root list's rows, kept while the same sections show. The adapter
    // keys its stable ids by row object, so fresh rows on every render
    // (each resume, a screen off/on, the cards loading) faded the whole
    // list out and back in (#460). The rows read their subtitles at bind
    // time and their sections at tap time, so kept rows stay current.
    private var rootList: Pair<List<Int>, List<SettingItem>>? = null

    private fun rootItems(): List<SettingItem> {
        val shown = sections.filter {
            it.items.isNotEmpty() && it.title !in subPageParents
        }
        val key = shown.map { it.title }
        rootList?.let { (titles, rows) -> if (titles == key) return rows }
        return buildRootItems(shown).also { rootList = key to it }
    }

    // The root list, grouped: Default launcher on a card of its own,
    // then the sections in three labelled cards. A section no group names
    // (a new one) joins the last card, so it is never lost from the list.
    private fun buildRootItems(shown: List<SettingsSection>): List<SettingItem> {
        val groups = listOf(
            R.string.settings_group_screens to listOf(
                R.string.settings_section_home, R.string.settings_section_dock, R.string.settings_section_drawer,
                R.string.settings_section_folders, R.string.settings_section_feed
            ),
            R.string.settings_group_customize to listOf(
                R.string.settings_section_icons, R.string.gestures, R.string.settings_section_search
            ),
            R.string.settings_group_app to listOf(
                R.string.about, R.string.settings_section_backup, R.string.permissions, R.string.labs
            )
        )
        val grouped = groups.flatMap { it.second }.toSet()
        val unplaced = shown.filter { it.title !in grouped }
        return buildList {
            add(
                SettingItem.SectionLink(
                    R.string.default_launcher,
                    icon = R.drawable.ic_settings_default,
                    subtitle = { defaultLauncherLabel() },
                    onClick = {
                        if (isHomeRoleNeeded()) requestHomeRole() else openHomeSettings()
                    }
                )
            )
            groups.forEachIndexed { index, (label, titles) ->
                val members = titles.mapNotNull { title -> shown.firstOrNull { it.title == title } } +
                    if (index == groups.lastIndex) unplaced else emptyList()
                if (members.isEmpty()) return@forEachIndexed
                add(SettingItem.Header(label))
                // The Style tab is reachable from the list too: it was looked
                // for here, among the other sections, and taken for gone.
                if (label == R.string.settings_group_customize) {
                    add(
                        SettingItem.SectionLink(
                            R.string.style_tab,
                            icon = R.drawable.ic_tab_style,
                            subtitle = { getString(R.string.section_style_subtitle) },
                            onClick = {
                                selectTab(Tab.STYLE)
                                styleFromList = true
                                render()
                            }
                        )
                    )
                }
                // Language heads the App card (#462): a choice of its own,
                // not a section; Android 12 and older only.
                if (label == R.string.settings_group_app && AppLanguage.offered) add(languageLink())
                members.forEach { add(sectionLink(it)) }
            }
            add(restartLink())
        }
    }

    // Last in the App card, under Labs (#293): a launcher is hard to
    // restart from outside, so the root list offers it directly.
    private fun restartLink(): SettingItem.SectionLink =
        SettingItem.SectionLink(
            R.string.restart_link,
            icon = R.drawable.ic_settings_restart,
            subtitle = { getString(R.string.restart_launcher_subtitle) },
            onClick = ::confirmRestart
        )

    // Super Launcher's language, apart from the phone's (#462, AppLanguage):
    // the phone's, or one of those the app ships, each named in itself.
    // Android 13 and later have this in the phone's own app settings.
    private fun languageLink(): SettingItem.SectionLink =
        SettingItem.SectionLink(
            R.string.app_language,
            icon = R.drawable.ic_settings_language,
            subtitle = { AppLanguage.current()?.let(AppLanguage::nameOf) ?: getString(R.string.app_language_system) },
            onClick = ::pickLanguage
        )

    private fun pickLanguage() {
        val languages = AppLanguage.LANGUAGES
        val current = AppLanguage.current()
        val labels = listOf(getString(R.string.app_language_system)) + languages.map { it.name }
        // A language set from outside (adb) that Super Launcher doesn't ship
        // ticks nothing.
        val selected = if (current == null) 0 else AppLanguage.indexOf(current).let { if (it < 0) -1 else it + 1 }
        showChoice(R.string.app_language, labels, selected) { which ->
            AppLanguage.set(this, languages.getOrNull(which - 1)?.tag)
        }
    }

    // Language is on the root list, outside the catalogue the search index
    // reads, so it is matched here. The English word finds it too, in
    // whatever language the app is showing.
    private fun languageHit(query: String): SettingItem.Row? {
        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        val title = getString(R.string.app_language)
        val haystack = "${title.lowercase()} language"
        if (!AppLanguage.offered || words.isEmpty() || !words.all { haystack.contains(it) }) return null
        return SettingItem.Row(
            R.string.app_language,
            subtitle = { getString(R.string.settings) },
            onClick = { navigateTo(0, R.string.app_language) },
            titleText = title
        )
    }

    private fun sectionLink(s: SettingsSection): SettingItem.SectionLink =
        SettingItem.SectionLink(
            s.title,
            icon = sectionIcon(s.title),
            subtitle = { sectionSubtitle(s.title) },
            onClick = {
                // The catalogue is rebuilt when the cards change; the kept
                // row opens the section as it is now.
                currentSection = sections.firstOrNull { it.title == s.title } ?: s
                render()
            }
        )

    // The root list and the Style tab wear the large header: a title that
    // scrolls away over the pinned search pill. A section screen wears the
    // toolbar (back, title, search button) instead. A different page starts
    // at its top with the title showing; searching does not count as one, so
    // the pill stays where it is while it is typed into.
    private var shownPage: Pair<Tab, Int?>? = null

    private fun applyHeader(section: SettingsSection?) {
        val root = section == null
        binding.rootTitle.isVisible = root
        binding.rootTitle.setText(if (currentTab == Tab.STYLE) R.string.style_tab else R.string.settings)
        binding.rootSearch.isVisible = root
        binding.settingsToolbar.isVisible = !root
        // The Settings/Style tabs belong to the two root lists; a section
        // page gives their room to its list, and Back leads to them (#283).
        if (binding.settingsTabs.isVisible != root) {
            binding.settingsTabs.isVisible = root
            ViewCompat.requestApplyInsets(binding.root)
            applyNavButtons()
        }
        // A page opened from the main list takes the keyboard down, whether
        // or not the pill still holds focus (a tap on a row can take it
        // first). A section's own search brings it back up after this.
        if (!root && !searchActive) {
            binding.rootSearchInput.clearFocus()
            hideKeyboardIfShown()
        }
        val page = currentTab to section?.title
        if (page != shownPage) {
            shownPage = page
            binding.settingsAppBar.setExpanded(true, false)
            binding.settingsRecycler.scrollToPosition(0)
            showPageWhole()
        }
    }

    // A new page lands in one frame with its header and preview. The rows
    // keep stable ids, so the item animator would fade the old page's rows
    // out and only then fade the new ones in, a beat behind the rest (#292).
    // It sits out that one layout, then follows the launcher's switch again
    // (#312); accordions and switches still animate.
    private fun showPageWhole() {
        val list = binding.settingsRecycler
        if (list.itemAnimator == null) return
        list.itemAnimator = null
        list.doOnNextLayout { list.followLauncherAnimations(viewModel.state.value.prefs) }
    }

    // Leading icons for the root list.
    @androidx.annotation.DrawableRes
    private fun sectionIcon(@androidx.annotation.StringRes sectionTitle: Int): Int =
        ROOT_SECTIONS[sectionTitle]?.first ?: 0

    // Blur where the preview shows the drawer's surface on the wallpaper:
    // the drawer itself, and the search window that wears it.
    private fun showPreviewBlur(kind: PreviewKind, prefs: LauncherPrefs) {
        previewBlur.setStrength(prefs.drawerBgBlur, opaque = SurfaceOpacity.isOpaque(prefs, SurfaceId.DRAWER))
        previewNeedsBlur = kind == PreviewKind.DRAWER || kind == PreviewKind.SEARCH
        updatePreviewBlur()
    }

    private fun updatePreviewBlur() {
        previewBlur.setProgress(if (windowEntered && previewNeedsBlur) 1f else 0f)
    }

    // Parks the section's first visible Preview in the pinned pane. Returns
    // whether the pane took it; false hides the pane (root, search, Style).
    private fun bindPreviewPane(section: SettingsSection?): Boolean {
        val prefs = viewModel.state.value.prefs
        val preview = section?.items
            ?.firstOrNull { it is SettingItem.Preview && it.visibleIf(prefs) }
            as? SettingItem.Preview
        if (preview == null || searchActive || currentTab != Tab.SETTINGS) {
            binding.previewFrame.visibility = View.GONE
            binding.previewPane.showsWallpaper = false
            previewNeedsBlur = false
            updatePreviewBlur()
            return false
        }
        binding.previewFrame.visibility = View.VISIBLE
        // Clipped to its rounded card, the wallpaper's hole included.
        binding.previewPane.clipToOutline = true
        binding.previewPane.showsWallpaper =
            preview.kind == PreviewKind.HOME || preview.kind == PreviewKind.SEARCH_BAR ||
            preview.kind == PreviewKind.DRAWER || preview.kind == PreviewKind.DOCK ||
            preview.kind == PreviewKind.SEARCH
        // Same guard as the in-list holder: never rebuild mid slider drag.
        if (!previews.isTracking) {
            val view = paneView ?: com.supernova.launcher.ui.settings.preview.SettingsPreviewView(this).also {
                paneView = it
                // As item_setting_preview.xml has it: a corner badge
                // reaches above its icon's row (#250).
                it.clipChildren = false
                it.clipToPadding = false
                binding.previewPane.addView(
                    it,
                    // Centred in its card, however short the preview is.
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        android.view.Gravity.CENTER_VERTICAL
                    )
                )
            }
            previews.attach(view, preview.kind)
            fitPaneTo(view)
        }
        return true
    }

    // A preview that paints its own surface fills the card, its minimum
    // height included, except the dock's, which the card hugs; the others
    // sit inside its padding.
    private fun fitPaneTo(view: com.supernova.launcher.ui.settings.preview.SettingsPreviewView) {
        val pad = if (view.fillsPane) 0 else resources.getDimensionPixelSize(R.dimen.space_sm)
        binding.previewPane.setPadding(binding.previewPane.paddingLeft, pad, binding.previewPane.paddingRight, pad)
        val paneMin = resources.getDimensionPixelSize(R.dimen.settings_preview_min_height)
        binding.previewPane.minimumHeight = if (view.fillsPane && !view.keepsPaneHeight) 0 else paneMin
        view.minimumHeight = if (view.keepsPaneHeight) paneMin else 0
    }

    // Root-row blurbs. Long on purpose so they render under the
    // title instead of as value pills.
    private fun sectionSubtitle(@androidx.annotation.StringRes sectionTitle: Int): CharSequence? =
        ROOT_SECTIONS[sectionTitle]?.second?.let(::getString)

    private fun searchResultItems(): List<SettingItem> {
        // The pill is the search field under the large header; a section screen
        // searches from its toolbar.
        val input = if (currentSection == null) binding.rootSearchInput else binding.settingsSearchInput
        val query = input.text?.toString().orEmpty()
        val found = searchIndex.search(query, viewModel.state.value.prefs, limit = 40)
        val language = languageHit(query)
        // A query that finds nothing says so, rather than leave a blank list.
        if (found.isEmpty() && language == null && query.isNotBlank()) {
            return listOf(
                SettingItem.Row(
                    0,
                    onClick = {},
                    titleText = getString(R.string.settings_search_no_matches, query.trim()),
                    look = SettingItem.RowLook(tappable = false)
                )
            )
        }
        return listOfNotNull(language) + found.map { hit ->
            val entry = hit.entry
            // The entry's own name: a control found inside a row (the Label
            // card's size) is listed as itself and leads to that row. A row
            // a setting hides isn't on its page to land on: the hit names
            // that setting and leads to it instead (#133).
            SettingItem.Row(
                entry.itemTitleRes,
                subtitle = { prefs -> hitSubtitle(hit, entry.hiddenBy(prefs)) },
                onClick = {
                    val hidden = entry.hiddenBy(viewModel.state.value.prefs)
                    if (hidden == null) {
                        navigateTo(entry.sectionTitleRes, entry.itemTitleRes)
                    } else {
                        navigateTo(hidden.page.takeIf { it != 0 } ?: entry.sectionTitleRes, hidden.setting)
                    }
                },
                titleText = entry.itemLabel
            )
        }
    }

    // A hit's page, and for a hidden row what brings it back:
    // "Dock · Needs Show dock on". A hit found through its description
    // shows that line, so it's clear why it came up (#218).
    private fun hitSubtitle(hit: SettingsSearchIndex.Hit, hidden: SettingItem.HiddenBy?): CharSequence {
        val entry = hit.entry
        if (hidden == null) {
            return if (hit.byDescription) "${entry.sectionLabel} · ${entry.description}" else entry.sectionLabel
        }
        val reason = when (hidden.needs) {
            SettingItem.HiddenBy.Needs.ON -> R.string.settings_search_needs_on
            SettingItem.HiddenBy.Needs.OFF -> R.string.settings_search_needs_off
            SettingItem.HiddenBy.Needs.OTHER -> R.string.settings_search_depends_on
        }
        return "${entry.sectionLabel} · ${getString(reason, getString(hidden.setting))}"
    }

    private fun setSearchActive(active: Boolean) {
        if (searchActive == active) return
        searchActive = active
        val imm = getSystemService(InputMethodManager::class.java)
        if (currentSection == null) {
            // The pill: typing is what starts a search there, so only the
            // way out needs doing. The flag is already down, so clearing the
            // text does not come back through the pill's text watcher.
            if (!active) {
                binding.rootSearchInput.text?.clear()
                binding.rootSearchInput.clearFocus()
                imm?.hideSoftInputFromWindow(binding.rootSearchInput.windowToken, 0)
            }
        } else {
            binding.settingsTitle.visibility = if (active) View.GONE else View.VISIBLE
            binding.settingsSearchInput.visibility = if (active) View.VISIBLE else View.GONE
            if (active) {
                binding.settingsSearchInput.requestFocus()
                imm?.showSoftInput(binding.settingsSearchInput, 0)
            } else {
                binding.settingsSearchInput.text?.clear()
                imm?.hideSoftInputFromWindow(binding.settingsSearchInput.windowToken, 0)
            }
        }
        render()
    }

    // Lands on the section (or the Style tab) holding the matched row, then
    // scrolls it into view; the adapter flashes it on its next bind.
    // singleTask in its own task: reopening Settings resumes the existing
    // instance, so a deep link arrives here and not through onCreate.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    // Deep link from the global search overlay: land on the section and flash
    // the matched row.
    private fun handleDeepLink(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_OPEN_SEARCH_BAR, false)) {
            navigateTo(R.string.desktop_search_bar, 0)
            return
        }
        // A drawer tab's or folder's menu: the Drawer groups page, on that
        // group's own page when it gives one's id ("" is the list).
        intent.getStringExtra(EXTRA_DRAWER_GROUP)?.let { group ->
            navigateTo(R.string.drawer_groups, 0, flash = false)
            groupsPane?.show(true, group.ifEmpty { null })
            drawerLanding = group.ifEmpty { null }
            cameFromDrawer = true
            return
        }
        cameFromDrawer = false
        val section = intent.getIntExtra(EXTRA_SECTION_TITLE_RES, 0)
        if (section != 0) navigateTo(section, intent.getIntExtra(EXTRA_HIGHLIGHT_TITLE_RES, 0))
    }

    // A row of the root list into view, a little below the top, unless it is
    // already among the first rows the open header shows.
    private fun scrollRootTo(@androidx.annotation.StringRes title: Int) {
        val position = adapter.positionOf(title)
        if (position < ROOT_ROWS_IN_VIEW) return
        binding.settingsAppBar.setExpanded(false, false)
        (binding.settingsRecycler.layoutManager as? LinearLayoutManager)
            ?.scrollToPositionWithOffset(position, dp(72))
    }

    private fun selectTab(tab: Tab) {
        styleFromList = false
        if (tab == currentTab) return
        // A section's search lives in its toolbar, which the other tab
        // doesn't show, so it ends here. A query in the pill stays: both
        // tabs wear the pill.
        if (currentSection != null) setSearchActive(false)
        currentTab = tab
        currentSection = null
        render()
    }

    // A row of the open page into view, flashed as a search landing is: where
    // a greyed row that waits on it sends a tap (#323). A row already in full
    // view only flashes: the list stays where it is (#406).
    private fun showRow(@androidx.annotation.StringRes title: Int) {
        val position = adapter.reveal(title)
        if (position < 0) return
        if (!fullyInView(position)) {
            (binding.settingsRecycler.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(position, dp(72))
        }
        // A payload rebinds the row in place, so the flash isn't crossfaded.
        adapter.notifyItemChanged(position, SHOW_ROW)
    }

    // Whether all of a row shows, clear of the group label stuck over the
    // top. A row just unfolded isn't laid out yet, so it doesn't.
    private fun fullyInView(position: Int): Boolean {
        val list = binding.settingsRecycler
        if (list.hasPendingAdapterUpdates()) return false
        val row = list.findViewHolderForAdapterPosition(position)?.itemView
        return row != null && row.top >= stickyLabels.coveredTo && row.bottom <= list.height
    }

    private fun navigateTo(sectionTitleRes: Int, itemTitleRes: Int, flash: Boolean = true) {
        setSearchActive(false)
        if (flash) adapter.setHighlight(itemTitleRes)
        if (sectionTitleRes == styleSection.title) {
            currentSection = null
            if (currentTab != Tab.STYLE) selectTab(Tab.STYLE) else render()
        } else {
            if (currentTab != Tab.SETTINGS) selectTab(Tab.SETTINGS)
            currentSection = sections.firstOrNull { it.title == sectionTitleRes }
            render()
        }
        val position = adapter.positionOf(itemTitleRes)
        if (position >= 0) {
            (binding.settingsRecycler.layoutManager as? LinearLayoutManager)
                ?.scrollToPositionWithOffset(position, dp(72))
        } else if (flash) {
            // The row is currently hidden by its visibleIf; landing on the
            // section without a flash is the honest outcome.
            adapter.clearHighlight()
        }
    }


    private fun showPaletteSourcePicker() {
        val modes = PaletteSourceMode.entries
        val labels = modes.map { getString(EnumLabels.of(it)) }.toTypedArray()
        val current = modes.indexOf(viewModel.state.value.prefs.paletteSource)

        showChoice(R.string.color_palette, labels, current) { which ->
            val mode = modes[which]
            viewModel.set(Pref.paletteSource, mode)
            if (mode == PaletteSourceMode.CUSTOM) promptPaletteSeed()
        }
    }

    private fun promptPaletteSeed() {
        val input = EditText(this).apply {
            hint = getString(R.string.palette_seed_hint)
            setText(viewModel.state.value.prefs.paletteSeed.removePrefix("#"))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.palette_seed_title)
            .setView(com.supernova.launcher.ui.DialogField.wrap(input))
            .setPositiveButton(R.string.save) { _, _ ->
                val digits = input.text?.toString().orEmpty().trim().removePrefix("#")
                if (digits.length == 6 && digits.toLongOrNull(16) != null) {
                    viewModel.set(Pref.paletteSeed, "#$digits")
                } else {
                    Toast.makeText(this, R.string.palette_seed_invalid, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // The Custom engine's search URL, %s where the query goes. An address
    // that isn't http(s) is refused and the field stays open with the error.
    private fun promptSearchUrl(select: Boolean) {
        val prefs = viewModel.state.value.prefs
        val input = EditText(this).apply {
            hint = getString(R.string.search_web_custom_url)
            setText(prefs.searchWebCustomUrl.ifEmpty { "https://" })
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.search_web_custom_title)
            .setMessage(R.string.search_web_custom_message)
            .setView(com.supernova.launcher.ui.DialogField.wrap(input))
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val url = input.text?.toString().orEmpty().trim()
            if (!com.supernova.launcher.search.WebEngine.isUsableUrl(url)) {
                input.error = getString(R.string.search_web_custom_invalid)
                return@setOnClickListener
            }
            viewModel.set(Pref.searchWebCustomUrl, url)
            if (select) viewModel.set(Pref.searchWebProvider, com.supernova.launcher.search.WebProvider.CUSTOM)
            dialog.dismiss()
        }
    }

    // Current default home's label, shown as the row's value pill.
    private fun defaultLauncherLabel(): CharSequence? = HomeRole.defaultHomeLabel(this)

    // Once we hold the default, the system picker is the only place to change
    // it; ACTION_HOME_SETTINGS is the closest deep link every OEM ships.
    private fun openHomeSettings() {
        runLogged("open default home settings") { startActivity(HomeRole.homeSettingsIntent()) }
    }

    private fun isHomeRoleNeeded(): Boolean = HomeRole.isNeeded(this)

    private fun requestHomeRole() {
        HomeRole.requestIntent(this)?.let { requestHomeRoleLauncher.launch(it) }
    }

    // The action picker: the launcher's actions, any app (hidden ones
    // too) or one of its shortcuts, or an app's shortcut screen.
    private fun showActionPicker(title: String, actions: List<GestureAction>, save: (GestureBinding) -> Unit) {
        com.supernova.launcher.ui.ActionPickerSheet.show(this, viewModel, title, actions) { pick ->
            val binding = when (pick) {
                com.supernova.launcher.ui.ActionPick.None -> GestureBinding(GestureAction.NONE)
                is com.supernova.launcher.ui.ActionPick.Action -> GestureBinding(pick.action)
                is com.supernova.launcher.ui.ActionPick.Page ->
                    GestureBinding(GestureAction.JUMP_TO_PAGE, payload = pick.index.toString(), label = pick.label)
                is com.supernova.launcher.ui.ActionPick.App -> GestureBinding(
                    GestureAction.LAUNCH_APP,
                    payload = "${pick.app.packageName}/${pick.app.className}@${pick.app.userSerial}",
                    label = pick.app.label
                )
                is com.supernova.launcher.ui.ActionPick.Shortcut -> GestureBinding(
                    GestureAction.LAUNCH_SHORTCUT,
                    payload = "${pick.app.packageName}|${pick.shortcutId}@${pick.app.userSerial}",
                    label = pick.label
                )
                is com.supernova.launcher.ui.ActionPick.Activity ->
                    GestureBinding(GestureAction.LAUNCH_INTENT, payload = pick.intentUri, label = pick.label)
                // Only a folder's own swipe rows offer this: there is no
                // folder for a gesture to open an item of.
                is com.supernova.launcher.ui.ActionPick.FolderItem -> return@show
                is com.supernova.launcher.ui.ActionPick.Legacy -> {
                    pendingShortcutPick = save
                    runLogged("open shortcut creator") {
                        createGestureShortcut.launch(Intent(Intent.ACTION_CREATE_SHORTCUT).setComponent(pick.component))
                    }.onFailure {
                        pendingShortcutPick = null
                        Toast.makeText(this, R.string.launch_failed, Toast.LENGTH_SHORT).show()
                    }
                    return@show
                }
            }
            save(binding)
        }
    }

    private fun saveHomeButton(binding: GestureBinding) {
        viewModel.set(Pref.homeButtonAction, GestureDefaults.encodeBinding(binding))
        // Mirror the legacy pref so old builds and backups derive the same
        // behavior, like badgeStyle keeps badgeCounts in sync.
        viewModel.set(Pref.homeSearch, binding.action == GestureAction.OPEN_SEARCH)
    }

    // Icon shape: a sheet of every shape drawn as itself, so the choice is
    // made by looking at the shapes rather than by reading their names.
    private fun showIconShapePicker() {
        val prefs = viewModel.state.value.prefs
        val current = prefs.iconShape
        val custom = CustomShapeSpec.decode(prefs.iconShapeCustom)
        val sheetBinding = SheetIconShapeBinding.inflate(layoutInflater)
        val sheet = com.supernova.launcher.ui.Sheets.open(this)
        val accent = com.google.android.material.color.MaterialColors.getColor(
            sheetBinding.root, androidx.appcompat.R.attr.colorAccent
        )
        val dark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val corner = dp(SHAPE_TILE_CORNER_DP).toFloat()
        IconShape.entries.forEach { shape ->
            val tile = ItemIconShapeBinding.inflate(layoutInflater, sheetBinding.shapeGrid, false)
            val selected = shape == current
            tile.shapeLabel.setText(EnumLabels.of(shape))
            tile.shapeLabel.setTextColor(getColor(if (selected) R.color.textPrimary else R.color.textSecondary))
            if (selected) tile.shapeLabel.typeface = android.graphics.Typeface.DEFAULT_BOLD
            tile.shapeSwatch.set(shape, custom, if (selected) accent else getColor(R.color.textPrimary))
            tile.shapeTile.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = corner
                if (selected) {
                    setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(
                        accent, if (dark) SHAPE_TINT_DARK else SHAPE_TINT_LIGHT
                    ))
                    setStroke(dp(2), accent)
                } else {
                    setColor(getColor(R.color.settingsPickerTile))
                }
            }
            tile.root.contentDescription = getString(EnumLabels.of(shape))
            tile.root.isSelected = selected
            tile.root.setOnClickListener {
                sheet.dismiss()
                // CUSTOM routes through the per-corner editor; only its OK
                // commits, so cancelling never half-applies the shape.
                if (shape == IconShape.CUSTOM) showCustomShapeEditor() else viewModel.setIconShape(shape)
            }
            sheetBinding.shapeGrid.addView(
                tile.root,
                android.widget.GridLayout.LayoutParams(
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED),
                    android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
                ).apply { width = 0 }
            )
        }
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    // Per-corner editor for the CUSTOM icon shape: a 0-100% stepper plus a
    // Round/Squircle/Cut toggle per corner, previewed live. OK commits both
    // the spec and iconShape=CUSTOM together.
    private fun showCustomShapeEditor() {
        val dialogBinding = DialogCustomShapeBinding.inflate(layoutInflater)
        val spec = CustomShapeSpec.decode(viewModel.state.value.prefs.iconShapeCustom)
        // Working state, indexed in spec order [TL, TR, BR, BL].
        val radii = intArrayOf(spec.radiusAt(0), spec.radiusAt(1), spec.radiusAt(2), spec.radiusAt(3))
        val cuts = arrayOf(spec.cutAt(0), spec.cutAt(1), spec.cutAt(2), spec.cutAt(3))

        fun current() = CustomShapeSpec(radii.toList(), cuts.map { it.name })

        val values = listOf(
            dialogBinding.tlValue, dialogBinding.trValue, dialogBinding.brValue, dialogBinding.blValue
        )
        val cutToggles = listOf(
            dialogBinding.tlCut, dialogBinding.trCut, dialogBinding.brCut, dialogBinding.blCut
        )

        fun refresh() {
            values.forEachIndexed { index, view ->
                view.text = getString(R.string.opacity_percent, radii[index])
            }
            cutToggles.forEachIndexed { index, view ->
                view.text = getString(EnumLabels.of(cuts[index]))
            }
            dialogBinding.shapePreview.spec = current()
        }

        fun wireCorner(index: Int, minus: android.view.View, plus: android.view.View) {
            // Held, a stepper keeps going until the corner is round or square.
            fun nudge(delta: Int): Boolean {
                val target = (radii[index] + delta).coerceIn(0, 100)
                if (target == radii[index]) return false
                radii[index] = target
                refresh()
                return true
            }
            Steppers.hold(minus, { nudge(-RADIUS_STEP) })
            Steppers.hold(plus, { nudge(RADIUS_STEP) })
            cutToggles[index].setOnClickListener {
                cuts[index] = CornerCut.entries[(cuts[index].ordinal + 1) % CornerCut.entries.size]
                refresh()
            }
        }
        wireCorner(0, dialogBinding.tlMinus, dialogBinding.tlPlus)
        wireCorner(1, dialogBinding.trMinus, dialogBinding.trPlus)
        wireCorner(2, dialogBinding.brMinus, dialogBinding.brPlus)
        wireCorner(3, dialogBinding.blMinus, dialogBinding.blPlus)
        refresh()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.custom_shape_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(Pref.iconShapeCustom, current().encode())
                viewModel.setIconShape(IconShape.CUSTOM)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // Two chained time pickers: dark-from, then dark-until (D1).
    private fun showThemeScheduleEditor() {
        val prefs = viewModel.state.value.prefs
        // The phone's own 12- or 24-hour clock.
        val is24Hour = android.text.format.DateFormat.is24HourFormat(this)
        android.app.TimePickerDialog(
            this,
            { _, startHour, startMin ->
                android.app.TimePickerDialog(
                    this,
                    { _, endHour, endMin ->
                        viewModel.setThemeSchedule(startHour * 60 + startMin, endHour * 60 + endMin)
                    },
                    prefs.themeScheduleEnd / 60, prefs.themeScheduleEnd % 60, is24Hour
                ).apply { setTitle(getString(R.string.theme_schedule_until)) }.show()
            },
            prefs.themeScheduleStart / 60, prefs.themeScheduleStart % 60, is24Hour
        ).apply { setTitle(getString(R.string.theme_schedule_from)) }.show()
    }

    // Rows and columns edit against local state with a live mini-grid; only
    // OK commits, so Cancel never half-applies a grid.
    private fun showDesktopGridDialog() {
        val dialogBinding = DialogDesktopGridBinding.inflate(layoutInflater)
        val prefs = viewModel.state.value.prefs
        var rows = prefs.gridRows
        var cols = prefs.gridCols
        dialogBinding.gridPreview.cellColor = (0x30 shl 24) or (getColor(R.color.textPrimary) and 0xFFFFFF)

        fun refresh() {
            dialogBinding.rowsValue.text = rows.toString()
            dialogBinding.colsValue.text = cols.toString()
            dialogBinding.gridPreview.set(rows, cols)
        }
        // A grid set while Big grid was on keeps its size as the cap, so "+"
        // never shrinks it.
        val most = com.supernova.launcher.data.GridLimits.desktop(prefs)
        val mostRows = maxOf(most, prefs.gridRows)
        val mostCols = maxOf(most, prefs.gridCols)
        fun nudge(current: Int, delta: Int, least: Int, most: Int, set: (Int) -> Unit): Boolean {
            val target = (current + delta).coerceIn(least, most)
            if (target == current) return false
            set(target)
            refresh()
            return true
        }
        Steppers.hold(dialogBinding.rowsUp, { nudge(rows, 1, 2, mostRows) { rows = it } })
        Steppers.hold(dialogBinding.rowsDown, { nudge(rows, -1, 2, mostRows) { rows = it } })
        Steppers.hold(dialogBinding.colsUp, { nudge(cols, 1, 2, mostCols) { cols = it } })
        Steppers.hold(dialogBinding.colsDown, { nudge(cols, -1, 2, mostCols) { cols = it } })
        dialogBinding.subgridCheck.isChecked = prefs.subgrid
        dialogBinding.subgridToggle.setOnClickListener { dialogBinding.subgridCheck.toggle() }
        refresh()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.desktop_grid)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(Pref.gridRows, rows)
                viewModel.set(Pref.gridCols, cols)
                viewModel.set(Pref.subgrid, dialogBinding.subgridCheck.isChecked)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // The drawer twin of the desktop grid dialog, on the same layout: rows
    // and columns step down to 0 = Auto (both apply to the two grid styles);
    // the subgrid switch has no drawer meaning and hides. Portrait and
    // landscape each keep a grid, as the reference's dialog does (#472): a
    // switch on top picks which one the steppers edit, starting on the
    // orientation the screen is in. Only OK commits, both grids at once.
    private fun showDrawerGridDialog() {
        val dialogBinding = DialogDesktopGridBinding.inflate(layoutInflater)
        val prefs = viewModel.state.value.prefs
        // [rows, columns] per orientation.
        val portrait = intArrayOf(prefs.drawerRows, prefs.drawerColumns)
        val landscape = intArrayOf(prefs.drawerRowsLand, prefs.drawerColumnsLand)
        val sidewaysNow = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        var editing = if (sidewaysNow) landscape else portrait
        dialogBinding.gridPreview.cellColor = (0x30 shl 24) or (getColor(R.color.textPrimary) and 0xFFFFFF)
        dialogBinding.subgridRow.visibility = View.GONE
        val auto = getString(R.string.drawer_columns_auto)
        // The phone-shaped box's long and short sides, as the layout has it.
        val boxSides = dialogBinding.gridPreviewBox.layoutParams.let { it.height to it.width }
        dialogBinding.gridNote.visibility = View.VISIBLE

        fun refresh() {
            val sideways = editing === landscape
            dialogBinding.rowsValue.text = editing[0].takeIf { it > 0 }?.toString() ?: auto
            dialogBinding.colsValue.text = editing[1].takeIf { it > 0 }?.toString() ?: auto
            previewDrawerGrid(dialogBinding, editing[0], editing[1], sideways, boxSides)
            dialogBinding.gridNote.text = drawerGridNote(sideways)
        }
        val mostRows = maxOf(
            com.supernova.launcher.data.GridLimits.drawerRows(prefs), prefs.drawerRows, prefs.drawerRowsLand
        )
        val mostCols = maxOf(
            com.supernova.launcher.data.GridLimits.drawerColumns(prefs), prefs.drawerColumns, prefs.drawerColumnsLand
        )
        fun nudge(index: Int, delta: Int, most: Int): Boolean {
            val current = editing[index]
            val target = (current + delta).coerceIn(0, most)
            if (target == current) return false
            editing[index] = target
            refresh()
            return true
        }
        Steppers.hold(dialogBinding.rowsUp, { nudge(0, 1, mostRows) })
        Steppers.hold(dialogBinding.rowsDown, { nudge(0, -1, mostRows) })
        Steppers.hold(dialogBinding.colsUp, { nudge(1, 1, mostCols) })
        Steppers.hold(dialogBinding.colsDown, { nudge(1, -1, mostCols) })
        dialogBinding.gridOrientation.visibility = View.VISIBLE
        dialogBinding.gridOrientation.check(
            if (editing === landscape) R.id.gridLandscape else R.id.gridPortrait
        )
        dialogBinding.gridOrientation.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            editing = if (id == R.id.gridLandscape) landscape else portrait
            refresh()
        }
        refresh()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.drawer_grid)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(Pref.drawerRows, portrait[0])
                viewModel.set(Pref.drawerColumns, portrait[1])
                viewModel.set(Pref.drawerRowsLand, landscape[0])
                viewModel.set(Pref.drawerColumnsLand, landscape[1])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // The drawer grid dialog's preview: the box turns with the screen it
    // stands for, and shows the effective grid; Auto renders a
    // representative one. boxSides: the box's long and short side.
    private fun previewDrawerGrid(
        binding: DialogDesktopGridBinding,
        rows: Int,
        cols: Int,
        sideways: Boolean,
        boxSides: Pair<Int, Int>
    ) {
        val (long, short) = boxSides
        binding.gridPreviewBox.updateLayoutParams {
            width = if (sideways) long else short
            height = if (sideways) short else long
        }
        binding.gridPreview.set(
            rows.takeIf { it > 0 } ?: if (sideways) AUTO_PREVIEW_SHORT else AUTO_PREVIEW_ROWS,
            cols.takeIf { it > 0 } ?: if (sideways) AUTO_PREVIEW_LONG else AUTO_PREVIEW_COLS
        )
    }

    // The landscape grid adds what its Auto means.
    private fun drawerGridNote(landscape: Boolean): String {
        val rows = getString(R.string.drawer_grid_rows_note)
        return if (landscape) rows + "\n\n" + getString(R.string.drawer_grid_land_note) else rows
    }

    // Folder icon appearance: shape + outline/window-color toggles, all
    // edited against a live FolderIconDrawable preview of placeholder tiles.
    // Only OK commits the prefs.
    private fun showFolderIconEditor() {
        val dialogBinding = DialogFolderIconBinding.inflate(layoutInflater)
        val prefs = viewModel.state.value.prefs
        var shapeName = prefs.folderIconShape
        var plateColor = prefs.folderPlateColor
        dialogBinding.outlineCheck.isChecked = prefs.folderIconOutline
        dialogBinding.matchColorCheck.isChecked = prefs.folderMatchWindowColor

        // Placeholder members: colored tiles, so the preview needs no app icons.
        val sampleIcons = listOf(0xFFEF5350, 0xFF42A5F5, 0xFF66BB6A, 0xFFFFCA28).map { color ->
            android.graphics.drawable.GradientDrawable().apply {
                setColor(color.toInt())
                cornerRadius = 8f * resources.displayMetrics.density
            }
        }
        val resolved = Styles.resolve(this, prefs).of(SurfaceId.FOLDER)

        fun refresh() {
            dialogBinding.shapeValue.text = if (shapeName.isEmpty()) {
                getString(R.string.folder_shape_match_icons)
            } else {
                getString(EnumLabels.of(IconShape.fromName(shapeName)))
            }
            // The plate's own colour only counts while it doesn't match.
            val colorShown = if (dialogBinding.matchColorCheck.isChecked) View.GONE else View.VISIBLE
            dialogBinding.colorRow.visibility = colorShown
            dialogBinding.colorDivider.visibility = colorShown
            dialogBinding.colorValue.text = plateColorLabel(plateColor)
            dialogBinding.folderIconPreview.setImageDrawable(
                com.supernova.launcher.ui.FolderIconDrawable(
                    sampleIcons,
                    dp(FOLDER_PREVIEW_DP),
                    style = prefs.folderPreviewStyle,
                    plateColor = com.supernova.launcher.ui.FolderIconDrawable.plateColor(
                        dialogBinding.matchColorCheck.isChecked, plateColor, resolved.surface
                    ),
                    shape = com.supernova.launcher.ui.FolderIconDrawable.plateShape(shapeName, prefs),
                    customSpec = CustomShapeSpec.decode(prefs.iconShapeCustom),
                    outlineColor = if (dialogBinding.outlineCheck.isChecked) resolved.accent else 0,
                    outlineWidthPx = 2f * resources.displayMetrics.density,
                    prioritizeFirst = prefs.folderPrioritizeFirst,
                    glass = com.supernova.launcher.ui.FolderIconDrawable.glassFor(prefs),
                    shadow = prefs.iconShadow
                )
            )
        }

        dialogBinding.shapeRow.setOnClickListener { row ->
            // Opened over the row's value, at its end, in the dialog's window.
            val value = dialogBinding.shapeValue
            val valueX = IntArray(2).also(value::getLocationInWindow)[0] + value.width / 2f
            val shapes = IconShape.entries.filter { it != IconShape.SYSTEM }
            val names = listOf("") + shapes.map { it.name }
            val labels = listOf<CharSequence>(getString(R.string.folder_shape_match_icons)) +
                shapes.map { getString(EnumLabels.of(it)) }
            val current = names.indexOf(shapeName).coerceAtLeast(0)
            val extras = MenuExtras(inDialog = row to valueX)
            showChoice(getString(R.string.folder_icon_shape), labels, current, extras) { which ->
                shapeName = names[which]
                refresh()
            }
        }
        dialogBinding.colorRow.setOnClickListener {
            val palette = com.supernova.launcher.ui.theme.PaletteFactory.resolve(
                this, prefs.paletteSource, prefs.paletteSeed,
                com.supernova.launcher.ui.theme.ThemeEngine.accentColor(this, prefs.accentColor)
            )
            val pick = ColorPick(R.string.folder_plate_color, plateColor, FolderIconDrawable.DEFAULT_PLATE_COLOR)
            ColorSheet(this, palette, pick).show { plateColor = it; refresh() }
        }
        listOf(
            dialogBinding.outlineRow to dialogBinding.outlineCheck,
            dialogBinding.matchColorRow to dialogBinding.matchColorCheck
        ).forEach { (row, box) ->
            row.setOnClickListener { box.toggle() }
            box.setOnCheckedChangeListener { _, _ -> refresh() }
        }
        refresh()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.folder_icon_appearance)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(Pref.folderIconShape, shapeName)
                viewModel.set(Pref.folderIconOutline, dialogBinding.outlineCheck.isChecked)
                viewModel.set(Pref.folderMatchWindowColor, dialogBinding.matchColorCheck.isChecked)
                viewModel.set(Pref.folderPlateColor, plateColor)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // A curated color by name, any other by hex, and the opacity when it
    // isn't solid: "Red", "Red, 50%", "#3F51B5".
    private fun plateColorLabel(stored: String): String =
        SettingsCatalogue.colorLabel(this, stored, com.supernova.launcher.ui.FolderIconDrawable.DEFAULT_PLATE_COLOR)

    private fun showLockMethodPicker() {
        val methods = listOf(LockMethod.ACCESSIBILITY, LockMethod.DEVICE_ADMIN, LockMethod.ROOT)
        val labels = arrayOf(
            getString(R.string.lock_method_accessibility),
            getString(R.string.lock_method_device_admin),
            getString(R.string.lock_method_root)
        )
        val current = methods.indexOf(viewModel.state.value.prefs.lockMethod).coerceAtLeast(0)
        showChoice(R.string.lock_method, labels, current) { which ->
            if (methods[which] == LockMethod.ROOT) {
                pickRootLock()
                return@showChoice
            }
            if (methods[which] != LockMethod.DEVICE_ADMIN || SupernovaDeviceAdmin.isActive(this)) {
                viewModel.set(Pref.lockMethod, methods[which])
                return@showChoice
            }
            // Device admin's catch is said before the system screen, and the
            // method is kept only once the admin is really on.
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.device_admin_confirm_title)
                .setMessage(R.string.lock_admin_note)
                .setPositiveButton(R.string.continue_label) { _, _ -> launchDeviceAdminRequest() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    // Root is asked for once here, as device admin is: the method is kept
    // only when su grants, and the result is said either way (#599).
    private fun pickRootLock() {
        // The answer replaces the "asking" note rather than queueing behind it.
        val asking = Toast.makeText(this, R.string.root_asking, Toast.LENGTH_SHORT)
        val asked = RootLock.test { result ->
            asking.cancel()
            if (isDestroyed) return@test
            if (result == RootLock.Result.OK) viewModel.set(Pref.lockMethod, LockMethod.ROOT)
            Toast.makeText(this, RootLock.message(result) ?: R.string.root_granted, Toast.LENGTH_SHORT).show()
        }
        if (asked) asking.show()
    }

    private val deviceAdminLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (SupernovaDeviceAdmin.isActive(this)) viewModel.set(Pref.lockMethod, LockMethod.DEVICE_ADMIN)
            render()
        }

    private fun launchDeviceAdminRequest() {
        val intent = Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, SupernovaDeviceAdmin.component(this))
            .putExtra(
                android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                getString(R.string.lock_admin_explanation)
            )
        runLogged("ask for device admin") { deviceAdminLauncher.launch(intent) }
    }

    private fun showAutoBackups() {
        val backups = viewModel.autoBackups()
        if (backups.isEmpty()) {
            Toast.makeText(this, R.string.no_auto_backups, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = backups.map { file ->
            val stamp = file.name.removePrefix("layout-").removeSuffix(".json").substringBefore('-').toLongOrNull()
            if (stamp != null) AppFormat.dateTime(this, stamp) else file.name
        }.toTypedArray()

        showChoice(R.string.auto_backups, labels, -1) { which ->
            backup.pickAutomaticBackup(backups[which], labels[which])
        }
    }

    // Share a fresh export through a chooser. The payload is staged in
    // cacheDir/share, the only path the manifest FileProvider exposes.
    private fun shareBackup() {
        lifecycleScope.launch {
            runLogged("share backup") {
                val payload = viewModel.exportBackup()
                val dir = java.io.File(cacheDir, "share").apply { mkdirs() }
                val file = java.io.File(dir, "backup-${System.currentTimeMillis()}.json")
                file.writeText(payload)
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    this@SettingsActivity, "$packageName.fileprovider", file
                )
                val send = Intent(Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(send, getString(R.string.share_backup)))
            }.onFailure {
                Toast.makeText(
                    this@SettingsActivity,
                    getString(R.string.backup_export_failed, it.reason(this@SettingsActivity)),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // About > Crash log. Nothing to share: say so. Otherwise share it as a
    // file headed with the version and device a report needs, or clear it
    // once it has been sent so the next report holds only new crashes.
    private fun showCrashLog() {
        val count = SupernovaApp.crashCount(this)
        // No crash, but the log may still hold failures the app carried on
        // from (Diagnostics), which are worth sending too.
        val recovered = count == 0 && SupernovaApp.crashLog(this).length() > 0
        if (count == 0 && !recovered) {
            Toast.makeText(this, R.string.crash_log_none, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.crash_log)
            .setMessage(
                if (recovered) {
                    getString(R.string.crash_log_recovered_message)
                } else {
                    resources.getQuantityString(R.plurals.crash_log_message, count, count)
                }
            )
            .setPositiveButton(R.string.crash_log_share_button) { _, _ -> shareCrashLog() }
            .setNeutralButton(R.string.crash_log_clear) { _, _ ->
                SupernovaApp.crashLog(this).delete()
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // Staged in cacheDir/share like the backup, the only path the manifest
    // FileProvider exposes.
    private fun shareCrashLog() {
        runLogged("share crash log") {
            val header = "${getString(R.string.app_name)} ${SupernovaApp.versionLabel(this)}\n" +
                "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}), " +
                "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n"
            val dir = java.io.File(cacheDir, "share").apply { mkdirs() }
            val file = java.io.File(dir, "super-launcher-crash-log.txt")
            file.writeText(header + SupernovaApp.crashLog(this).readText())
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.crash_log_subject))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, getString(R.string.crash_log_share)))
        }.onFailure {
            val text = getString(R.string.crash_log_share_failed, it.reason(this@SettingsActivity))
            Toast.makeText(this, text, Toast.LENGTH_LONG)
                .show()
        }
    }

    private fun confirmResetCustomIcons() {
        val count = viewModel.customIcons()
        if (count.total == 0) {
            Toast.makeText(this, R.string.reset_custom_icons_none_toast, Toast.LENGTH_SHORT).show()
            return
        }
        // A tick per kind that has custom icons, with its count; only the
        // drawer's apps start ticked, so icons given to apps on the home
        // screen and folder, tab, shortcut and contact icons stay unless
        // picked (#168, #211).
        val kinds = CustomIcons.Kind.entries.filter { count.of(it) > 0 }
        val ticked = kinds.filterTo(mutableSetOf()) { it == CustomIcons.Kind.APPS }
        val density = resources.displayMetrics.density
        fun dpPx(value: Int) = (value * density).toInt()
        val column = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dpPx(TICK_LIST_SIDE_DP), dpPx(TICK_LIST_GAP_DP), dpPx(TICK_LIST_SIDE_DP), dpPx(TICK_LIST_GAP_DP))
        }
        var resetButton: android.widget.Button? = null
        // The dialog buttons' colour has no disabled state, so dim by hand.
        fun updateReset() = resetButton?.run {
            isEnabled = ticked.isNotEmpty()
            alpha = if (isEnabled) 1f else DISABLED_ALPHA
        }
        kinds.forEach { kind ->
            column.addView(android.widget.CheckBox(this).apply {
                text = resetKindLabel(kind, count.of(kind))
                minHeight = dpPx(TICK_ROW_MIN_DP)
                // The box drawable has no inset of its own.
                setPaddingRelative(dpPx(12), paddingTop, paddingEnd, paddingBottom)
                isChecked = kind in ticked
                setOnCheckedChangeListener { _, checked ->
                    if (checked) ticked.add(kind) else ticked.remove(kind)
                    updateReset()
                }
            })
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.reset_custom_icons)
            .setMessage(R.string.reset_custom_icons_message)
            .setView(column)
            .setPositiveButton(R.string.reset) { _, _ -> viewModel.resetCustomIcons(ticked.toSet()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
        // Reset is destructive: red.
        resetButton = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).apply {
            setTextColor(getColor(R.color.accentRedText))
        }
        updateReset()
        // Room under the buttons, which sit close to the dialog's edge.
        dialog.findViewById<View>(androidx.appcompat.R.id.buttonPanel)?.let {
            it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom + dpPx(BUTTON_BAR_EXTRA_DP))
        }
    }

    // "Apps • 2", the dot and count faded.
    private fun resetKindLabel(kind: CustomIcons.Kind, count: Int): CharSequence {
        val name = getString(
            when (kind) {
                CustomIcons.Kind.APPS -> R.string.reset_custom_icons_apps
                CustomIcons.Kind.PLACED_APPS -> R.string.reset_custom_icons_placed_apps
                CustomIcons.Kind.FOLDERS -> R.string.reset_custom_icons_folders
                CustomIcons.Kind.SHORTCUTS -> R.string.reset_custom_icons_shortcuts
            }
        )
        return android.text.SpannableStringBuilder(name).apply {
            val start = length
            append(" • $count")
            setSpan(
                android.text.style.ForegroundColorSpan(getColor(R.color.textSecondary)),
                start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    // Show keyboard turned on while the drawer field opens global search:
    // that field takes no typing, so the keyboard needs it back as the
    // drawer's own (#482). Cancel puts the switch back.
    private fun confirmDrawerKeyboard() {
        var confirmed = false
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.drawer_auto_keyboard)
            .setMessage(R.string.drawer_keyboard_turns_off_global)
            .setPositiveButton(R.string.turn_on) { _, _ ->
                confirmed = true
                val prefs = viewModel.state.value.prefs
                val bar = com.supernova.launcher.ui.settings.SearchBarPrefs
                    .withDrawerBar(prefs) { it.copy(globalOnTap = false) }
                viewModel.set(Pref.searchBarConfig, bar.searchBarConfig)
                viewModel.set(Pref.drawerAutoKeyboard, true)
            }
            .setNegativeButton(R.string.cancel, null)
            .setOnDismissListener { if (!confirmed) render() }
            .show()
    }

    private fun confirmResetHiddenLabels() {
        if (viewModel.hiddenLabels().total == 0) {
            Toast.makeText(this, R.string.reset_hidden_labels_empty, Toast.LENGTH_SHORT).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.reset_hidden_labels)
            .setMessage(R.string.reset_hidden_labels_confirm)
            .setPositiveButton(R.string.reset) { _, _ -> viewModel.resetHiddenLabels() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun confirmResetToDefaults() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.reset_to_default)
            .setMessage(R.string.reset_to_default_message)
            .setPositiveButton(R.string.reset) { _, _ ->
                lifecycleScope.launch {
                    // Capture the doomed widget ids before the model goes away.
                    val widgetIds = runLogged("read widget ids before reset") {
                        viewModel.persistedWidgetIds()
                    }.getOrNull().orEmpty()
                    runLogged("reset to defaults") { viewModel.resetToDefaults() }
                        .onSuccess {
                            // Free the host ids now instead of waiting for the
                            // next launcher create's orphan sweep; the host is
                            // addressed purely by id, so a local instance works.
                            runLogged("delete widget ids") {
                                val host = android.appwidget.AppWidgetHost(
                                    applicationContext, SupernovaWidgetHost.HOST_ID
                                )
                                widgetIds.forEach(host::deleteAppWidgetId)
                            }
                            Toast.makeText(this@SettingsActivity, R.string.reset_done, Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            Toast.makeText(
                                this@SettingsActivity,
                                getString(R.string.reset_failed, it.reason(this@SettingsActivity)),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ProcessPhoenix-style restart: schedule the launcher's MAIN/HOME intent
    // a beat from now, then hard-exit the process. recreate() only rebuilds
    // one activity; a real restart needs a fresh process.
    // It closes Settings and the home screen at once: asked first.
    private fun confirmRestart() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.restart_launcher_q)
            .setMessage(R.string.restart_launcher_message)
            .setPositiveButton(R.string.restart) { _, _ -> restartLauncher() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun restartLauncher() {
        runLogged("restart launcher") {
            val intent = Intent(this, LauncherActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val pending = android.app.PendingIntent.getActivity(
                applicationContext,
                0,
                intent,
                android.app.PendingIntent.FLAG_CANCEL_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            getSystemService(android.app.AlarmManager::class.java)?.set(
                android.app.AlarmManager.RTC,
                System.currentTimeMillis() + 100,
                pending
            )
            finishAffinity()
            Runtime.getRuntime().exit(0)
        }
    }

    // Multi-select mirroring the hidden-apps picker. An empty stored set means
    // The Test notification badge. The badge only shows with notification
    // access, so that is asked for first, as switching badges on does.
    private fun postTestBadge() {
        if (!SupernovaNotificationListener.isEnabled(this)) {
            com.supernova.launcher.ui.PermissionPrompts
                .explainNotificationAccess(this, R.string.notification_access_badges)
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPostNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val posted = com.supernova.launcher.notification.BadgeTestNotification.post(this)
        // What the listener makes of every app's notifications, once the
        // test has landed: the crash log is all a "only the test badges"
        // report (#344) has to go on.
        if (posted) {
            val app = applicationContext
            window.decorView.postDelayed({
                Diagnostics.note("badge test", SupernovaNotificationListener.report(app))
            }, BADGE_REPORT_DELAY_MS)
        }
        if (!posted) Toast.makeText(this, R.string.badge_test_blocked, Toast.LENGTH_LONG).show()
    }

    // "badge everything", so the dialog opens fully checked and re-checking
    // every app normalizes back to empty (keeping new installs badged).
    private fun showBadgedAppsPicker() {
        val apps = viewModel.state.value.apps
        if (apps.isEmpty()) return
        val keys = apps.map { "${it.userSerial}/${it.packageName}/${it.className}" }
        val stored = viewModel.state.value.prefs.badgeApps
        val selected = (if (stored.isEmpty()) keys else stored).toMutableSet()
        showAppChecklist(
            title = getString(R.string.badged_apps),
            apps = apps,
            checked = { "${it.userSerial}/${it.packageName}/${it.className}" in selected },
            onSave = { changes ->
                changes.forEach { (app, isChecked) ->
                    val key = "${app.userSerial}/${app.packageName}/${app.className}"
                    if (isChecked) selected.add(key) else selected.remove(key)
                }
                viewModel.set(Pref.badgeApps, if (selected.containsAll(keys)) emptySet() else selected.toSet())
            }
        )
    }

    // Multi-select over the whole chip set; the stored order follows the enum,
    // which is the order the row draws them in.
    private fun showSearchChipsEditor() {
        val all = com.supernova.launcher.search.SearchChip.entries
        val labels = all.map { getString(EnumLabels.of(it)) }.toTypedArray()
        val selected = com.supernova.launcher.search.SearchChip
            .decode(viewModel.state.value.prefs.searchChips)
        val checked = BooleanArray(all.size) { all[it] in selected }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.search_chips)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(
                    Pref.searchChips,
                    com.supernova.launcher.search.SearchChip.encode(
                        all.filterIndexed { index, _ -> checked[index] }
                    )
                )
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // The app pickers: search, ticked apps first, and nothing applied until
    // Save, which hands over only the ticks that changed.
    private fun showAppChecklist(
        title: CharSequence,
        apps: List<LaunchableApp>,
        checked: (LaunchableApp) -> Boolean,
        onSave: (Map<LaunchableApp, Boolean>) -> Unit
    ) {
        val states = apps.map(checked).toBooleanArray()
        val checklist = com.supernova.launcher.ui.AppChecklist(
            this, apps, states.copyOf(), viewModel.appCatalog()::iconFor, LaunchableApp::label
        )
        checklist.show(title) { ticks ->
            val changes = apps.indices.filter { ticks[it] != states[it] }.associate { apps[it] to ticks[it] }
            if (changes.isNotEmpty()) onSave(changes)
        }
    }

    private fun showHiddenAppsPicker() {
        showAppChecklist(
            title = getString(R.string.hidden_apps),
            apps = viewModel.state.value.apps,
            checked = { viewModel.isAppHidden(it) },
            onSave = { changes -> changes.forEach { (app, hidden) -> viewModel.setAppHidden(app, hidden) } }
        )
    }

    // The picker shows what a pack looks like rather than only naming
    // it - a pack's name says nothing about its icons. Each row samples a few
    // drawables from the pack itself; the sampling is off the main thread
    // because it opens another app's resources, and the row draws as soon as
    // its own sample lands rather than waiting for every pack.
    // A settings choice opens as a menu under the row you tapped, not as
    // a dialog in the middle of a dimmed screen. Every choice picker on this
    // screen goes through here so they all behave that way. Without a live
    // anchor - a picker reached from inside a dialog, or one whose row has
    // scrolled off - it falls back to the dialog this used to be, because a
    // popup would open behind that dialog's window.
    // How a choice menu opens beyond its options: from a row inside a dialog,
    // and with a colour dot per option.
    private class MenuExtras(val inDialog: Pair<View, Float>? = null, val swatches: List<Int?>? = null)

    private fun showChoice(
        title: CharSequence?,
        labels: List<CharSequence>,
        selected: Int,
        // inDialog: a row inside a dialog, and where it was pressed in the
        // dialog's window (hung off the settings row under the dialog, the
        // menu opened behind it); swatches: a colour dot per option.
        extras: MenuExtras = MenuExtras(),
        onPick: (Int) -> Unit
    ) {
        val inDialog = extras.inDialog
        val anchor = inDialog?.first ?: menuAnchor?.takeIf { it.isAttachedToWindow && it.isShown }
        if (anchor == null) {
            // The title earns its place only here: a menu hanging off a row
            // is already labelled by the row.
            MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setSingleChoiceItems(
                    labels.map { it.toString() }.toTypedArray(), selected
                ) { dialog, which ->
                    dialog.dismiss()
                    onPick(which)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        // An unstyled popup is the theme's surface, the cards' own colour;
        // over the cards it takes the raised one, as dialogs and sheets do.
        val popup = Styles.resolve(this, viewModel.state.value.prefs).of(SurfaceId.POPUP)
        val surface = if (popup.surface == getColor(R.color.surface)) {
            com.supernova.launcher.ui.theme.ResolvedSurface(
                getColor(R.color.raised), popup.text, popup.accent, popup.cornerRadiiDp
            )
        } else {
            popup
        }
        ChoiceMenu.show(
            anchor = anchor,
            touchX = inDialog?.second ?: menuTouchX,
            surface = surface,
            labels = labels,
            selected = selected,
            speed = Animations.factor(viewModel.state.value.prefs),
            alignToAnchorEnd = true,
            swatches = extras.swatches,
            onPick = onPick
        )
    }

    // Most pickers hold their options as an Array<String>, and name themselves
    // with a string resource, because that is what the dialog API this
    // replaced took. Both spellings pass straight through rather than being
    // converted at every call site.
    private fun showChoice(
        @androidx.annotation.StringRes title: Int,
        labels: List<CharSequence>,
        selected: Int,
        onPick: (Int) -> Unit
    ) = showChoice(getString(title), labels, selected, onPick = onPick)

    private fun showChoice(
        @androidx.annotation.StringRes title: Int,
        labels: Array<String>,
        selected: Int,
        onPick: (Int) -> Unit
    ) = showChoice(getString(title), labels.toList(), selected, onPick = onPick)

    private fun showChoice(
        title: CharSequence,
        labels: Array<String>,
        selected: Int,
        onPick: (Int) -> Unit
    ) = showChoice(title, labels.toList(), selected, onPick = onPick)

    private fun showIconPackPicker() {
        lifecycleScope.launch {
            val packs = viewModel.availableIconPacks()
            if (packs.isEmpty()) {
                Toast.makeText(this@SettingsActivity, R.string.icon_pack_none_installed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val packages = listOf("") + packs.map { it.packageName }
            val labels = listOf(getString(R.string.icon_pack_system)) + packs.map { it.label }
            val current = packages.indexOf(viewModel.state.value.prefs.iconPack).coerceAtLeast(0)

            val sheetBinding = SheetIconPackBinding.inflate(layoutInflater)
            val sheet = com.supernova.launcher.ui.Sheets.open(this@SettingsActivity)
            val list = sheetBinding.packList
            list.layoutManager = LinearLayoutManager(this@SettingsActivity)
            list.addItemDecoration(PackDividers(getColor(R.color.settingsDivider)))
            list.adapter = IconPackChoiceAdapter(packages, labels, current) { chosen ->
                viewModel.set(Pref.iconPack, chosen)
                sheet.dismiss()
            }
            sheet.setContentView(sheetBinding.root)
            sheet.show()
            list.scrollToPosition(current)
        }
    }

    // Hairlines between the pack rows, from the text's 24dp inset to the edge.
    private inner class PackDividers(color: Int) : androidx.recyclerview.widget.RecyclerView.ItemDecoration() {
        private val paint = android.graphics.Paint().apply { this.color = color }
        private val start = dp(PACK_TEXT_START_DP).toFloat()

        override fun onDraw(
            canvas: android.graphics.Canvas,
            parent: androidx.recyclerview.widget.RecyclerView,
            state: androidx.recyclerview.widget.RecyclerView.State
        ) {
            for (i in 0 until parent.childCount) {
                val child = parent.getChildAt(i)
                if (parent.getChildAdapterPosition(child) == 0) continue
                val top = child.top + child.translationY
                canvas.drawRect(start, top, child.right.toFloat(), top + 1f, paint)
            }
        }
    }

    // Rows are (package, label) pairs with "" first for the system default.
    private inner class IconPackChoiceAdapter(
        private val packages: List<String>,
        private val labels: List<String>,
        private val selected: Int,
        private val onPick: (String) -> Unit
    ) : androidx.recyclerview.widget.RecyclerView.Adapter<IconPackChoiceAdapter.Holder>() {

        // package -> the drawables sampled for its preview strip, so scrolling
        // back to a row doesn't re-open the pack's resources.
        private val samples = mutableMapOf<String, List<android.graphics.drawable.Drawable>>()

        inner class Holder(val binding: ItemIconPackChoiceBinding) :
            androidx.recyclerview.widget.RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): Holder =
            Holder(ItemIconPackChoiceBinding.inflate(layoutInflater, parent, false))

        override fun getItemCount(): Int = packages.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val packPackage = packages[position]
            holder.binding.packLabel.text = labels[position]
            val chosen = position == selected
            holder.binding.packSelected.visibility = if (chosen) View.VISIBLE else View.INVISIBLE
            holder.binding.root.isSelected = chosen
            // The current pack wears the accent's faint wash.
            holder.binding.root.background = if (chosen) {
                val accent = com.google.android.material.color.MaterialColors.getColor(
                    holder.binding.root, androidx.appcompat.R.attr.colorAccent
                )
                androidx.core.graphics.ColorUtils.setAlphaComponent(accent, PACK_TINT).toDrawable()
            } else {
                null
            }
            holder.binding.root.setOnClickListener { onPick(packPackage) }

            val strip = holder.binding.packPreview
            strip.removeAllViews()
            // The system row has no pack to sample from.
            if (packPackage.isEmpty()) {
                strip.visibility = View.GONE
                return
            }
            samples[packPackage]?.let {
                fillPreview(strip, it)
                return
            }
            strip.visibility = View.GONE
            lifecycleScope.launch {
                val drawables = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val names = viewModel.packDrawableNames(packPackage)
                    // Spread the sample across the pack instead of taking the
                    // first few: the list is alphabetical, so the front of it
                    // is whatever the pack named with digits and symbols -
                    // never a fair picture of the set.
                    val step = maxOf(1, names.size / PREVIEW_ICONS)
                    names.asSequence()
                        .filterIndexed { index, _ -> index % step == 0 }
                        .mapNotNull { viewModel.appCatalog().packDrawable(packPackage, it) }
                        .take(PREVIEW_ICONS)
                        .toList()
                }
                samples[packPackage] = drawables
                // The row may have been recycled onto another pack by now.
                if (holder.bindingAdapterPosition == position) fillPreview(strip, drawables)
            }
        }

        private fun fillPreview(
            strip: android.widget.LinearLayout,
            drawables: List<android.graphics.drawable.Drawable>
        ) {
            strip.removeAllViews()
            if (drawables.isEmpty()) {
                strip.visibility = View.GONE
                return
            }
            strip.visibility = View.VISIBLE
            val size = dp(PACK_PREVIEW_ICON_DP)
            val gap = (8 * resources.displayMetrics.density).toInt()
            drawables.forEach { drawable ->
                strip.addView(
                    android.widget.ImageView(this@SettingsActivity).apply {
                        setImageDrawable(drawable)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    android.widget.LinearLayout.LayoutParams(size, size).apply { marginEnd = gap }
                )
            }
        }
    }

    // Popup menu row configuration: two checkbox groups (Home / Drawer), one
    // per optional row. OK commits both prefs; decode/encode round-trips the
    // "" = defaults convention via the NONE token.
    private fun showPopupRowsDialog() {
        val prefs = viewModel.state.value.prefs
        val homeSelected = com.supernova.launcher.ui.PopupRows
            .decode(prefs.popupItemsHome, com.supernova.launcher.ui.PopupRows.homeDefaults)
            .toMutableSet()
        val drawerSelected = com.supernova.launcher.ui.PopupRows
            .decode(prefs.popupItemsDrawer, com.supernova.launcher.ui.PopupRows.drawerDefaults)
            .toMutableSet()

        val density = resources.displayMetrics.density
        fun dpPx(value: Int) = (value * density).toInt()
        val column = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dpPx(20), dpPx(8), dpPx(20), dpPx(8))
        }

        fun header(titleRes: Int) {
            column.addView(android.widget.TextView(this).apply {
                text = getString(titleRes)
                setTextColor(com.supernova.launcher.ui.theme.CustomAccent.of(column))
                textSizeOf(R.dimen.text_secondary)
                setPadding(0, dpPx(12), 0, dpPx(4))
            })
        }

        fun checkboxes(
            choices: List<com.supernova.launcher.ui.PopupExtraRow>,
            selected: MutableSet<com.supernova.launcher.ui.PopupExtraRow>
        ) {
            choices.forEach { row ->
                column.addView(android.widget.CheckBox(this).apply {
                    text = getString(EnumLabels.of(row))
                    // The box drawable has no inset of its own.
                    setPaddingRelative(dpPx(12), paddingTop, paddingEnd, paddingBottom)
                    isChecked = row in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(row) else selected.remove(row)
                    }
                })
            }
        }

        header(R.string.settings_section_home)
        checkboxes(com.supernova.launcher.ui.PopupRows.homeChoices, homeSelected)
        header(R.string.settings_section_drawer)
        checkboxes(com.supernova.launcher.ui.PopupRows.drawerChoices, drawerSelected)

        val scroll = android.widget.ScrollView(this).apply { addView(column) }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.popup_menu_rows)
            .setView(scroll)
            .setPositiveButton(R.string.ok) { _, _ ->
                viewModel.set(Pref.popupItemsHome, com.supernova.launcher.ui.PopupRows.encode(homeSelected))
                viewModel.set(Pref.popupItemsDrawer, com.supernova.launcher.ui.PopupRows.encode(drawerSelected))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    companion object {
        private const val DISABLED_ALPHA = 0.38f
        // The drawer grid preview at Auto: portrait rows and columns, and the
        // landscape box's short and long side.
        private const val AUTO_PREVIEW_ROWS = 6
        private const val AUTO_PREVIEW_COLS = 4
        private const val AUTO_PREVIEW_SHORT = 3
        private const val AUTO_PREVIEW_LONG = 7
        private const val BADGE_REPORT_DELAY_MS = 2000L

        // Lines a tick box up with the dialog message's 24dp text edge.
        private const val TICK_LIST_SIDE_DP = 18
        private const val TICK_LIST_GAP_DP = 8
        private const val TICK_ROW_MIN_DP = 48
        private const val BUTTON_BAR_EXTRA_DP = 12

        // Each root section's icon and the blurb under its title.
        private val ROOT_SECTIONS: Map<Int, Pair<Int, Int>> = mapOf(
            R.string.settings_section_home to (R.drawable.ic_settings_home to R.string.section_home_subtitle),
            R.string.settings_section_dock to (R.drawable.ic_settings_dock to R.string.section_dock_subtitle),
            R.string.settings_section_drawer to (R.drawable.ic_settings_drawer to R.string.section_drawer_subtitle),
            R.string.settings_section_search to (R.drawable.ic_settings_search to R.string.section_search_subtitle),
            R.string.settings_section_feed to (R.drawable.ic_settings_feed to R.string.section_feed_subtitle),
            R.string.settings_section_folders to (R.drawable.ic_settings_folders to R.string.section_folders_subtitle),
            R.string.settings_section_icons to (R.drawable.ic_settings_icons to R.string.section_icons_subtitle),
            R.string.gestures to (R.drawable.ic_settings_gestures to R.string.section_gestures_subtitle),
            R.string.settings_section_backup to (R.drawable.ic_settings_backup to R.string.section_backup_subtitle),
            R.string.about to (R.drawable.ic_settings_about to R.string.section_about_subtitle),
            R.string.labs to (R.drawable.ic_settings_labs to R.string.section_labs_subtitle),
            R.string.permissions to (R.drawable.ic_settings_permissions to R.string.section_permissions_subtitle)
        )

        private const val STATE_TAB = "settings_tab"

        // Grouped pages' cards on a styled Settings surface: how far toward
        // white they are lifted from it, light or dark.
        private const val OPAQUE = 0xFF000000.toInt()
        private const val HALF = 0.5
        private const val TAB_TEXT_ALPHA = 0xB3
        private const val CARD_LIFT_LIGHT = 0.7f
        private const val CARD_LIFT_DARK = 0.06f
        // The icon pack sheet: its rows' text inset, the preview icons, and
        // the current pack's accent wash.
        private const val PACK_TEXT_START_DP = 24
        private const val PACK_PREVIEW_ICON_DP = 28
        private const val PACK_TINT = 0x1A

        // The icon shape sheet's tiles: their corners, and the current one's
        // accent wash, light or dark.
        private const val SHAPE_TILE_CORNER_DP = 18
        private const val SHAPE_TINT_LIGHT = 0x1F
        private const val SHAPE_TINT_DARK = 0x33

        // The folder icon dialog's live preview, on its 128dp card.
        private const val FOLDER_PREVIEW_DP = 80


        private const val STATE_SECTION = "settings_section"
        private const val STATE_GROUP = "settings_group"
        private const val STATE_OPEN_ACCORDIONS = "settings_open_accordions"
        private const val UI_STATE_PREFS = "settings_ui_state"
        private const val KEY_OPEN_ACCORDIONS = "open_accordions"

        // How many of a pack's drawables the icon pack picker samples per row.
        // Enough to read the pack's style, few enough that the strip fits a
        // narrow phone without scrolling.
        private const val PREVIEW_ICONS = 5

        // Corner radius stepper increment in the custom shape editor.
        private const val RADIUS_STEP = 5

        // A permission refusal quicker than this never showed a dialog.
        private const val NO_DIALOG_MS = 400L
        // Rows the root list shows under its open header on a phone: one of
        // these needs no scroll to come back to.
        private const val ROOT_ROWS_IN_VIEW = 8

        // Deep link from the global search overlay's settings results.
        // The home search bar's "Search bar settings" row opens the bar's
        // own page, not just the Search page that leads to it.
        const val EXTRA_OPEN_SEARCH_BAR = "extra_open_search_bar"
        const val EXTRA_SECTION_TITLE_RES = "extra_section_title_res"
        const val EXTRA_HIGHLIGHT_TITLE_RES = "extra_highlight_title_res"
        private const val SHOW_ROW = "show_row"
        const val EXTRA_DRAWER_GROUP = "extra_drawer_group"

        // Widest the settings content column grows in landscape, as a
        // multiple of the display's short edge - the width it has in
        // portrait, plus enough slack to use some of the extra room.
    }
}
