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
        assertEquals(Policy.Act.PRESS, p.decide(unknown, newWindow = true))
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(unknown))
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs))  // scrolled: X hides the tab row
        t += 5000; assertEquals(Policy.Act.NONE, p.decide(unknown))      // scrolled back up: same visit, no press
        t += 1000; assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs, newWindow = true))  // opened a post
        t += 1000; assertEquals(Policy.Act.PRESS, p.decide(unknown, newWindow = true))     // back to home: a new visit
    }

    @Test fun nothingOutsideHome() {
        val p = Policy { t }
        assertEquals(Policy.Act.NONE, p.decide(Look.NoTabs))
        assertEquals(Policy.Act.NONE, p.decide(Look.Lone(listOf("For You", "Trending"))))
    }
}
