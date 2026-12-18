package com.arizerner.followingonly

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Watches only the X app (packageNames in res/xml/service.xml). When X's home shows For you, it presses Following.
 * Anything unexpected is logged and ignored, so X keeps working.
 */
class FollowingService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val policy = Policy { SystemClock.elapsedRealtime() }
    private var pending = false
    private var newWindow = false
    private val recheck = Runnable { check() }   // one pending re-check at a time
    private var lastLone = 0L
    private var lastLoneLabels: List<String> = emptyList()

    override fun onServiceConnected() { AppLog.add(this, "Service on") }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName != X_PACKAGE) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) newWindow = true
        if (pending) return
        pending = true
        handler.postDelayed({ pending = false; check() }, 150)   // events come in bursts; look once per burst
    }

    private fun check() {
        try {
            val root = rootInActiveWindow ?: return
            if (root.packageName != X_PACKAGE) return
            val h = resources.displayMetrics.heightPixels
            val look = TabFinder.look(toNode(root, 0, (h * 0.4).toInt()), h)
            if (look is Look.Lone) noteLone(look)
            if (look is Look.Covered) noteCovered(look)
            val fresh = newWindow; newWindow = false
            val act = policy.decide(look, fresh)
            policy.events.forEach { AppLog.add(this, it) }; policy.events.clear()
            when (act) {
                Policy.Act.PRESS -> press(look as Look.Tabs)
                Policy.Act.GAVE_UP -> AppLog.add(this, "Couldn't get to Following after 4 tries; leaving X alone for a minute")
                Policy.Act.SCROLL_UP -> scrollUp(look)
                Policy.Act.WAIT -> { handler.removeCallbacks(recheck); handler.postDelayed(recheck, Policy.SETTLE_MS + 100) }
                Policy.Act.NONE -> {}
            }
        } catch (e: Exception) {
            AppLog.add(this, "Error, ignored: ${e.javaClass.simpleName}: ${e.message?.take(120)}")
        }
    }

    private fun press(tabs: Look.Tabs) {
        val info = tabs.tap.ref as? AccessibilityNodeInfo
        val clicked = info?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        if (!clicked) {
            // No tapping on screen coordinates (Ari, 2026-12-15: lock it down): if X won't take a direct press, do nothing.
            AppLog.add(this, "X didn't accept a press on Following; left it alone")
            return
        }
        AppLog.add(this, if (tabs.hidden) "Switched to Following (tabs scrolled out of view)"
            else if (tabs.selected == Sel.FOR_YOU) "Switched to Following" else "Pressed Following (X didn't say which tab was on)")
        if (tabs.selected == Sel.FOR_YOU) AppLog.bumpSwitches(this)
    }

    /** Scroll X's feed back up so its hidden tab row shows; then look again. A list action, not a screen gesture. */
    private fun scrollUp(look: Look) {
        val list = (look as? Look.Feed)?.list ?: (look as? Look.Tabs)?.list
        val ok = (list?.ref as? AccessibilityNodeInfo)?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true
        AppLog.add(this, if (ok) "For you was on with the tabs hidden; scrolled the feed up to reach them"
            else "For you was on with the tabs hidden, and X wouldn't scroll the feed; left it alone")
        if (ok) { handler.removeCallbacks(recheck); handler.postDelayed(recheck, 350) }
    }

    /** A For you with no Following beside it. Explore does this normally; logged rarely, in case X changed its home screen. */
    private fun noteLone(l: Look.Lone) {
        val t = SystemClock.elapsedRealtime()
        if (l.rowLabels == lastLoneLabels && t - lastLone < 30 * 60_000) return
        if (t - lastLone < 5 * 60_000) return
        lastLone = t; lastLoneLabels = l.rowLabels
        AppLog.add(this, "For you without Following, row: ${l.rowLabels.joinToString(" | ")}")
    }

    private var lastCovered = 0L
    /** A post open over the home tabs: left alone, logged at most every 10 minutes. */
    private fun noteCovered(c: Look.Covered) {
        val t = SystemClock.elapsedRealtime()
        if (t - lastCovered < 10 * 60_000) return
        lastCovered = t
        AppLog.add(this, "A post is open over the tabs (${c.by}); left alone")
    }

    override fun onInterrupt() {}

    private fun toNode(info: AccessibilityNodeInfo, depth: Int, limit: Int): Node {
        val r = Rect().also { info.getBoundsInScreen(it) }
        val kids = if (depth > 40) emptyList() else
            (0 until info.childCount).mapNotNull { info.getChild(it) }.filter { Rect().also { b -> it.getBoundsInScreen(b) }.top < limit }   // the tabs are near the top; skip the feed
                .map { toNode(it, depth + 1, limit) }
        return Node(info.text?.toString(), info.contentDescription?.toString(), r.left, r.top, r.right, r.bottom,
            selected = info.isSelected, clickable = info.isClickable, children = kids, ref = info,
            visible = info.isVisibleToUser, scrollable = info.isScrollable)
    }

    companion object { const val X_PACKAGE = "com.twitter.android" }
}
