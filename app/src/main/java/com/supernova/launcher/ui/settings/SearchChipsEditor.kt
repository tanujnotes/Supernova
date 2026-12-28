package com.supernova.launcher.ui.settings

import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.data.Pref
import com.supernova.launcher.data.PrefWrite
import com.supernova.launcher.search.CustomSearchChip
import com.supernova.launcher.search.SearchChip
import com.supernova.launcher.ui.DialogField
import com.supernova.launcher.ui.dp

// Keep both lists local until Save so Cancel also undoes additions, edits and removals.
internal class SearchChipsEditor(private val context: Context, prefs: LauncherPrefs) {
    private val selected = SearchChip.decode(prefs.searchChips).toMutableSet()
    private val custom = CustomSearchChip.decode(prefs.customSearchChips).toMutableList()
    private val rows = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPaddingRelative(dp(SIDE_DP), dp(TOP_DP), dp(SIDE_DP), 0)
    }
    private val scroll = ScrollView(context).apply { addView(rows) }

    fun show(save: (List<PrefWrite<*>>) -> Unit) {
        refresh()
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.search_chips)
            .setView(scroll)
            .setNeutralButton(R.string.search_chip_add, null)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                save(
                    listOf(
                        PrefWrite(Pref.searchChips, SearchChip.encode(SearchChip.entries.filter { it in selected })),
                        PrefWrite(Pref.customSearchChips, CustomSearchChip.encode(custom))
                    )
                )
            }
            .show()
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener { edit(null) }
    }

    private fun refresh() {
        rows.removeAllViews()
        SearchChip.entries.forEach { chip ->
            rows.addView(checkBox(context.getString(EnumLabels.of(chip)), chip in selected) { checked ->
                if (checked) selected.add(chip) else selected.remove(chip)
            })
        }
        custom.forEachIndexed { index, chip ->
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            val check = checkBox(chip.name, chip.enabled) { custom[index] = chip.copy(enabled = it) }
            row.addView(check, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            val button = ImageButton(context).apply {
                setImageResource(R.drawable.ic_menu_edit)
                setColorFilter(context.getColor(R.color.textPrimary))
                setBackgroundResource(R.drawable.ripple_icon)
                contentDescription = context.getString(R.string.search_chip_edit, chip.name)
                setOnClickListener { edit(index) }
            }
            row.addView(button, context.dp(TOUCH_DP), context.dp(TOUCH_DP))
            rows.addView(row)
        }
    }

    private fun checkBox(label: String, checked: Boolean, change: (Boolean) -> Unit) =
        MaterialCheckBox(context).apply {
            text = label
            minHeight = dp(TOUCH_DP)
            isChecked = checked
            addOnCheckedStateChangedListener { box, _ -> change(box.isChecked) }
        }

    private fun edit(index: Int?) {
        val chip = index?.let { custom[it] }
        val name = EditText(context).apply {
            setHint(R.string.edit_name)
            setSingleLine()
            setText(chip?.name)
        }
        val url = EditText(context).apply {
            setHint(R.string.search_web_custom_url)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(chip?.template ?: "https://")
            setSelection(length())
        }
        val fields = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(DialogField.wrap(name))
            addView(DialogField.wrap(url))
        }
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.search_web_custom_title)
            .setMessage(R.string.search_web_custom_message)
            .setView(ScrollView(context).apply { addView(fields) })
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
        if (index != null) {
            builder.setNeutralButton(R.string.remove) { _, _ ->
                custom.removeAt(index)
                refresh()
            }
        }
        val dialog = builder.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val label = name.text.toString().trim()
            val template = url.text.toString().trim()
            when {
                label.isEmpty() -> name.showError(R.string.group_name_required)
                !CustomSearchChip.isValidTemplate(template) -> url.showError(R.string.search_chip_invalid)
                else -> {
                    val target = CustomSearchChip(label, template, chip?.enabled ?: true)
                    if (index == null) custom.add(target) else custom[index] = target
                    refresh()
                    if (index == null) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                    dialog.dismiss()
                }
            }
        }
    }

    private fun EditText.showError(message: Int) {
        requestFocus()
        error = context.getString(message)
    }

    private companion object {
        const val SIDE_DP = 16
        const val TOP_DP = 8
        const val TOUCH_DP = 48
    }
}
