package com.supernova.launcher.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

// Opens the phone's assistant: the search bar's Assistant button and the
// Assistant gesture action. The app picked as the phone's digital assistant
// goes first, by package, so neither front door can land on another app.
// A bare voice-command start on a Samsung with Gemini went to a handler that
// opened and closed at once, and the button only blinked (#507); a bare
// assist start there can resolve to Samsung's own search instead. Without a
// known assistant, the old ladder: voice command, then assist. False when
// nothing opened.
internal object AssistantLaunch {

    fun start(context: Context): Boolean {
        val intents = assistantPackage(context)
            ?.let { pkg -> FRONT_DOORS.map { Intent(it).setPackage(pkg) } }
            .orEmpty() + FRONT_DOORS.reversed().map(::Intent)
        return intents.any { intent ->
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
    }

    // The assistant the user chose in the system's settings, as its package.
    // The settings are hidden but readable; a phone that refuses, or has no
    // assistant set, gives null.
    private fun assistantPackage(context: Context): String? =
        SETTINGS.firstNotNullOfOrNull { key ->
            runCatching { Settings.Secure.getString(context.contentResolver, key) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let { ComponentName.unflattenFromString(it)?.packageName }
        }

    private val FRONT_DOORS = listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND)
    private val SETTINGS = listOf("assistant", "voice_interaction_service")
}
