package ca.pkay.rcloneexplorer.DualPane

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaneHistoryStackTest {

    private val localSource = PaneSource.Local("/storage/emulated/0", "Internal")

    private fun loc(sub: String) = PaneLocation(localSource, "/storage/emulated/0/$sub")

    @Test
    fun navigationBackForwardAndScrollPositions() {
        val stack = PaneHistoryStack()
        val a = loc("A")
        val b = loc("B")
        val c = loc("C")

        stack.reset(a)
        assertEquals(a, stack.current)
        assertFalse(stack.canGoBack())
        assertFalse(stack.canGoForward())

        stack.navigateTo(b, currentScrollPosition = 12)
        stack.navigateTo(c, currentScrollPosition = 7)
        assertEquals(c, stack.current)
        assertTrue(stack.canGoBack())
        assertFalse(stack.canGoForward())

        // Duplicate navigation is ignored
        stack.navigateTo(c, currentScrollPosition = 9)
        assertEquals(b, stack.goBack(currentScrollPosition = 20))
        assertEquals(7, stack.getSavedScrollPosition(b))
        assertTrue(stack.canGoForward())

        assertEquals(a, stack.goBack(currentScrollPosition = 3))
        assertEquals(12, stack.getSavedScrollPosition(a))
        assertFalse(stack.canGoBack())
        assertNull(stack.goBack())

        assertEquals(b, stack.goForward(currentScrollPosition = 1))
        assertEquals(c, stack.goForward(currentScrollPosition = 4))
        assertEquals(20, stack.getSavedScrollPosition(c))
        assertFalse(stack.canGoForward())

        // Navigating to a new path clears forward stack
        stack.goBack()
        val d = loc("D")
        stack.navigateTo(d)
        assertFalse(stack.canGoForward())
        assertEquals(d, stack.current)
    }

    @Test
    fun respectsMaxDepth() {
        val stack = PaneHistoryStack(maxDepth = 3)
        stack.reset(loc("0"))
        for (i in 1..5) {
            stack.navigateTo(loc("$i"))
        }
        var backSteps = 0
        while (stack.goBack() != null) {
            backSteps++
        }
        assertEquals(3, backSteps)
    }
}
