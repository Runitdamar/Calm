package com.runit.calm

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class BlockerService : AccessibilityService() {

    private lateinit var prefs: SharedPreferences
    private var lastBack = 0L
    private var lastRecord = 0L

    // Position of the first Reel opened from a chat or the feed, -1 if none
    private var firstReel = -1

    override fun onServiceConnected() {
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        running = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::prefs.isInitialized) return
        val app = event.packageName?.toString() ?: return
        count("events_$app")

        val root = findRoot(event, app)
        if (root == null) {
            count("noscreen_$app")
            return
        }

        if (prefs.getBoolean(RECORD, false)) record(root, app)

        when (app) {
            YOUTUBE -> if (prefs.getBoolean(SHORTS, true)) checkShorts(root)
            INSTAGRAM -> if (prefs.getBoolean(REELS, true)) checkReels(root, event)
        }
    }

    // Some phones give no active window, so fall back to other routes
    private fun findRoot(event: AccessibilityEvent, app: String): AccessibilityNodeInfo? {
        rootInActiveWindow?.let { if (it.packageName?.toString() == app) return it }
        for (window in windows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() == app) return root
        }
        var node = event.source ?: return null
        while (true) node = node.parent ?: return node
    }

    private fun count(key: String) {
        if (prefs.getBoolean(RECORD, false)) {
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
        }
    }

    private fun checkShorts(root: AccessibilityNodeInfo) {
        if (SHORTS_IDS.any { isShowing(root, "$YOUTUBE:id/$it") }) {
            goBack("Shorts blocked")
        }
    }

    private fun checkReels(root: AccessibilityNodeInfo, event: AccessibilityEvent) {
        if (!isShowing(root, "$INSTAGRAM:id/$REELS_PAGER")) {
            firstReel = -1
            return
        }

        // The Reels tab is blocked straight away
        val onReelsTab = root
            .findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/clips_tab")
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

    private fun isShowing(root: AccessibilityNodeInfo, id: String): Boolean =
        root.findAccessibilityNodeInfosByViewId(id).any { it.isVisibleToUser }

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

        const val PREFS = "calm"
        const val SHORTS = "block_shorts"
        const val REELS = "block_reels"
        const val RECORD = "record_ids"
        const val YOUTUBE = "com.google.android.youtube"
        const val INSTAGRAM = "com.instagram.android"

        // These names belong to YouTube and Instagram and can change with updates
        private val SHORTS_IDS = listOf("reel_recycler", "reel_player_page_container")
        private const val REELS_PAGER = "clips_viewer_view_pager"
    }
}
