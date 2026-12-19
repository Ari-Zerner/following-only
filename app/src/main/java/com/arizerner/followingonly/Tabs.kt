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
    /** Can be scrolled (a list). Used only to scroll X's feed back up so its tab row shows again. */
    val scrollable: Boolean = false,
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

/** OTHER: another tab in the row is on (a list Ari pinned to home). UNKNOWN: X doesn't say which tab is on. */
enum class Sel { FOR_YOU, FOLLOWING, OTHER, UNKNOWN }

/** A label under the tab row and where it sits on screen. */
data class Post(val label: String, val top: Int)

sealed class Look {
    /** No For you / Following pair on screen: X is showing something else. */
    object NoTabs : Look()
    /** The pair is there. [tap] is what to press to get to Following. */
    /** [posts]: labels of the feed items under the tab row, top first (used only to tell when a post scrolls away). */
    /** [hidden]: the tab row is scrolled out of view (X hides it while scrolling down) but still in the tree. */
    class Tabs(val selected: Sel, val tap: Node, val forYou: Node, val posts: List<Post> = emptyList(),
               val hidden: Boolean = false, val list: Node? = null) : Look()
    /** No tab row anywhere, but a big list fills the screen: home's feed scrolled down with X's header hidden, maybe. */
    class Feed(val list: Node) : Look()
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
        val f = forYous.firstOrNull() ?: return hiddenTabs(all, shown, screenHeight) ?: feed(shown, screenHeight)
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
                return Look.Tabs(selection(f, g), clickTarget(g, f), f, posts, hidden = true, list = bigList(shown, screenHeight))
            }
        }
        return null
    }

    /** The biggest visible scrollable node taller than half the screen: the feed. */
    private fun bigList(shown: List<Node>, screenHeight: Int): Node? =
        shown.filter { it.scrollable && it.bottom - it.top > screenHeight / 2 }.maxByOrNull { (it.bottom - it.top) * (it.right - it.left) }

    private fun feed(shown: List<Node>, screenHeight: Int): Look {
        val list = bigList(shown, screenHeight) ?: return Look.NoTabs
        val top = shown.filter { it.top < screenHeight * 0.15 && it.bottom > it.top && !list.contains(it) }
        if (top.any { BACK.matches(it.label) || POST_TITLE.matches(it.label) }) return Look.NoTabs   // a post or other screen
        return Look.Feed(list)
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
            f != true && g != true && otherTabSelected(forYou, following) -> Sel.OTHER
            else -> Sel.UNKNOWN   // neither (or both) reports it: X isn't telling us which tab is on
        }
    }

    /** Whether something in the tab row besides For you and Following reports itself selected. */
    private fun otherTabSelected(forYou: Node, following: Node): Boolean {
        val row = generateSequence(forYou) { it.parent }.firstOrNull { it.contains(following) } ?: return false
        val inRow = mutableListOf<Node>().also { out -> row.children.forEach { walk(it, out) } }
        return inRow.any { it.selected && !it.contains(forYou) && !it.contains(following) }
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
    /** X has said which tab is on before, so "neither" means another tab is on (a list), not that X won't say. */
    private var reportsSelection = false
    private var windowAt = Long.MIN_VALUE / 2

    enum class Act { NONE, PRESS, GAVE_UP, WAIT, SCROLL_UP }

    /** The tab home last showed while its tab row was visible, this visit. */
    private var lastSeen: Sel? = null
    private var scrollUps = 0
    private var scrollBurstStart = 0L
    private var lastScrollUp = 0L

    companion object { const val SETTLE_MS = 400L }

    /** Log lines for the service. */
    val events = mutableListOf<String>()

    /** [newWindow]: X opened or switched screens since the last look (not just scrolled), so it's a new visit. */
    fun decide(look: Look, newWindow: Boolean = false): Act {
        val t = now()
        if (newWindow) { pressedThisVisit = false; windowAt = t; lastSeen = null }
        if (look is Look.Tabs && !look.hidden) lastSeen = look.selected
        if (look is Look.Tabs && look.selected != Sel.UNKNOWN) reportsSelection = true
        // Swiped to For you and scrolled down before the tabs could be pressed: X hides the header, so scroll the
        // feed back up a little; the tab row comes back and the next look presses Following.
        val list = when {
            look is Look.Feed && lastSeen == Sel.FOR_YOU -> look.list
            look is Look.Tabs && look.hidden && look.selected == Sel.FOR_YOU -> look.list
            else -> null
        }
        if (list != null) return scrollUp(t)
        if (look !is Look.Tabs) return Act.NONE
        // X just opened or changed screens: give it a moment to draw. The service looks again after SETTLE_MS.
        if (t - windowAt < SETTLE_MS) return Act.WAIT
        if (t < backoffUntil) return Act.NONE
        val want = when (look.selected) {
            Sel.FOLLOWING -> { pressesInBurst = 0; return Act.NONE }
            Sel.FOR_YOU -> true
            Sel.OTHER -> return Act.NONE
            Sel.UNKNOWN -> !look.hidden && !reportsSelection && !pressedThisVisit   // can't tell which tab is on: press Following once per visit, not after every scroll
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

    private fun scrollUp(t: Long): Act {
        if (t < backoffUntil || t - lastScrollUp < 600) return Act.NONE
        if (t - scrollBurstStart > 10_000) { scrollBurstStart = t; scrollUps = 0 }
        if (scrollUps >= 4) { backoffUntil = t + 60_000; scrollUps = 0; return Act.GAVE_UP }
        scrollUps++; lastScrollUp = t
        return Act.SCROLL_UP
    }
}
