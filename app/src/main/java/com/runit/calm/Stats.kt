package com.runit.calm

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Counts how many times Calm has backed out of Shorts or Reels
object Stats {

    private fun day() = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    fun today(prefs: SharedPreferences): Int =
        if (prefs.getString("day", "") == day()) prefs.getInt("today", 0) else 0

    fun total(prefs: SharedPreferences): Int = prefs.getInt("total", 0)

    fun add(prefs: SharedPreferences) {
        prefs.edit()
            .putInt("today", today(prefs) + 1)
            .putString("day", day())
            .putInt("total", total(prefs) + 1)
            .apply()
    }
}
