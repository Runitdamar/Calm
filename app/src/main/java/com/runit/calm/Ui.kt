package com.runit.calm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Activity.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Activity.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Activity.rounded(color: Int, radius: Int = 22) = GradientDrawable().apply {
    setColor(getColor(color))
    cornerRadius = dp(radius).toFloat()
}

fun Activity.card() = column().apply {
    setPadding(dp(18), dp(16), dp(18), dp(16))
    background = rounded(R.color.card)
}

fun Activity.spaced(top: Int = 14) =
    LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }

fun Activity.text(value: String, size: Float, color: Int = R.color.navy) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(getColor(color))
}

fun Activity.heading(value: String, size: Float) = text(value, size).apply {
    typeface = Typeface.SERIF
}

fun Activity.icon(drawable: Int, color: Int = R.color.navy) = ImageView(this).apply {
    setImageResource(drawable)
    setColorFilter(getColor(color))
}

fun Activity.button(label: String, action: () -> Unit) = text(label, 15f, R.color.background).apply {
    gravity = Gravity.CENTER
    setPadding(dp(18), dp(14), dp(18), dp(14))
    background = rounded(R.color.navy, 30)
    setOnClickListener { action() }
}

// A card row with an icon, two lines of text and an arrow
fun Activity.linkCard(drawable: Int, title: String, detail: String, action: () -> Unit): View {
    val card = row()
    card.setPadding(dp(18), dp(16), dp(18), dp(16))
    card.background = rounded(R.color.card)
    card.addView(icon(drawable), LinearLayout.LayoutParams(dp(28), dp(28)))

    val words = column()
    words.setPadding(dp(16), 0, dp(8), 0)
    words.addView(text(title, 15f))
    words.addView(text(detail, 12f, R.color.muted))
    card.addView(words, LinearLayout.LayoutParams(0, WRAP, 1f))

    card.addView(icon(R.drawable.ic_chevron), LinearLayout.LayoutParams(dp(20), dp(20)))
    card.setOnClickListener { action() }
    return card
}

fun Activity.toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Switch(this).apply {
        text = label
        textSize = 15f
        setTextColor(getColor(R.color.navy))
        setPadding(0, dp(12), 0, dp(12))
        isChecked = checked
        setOnCheckedChangeListener { _, on -> onChange(on) }
    }

fun Activity.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "Open this from Settings", Toast.LENGTH_SHORT).show()
    }
}
