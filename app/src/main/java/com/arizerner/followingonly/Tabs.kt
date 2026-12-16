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
    /** Shown on screen. X keeps its tab row in the view tree, hidden, while the feed is scrolled down. */
    val visible: Boolean = true,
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

/** A label under the tab row and where it sits on screen. */
data class Post(val label: String, val top: Int)

sealed class Look {
    /** No For you / Following pair on screen: X is showing something else. */
    object NoTabs : Look()
    /** The pair is there. [tap] is what to press to get to Following. */
    /** [posts]: labels of the feed items under the tab row, top first (used only to tell when a post scrolls away). */
    /** [hidden]: the tab row is scrolled out of view (X hides it while scrolling down) but still in the tree. */
    class Tabs(val selected: Sel, val tap: Node, val forYou: Node, val posts: List<Post> = emptyList(),
               val hidden: Boolean = false) : Look()
    /** The tab row is in X's view tree but another screen (an opened post) is drawn over it: leave it alone. */
    class Covered(val by: String) : Look()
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
        val shown = all.filter { it.visible }
        val topLimit = screenHeight * 0.4
        val near = shown.filter { it.top < topLimit && it.bottom > it.top && it.label.length <= 40 }
        val forYous = near.filter { FOR_YOU.matches(it.label) }
        val followings = near.filter { FOLLOWING.matches(it.label) }
        for (f in forYous) {
            val g = followings.firstOrNull { sameRow(f, it) && !f.contains(it) && !it.contains(f) } ?: continue
            val row = generateSequence(f) { it.parent }.first { it.contains(g) }
            covering(row, shown, screenHeight)?.let { return Look.Covered(it) }
            val rowBottom = maxOf(f.bottom, g.bottom)
            val posts = shown.filter { it.top >= rowBottom && it.label.length >= 15 && !row.contains(it) }
                .sortedBy { it.top }.distinctBy { it.label }.take(12).map { Post(it.label, it.top) }
            return Look.Tabs(selection(f, g), clickTarget(g, f), f, posts)
        }
        val f = forYous.firstOrNull() ?: return hiddenTabs(all, shown, screenHeight) ?: Look.NoTabs
        val row = near.filter { sameRow(f, it) && it.label.isNotEmpty() && it.label.length <= 25 }
            .map { it.label }.distinct().take(8)
        return Look.Lone(row)
    }

    private fun walk(n: Node, out: MutableList<Node>) { out += n; n.children.forEach { walk(it, out) } }

    private val BACK = Regex("^(navigate up|back|go back)$", RegexOption.IGNORE_CASE)
    private val POST_TITLE = Regex("^(post|thread|tweet)$", RegexOption.IGNORE_CASE)

    /**
     * Whether a post (or another screen) is open over X's home, whose tab row can stay in the view tree underneath.
     * X's home has no back button or "Post" title at the top; a post screen has both. Returns the sign, or null.
     */
    private fun covering(row: Node, shown: List<Node>, screenHeight: Int): String? {
        val top = shown.filter { it.top < screenHeight * 0.15 && it.bottom > it.top && !row.contains(it) }
        top.firstOrNull { BACK.matches(it.label) }?.let { return "back button" }
        top.firstOrNull { POST_TITLE.matches(it.label) }?.let { return "\"${it.label}\" title" }
        return null
    }

    /**
     * Home scrolled down: X hides the tab row but keeps it in the tree. A hidden For you and Following under one small
     * parent (the row) count, with the visible feed as the posts. Only used when no For you is visible at all.
     */
    private fun hiddenTabs(all: List<Node>, shown: List<Node>, screenHeight: Int): Look? {
        val hid = all.filter { !it.visible && it.label.isNotEmpty() && it.label.length <= 40 }
        for (f in hid.filter { FOR_YOU.matches(it.label) }) {
            for (g in hid.filter { FOLLOWING.matches(it.label) }) {
                if (f.contains(g) || g.contains(f)) continue
                val row = generateSequence(f) { it.parent }.firstOrNull { it.contains(g) } ?: continue
                if (size(row) > 30) continue
                covering(row, shown, screenHeight)?.let { return Look.Covered(it) }
                val posts = shown.filter { it.label.length >= 15 }.sortedBy { it.top }.distinctBy { it.label }.take(12)
                    .map { Post(it.label, it.top) }
                return Look.Tabs(selection(f, g), clickTarget(g, f), f, posts, hidden = true)
            }
        }
        return null
    }

    private fun size(n: Node): Int = 1 + n.children.sumOf { size(it) }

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
    private var windowAt = Long.MIN_VALUE / 2

    enum class Act { NONE, PRESS, GAVE_UP, WAIT }

    companion object { const val SETTLE_MS = 1500L }

    /** [newWindow]: X opened or switched screens since the last look (not just scrolled), so it's a new visit. */
    /**
     * X opens a post from a link by showing home on For you with that post at the top of the feed. So when X opens
     * straight onto For you, For you is left alone while the first post shown stays on screen; once Ari scrolls past
     * it or leaves home, the usual switch applies.
     */
    private var linkGraceArmed = false
    private var linkPost: MutableList<Post>? = null   // first labels under the tabs when X opened, with their positions
    val events = mutableListOf<String>()   // lines for the service's log

    fun decide(look: Look, newWindow: Boolean = false): Act {
        val t = now()
        if (newWindow) { pressedThisVisit = false; windowAt = t; linkGraceArmed = true; linkPost = null }
        if (look !is Look.Tabs) return Act.NONE
        // X just opened or changed screens: wait for the feed to load. The service looks again after SETTLE_MS.
        if (t - windowAt < SETTLE_MS) return Act.WAIT
        if (linkGraceArmed) {
            if (look.selected == Sel.FOR_YOU && look.posts.isEmpty() && t - windowAt < 6000) return Act.WAIT  // feed still loading
            linkGraceArmed = false
            if (look.selected == Sel.FOR_YOU && look.posts.isNotEmpty()) {
                linkPost = look.posts.take(5).map { Post(it.label.take(40), it.top) }.toMutableList()
                events += "X opened on For you (a link, probably); leaving it until the first post scrolls away"
            }
        }
        if (linkPost != null) {
            if (look.selected == Sel.FOR_YOU && stillOnLinkedPost(look.posts)) return Act.WAIT  // look again soon, even if X sends no events while scrolling
            linkPost = null
            events += "Left the opened post; back to switching"
        }
        if (t < backoffUntil) return Act.NONE
        val want = when (look.selected) {
            Sel.FOLLOWING -> { pressesInBurst = 0; return Act.NONE }
            Sel.FOR_YOU -> true
            Sel.UNKNOWN -> !look.hidden && !pressedThisVisit   // can't tell which tab is on: press Following once per visit, not after every scroll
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

    /**
     * Whether the post X opened on is still on screen. Some labels under the tabs never move (a banner, a header
     * X keeps there), so a label that stays put while others have moved is dropped as part of X's frame, not the
     * post; otherwise it would hold For you forever (Ari, 2026-12-16: "it doesn't auto switch even after scrolling").
     */
    private fun stillOnLinkedPost(now: List<Post>): Boolean {
        val anchors = linkPost ?: return false
        val found = anchors.map { a -> a to now.firstOrNull { it.label.startsWith(a.label) } }
        val moved = found.any { (a, n) -> n == null || n.top != a.top }
        if (moved) anchors.removeAll { a -> found.first { it.first === a }.second?.top == a.top }  // unmoved while others moved: X's frame
        return found.any { (a, n) -> n != null && anchors.any { it === a } }
    }
}
