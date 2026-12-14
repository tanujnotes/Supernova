package com.supernova.launcher.ui

import android.content.Context
import com.supernova.launcher.R

// What a home or dock folder is called where it needs words: screen readers,
// search and sheet titles. A name its user cleared stays blank on screen, so
// this is only ever shown, never saved.
internal fun Context.shownFolderName(label: String): String = label.ifBlank { getString(R.string.folder) }

// What a screen reader says as a folder opens: "Games folder opened", and
// "Games folder opened, page 1 of 2" when it pages; "Folder opened" unnamed.
// The word opened is the reference launcher's "Folder opened" (#613). A
// folder of one page has no page to say, as there: "page 1 of 1" on every
// open is a number with nothing to tell.
internal fun Context.folderOpenedPaneTitle(label: String, pages: Int): String = when {
    pages > 1 && label.isBlank() -> getString(R.string.folder_opened_pane_title_page_unnamed, 1, pages)
    pages > 1 -> getString(R.string.folder_opened_pane_title_page, label, 1, pages)
    label.isBlank() -> getString(R.string.folder_opened_pane_title_unnamed)
    else -> getString(R.string.folder_opened_pane_title, label)
}

// What it says as an open folder's page changes: "Games folder, page 2 of 3".
internal fun Context.folderPagePaneTitle(label: String, page: Int, pages: Int): String =
    if (label.isBlank()) {
        getString(R.string.folder_pane_title_page_unnamed, page + 1, pages)
    } else {
        getString(R.string.folder_pane_title_page, label, page + 1, pages)
    }
