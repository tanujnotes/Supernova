package com.supernova.launcher.search

import android.content.Context

// The SMS and phone apps that aren't the phone's default for either. Each
// publishes its own shortcuts for the same people as the default does: an
// unused SMS app's chats are stale (#361), and an unused phone app's
// contacts open an app its owner doesn't call with (#418).
class NonDefaultApps(
    private val sms: Set<String> = emptySet(),
    private val phone: Set<String> = emptySet()
) {
    // Whether search leaves a shortcut out. The ones an app declares in its
    // manifest ("New conversation") stay. Every profile has its own Phone app
    // and only our own profile's can be asked for, so phone apps are only
    // judged there.
    fun hides(packageName: String, manifest: Boolean, ownProfile: Boolean): Boolean =
        !manifest && (packageName in sms || (ownProfile && packageName in phone))

    companion object {
        fun of(context: Context): NonDefaultApps = of(
            smsApps = SmsApps.installed(context),
            defaultSms = SmsApps.default(context),
            phoneApps = PhoneApps.installed(context),
            defaultPhone = PhoneApps.default(context)
        )

        // With no default of a kind, there's no telling which app is in use,
        // so that kind hides nothing. An app that does both jobs stays when
        // it's the default for either.
        fun of(
            smsApps: Set<String>,
            defaultSms: String?,
            phoneApps: Set<String>,
            defaultPhone: String?
        ): NonDefaultApps {
            val defaults = setOfNotNull(defaultSms, defaultPhone)
            return NonDefaultApps(
                sms = if (defaultSms == null) emptySet() else smsApps - defaults,
                phone = if (defaultPhone == null) emptySet() else phoneApps - defaults
            )
        }
    }
}
