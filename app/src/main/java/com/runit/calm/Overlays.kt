package com.runit.calm

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// Something to draw over another app
class Patch(
    val place: Rect,
    // No title means a small locked icon; a title means a curtain with a message
    val title: String? = null,
    val detail: String = "",
    val buttonLabel: String? = null,
    val onButton: () -> Unit = {}
)

// Calm cannot edit other apps, so it lays its own views on top. They swallow taps.
class Overlays(private val service: AccessibilityService) {

    private val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val views = HashMap<String, View>()
    private val places = HashMap<String, Rect>()

    val isShowing: Boolean get() = views.isNotEmpty()

    // Pass everything that belongs on screen now; anything else is removed
    fun show(patches: Map<String, Patch>, app: String) {
        for (key in views.keys.toList()) {
            if (key !in patches) remove(key)
        }
        for ((key, patch) in patches) {
            val place = patch.place
            if (places[key] == place) continue
            val params = WindowManager.LayoutParams(
                place.width(), place.height(), place.left, place.top,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE
            )
            params.gravity = Gravity.TOP or Gravity.LEFT
            val old = views[key]
            if (old == null) {
                val view = build(patch, app)
                windows.addView(view, params)
                views[key] = view
            } else {
                windows.updateViewLayout(old, params)
            }
            places[key] = Rect(place)
        }
    }

    fun clear() {
        for (key in views.keys.toList()) remove(key)
    }

    private fun remove(key: String) {
        views.remove(key)?.let { windows.removeView(it) }
        places.remove(key)
    }

    private fun night() = service.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    // Matches the app, assuming it follows the phone's light or dark mode
    private fun background(app: String): Int = when {
        !night() -> Color.WHITE
        app == Rules.YOUTUBE -> Color.parseColor("#0F0F0F")
        else -> Color.parseColor("#0C1014")
    }

    private fun build(patch: Patch, app: String): View {
        val box = LinearLayout(service)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setBackgroundColor(background(app))
        box.isClickable = true

        val soft = Color.parseColor("#8793A8")
        val strong = if (night()) Color.WHITE else Color.BLACK
        val title = patch.title

        val lock = ImageView(service)
        lock.setImageResource(R.drawable.ic_lock)
        lock.setColorFilter(soft)
        val size = if (title == null) 24 else 40
        box.addView(lock, LinearLayout.LayoutParams(dp(size), dp(size)))
        if (title == null) return box

        box.addView(label(title, 20f, strong))
        box.addView(label(patch.detail, 14f, soft))
        if (patch.buttonLabel != null) {
            val button = label(patch.buttonLabel, 15f, Color.parseColor("#5B8DEF"))
            button.setOnClickListener { patch.onButton() }
            box.addView(button)
        }
        return box
    }

    private fun label(value: String, size: Float, color: Int) = TextView(service).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(10), dp(24), dp(10))
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
}
