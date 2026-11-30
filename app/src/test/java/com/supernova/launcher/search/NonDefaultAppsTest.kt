package com.supernova.launcher.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NonDefaultAppsTest {
    private fun apps(defaultSms: String? = "texts", defaultPhone: String? = "dialer") = NonDefaultApps.of(
        smsApps = setOf("texts", "stock.texts", "both"),
        defaultSms = defaultSms,
        phoneApps = setOf("dialer", "stock.phone", "both"),
        defaultPhone = defaultPhone
    )

    private fun NonDefaultApps.hidesContact(app: String, ownProfile: Boolean = true) =
        hides(app, manifest = false, ownProfile = ownProfile)

    @Test
    fun onlyTheDefaultAppsContactsAreShown() {
        val apps = apps()
        assertFalse(apps.hidesContact("texts"))
        assertFalse(apps.hidesContact("dialer"))
        assertTrue(apps.hidesContact("stock.texts"))
        assertTrue(apps.hidesContact("stock.phone"))
        assertTrue(apps.hidesContact("both"))
        assertFalse(apps.hidesContact("whatsapp"))
    }

    @Test
    fun manifestShortcutsStay() {
        assertFalse(apps().hides("stock.texts", manifest = true, ownProfile = true))
        assertFalse(apps().hides("stock.phone", manifest = true, ownProfile = true))
    }

    @Test
    fun anAppThatDoesBothStaysAsEitherDefault() {
        assertFalse(apps(defaultSms = "both").hidesContact("both"))
        assertFalse(apps(defaultPhone = "both").hidesContact("both"))
    }

    @Test
    fun noDefaultHidesNothingOfThatKind() {
        assertFalse(apps(defaultPhone = null).hidesContact("stock.phone"))
        assertTrue(apps(defaultPhone = null).hidesContact("stock.texts"))
        assertFalse(apps(defaultSms = null).hidesContact("stock.texts"))
        assertTrue(apps(defaultSms = null).hidesContact("stock.phone"))
    }

    @Test
    fun phoneAppsAreOnlyJudgedInOurOwnProfile() {
        assertFalse(apps().hidesContact("stock.phone", ownProfile = false))
        assertTrue(apps().hidesContact("stock.texts", ownProfile = false))
    }

    @Test
    fun aPhoneAppDialsAndHasACallScreen() {
        val phoneApps = PhoneApps.of(
            dial = setOf("dialer", "voip", "oem.phone", "phonebook", "half"),
            dialNumber = setOf("dialer", "voip", "oem.phone", "phonebook", "links"),
            callScreen = setOf("dialer", "phonebook", "half", "links", "oem.callscreen"),
            system = "oem.phone",
            contacts = setOf("phonebook", "contacts")
        )
        assertEquals(setOf("dialer", "oem.phone"), phoneApps)
    }

    @Test
    fun theSystemDialerMustDialToo() {
        val none = emptySet<String>()
        assertEquals(none, PhoneApps.of(none, none, none, system = "oem.phone", contacts = none))
        assertEquals(none, PhoneApps.of(setOf("voip"), setOf("voip"), none, system = null, contacts = none))
    }
}
