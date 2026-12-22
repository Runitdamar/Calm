package com.runit.calm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var status: TextView
    private lateinit var enableButton: TextView
    private lateinit var today: TextView
    private lateinit var total: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(BlockerService.PREFS, Context.MODE_PRIVATE)

        val page = column()
        page.setPadding(dp(20), dp(32), dp(20), dp(32))

        val logo = ImageView(this)
        logo.setImageResource(R.drawable.ic_launcher)
        page.addView(logo, LinearLayout.LayoutParams(dp(96), dp(96)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })

        val title = text("Calm", 28f, R.color.text)
        title.gravity = Gravity.CENTER
        title.setPadding(0, dp(12), 0, 0)
        page.addView(title)

        status = text("", 15f, R.color.muted)
        status.gravity = Gravity.CENTER
        status.setPadding(0, dp(4), 0, dp(4))
        page.addView(status)

        enableButton = button("Turn on in Accessibility settings") {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        page.addView(enableButton, spaced())

        val stats = card()
        today = text("0", 44f, R.color.accent)
        today.typeface = Typeface.DEFAULT_BOLD
        stats.addView(today)
        stats.addView(text("blocked today", 14f, R.color.muted))
        total = text("", 13f, R.color.muted)
        total.setPadding(0, dp(8), 0, 0)
        stats.addView(total)
        page.addView(stats, spaced())

        val blocks = card()
        blocks.addView(toggle("YouTube Shorts", BlockerService.SHORTS, true))
        blocks.addView(toggle("Instagram Reels", BlockerService.REELS, true))
        val note = text("A Reel someone sends you still plays. Swiping on backs out.", 13f, R.color.muted)
        blocks.addView(note)
        page.addView(blocks, spaced())

        val keep = card()
        keep.addView(text("Keep Calm running", 16f, R.color.text))
        val tip = text(
            "In App info, turn on Autostart and set Battery saver to No restrictions.",
            13f, R.color.muted
        )
        tip.setPadding(0, dp(4), 0, dp(12))
        keep.addView(tip)
        keep.addView(button("Open App info") {
            open(Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            ))
        })
        page.addView(keep, spaced())

        // Hidden until asked for, to keep the main screen quiet
        val tools = card()
        tools.visibility = View.GONE
        tools.addView(text(
            "Turn on recording, open the screen that slipped through, then copy the report.",
            13f, R.color.muted
        ))
        tools.addView(toggle("Record screen IDs", BlockerService.RECORD, false))
        tools.addView(button("Copy report") { copyReport() })

        val more = text("Troubleshooting", 14f, R.color.muted)
        more.gravity = Gravity.CENTER
        more.setPadding(0, dp(20), 0, dp(8))
        more.setOnClickListener {
            tools.visibility = if (tools.visibility == View.GONE) View.VISIBLE else View.GONE
        }
        page.addView(more)
        page.addView(tools, spaced())

        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        scroll.addView(page)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val on = isServiceOn()
        val good = on && BlockerService.running
        status.text = when {
            !on -> "Off"
            !BlockerService.running -> "Not running. Turn Calm blocker off and on."
            else -> "On and watching"
        }
        status.setTextColor(getColor(if (good) R.color.accent else R.color.warning))
        enableButton.visibility = if (good) View.GONE else View.VISIBLE
        today.text = Stats.today(prefs).toString()
        total.text = "${Stats.total(prefs)} in total"
    }

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val mine = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Open this from Settings", Toast.LENGTH_SHORT).show()
        }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun card() = column().apply {
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = rounded(R.color.card)
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(getColor(color))
        cornerRadius = dp(18).toFloat()
    }

    private fun spaced() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(14) }

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(color))
    }

    private fun button(label: String, action: () -> Unit) =
        text(label, 15f, R.color.background).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(R.color.accent)
            setOnClickListener { action() }
        }

    private fun toggle(label: String, key: String, default: Boolean) = Switch(this).apply {
        text = label
        textSize = 16f
        setTextColor(getColor(R.color.text))
        setPadding(0, dp(12), 0, dp(12))
        isChecked = prefs.getBoolean(key, default)
        setOnCheckedChangeListener { _, checked ->
            val edit = prefs.edit().putBoolean(key, checked)
            // Start every recording from empty
            if (key == BlockerService.RECORD && checked) {
                for (app in listOf(BlockerService.YOUTUBE, BlockerService.INSTAGRAM)) {
                    edit.remove("ids_$app").remove("events_$app").remove("noscreen_$app")
                }
            }
            edit.apply()
        }
    }

    private fun copyReport() {
        val apps = listOf(BlockerService.YOUTUBE, BlockerService.INSTAGRAM)
        val report = apps.joinToString("\n\n") {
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
