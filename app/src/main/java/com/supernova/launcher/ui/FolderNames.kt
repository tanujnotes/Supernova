package com.supernova.launcher.ui

import android.content.Context
import com.supernova.launcher.R

// What a home or dock folder is called where it needs words: screen readers,
// search and sheet titles. A name its user cleared stays blank on screen, so
// this is only ever shown, never saved.
internal fun Context.shownFolderName(label: String): String = label.ifBlank { getString(R.string.folder) }
