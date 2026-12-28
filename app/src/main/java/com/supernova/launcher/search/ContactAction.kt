package com.supernova.launcher.search

import android.content.Intent
import android.net.Uri

internal class ContactAction private constructor(val action: String, val scheme: String, val number: String) {
    // A '#' in a dial string belongs to the number, never to a URI fragment.
    fun intent() = Intent(action, Uri.fromParts(scheme, number, null))

    companion object {
        fun call(number: String) = ContactAction(Intent.ACTION_CALL, "tel", number)

        fun message(number: String) = ContactAction(Intent.ACTION_SENDTO, "smsto", smsRecipient(number))

        // Contacts may have no E.164 number. Drop visual separators and
        // post-dial digits so they don't become part of the SMS thread key.
        private fun smsRecipient(number: String) = buildString {
            for (char in number) {
                when {
                    char == ',' || char == ';' || char == '?' -> break
                    char.isDigit() -> append(char.digitToInt())
                    !char.isWhitespace() && char !in "().-‐‑–" -> append(char)
                }
            }
        }
    }
}
