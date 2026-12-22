package com.runit.calm

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(BlockerService.PREFS, Context.MODE_PRIVATE)

        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(24), dp(32), dp(24), dp(32))

        val logo = ImageView(this)
        logo.setImageResource(R.drawable.ic_launcher)
        page.addView(logo, LinearLayout.LayoutParams(dp(96), dp(96)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })

        status = TextView(this)
        status.textSize = 18f
        status.gravity = Gravity.CENTER
        status.setPadding(0, dp(20), 0, dp(12))
        page.addView(status)

        page.addView(button("Open Accessibility settings") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        page.addView(toggle("Block YouTube Shorts", BlockerService.SHORTS, true))
        page.addView(toggle("Block Instagram Reels", BlockerService.REELS, true))

        val help = TextView(this)
        help.text = "Blocking not working? Turn on recording, open the screen that " +
            "slipped through, come back and copy the IDs."
        help.setTextColor(Color.GRAY)
        help.setPadding(0, dp(32), 0, 0)
        page.addView(help)

        page.addView(toggle("Record screen IDs", BlockerService.RECORD, false))
        page.addView(button("Copy recorded IDs") { copyIds() })

        val scroll = ScrollView(this)
        scroll.fitsSystemWindows = true
        scroll.addView(page)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val on = isServiceOn()
        status.text = when {
            !on -> "Calm is off. Enable \"Calm blocker\"."
            !BlockerService.running -> "Enabled but not running. Turn \"Calm blocker\" off and on."
            else -> "Calm is on"
        }
        val good = on && BlockerService.running
        status.setTextColor(Color.parseColor(if (good) "#7FD1B9" else "#FF8A80"))
    }

    private fun isServiceOn(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val mine = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun button(label: String, action: () -> Unit): Button {
        val button = Button(this)
        button.text = label
        button.setOnClickListener { action() }
        return button
    }

    private fun toggle(label: String, key: String, default: Boolean): Switch {
        val view = Switch(this)
        view.text = label
        view.textSize = 16f
        view.setPadding(0, dp(16), 0, dp(8))
        view.isChecked = prefs.getBoolean(key, default)
        view.setOnCheckedChangeListener { _, checked ->
            val edit = prefs.edit().putBoolean(key, checked)
            // Start every recording from empty
            if (key == BlockerService.RECORD && checked) {
                for (app in listOf(BlockerService.YOUTUBE, BlockerService.INSTAGRAM)) {
                    edit.remove("ids_$app").remove("events_$app").remove("noscreen_$app")
                }
            }
            edit.apply()
        }
        view.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return view
    }

    private fun copyIds() {
        val apps = listOf(BlockerService.YOUTUBE, BlockerService.INSTAGRAM)
        val report = apps.joinToString("\n\n") {
            val ids = prefs.getStringSet("ids_$it", emptySet()) ?: emptySet()
            "$it:\nevents=${prefs.getInt("events_$it", 0)} " +
                "noscreen=${prefs.getInt("noscreen_$it", 0)}\n${ids.sorted().joinToString(", ")}"
        }
        val text = "running=${BlockerService.running}\n\n$report"
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Calm IDs", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
