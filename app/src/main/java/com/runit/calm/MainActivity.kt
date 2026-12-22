package com.runit.calm

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private var tab = HOME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Rules.prefs(this)
        tab = savedInstanceState?.getInt("tab") ?: HOME
    }

    // Rebuilt on every return, so permissions and numbers are always current
    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != HOME) show(HOME) else super.onBackPressed()
    }

    private fun show(next: Int) {
        tab = next
        render()
    }

    private fun render(keepScroll: Int = 0) {
        if (!prefs.getBoolean(Rules.ONBOARDED, false)) {
            welcome()
            return
        }
        val root = column()
        root.fitsSystemWindows = true

        val page = column()
        page.setPadding(dp(20), dp(20), dp(20), dp(24))
        when (tab) {
            INSIGHTS -> insights(page)
            FOCUS -> focus(page)
            PROFILE -> profile(page)
            else -> home(page)
        }
        val scroll = ScrollView(this)
        scroll.addView(page)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(navBar(), LinearLayout.LayoutParams(MATCH, dp(64)))
        setContentView(root)
        if (keepScroll > 0) scroll.post { scroll.scrollTo(0, keepScroll) }
    }

    // Redraws after a setting changes, staying at the same place on the page
    private fun refresh() {
        val root = findViewById<FrameLayout>(android.R.id.content).getChildAt(0) as? LinearLayout
        render((root?.getChildAt(0) as? ScrollView)?.scrollY ?: 0)
    }

    private fun navBar(): View {
        val bar = row()
        val items = listOf(
            Triple("Home", R.drawable.ic_home, HOME),
            Triple("Insights", R.drawable.ic_insights, INSIGHTS),
            Triple("Focus", R.drawable.ic_focus, FOCUS),
            Triple("Profile", R.drawable.ic_profile, PROFILE)
        )
        for ((label, drawable, index) in items) {
            val color = if (index == tab) R.color.navy else R.color.muted
            val item = column()
            item.gravity = Gravity.CENTER
            item.addView(icon(drawable, color), LinearLayout.LayoutParams(dp(24), dp(24)))
            val name = text(label, 11f, color)
            name.gravity = Gravity.CENTER
            if (index == tab) name.typeface = Typeface.DEFAULT_BOLD
            item.addView(name)
            item.setOnClickListener { show(index) }
            bar.addView(item, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
        return bar
    }

    private fun welcome() {
        val root = FrameLayout(this)
        root.addView(WaveView(this), FrameLayout.LayoutParams(MATCH, MATCH))

        val words = column()
        words.gravity = Gravity.CENTER_HORIZONTAL
        words.addView(SparkleView(this), LinearLayout.LayoutParams(dp(52), dp(52)))
        val name = heading("Calm", 72f)
        words.addView(name)
        val line = text("Less distraction.\nMore you.", 18f, R.color.muted)
        line.gravity = Gravity.CENTER
        words.addView(line)
        root.addView(words, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP).apply {
            topMargin = resources.displayMetrics.heightPixels / 5
        })

        val start = button("Get Started  →") {
            prefs.edit().putBoolean(Rules.ONBOARDED, true).apply()
            show(PROFILE)
        }
        root.addView(start, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
            setMargins(dp(36), 0, dp(36), dp(56))
        })
        setContentView(root)
    }

    private fun home(page: LinearLayout) {
        val header = row()
        header.addView(heading("Calm", 38f), LinearLayout.LayoutParams(0, WRAP, 1f))
        val gear = icon(R.drawable.ic_gear)
        gear.setOnClickListener { show(PROFILE) }
        header.addView(gear, LinearLayout.LayoutParams(dp(30), dp(30)))
        page.addView(header)

        if (!ready()) {
            page.addView(linkCard(
                R.drawable.ic_ban, "Finish setting up", "Calm needs access to start working"
            ) { show(PROFILE) }, spaced())
        }

        val limit = Rules.limitMinutes(prefs) * 60_000L
        val enforced = prefs.getBoolean(Rules.LIMIT_ON, false)
        val focusCard = card()
        focusCard.addView(text("Today's Focus", 14f))
        focusCard.addView(heading(Usage.format(limit), 36f))
        focusCard.addView(text(
            if (enforced) "Screen time limit" else "Screen time goal (not enforced)",
            13f, R.color.muted
        ))
        focusCard.setOnClickListener { show(FOCUS) }
        page.addView(focusCard, spaced())

        val ring = RingView(this)
        val access = Usage.allowed(this)
        val used = if (access) Usage.today(this) else 0L
        val before = if (access) Usage.yesterdaySoFar(this) else 0L
        val percent = if (before > 0) ((used - before) * 100 / before).toInt() else null
        ring.progress = used.toFloat() / limit
        ring.title = if (access) Usage.format(used) else "--"
        ring.subtitle = "YouTube + Instagram"
        ring.change = when {
            percent == null -> ""
            percent <= 0 -> "↓ ${-percent}%"
            else -> "↑ $percent%"
        }
        ring.changeColor = getColor(if ((percent ?: 0) <= 0) R.color.good else R.color.warning)
        page.addView(ring, LinearLayout.LayoutParams(MATCH, dp(250)).apply { topMargin = dp(8) })

        val headline = when {
            !access -> "Screen time is off"
            used <= limit -> "You're on track!"
            else -> "Over your goal today"
        }
        val detail = when {
            !access -> "Allow Usage access to see it."
            percent == null -> "No comparison with yesterday yet."
            percent <= 0 -> "${-percent}% less than this time yesterday."
            else -> "$percent% more than this time yesterday."
        }
        page.addView(linkCard(R.drawable.ic_insights, headline, detail) {
            show(if (access) INSIGHTS else PROFILE)
        }, spaced())

        val title = heading("Quick Actions", 21f)
        page.addView(title, spaced(20))
        val actions = row()
        actions.addView(action(R.drawable.ic_ban, "Block\nShorts", Rules.SHORTS, true), tile())
        actions.addView(action(R.drawable.ic_play, "Block\nReels", Rules.REELS, true), tile())
        actions.addView(action(R.drawable.ic_compass, "Block\nExplore", Rules.EXPLORE, false), tile())
        val rules = actionTile(R.drawable.ic_grid, "Custom\nRules", false)
        rules.setOnClickListener { show(FOCUS) }
        actions.addView(rules, tile())
        page.addView(actions, spaced(10))

        page.addView(linkCard(
            R.drawable.ic_moon, "Wind down for a calmer you", "Try Focus Mode before bed."
        ) { show(FOCUS) }, spaced())
    }

    private fun tile() = LinearLayout.LayoutParams(0, MATCH, 1f).apply {
        setMargins(dp(3), 0, dp(3), 0)
    }

    private fun actionTile(drawable: Int, label: String, on: Boolean): LinearLayout {
        val color = if (on) R.color.background else R.color.navy
        val view = column()
        view.gravity = Gravity.CENTER_HORIZONTAL
        view.setPadding(dp(4), dp(14), dp(4), dp(14))
        view.background = rounded(if (on) R.color.navy else R.color.card, 18)
        view.addView(icon(drawable, color), LinearLayout.LayoutParams(dp(28), dp(28)))
        val name = text(label, 12f, color)
        name.gravity = Gravity.CENTER
        name.setPadding(0, dp(6), 0, 0)
        view.addView(name)
        return view
    }

    // A filled tile means the block is on
    private fun action(drawable: Int, label: String, key: String, default: Boolean): View {
        val on = prefs.getBoolean(key, default)
        val view = actionTile(drawable, label, on)
        view.setOnClickListener {
            prefs.edit().putBoolean(key, !on).apply()
            refresh()
        }
        return view
    }

    private fun insights(page: LinearLayout) {
        page.addView(heading("Insights", 34f))

        val blocked = card()
        blocked.addView(heading(Stats.today(prefs).toString(), 40f))
        blocked.addView(text("Shorts and Reels blocked today", 14f, R.color.muted))
        blocked.addView(text("${Stats.total(prefs)} in total", 13f, R.color.muted))
        page.addView(blocked, spaced())

        if (!Usage.allowed(this)) {
            page.addView(linkCard(
                R.drawable.ic_insights, "Screen time is off", "Allow Usage access to see it."
            ) { show(PROFILE) }, spaced())
            return
        }

        val now = System.currentTimeMillis()
        val values = ArrayList<Long>()
        val labels = ArrayList<String>()
        val dayName = SimpleDateFormat("EEE", Locale.getDefault())
        for (daysAgo in 6 downTo 0) {
            val from = Usage.startOfDay(daysAgo)
            val to = if (daysAgo == 0) now else Usage.startOfDay(daysAgo - 1)
            values.add(Usage.between(this, from, to).values.sum())
            labels.add(dayName.format(Date(from)))
        }
        val week = card()
        week.addView(text("Last 7 days", 15f))
        week.addView(BarsView(this, values, labels), LinearLayout.LayoutParams(MATCH, dp(170)))
        page.addView(week, spaced())

        val today = Usage.between(this, Usage.startOfDay(0), now)
        val apps = card()
        apps.addView(text("Today", 15f))
        apps.addView(text("YouTube: ${Usage.format(today[Rules.YOUTUBE] ?: 0L)}", 14f, R.color.muted))
        apps.addView(text("Instagram: ${Usage.format(today[Rules.INSTAGRAM] ?: 0L)}", 14f, R.color.muted))
        page.addView(apps, spaced())
    }

    private fun focus(page: LinearLayout) {
        page.addView(heading("Focus", 34f))
        page.addView(text("While these are active, YouTube and Instagram close.", 13f, R.color.muted))

        val session = card()
        session.addView(text("Focus Mode", 17f))
        if (Rules.focusActive(prefs)) {
            val left = prefs.getLong(Rules.FOCUS_UNTIL, 0L) - System.currentTimeMillis()
            session.addView(heading("${Usage.format(left + 59_999)} left", 30f))
            session.addView(button("End now") {
                prefs.edit().remove(Rules.FOCUS_UNTIL).apply()
                refresh()
            }, spaced(10))
        } else {
            val choices = row()
            for (minutes in listOf(15, 30, 60)) {
                val pick = button("${minutes}m") {
                    val until = System.currentTimeMillis() + minutes * 60_000L
                    prefs.edit().putLong(Rules.FOCUS_UNTIL, until).apply()
                    refresh()
                }
                choices.addView(pick, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                })
            }
            session.addView(choices, spaced(10))
        }
        page.addView(session, spaced())

        val limit = card()
        val minutes = Rules.limitMinutes(prefs)
        limit.addView(text("Daily limit", 17f))
        val picker = row()
        picker.addView(button("−") { setLimit(minutes - 15) }, LinearLayout.LayoutParams(dp(56), WRAP))
        val value = heading(Usage.format(minutes * 60_000L), 28f)
        value.gravity = Gravity.CENTER
        picker.addView(value, LinearLayout.LayoutParams(0, WRAP, 1f))
        picker.addView(button("+") { setLimit(minutes + 15) }, LinearLayout.LayoutParams(dp(56), WRAP))
        limit.addView(picker, spaced(8))
        limit.addView(toggle("Close apps at the limit", prefs.getBoolean(Rules.LIMIT_ON, false)) {
            prefs.edit().putBoolean(Rules.LIMIT_ON, it).apply()
        })
        if (!Usage.allowed(this)) {
            limit.addView(text("Needs Usage access (see Profile).", 12f, R.color.warning))
        }
        page.addView(limit, spaced())

        val bed = card()
        bed.addView(text("Bedtime", 17f))
        bed.addView(toggle("Close apps at night", prefs.getBoolean(Rules.BEDTIME_ON, false)) {
            prefs.edit().putBoolean(Rules.BEDTIME_ON, it).apply()
        })
        bed.addView(timeRow("From", Rules.BED_START, Rules.bedStart(prefs)))
        bed.addView(timeRow("Until", Rules.BED_END, Rules.bedEnd(prefs)))
        page.addView(bed, spaced())
    }

    private fun setLimit(minutes: Int) {
        prefs.edit().putInt(Rules.LIMIT, minutes.coerceIn(15, 8 * 60)).apply()
        refresh()
    }

    private fun timeRow(label: String, key: String, minute: Int): View {
        val view = text("$label  %02d:%02d".format(minute / 60, minute % 60), 15f)
        view.setPadding(0, dp(10), 0, dp(10))
        view.setOnClickListener {
            TimePickerDialog(this, { _, hour, min ->
                prefs.edit().putInt(key, hour * 60 + min).apply()
                refresh()
            }, minute / 60, minute % 60, true).show()
        }
        return view
    }

    private fun profile(page: LinearLayout) {
        page.addView(heading("Profile", 34f))

        val on = isServiceOn()
        page.addView(linkCard(
            R.drawable.ic_focus,
            "Accessibility: " + when {
                !on -> "off"
                !BlockerService.running -> "not running"
                else -> "on"
            },
            if (on && !BlockerService.running) "Turn Calm blocker off and on." else "Needed for all blocking."
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, spaced())

        page.addView(linkCard(
            R.drawable.ic_insights,
            "Usage access: " + if (Usage.allowed(this)) "on" else "off",
            "Needed for screen time and the daily limit."
        ) { open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }, spaced())

        page.addView(linkCard(
            R.drawable.ic_gear, "Keep Calm running", "Turn on Autostart and remove battery limits."
        ) {
            open(Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            ))
        }, spaced())

        val blocking = card()
        blocking.addView(text("Blocking", 17f))
        blocking.addView(toggle("Hide Shorts and Reels tab icons", prefs.getBoolean(Rules.HIDE_ICONS, true)) {
            prefs.edit().putBoolean(Rules.HIDE_ICONS, it).apply()
        })
        blocking.addView(setting("Only play Reels sent to me", Rules.SENT_ONLY))
        blocking.addView(setting("Instagram: messages only", Rules.DMS_ONLY))
        blocking.addView(setting("Stop at \"all caught up\"", Rules.CAUGHT_UP))
        blocking.addView(setting("Block Explore (search still works)", Rules.EXPLORE))
        page.addView(blocking, spaced())

        val keep = card()
        keep.addView(text("Uninstall protection", 17f))
        keep.addView(text(
            "Stops Calm being deleted until you switch this off here.", 12f, R.color.muted
        ))
        val protectedNow = devicePolicy().isAdminActive(admin())
        keep.addView(button(if (protectedNow) "Turn off" else "Turn on") {
            if (protectedNow) confirmUnprotect() else protect()
        }, spaced(10))
        page.addView(keep, spaced())

        val tools = card()
        tools.addView(text("Troubleshooting", 17f))
        tools.addView(toggle("Record screen IDs", prefs.getBoolean(Rules.RECORD, false)) { checked ->
            val edit = prefs.edit().putBoolean(Rules.RECORD, checked)
            // Start every recording from empty
            if (checked) {
                for (app in Rules.APPS) {
                    edit.remove("ids_$app").remove("events_$app").remove("noscreen_$app")
                }
            }
            edit.apply()
        })
        tools.addView(button("Copy report") { copyReport() })
        page.addView(tools, spaced())
    }

    private fun setting(label: String, key: String) =
        toggle(label, prefs.getBoolean(key, false)) { prefs.edit().putBoolean(key, it).apply() }

    private fun devicePolicy() =
        getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private fun admin() = ComponentName(this, AdminReceiver::class.java)

    private fun protect() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin())
        intent.putExtra(
            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "Only stops Calm being uninstalled. It cannot lock or wipe the phone."
        )
        open(intent)
    }

    private fun confirmUnprotect() {
        AlertDialog.Builder(this)
            .setTitle("Turn off protection?")
            .setMessage("Calm can be uninstalled again, and blocking goes with it.")
            .setNegativeButton("Keep it", null)
            .setPositiveButton("Turn off") { _, _ ->
                devicePolicy().removeActiveAdmin(admin())
                // Android applies this a moment later
                window.decorView.postDelayed({ refresh() }, 500)
            }
            .show()
    }

    private fun ready() = isServiceOn() && BlockerService.running

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val mine = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun copyReport() {
        val report = Rules.APPS.joinToString("\n\n") {
            val ids = prefs.getStringSet("ids_$it", emptySet()) ?: emptySet()
            "$it:\nevents=${prefs.getInt("events_$it", 0)} " +
                "noscreen=${prefs.getInt("noscreen_$it", 0)}\n${ids.sorted().joinToString(", ")}"
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText("Calm report", "running=${BlockerService.running}\n\n$report")
        )
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val HOME = 0
        private const val INSIGHTS = 1
        private const val FOCUS = 2
        private const val PROFILE = 3
    }
}
