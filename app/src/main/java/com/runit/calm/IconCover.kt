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

// A patch drawn over a tab icon. It hides the icon and swallows taps on it.
class IconCover(private val service: AccessibilityService) {

    private val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val views = HashMap<String, View>()
    private val places = HashMap<String, Rect>()

    val isShowing: Boolean get() = views.isNotEmpty()

    // Pass the icons that are on screen now; anything else is removed
    fun show(targets: Map<String, Rect>, app: String) {
        for (key in views.keys.toList()) {
            if (key !in targets) remove(key)
        }
        for ((key, place) in targets) {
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
                val view = View(service)
                view.setBackgroundColor(barColor(app))
                view.isClickable = true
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

    // Matches the tab bar, assuming the app follows the phone's light or dark mode
    private fun barColor(app: String): Int {
        val night = service.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        return when {
            !night -> Color.WHITE
            app == Rules.YOUTUBE -> Color.parseColor("#0F0F0F")
            else -> Color.parseColor("#0C1014")
        }
    }
}
