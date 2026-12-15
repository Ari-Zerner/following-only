package com.arizerner.followingonly

/**
 * What the service decides from one look at X's screen. Pure Kotlin so it can be unit-tested without a phone.
 *
 * X's home has a tab row with "For you" and "Following" near the top. Explore also has a "For You" tab, but with
 * "Trending" and "News" beside it and no "Following", so a "For you" only counts when a "Following" sits in the same row.
 */
class Node(
    val text: String?,
    val desc: String?,
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val selected: Boolean = false,
    val clickable: Boolean = false,
    val children: List<Node> = emptyList(),
    val ref: Any? = null,
) {
    var parent: Node? = null
        private set

    init { children.forEach { it.parent = this } }

    val label: String get() = (text?.takeIf { it.isNotBlank() } ?: desc ?: "").trim()
    val centerY get() = (top + bottom) / 2
    fun contains(other: Node): Boolean {
        var n: Node? = other
        while (n != null) { if (n === this) return true; n = n.parent }
        return false
    }
}

enum class Sel { FOR_YOU, FOLLOWING, UNKNOWN }

sealed class Look {
    /** No For you / Following pair on screen: X is showing something else. */
    object NoTabs : Look()
    /** The pair is there. [tap] is what to press to get to Following. */
    class Tabs(val selected: Sel, val tap: Node, val forYou: Node) : Look()
    /** A "For you" near the top with no "Following" beside it (Explore, or X changed its layout). */
    class Lone(val rowLabels: List<String>) : Look()
}

object TabFinder {
    private val FOR_YOU = Regex("""^for you\b.*""", RegexOption.IGNORE_CASE)
    private val FOLLOWING = Regex("""^following\b.*""", RegexOption.IGNORE_CASE)
    // Labels like "For you, Tab 1 of 2" or "Following selected" still match; "Following 123" (a profile count) is
    // ruled out by requiring the pair to sit in one row near the top.

    fun look(root: Node, screenHeight: Int): Look {
        val all = mutableListOf<Node>()
        walk(root, all)
        val topLimit = screenHeight * 0.4
        val near = all.filter { it.top < topLimit && it.bottom > it.top && it.label.length <= 40 }
        val forYous = near.filter { FOR_YOU.matches(it.label) }
        val followings = near.filter { FOLLOWING.matches(it.label) }
        for (f in forYous) {
            val g = followings.firstOrNull { sameRow(f, it) && !f.contains(it) && !it.contains(f) } ?: continue
            return Look.Tabs(selection(f, g), clickTarget(g, f), f)
        }
        val f = forYous.firstOrNull() ?: return Look.NoTabs
        val row = near.filter { sameRow(f, it) && it.label.isNotEmpty() && it.label.length <= 25 }
            .map { it.label }.distinct().take(8)
        return Look.Lone(row)
    }

    private fun walk(n: Node, out: MutableList<Node>) { out += n; n.children.forEach { walk(it, out) } }

    private fun sameRow(a: Node, b: Node): Boolean {
        val h = maxOf(a.bottom - a.top, b.bottom - b.top, 1)
        return Math.abs(a.centerY - b.centerY) <= h
    }

    /** Selected if the label or a nearby ancestor (the tab itself) is selected, stopping before the shared tab row. */
    private fun isSelected(n: Node, other: Node): Boolean? {
        var cur: Node? = n
        var depth = 0
        var sawSelectable = false
        while (cur != null && depth <= 3 && !cur.contains(other)) {
            if (cur.selected) return true
            if (cur.clickable) sawSelectable = true
            cur = cur.parent; depth++
        }
        return if (sawSelectable) false else null
    }

    private fun selection(forYou: Node, following: Node): Sel {
        val f = isSelected(forYou, following)
        val g = isSelected(following, forYou)
        return when {
            f == true && g != true -> Sel.FOR_YOU
            g == true && f != true -> Sel.FOLLOWING
            else -> Sel.UNKNOWN   // neither (or both) reports it: X isn't telling us which tab is on
        }
    }

    private fun clickTarget(g: Node, f: Node): Node {
        var cur: Node? = g
        var depth = 0
        while (cur != null && depth <= 3 && !cur.contains(f)) {
            if (cur.clickable) return cur
            cur = cur.parent; depth++
        }
        return g
    }
}

/**
 * When to press Following. Fails open: if pressing doesn't work, it stops for a while instead of fighting X,
 * and it never covers or blocks anything.
 */
class Policy(private val now: () -> Long) {
    private var lastPress = 0L
    private var pressesInBurst = 0
    private var burstStart = 0L
    private var backoffUntil = 0L
    private var pressedThisVisit = false

    enum class Act { NONE, PRESS, GAVE_UP }

    /** [newWindow]: X opened or switched screens since the last look (not just scrolled), so it's a new visit. */
    fun decide(look: Look, newWindow: Boolean = false): Act {
        val t = now()
        if (newWindow) pressedThisVisit = false
        if (look !is Look.Tabs) return Act.NONE
        if (t < backoffUntil) return Act.NONE
        val want = when (look.selected) {
            Sel.FOLLOWING -> { pressesInBurst = 0; return Act.NONE }
            Sel.FOR_YOU -> true
            Sel.UNKNOWN -> !pressedThisVisit   // can't tell which tab is on: press Following once per visit, not after every scroll
        }
        if (!want || t - lastPress < 700) return Act.NONE
        if (t - burstStart > 10_000) { burstStart = t; pressesInBurst = 0 }
        if (pressesInBurst >= 4) {
            backoffUntil = t + 60_000; pressesInBurst = 0
            return Act.GAVE_UP
        }
        pressesInBurst++; lastPress = t; pressedThisVisit = true
        return Act.PRESS
    }
}
