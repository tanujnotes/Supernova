package com.supernova.launcher

import android.content.Context
import android.text.format.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Dates and numbers Super Launcher shows itself, in its own language
// (AppLanguage.locale) rather than the process default. On Android 12 and
// older that default stays the phone's when a language is picked in
// Settings, for other apps' widgets (#485, AppLanguage.keepPhoneDefault).
object AppFormat {

    // The skeletons DateUtils builds for the flags the call sites used.
    // FORMAT_SHOW_DATE | FORMAT_ABBREV_MONTH | FORMAT_NO_YEAR: "Dec 6".
    const val MONTH_DAY = "LLLd"

    // FORMAT_SHOW_WEEKDAY | FORMAT_ABBREV_WEEKDAY: "Sat".
    const val WEEKDAY = "EEE"

    fun date(context: Context, millis: Long, skeleton: String): String =
        format(millis, skeleton, AppLanguage.locale(context), TimeZone.getDefault(), DateFormat::getBestDateTimePattern)

    // A time of day in the phone's 12- or 24-hour style, as
    // DateUtils.FORMAT_SHOW_TIME and DateFormat.getTimeFormat give it.
    fun time(context: Context, millis: Long): String =
        date(context, millis, timeSkeleton(DateFormat.is24HourFormat(context)))

    // Date and time in full, as java.text.DateFormat.getDateTimeInstance().
    fun dateTime(context: Context, millis: Long): String =
        java.text.DateFormat.getDateTimeInstance(
            java.text.DateFormat.DEFAULT, java.text.DateFormat.DEFAULT, AppLanguage.locale(context)
        ).format(Date(millis))

    fun number(context: Context, value: Int): String =
        NumberFormat.getIntegerInstance(AppLanguage.locale(context)).format(value)

    internal fun timeSkeleton(is24Hour: Boolean): String = if (is24Hour) "Hm" else "hm"

    // `skeleton` in `locale`'s own pattern and names; `patternFor` is
    // DateFormat.getBestDateTimePattern outside tests.
    internal fun format(
        millis: Long,
        skeleton: String,
        locale: Locale,
        zone: TimeZone,
        patternFor: (Locale, String) -> String
    ): String = SimpleDateFormat(patternFor(locale, skeleton), locale).apply { timeZone = zone }.format(Date(millis))
}
