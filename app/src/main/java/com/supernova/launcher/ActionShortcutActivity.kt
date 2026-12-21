package com.supernova.launcher

import android.app.Dialog
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import com.supernova.launcher.gesture.ActionShortcut
import com.supernova.launcher.gesture.GestureAction
import com.supernova.launcher.gesture.GestureBinding
import com.supernova.launcher.ui.ActionIcons
import com.supernova.launcher.ui.ActionPick
import com.supernova.launcher.ui.ActionPickerSheet
import com.supernova.launcher.ui.ExternalActions
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.theme.ThemeEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

// "Super Launcher action", the shortcut screen (ACTION_CREATE_SHORTCUT) other apps
// list: KWGT's and Tasker's shortcut pickers, other launchers' (#591). The
// launcher's actions in a sheet over the app that asked; the one picked goes
// back as a shortcut that opens the launcher and runs it (ExternalActions).
class ActionShortcutActivity : AppCompatActivity() {

    private val viewModel: LauncherViewModel by viewModels { LauncherViewModel.Factory(appGraph) }
    private var sheet: Dialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The sheet's colours resolve through the accent overlay.
        ThemeEngine.applyAccent(this, runBlocking { appGraph.preferences.flow.first() }.accentColor)
        val catalog = viewModel.appCatalog()
        val offered = ActionShortcut.offered(ActionShortcut.external, catalog.hasPrivateSpace())
        sheet = ActionPickerSheet.showActions(this, viewModel, getString(R.string.action_shortcut_label), offered) {
            val (bound, label) = when (it) {
                is ActionPick.Action -> GestureBinding(it.action) to it.label
                is ActionPick.Page -> GestureBinding(GestureAction.JUMP_TO_PAGE, it.index.toString()) to it.label
                else -> return@showActions
            }
            val icon = AppCompatResources.getDrawable(this, ActionIcons.of(bound.action))
                ?.let(catalog::renderActionTile)
            setResult(RESULT_OK, ExternalActions.result(this, bound, label, icon))
            finish()
        }.apply {
            // Closed with nothing picked: the caller gets RESULT_CANCELED.
            setOnDismissListener { if (!isFinishing) finish() }
        }
    }

    override fun onDestroy() {
        // A rotation shows a new sheet; this one goes without finishing.
        sheet?.setOnDismissListener(null)
        sheet?.dismiss()
        sheet = null
        super.onDestroy()
    }
}
