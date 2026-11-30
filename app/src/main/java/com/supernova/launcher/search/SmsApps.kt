package com.supernova.launcher.search

import android.content.Context
import android.content.Intent
import android.provider.Telephony

// The SMS apps: apps that can receive texts, which is what makes an app one
// Android can make the SMS app. Apps that only open sms: links (WhatsApp)
// don't count.
object SmsApps {
    // Null when the phone has none, as on a tablet.
    fun default(context: Context): String? =
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()?.ifEmpty { null }

    fun installed(context: Context): Set<String> = runCatching {
        context.packageManager.queryBroadcastReceivers(Intent(Telephony.Sms.Intents.SMS_DELIVER_ACTION), 0)
    }.getOrDefault(emptyList()).mapTo(HashSet()) { it.activityInfo.packageName }
}
