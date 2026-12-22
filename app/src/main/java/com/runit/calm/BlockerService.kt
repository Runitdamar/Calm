package com.runit.calm

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class BlockerService : AccessibilityService() {

    private lateinit var prefs: SharedPreferences
    private lateinit var cover: IconCover
    private val handler = Handler(Looper.getMainLooper())
    private var lastBack = 0L
    private var lastRecord = 0L
    private var lastRuleCheck = 0L
    private var activeApp: String? = null

    // Position of the first Reel opened from a chat or the feed, -1 if none
    private var firstReel = -1

    // Events stop when the app is left, so the covers are checked on a timer
    private val coverWatch = object : Runnable {
        override fun run() {
            val app = activeApp ?: return
            val root = findRoot(null, app)
            if (root == null) cover.clear() else updateCovers(root, app)
            if (cover.isShowing) handler.postDelayed(this, 300)
        }
    }

    // A playing video may send few events, so the time limit is checked on a timer too
    private val ruleWatch = object : Runnable {
        override fun run() {
            val app = activeApp
            if (app != null && findRoot(null, app) != null) enforceRules()
            handler.postDelayed(this, 10_000)
        }
    }

    override fun onServiceConnected() {
        prefs = Rules.prefs(this)
        cover = IconCover(this)
        running = true
        handler.postDelayed(ruleWatch, 10_000)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        handler.removeCallbacksAndMessages(null)
        if (::cover.isInitialized) cover.clear()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::prefs.isInitialized) return
        val app = event.packageName?.toString() ?: return
        if (app !in Rules.APPS) return
        count("events_$app")

        val root = findRoot(event, app)
        if (root == null) {
            count("noscreen_$app")
            return
        }
        activeApp = app

        if (prefs.getBoolean(Rules.RECORD, false)) record(root, app)
        if (SystemClock.elapsedRealtime() - lastRuleCheck > 3_000 && enforceRules()) return

        when (app) {
            Rules.YOUTUBE -> if (prefs.getBoolean(Rules.SHORTS, true)) checkShorts(root)
            Rules.INSTAGRAM -> if (prefs.getBoolean(Rules.REELS, true)) checkReels(root, event)
        }

        updateCovers(root, app)
        handler.removeCallbacks(coverWatch)
        if (cover.isShowing) handler.postDelayed(coverWatch, 300)
    }

    // Goes to the home screen during focus, bedtime or past the daily limit
    private fun enforceRules(): Boolean {
        lastRuleCheck = SystemClock.elapsedRealtime()
        val reason = Rules.closedReason(this, prefs) ?: return false
        cover.clear()
        if (performGlobalAction(GLOBAL_ACTION_HOME)) {
            Toast.makeText(this, reason, Toast.LENGTH_SHORT).show()
        }
        return true
    }

    private fun updateCovers(root: AccessibilityNodeInfo, app: String) {
        val targets = HashMap<String, Rect>()
        if (prefs.getBoolean(Rules.HIDE_ICONS, true)) {
            if (app == Rules.INSTAGRAM && prefs.getBoolean(Rules.REELS, true)) {
                place(visibleNode(root, "$app:id/clips_tab"))?.let { targets["reels"] = it }
            }
            if (app == Rules.YOUTUBE && prefs.getBoolean(Rules.SHORTS, true)) {
                place(shortsTab(root))?.let { targets["shorts"] = it }
            }
        }
        if (app == Rules.INSTAGRAM && prefs.getBoolean(Rules.EXPLORE, false)) {
            place(visibleNode(root, "$app:id/search_tab"))?.let { targets["explore"] = it }
        }
        cover.show(targets, app)
    }

    private fun place(node: AccessibilityNodeInfo?): Rect? {
        if (node == null) return null
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        return if (bounds.width() > 0 && bounds.height() > 0) bounds else null
    }

    // YouTube's tabs have no IDs of their own, so look inside the tab bar by label
    private fun shortsTab(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val bar = visibleNode(root, "${Rules.YOUTUBE}:id/pivot_bar") ?: return null
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(bar)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.contentDescription?.toString() == "Shorts") return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    // Some phones give no active window, so fall back to other routes
    private fun findRoot(event: AccessibilityEvent?, app: String): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active != null) {
            if (active.packageName?.toString() == app) return active
            // Something else is in front
            if (event == null) return null
        }
        for (window in windows) {
            val root = window.root ?: continue
            if (window.isActive && root.packageName?.toString() == app) return root
        }
        var node = event?.source ?: return null
        while (true) node = node.parent ?: return node
    }

    private fun count(key: String) {
        if (prefs.getBoolean(Rules.RECORD, false)) {
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
    }

    private fun checkShorts(root: AccessibilityNodeInfo) {
        if (SHORTS_IDS.any { visibleNode(root, "${Rules.YOUTUBE}:id/$it") != null }) {
            goBack("Shorts blocked")
        }
    }

    private fun checkReels(root: AccessibilityNodeInfo, event: AccessibilityEvent) {
        if (visibleNode(root, "${Rules.INSTAGRAM}:id/$REELS_PAGER") == null) {
            firstReel = -1
            return
        }

        // The Reels tab is blocked straight away
        val onReelsTab = root
            .findAccessibilityNodeInfosByViewId("${Rules.INSTAGRAM}:id/clips_tab")
            .any { it.isSelected }
        if (onReelsTab) {
            goBack("Reels blocked")
            return
        }

        // A Reel someone sent can be watched, but not swiped past
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        val source = event.source?.viewIdResourceName ?: return
        if (!source.endsWith("/$REELS_PAGER") || event.fromIndex < 0) return

        if (firstReel == -1) {
            firstReel = event.fromIndex
        } else if (event.fromIndex != firstReel) {
            goBack("No Reel scrolling")
        }
    }

    private fun visibleNode(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser }

    private fun goBack(message: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBack < 1200) return
        lastBack = now
        firstReel = -1
        if (performGlobalAction(GLOBAL_ACTION_BACK)) Stats.add(prefs)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // Saves view ID names only (never screen text), to fix blocking after app updates
    private fun record(root: AccessibilityNodeInfo, app: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRecord < 700) return
        lastRecord = now

        val key = "ids_$app"
        val ids = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < 600) {
            val node = queue.removeFirst()
            seen++
            node.viewIdResourceName?.let { ids.add(it.substringAfter(":id/")) }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        prefs.edit().putStringSet(key, ids).apply()
    }

    override fun onInterrupt() {}

    companion object {
        // True while Android has the service connected
        var running = false
            private set

        // These names belong to YouTube and Instagram and can change with updates
        private val SHORTS_IDS = listOf("reel_recycler", "reel_player_page_container")
        private const val REELS_PAGER = "clips_viewer_view_pager"
    }
}
