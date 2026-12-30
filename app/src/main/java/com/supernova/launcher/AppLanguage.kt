package com.supernova.launcher

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

// Super Launcher's own language, apart from the phone's (#462): Settings >
// Language when the phone has no per-app language screen.
// AppCompat stores the choice (autoStoreLocales in the manifest)
// and puts it into its activities; after an upgrade to 13 it hands it to
// Android, which keeps it from then on.
object AppLanguage {

    class Language(val tag: String, val name: String)

    // The languages Super Launcher ships, one per res/values-xx folder plus
    // res/values (en-US, res/resources.properties), with the tags the
    // generated locale config uses, so Android's own list and this one tick
    // the same entry. Each is named in itself, for someone who can't read
    // the language the app shows now. AppLanguageTest holds this to res.
    val LANGUAGES = listOf(
        Language("cs", "Čeština"),
        Language("de", "Deutsch"),
        Language("en-US", "English"),
        Language("es", "Español"),
        Language("fr", "Français"),
        Language("it", "Italiano"),
        Language("hu", "Magyar"),
        Language("nl", "Nederlands"),
        Language("pl", "Polski"),
        Language("pt-BR", "Português (Brasil)"),
        Language("tr", "Türkçe"),
        Language("el", "Ελληνικά"),
        Language("ru", "Русский"),
        Language("ja", "日本語"),
        Language("zh-CN", "简体中文"),
        Language("zh-TW", "繁體中文")
    )

    // The language picked, as a BCP 47 tag, or null to follow the phone.
    // On Android 12 and older it is known once an activity has started.
    fun current(): String? =
        AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)?.toLanguageTag()

    // Which of `languages` is `tag`: the same tag, else the same language
    // (en-GB picked in the phone's settings is English); -1 for none.
    fun indexOf(tag: String?, languages: List<Language> = LANGUAGES): Int {
        if (tag.isNullOrEmpty()) return -1
        val locale = Locale.forLanguageTag(tag)
        val language = locale.language
        return languages.indexOfFirst { it.tag.equals(tag, ignoreCase = true) }.takeIf { it >= 0 }
            ?: languages.indexOfFirst { it.tag == "zh-TW" && locale.isTraditionalChinese() }.takeIf { it >= 0 }
            ?: languages.indexOfFirst { Locale.forLanguageTag(it.tag).language == language }
    }

    // Android can include a script or a region in a Chinese locale tag.
    private fun Locale.isTraditionalChinese(): Boolean = language == "zh" && when (script) {
        "Hant" -> true
        "" -> country in setOf("TW", "HK", "MO")
        else -> false
    }

    // The name a tag is shown by: its own name when Super Launcher ships it,
    // else (set from outside the app) the name Java gives it in itself.
    fun nameOf(tag: String): String {
        LANGUAGES.getOrNull(indexOf(tag))?.let { return it.name }
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    // Puts Super Launcher in `tag`, or back on the phone's language for null.
    // AppCompat makes every open screen again in it.
    fun set(context: Context, tag: String?) {
        if (tag == current()) return
        val locales = tag?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList()
        // Before the screens are made again, so they read the app's strings
        // (app list, smart folders) in the new language too.
        (context.applicationContext as? SupernovaApp)?.useLanguage(locales.toLanguageTags())
        AppCompatDelegate.setApplicationLocales(locales)
        keepPhoneDefault(context)
    }

    // Super Launcher's own language, for what it formats itself (dates, numbers):
    // the process default stays the phone's (keepPhoneDefault).
    fun locale(context: Context): Locale = context.resources.configuration.locales[0]

    // Android 12 and older: AppCompat makes the language picked the process
    // default (Locale.getDefault) on every activity create, start and
    // configuration change. That default is shared with other apps' code
    // the launcher runs: their widgets format dates with it (a clock
    // widget's TextClock showed its date in Super Launcher's language, #485).
    // Puts the phone's back right after AppCompat, in the same main-thread
    // step, so no widget formats in between. Super Launcher's own strings come
    // from its resources and stay in its language.
    fun keepPhoneDefault(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        val app = context.applicationContext as? SupernovaApp ?: return
        val phone = app.phoneLocales
        if (needsReset(Locale.getDefault(), phone[0])) LocaleList.setDefault(phone)
    }

    // Whether the process default has to go back to the phone's.
    internal fun needsReset(current: Locale, phone: Locale?): Boolean = phone != null && current != phone

    // Android 12 and older: AppCompat's language reaches its activities
    // only, never the Application, which the view model, the app list and
    // the services read their strings from. SupernovaApp hands out
    // resources in it once the first activity has loaded the stored choice,
    // which AppCompat does as that activity is created.
    fun install(app: SupernovaApp) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
        app.registerActivityLifecycleCallbacks(object : ActivityEvents() {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                app.useLanguage(AppCompatDelegate.getApplicationLocales().toLanguageTags())
                // After AppCompat's onCreate, before the activity's own.
                keepPhoneDefault(app)
            }

            // After AppCompat's onStart (Android 10 and later); on 9 the
            // launcher does it in its own onStart, and resume catches the rest.
            override fun onActivityPostStarted(activity: Activity) = keepPhoneDefault(app)

            override fun onActivityResumed(activity: Activity) = keepPhoneDefault(app)
        })
    }

    // Activity lifecycle callbacks that ignore what they don't override.
    private open class ActivityEvents : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    // The language alone, as AppCompat builds its override: every other
    // field undefined (fontScale 0 included), so the phone's theme, size
    // and density still come through.
    fun overrideFor(tags: String): Configuration = Configuration().apply {
        fontScale = 0f
        setLocales(LocaleList.forLanguageTags(tags))
    }
}

internal object LanguageSettings {
    // Some Android 13+ builds omit or disable the per-app language screen.
    // Check this package's settings route, since availability varies by ROM.
    fun offered(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val uri = Uri.fromParts("package", context.packageName, null)
        val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS, uri)
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        return needsPicker(context, context.packageManager.queryIntentActivities(intent, flags))
    }

    internal fun needsPicker(context: Context, handlers: List<ResolveInfo>): Boolean =
        handlers.none { result ->
            val activity = result.activityInfo
            val permission = activity.permission
            val allowed = permission == null ||
                context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            activity.exported && allowed
        }
}
