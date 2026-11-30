package com.supernova.launcher.ui

import android.content.Context
import com.supernova.launcher.R

// What a home or dock folder is called where it needs words: screen readers,
// search and sheet titles. A name its user cleared stays blank on screen, so
// this is only ever shown, never saved.
internal fun Context.shownFolderName(label: String): String = label.ifBlank { getString(R.string.folder) }

// The folder to a screen reader: "Folder: Games", or just "Folder" unnamed.
internal fun Context.folderDescription(label: String): String =
    if (label.isBlank()) getString(R.string.folder) else getString(R.string.folder_desc, label)
