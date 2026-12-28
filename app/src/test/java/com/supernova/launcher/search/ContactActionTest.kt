package com.supernova.launcher.search

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactActionTest {
    @Test
    fun callRequestsDirectDialAndKeepsPostDialDigits() {
        val number = "+1 (202) 555-0100,42#"
        val call = ContactAction.call(number)
        assertEquals(Intent.ACTION_CALL, call.action)
        assertEquals("tel", call.scheme)
        assertEquals(number, call.number)
    }

    @Test
    fun formattedNumbersAddressTheSameSmsConversation() {
        val message = ContactAction.message("+1 (202)\u00a0555‑0100")
        assertEquals(Intent.ACTION_SENDTO, message.action)
        assertEquals("smsto", message.scheme)
        assertEquals("+12025550100", message.number)
        assertEquals(message.number, ContactAction.message("+12025550100").number)
    }

    @Test
    fun smsKeepsLocalLeadingZerosAndConvertsLocalizedDigits() {
        assertEquals("0205550100", ContactAction.message("٠٢٠.٥٥٥.٠١٠٠").number)
    }

    @Test
    fun smsOmitsPostDialDigitsAndUriParameters() {
        for (suffix in listOf(",42#", ";42", "?body=123")) {
            assertEquals("5550100", ContactAction.message("555-0100$suffix").number)
        }
    }
}
