package com.runit.calm

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.util.Calendar

// Time spent in YouTube and Instagram, from Android's own usage log
object Usage {

    fun allowed(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun startOfDay(daysAgo: Int): Long {
        val day = Calendar.getInstance()
        day.set(Calendar.HOUR_OF_DAY, 0)
        day.set(Calendar.MINUTE, 0)
        day.set(Calendar.SECOND, 0)
        day.set(Calendar.MILLISECOND, 0)
        day.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return day.timeInMillis
    }

    // Milliseconds in each app between two moments
    fun between(context: Context, from: Long, to: Long): Map<String, Long> {
        val totals = Rules.APPS.associateWith { 0L }.toMutableMap()
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents(from, to)
        val open = HashMap<String, Long>()
        val seen = HashSet<String>()
        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val app = event.packageName
            if (app !in totals) continue
            @Suppress("DEPRECATION")
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    seen.add(app)
                    if (app !in open) open[app] = event.timeStamp
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    // A first "left the app" means it was already open at the start
                    val start = open.remove(app) ?: if (app in seen) null else from
                    seen.add(app)
                    if (start != null) totals[app] = totals.getValue(app) + event.timeStamp - start
                }
            }
        }
        for ((app, start) in open) totals[app] = totals.getValue(app) + to - start
        return totals
    }

    fun today(context: Context): Long =
        between(context, startOfDay(0), System.currentTimeMillis()).values.sum()

    // Yesterday up to this same time of day, for a fair comparison
    fun yesterdaySoFar(context: Context): Long {
        val from = startOfDay(1)
        val to = from + (System.currentTimeMillis() - startOfDay(0))
        return between(context, from, to).values.sum()
    }

    fun format(millis: Long): String {
        val minutes = millis / 60_000
        return if (minutes < 60) "${minutes}m" else "%dh %02dm".format(minutes / 60, minutes % 60)
    }
}
