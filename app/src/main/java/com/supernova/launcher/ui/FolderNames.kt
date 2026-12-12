package com.supernova.launcher.ui

import android.content.Context
import com.supernova.launcher.R

// What a home or dock folder is called where it needs words: screen readers,
// search and sheet titles. A name its user cleared stays blank on screen, so
// this is only ever shown, never saved.
internal fun Context.shownFolderName(label: String): String = label.ifBlank { getString(R.string.folder) }

// What a screen reader says as an open folder shows: "Games folder", and
// "Games folder, page 1 of 2" when it pages; just "Folder" unnamed.
internal fun Context.folderPaneTitle(label: String, page: Int, pages: Int): String = when {
    pages > 1 && label.isBlank() -> getString(R.string.folder_pane_title_page_unnamed, page + 1, pages)
    pages > 1 -> getString(R.string.folder_pane_title_page, label, page + 1, pages)
    label.isBlank() -> getString(R.string.folder)
    else -> getString(R.string.folder_pane_title, label)
}

