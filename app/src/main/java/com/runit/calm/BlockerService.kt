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
    private lateinit var cover: Overlays
    private val handler = Handler(Looper.getMainLooper())
    private var lastBack = 0L
    private var lastRecord = 0L
    private var lastRuleCheck = 0L
    private var activeApp: String? = null

    // The first Reel opened from a chat or the feed, to notice a swipe to another
    private var firstReel = -1
    private var firstAuthor: String? = null
    private var reelOpenedAt = 0L
    private var lastDmJump = 0L

    // Gives a sent Reel's reply box time to appear before strict mode decides
    private val sentCheck = Runnable {
        val root = findRoot(null, Rules.INSTAGRAM) ?: return@Runnable
        val pager = visibleNode(root, "${Rules.INSTAGRAM}:id/$REELS_PAGER")
        val reply = visibleNode(root, "${Rules.INSTAGRAM}:id/reel_viewer_message_composer")
        if (pager != null && reply == null) goBack("Only sent Reels play")
    }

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
        cover = Overlays(this)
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
            Rules.INSTAGRAM -> {
                if (prefs.getBoolean(Rules.DMS_ONLY, false)) keepInMessages(root)
                if (prefs.getBoolean(Rules.REELS, true)) checkReels(root, event)
            }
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
        val patches = HashMap<String, Patch>()
        val icons = prefs.getBoolean(Rules.HIDE_ICONS, true)
        if (app == Rules.INSTAGRAM) {
            if (icons && prefs.getBoolean(Rules.REELS, true)) {
                place(visibleNode(root, "$app:id/clips_tab"))?.let { patches["reels"] = Patch(it) }
            }
            if (prefs.getBoolean(Rules.EXPLORE, false)) {
                exploreCurtain(root)?.let { patches["explore"] = it }
            }
            if (prefs.getBoolean(Rules.CAUGHT_UP, false)) {
                caughtUpCurtain(root)?.let { patches["caughtup"] = it }
            }
        }
        if (app == Rules.YOUTUBE && icons && prefs.getBoolean(Rules.SHORTS, true)) {
            place(shortsTab(root))?.let { patches["shorts"] = Patch(it) }
        }
        cover.show(patches, app)
    }

    // Covers the Explore grid but leaves the search box; it lifts once searching starts
    private fun exploreCurtain(root: AccessibilityNodeInfo): Patch? {
        val app = Rules.INSTAGRAM
        if (!isSelected(root, "$app:id/search_tab")) return null
        val box = visibleNode(root, "$app:id/action_bar_search_edit_text") ?: return null
        if (box.isFocused || visibleNode(root, "$app:id/action_bar_button_back") != null) return null
        val top = place(box) ?: return null
        val bar = place(visibleNode(root, "$app:id/tab_bar")) ?: return null
        val area = Rect(bar.left, top.bottom + 16, bar.right, bar.top)
        if (area.height() <= 0) return null
        return Patch(area, "Explore is off", "Search still works.")
    }

    // Instagram marks the end of followed posts; suggestions start after it
    private fun caughtUpCurtain(root: AccessibilityNodeInfo): Patch? {
        val app = Rules.INSTAGRAM
        if (!isSelected(root, "$app:id/feed_tab")) return null
        visibleNode(root, "$app:id/end_of_feed_demarcator_container") ?: return null
        val header = place(visibleNode(root, "$app:id/main_feed_action_bar")) ?: return null
        val bar = place(visibleNode(root, "$app:id/tab_bar")) ?: return null
        val area = Rect(bar.left, header.bottom, bar.right, bar.top)
        if (area.height() <= 0) return null
        return Patch(area, "You're all caught up", "The rest is suggestions.", "Back to top") {
            val now = findRoot(null, app)
            if (now != null) click(visibleNode(now, "$app:id/feed_tab"))
        }
    }

    // Jumps to messages whenever another main tab is showing
    private fun keepInMessages(root: AccessibilityNodeInfo) {
        val app = Rules.INSTAGRAM
        visibleNode(root, "$app:id/tab_bar") ?: return
        val messages = visibleNode(root, "$app:id/direct_tab") ?: return
        if (isSelected(root, "$app:id/direct_tab")) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDmJump < 1200) return
        lastDmJump = now
        click(messages)
    }

    // A tab's selected state may sit on the tab or on something inside it
    private fun isSelected(root: AccessibilityNodeInfo, id: String): Boolean =
        root.findAccessibilityNodeInfosByViewId(id).any { tab ->
            tab.isSelected || (0 until tab.childCount).any { tab.getChild(it)?.isSelected == true }
        }

    private fun click(node: AccessibilityNodeInfo?) {
        var target = node
        while (target != null && !target.isClickable) target = target.parent
        target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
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
        val app = Rules.INSTAGRAM
        if (visibleNode(root, "$app:id/$REELS_PAGER") == null) {
            forgetReel()
            return
        }

        // The Reels tab is blocked straight away
        if (isSelected(root, "$app:id/clips_tab")) {
            goBack("Reels blocked")
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (reelOpenedAt == 0L) {
            reelOpenedAt = now
            if (prefs.getBoolean(Rules.SENT_ONLY, false)) handler.postDelayed(sentCheck, 900)
        }

        // A changed author means a swipe. The name stays in memory and is never saved.
        val author = visibleNode(root, "$app:id/clips_author_username")?.text?.toString()
        if (!author.isNullOrEmpty()) {
            val first = firstAuthor
            if (first == null) {
                firstAuthor = author
            } else if (author != first) {
                goBack("No Reel scrolling")
                return
            }
        }

        // Scroll position catches two Reels in a row from the same author
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        val source = event.source?.viewIdResourceName ?: return
        if (!source.endsWith("/$REELS_PAGER") || event.fromIndex < 0) return

        if (firstReel == -1) {
            firstReel = event.fromIndex
        } else if (event.fromIndex != firstReel) {
            goBack("No Reel scrolling")
        }
    }

    private fun forgetReel() {
        firstReel = -1
        firstAuthor = null
        reelOpenedAt = 0L
        handler.removeCallbacks(sentCheck)
    }

    private fun visibleNode(root: AccessibilityNodeInfo, id: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByViewId(id).firstOrNull { it.isVisibleToUser }

    private fun goBack(message: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBack < 1200) return
        lastBack = now
        forgetReel()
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
        private val SHORTS_IDS = listOf("reel_recycler", "reel_player_page_container", "shorts_player_container")
        private const val REELS_PAGER = "clips_viewer_view_pager"
    }
}
