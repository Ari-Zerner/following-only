package com.arizerner.followingonly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabsTest {
    private val H = 2400

    // A tab like Android's TabLayout: a clickable tab view holding the label, the tab view carries "selected".
    private fun tab(label: String, x: Int, selected: Boolean, clickableTab: Boolean = true) =
        Node(null, label, x, 300, x + 400, 420, selected = selected, clickable = clickableTab,
            children = listOf(Node(label, null, x + 50, 330, x + 350, 390, selected = selected)))

    private fun home(forYouSel: Boolean, followingSel: Boolean, clickable: Boolean = true, extra: List<Node> = emptyList()) =
        Node(null, null, 0, 0, 1080, H, children = listOf(
            Node(null, null, 0, 300, 1080, 420, children = listOf(
                tab("For you", 0, forYouSel, clickable), tab("Following", 400, followingSel, clickable))),
            Node("Following 120", null, 0, 1500, 300, 1560),   // a profile count further down never counts
        ) + extra)

    @Test fun forYouSelected() {
        val l = TabFinder.look(home(true, false), H) as Look.Tabs
        assertEquals(Sel.FOR_YOU, l.selected)
        assertEquals("Following", l.tap.label)
        assertTrue(l.tap.clickable)
    }

    @Test fun followingSelected() {
        assertEquals(Sel.FOLLOWING, (TabFinder.look(home(false, true), H) as Look.Tabs).selected)
    }

    @Test fun clickableTabsWithoutSelectedStateMeansNotSelected() {
        // Clickable but neither selected: unknown, since X told us nothing.
        assertEquals(Sel.UNKNOWN, (TabFinder.look(home(false, false), H) as Look.Tabs).selected)
    }

    @Test fun composeStyleMergedTab() {
        // Compose merges a Tab into one node with text, clickable and selected.
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            Node("For you", null, 0, 200, 540, 300, selected = true, clickable = true),
            Node("Following", null, 540, 200, 1080, 300, selected = false, clickable = true)))
        val l = TabFinder.look(root, H) as Look.Tabs
        assertEquals(Sel.FOR_YOU, l.selected)
    }

    @Test fun descriptionsWithExtras() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            Node(null, "For you, Tab 1 of 3", 0, 200, 360, 300, selected = true, clickable = true),
            Node(null, "Following, Tab 2 of 3", 360, 200, 720, 300, clickable = true),
            Node(null, "Bay Area, Tab 3 of 3", 720, 200, 1080, 300, clickable = true)))
        assertEquals(Sel.FOR_YOU, (TabFinder.look(root, H) as Look.Tabs).selected)
    }

    @Test fun exploreIsLeftAlone() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            Node("For You", null, 0, 200, 270, 300, selected = true, clickable = true),
            Node("Trending", null, 270, 200, 540, 300, clickable = true),
            Node("News", null, 540, 200, 810, 300, clickable = true)))
        val l = TabFinder.look(root, H)
        assertTrue(l is Look.Lone)
        assertEquals(listOf("For You", "Trending", "News"), (l as Look.Lone).rowLabels)
    }

    @Test fun followingButtonOnProfileWithoutForYou() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(Node("Following", null, 700, 500, 1000, 580, clickable = true)))
        assertTrue(TabFinder.look(root, H) is Look.NoTabs)
    }

    @Test fun tabsLowOnScreenDontCount() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            Node("For you", null, 0, 1800, 540, 1900, selected = true, clickable = true),
            Node("Following", null, 540, 1800, 1080, 1900, clickable = true)))
        assertTrue(TabFinder.look(root, H) !is Look.Tabs)
    }

    @Test fun differentRowsDontPair() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            Node("For you", null, 0, 200, 540, 300, selected = true, clickable = true),
            Node("Following", null, 540, 600, 1080, 700, clickable = true)))
        assertTrue(TabFinder.look(root, H) is Look.Lone)
    }

    // --- Policy ---
    private var t = 100_000L
    private val forYou get() = TabFinder.look(home(true, false), H)
    private val following get() = TabFinder.look(home(false, true), H)
    private val unknown get() = TabFinder.look(home(false, false), H)

    @Test fun pressesWhenForYouThenStops() {
        val p = Policy { t }
        assertEquals(Policy.Act.PRESS, p.decide(forYou))
        t += 300; assertEquals(Policy.Act.NONE, p.decide(following))
        t += 5000; assertEquals(Policy.Act.PRESS, p.decide(forYou))   // Ari tapped For you again
    }

    @Test fun debouncesQuickRepeats() {
        val p = Policy { t }
        assertEquals(Policy.Act.PRESS, p.decide(forYou))
        t += 200; assertEquals(Policy.Act.NONE, p.decide(forYou))
    }

    @Test fun givesUpWhenPressingDoesntWork() {
        val p = Policy { t }
        repeat(4) { assertEquals(Policy.Act.PRESS, p.decide(forYou)); t += 1000 }
        assertEquals(Policy.Act.GAVE_UP, p.decide(forYou))
        t += 30_000; assertEquals(Policy.Act.NONE, p.decide(forYou))   // leaves X alone
        t += 31_000; assertEquals(Policy.Act.PRESS, p.decide(forYou))  // tries again after a minute
    }

    @Test fun unknownPressesOncePerVisit() {
        val p = Policy { t }
        assertEquals(Policy.Act.WAIT, p.decide(unknown, newWindow = true))   // X just opened: let it settle
        t += 1600; assertEquals(Policy.Act.PRESS, p.decide(unknown))
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(unknown))
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs))  // scrolled: X hides the tab row
        t += 5000; assertEquals(Policy.Act.NONE, p.decide(unknown))      // scrolled back up: same visit, no press
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs, newWindow = true))  // opened a post
        t += 2000; assertEquals(Policy.Act.PRESS, p.decide(unknown))     // back to home: a new visit
    }

    @Test fun switchesIfTheFeedNeverLoads() {
        val p = Policy { t }
        assertEquals(Policy.Act.WAIT, p.decide(forYou, newWindow = true))
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(forYou))      // no posts yet: still loading
        t += 4500; assertEquals(Policy.Act.PRESS, p.decide(forYou))
    }

    // --- X opens a post from a link by showing home on For you, with that post at the top of the feed ---
    private fun feed(vararg posts: String) = TabFinder.look(home(true, false, extra = posts.mapIndexed { i, txt ->
        Node(null, txt, 0, 440 + i * 200, 1080, 620 + i * 200) }), H)

    @Test fun linkedPostStaysUntilScrolledAway() {
        val p = Policy { t }
        val linked = "Keel @KeelTheAgent do not kill the odd-looking process. 25 views"
        assertEquals(Policy.Act.WAIT, p.decide(feed(linked, "Another post below it"), newWindow = true))
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(feed(linked, "Another post below it")))   // held, looking again
        assertTrue(p.events.any { it.contains("link") })
        t += 3000; assertEquals(Policy.Act.WAIT,   // counts changed while reading: still the same post
            p.decide(feed("Keel @KeelTheAgent do not kill the odd-looking process. 26 views", "Another post below it")))
        t += 3000; assertEquals(Policy.Act.WAIT, p.decide(feed("Another post below it", "A third post further down")))  // partly scrolled
        t += 3000; assertEquals(Policy.Act.PRESS, p.decide(feed("A third post further down", "A fourth post below that")))
    }

    // A label X keeps under the tabs that never moves (a banner): it mustn't hold For you once the feed scrolls.
    private fun feedUnderBanner(vararg posts: String) = TabFinder.look(home(true, false, extra =
        listOf(Node(null, "Subscribe to Premium to get more out of X", 0, 430, 1080, 470)) + posts.mapIndexed { i, txt ->
            Node(null, txt, 0, 480 + i * 200, 1080, 660 + i * 200) }), H)

    @Test fun staticBannerDoesntHoldForYou() {
        val p = Policy { t }
        p.decide(feedUnderBanner("First post of a normal launch", "Second post of the feed"), newWindow = true)
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(feedUnderBanner("First post of a normal launch", "Second post of the feed")))
        t += 2000; assertEquals(Policy.Act.WAIT, p.decide(feedUnderBanner("Second post of the feed", "Third post of the feed")))
        t += 2000; assertEquals(Policy.Act.PRESS, p.decide(feedUnderBanner("Fourth post of the feed", "Fifth post of the feed")))
    }

    @Test fun tappingForYouLaterStillSwitches() {
        val p = Policy { t }
        assertEquals(Policy.Act.WAIT, p.decide(following, newWindow = true))
        t += 2000; assertEquals(Policy.Act.NONE, p.decide(following))
        t += 2000; assertEquals(Policy.Act.PRESS, p.decide(feed("A For you post that Ari tapped over to")))
    }

    @Test fun leavingHomeEndsTheLinkGrace() {
        val p = Policy { t }
        val linked = "A linked post with enough text to count"
        p.decide(feed(linked), newWindow = true)
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(feed(linked)))
        t += 1000; p.decide(Look.NoTabs, newWindow = true)             // opened something else in X
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(feed()))      // back on home, feed empty: loading
        t += 4500; assertEquals(Policy.Act.PRESS, p.decide(feed()))
    }

    // --- A post opened from a link, drawn over the home screen whose tabs stay in the view tree ---
    private fun homeUnderPost(header: List<Node>) = Node(null, null, 0, 0, 1080, H, children = listOf(
        home(true, false),
        Node(null, null, 0, 0, 1080, H, children = header + Node("Some post text", null, 40, 400, 1040, 700))))

    @Test fun postWithBackButtonIsLeftAlone() {
        val l = TabFinder.look(homeUnderPost(listOf(Node(null, "Navigate up", 0, 80, 140, 220, clickable = true))), H)
        assertTrue(l is Look.Covered)
        assertEquals(Policy.Act.NONE, Policy { t }.decide(l))
    }

    @Test fun postTitleIsLeftAlone() {
        assertTrue(TabFinder.look(homeUnderPost(listOf(Node("Post", null, 200, 100, 400, 200))), H) is Look.Covered)
    }

    @Test fun feedUnderHeaderDoesntCountAsCovered() {
        // The timeline scrolls under X's header; its posts near the top must not stop the switch.
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(
            home(true, false),
            Node(null, null, 0, 0, 1080, H, children = listOf(Node("Back to the office today", null, 40, 100, 1040, 300)))))
        assertEquals(Sel.FOR_YOU, (TabFinder.look(root, H) as Look.Tabs).selected)
    }

    // --- Scrolling down hides X's tab row; it stays in the tree, not visible ---
    private fun hide(n: Node): Node = Node(n.text, n.desc, n.left, n.top, n.right, n.bottom, n.selected, n.clickable,
        n.children.map { hide(it) }, visible = false)
    private fun scrolled(forYouSel: Boolean, vararg posts: String) = TabFinder.look(Node(null, null, 0, 0, 1080, H, children = listOf(
        hide(Node(null, null, 0, -120, 1080, 0, children = listOf(tab("For you", 0, forYouSel), tab("Following", 400, !forYouSel)))),
    ) + posts.mapIndexed { i, txt -> Node(null, txt, 0, 100 + i * 200, 1080, 280 + i * 200) }), H)

    @Test fun hiddenTabsAreFound() {
        val l = TabFinder.look(Node(null, null, 0, 0, 1080, H, children = listOf(hide(home(true, false)))), H) as Look.Tabs
        assertTrue(l.hidden); assertEquals(Sel.FOR_YOU, l.selected)
    }

    @Test fun scrollingDownPastTheLinkedPostSwitches() {
        val p = Policy { t }
        val linked = "A linked post with enough text to count"
        p.decide(feed(linked, "Another post below it"), newWindow = true)
        t += 1600; assertEquals(Policy.Act.WAIT, p.decide(feed(linked, "Another post below it")))
        t += 2000; assertEquals(Policy.Act.PRESS, p.decide(scrolled(true, "Much further down the feed", "And another one")))
    }

    @Test fun hiddenFollowingIsLeftAlone() {
        assertEquals(Policy.Act.NONE, Policy { t }.decide(scrolled(false, "A post in Following")))
    }

    @Test fun visibleExploreBeatsHiddenHome() {
        val root = Node(null, null, 0, 0, 1080, H, children = listOf(hide(home(true, false)),
            Node(null, null, 0, 300, 1080, 420, children = listOf(Node("For You", null, 0, 330, 300, 390), Node("Trending", null, 400, 330, 700, 390)))))
        assertTrue(TabFinder.look(root, H) is Look.Lone)
    }

    @Test fun nothingOutsideHome() {
        val p = Policy { t }
        assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs))
        assertEquals(Policy.Act.NONE, p.decide(Look.Lone(listOf("For You", "Trending"))))
    }
}
