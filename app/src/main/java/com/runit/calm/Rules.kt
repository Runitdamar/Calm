package com.runit.calm

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

// Every setting, and the rules that decide when the apps are closed
object Rules {
    const val ONBOARDED = "onboarded"
    const val SHORTS = "block_shorts"
    const val REELS = "block_reels"
    const val HIDE_ICONS = "hide_icons"
    const val EXPLORE = "block_explore"
    const val SENT_ONLY = "sent_reels_only"
    const val DMS_ONLY = "dms_only"
    const val CAUGHT_UP = "stop_caught_up"
    const val LIMIT = "limit_minutes"
    const val LIMIT_ON = "limit_on"
    const val BEDTIME_ON = "bedtime_on"
    const val BED_START = "bed_start"
    const val BED_END = "bed_end"
    const val FOCUS_UNTIL = "focus_until"
    const val RECORD = "record_ids"

    const val YOUTUBE = "com.google.android.youtube"
    const val INSTAGRAM = "com.instagram.android"
    val APPS = listOf(YOUTUBE, INSTAGRAM)

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("calm", Context.MODE_PRIVATE)

    fun limitMinutes(prefs: SharedPreferences) = prefs.getInt(LIMIT, 120)

    // Times are minutes after midnight
    fun bedStart(prefs: SharedPreferences) = prefs.getInt(BED_START, 22 * 60)

    fun bedEnd(prefs: SharedPreferences) = prefs.getInt(BED_END, 7 * 60)

    fun focusActive(prefs: SharedPreferences) =
        prefs.getLong(FOCUS_UNTIL, 0L) > System.currentTimeMillis()

    fun bedtimeActive(prefs: SharedPreferences): Boolean {
        if (!prefs.getBoolean(BEDTIME_ON, false)) return false
        val now = Calendar.getInstance()
        val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val start = bedStart(prefs)
        val end = bedEnd(prefs)
        // The window may run past midnight
        return if (start <= end) minute in start until end else minute >= start || minute < end
    }

    // Why YouTube and Instagram should be closed now, or null
    fun closedReason(context: Context, prefs: SharedPreferences): String? = when {
        focusActive(prefs) -> "Focus time"
        bedtimeActive(prefs) -> "It's bedtime"
        prefs.getBoolean(LIMIT_ON, false) && Usage.allowed(context) &&
            Usage.today(context) >= limitMinutes(prefs) * 60_000L -> "Daily limit reached"
        else -> null
    }
}
