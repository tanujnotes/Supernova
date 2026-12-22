package com.supernova.launcher

import android.content.Intent
import android.provider.ContactsContract
import android.view.ContextThemeWrapper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.supernova.launcher.data.LauncherPrefs
import com.supernova.launcher.search.LetterTileDrawable
import com.supernova.launcher.search.SearchResult
import com.supernova.launcher.search.viewIntent
import com.supernova.launcher.ui.DragPayload
import com.supernova.launcher.ui.SearchResultsAdapter
import com.supernova.launcher.ui.ShortcutTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactShortcutTest {
    @Test
    fun longPressPicksUpTheBoundContactAndKeepsItsLookupUri() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Supernova)
            val parent = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
            val contact = SearchResult.Contact(42, "lookup_key", "Ada", LetterTileDrawable('A'), "123")
            var tapped = false
            var picked: SearchResult.Contact? = null
            val callbacks = SearchResultsAdapter.Callbacks(
                onApp = { _, _ -> }, onShortcut = { _, _ -> }, onContact = { tapped = true },
                onContactCall = {}, onContactMessage = {}, onChip = { _, _ -> }, onWeb = {},
                onCopyCalculation = {}, onFrequentApp = { _, _ -> }, onFolder = {}, onAppInfo = {}
            )
            callbacks.onContactLongPress = { _, result -> picked = result }
            val adapter = SearchResultsAdapter(context.appGraph.catalog, callbacks)
            adapter.submitResults(listOf(contact), "Ada", null, LauncherPrefs())
            val holder = adapter.createViewHolder(parent, adapter.getItemViewType(0))
            adapter.bindViewHolder(holder, 0)
            assertTrue(holder.itemView.performLongClick())
            assertSame(contact, picked)
            assertFalse(tapped)
            assertTrue(holder.itemView.performClick())
            assertTrue(tapped)

            val target = ShortcutTarget.Contact(requireNotNull(picked))
            assertTrue("a drag must close search", DragPayload.NewShortcut(target).isNew)
            val uri = target.contact.viewIntent().toUri(Intent.URI_INTENT_SCHEME)
            val intent = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals(ContactsContract.Contacts.getLookupUri(42, "lookup_key"), intent.data)
        }
    }
}
