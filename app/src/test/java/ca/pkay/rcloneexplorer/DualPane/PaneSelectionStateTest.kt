package ca.pkay.rcloneexplorer.DualPane

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaneSelectionStateTest {

    private fun sampleEntries(withParentUp: Boolean = true): List<PaneEntry> {
        val list = ArrayList<PaneEntry>()
        if (withParentUp) {
            list.add(PaneEntry.ParentUp)
        }
        for (i in 1..8) {
            list.add(
                PaneEntry.Item(
                    name = "item_$i",
                    path = "/dir/item_$i",
                    isDir = i <= 2,
                    size = i * 100L,
                    modTimeMillis = 0L,
                    mimeType = if (i <= 2) "inode/directory" else "text/plain"
                )
            )
        }
        return list
    }

    @Test
    fun swipeFirstThenFifth_selectsInclusiveRangeAndResetsAnchor() {
        val entries = sampleEntries(withParentUp = true)
        val state = PaneSelectionState()

        // Position 0 is ParentUp (..) -> ignored
        val (parentAction, _) = state.onSwipeItem(entries, 0)
        assertEquals(SwipeSelectionAction.NONE, parentAction)
        assertFalse(state.isInSelectMode())

        // Swipe 1st item (index 1) -> selects item_1 and sets anchor
        val (firstAction, firstRange) = state.onSwipeItem(entries, 1)
        assertEquals(SwipeSelectionAction.ANCHOR_SELECTED, firstAction)
        assertEquals(1..1, firstRange)
        assertEquals(listOf("item_1"), state.getSelectedEntries(entries).map { it.name })
        assertTrue(state.hasRangeAnchor())
        assertTrue(state.isRangeAnchorSelecting())

        // Swipe 5th item (index 5) -> selects item_1..item_5 and clears anchor
        val (secondAction, secondRange) = state.onSwipeItem(entries, 5)
        assertEquals(SwipeSelectionAction.RANGE_SELECTED, secondAction)
        assertEquals(1..5, secondRange)
        assertEquals(
            listOf("item_1", "item_2", "item_3", "item_4", "item_5"),
            state.getSelectedEntries(entries).map { it.name }
        )
        assertFalse(state.hasRangeAnchor())

        // Subsequent swipes on 7th and 8th select a separate disjoint range without touching 6th
        assertEquals(SwipeSelectionAction.ANCHOR_SELECTED, state.onSwipeItem(entries, 7).first)
        assertEquals(SwipeSelectionAction.RANGE_SELECTED, state.onSwipeItem(entries, 8).first)
        assertEquals(
            listOf("item_1", "item_2", "item_3", "item_4", "item_5", "item_7", "item_8"),
            state.getSelectedEntries(entries).map { it.name }
        )
        assertFalse(state.hasRangeAnchor())
    }

    @Test
    fun reverseSwipeFifthThenFirst_selectsSameInclusiveRange() {
        val entries = sampleEntries(withParentUp = false)
        val state = PaneSelectionState()

        assertEquals(SwipeSelectionAction.ANCHOR_SELECTED, state.onSwipeItem(entries, 4).first)
        val (action, range) = state.onSwipeItem(entries, 0)
        assertEquals(SwipeSelectionAction.RANGE_SELECTED, action)
        assertEquals(0..4, range)
        assertEquals(
            listOf("item_1", "item_2", "item_3", "item_4", "item_5"),
            state.getSelectedEntries(entries).map { it.name }
        )
    }

    @Test
    fun swipeSameAnchorAgain_cancelsSelectionAndClearsAnchor() {
        val entries = sampleEntries(withParentUp = false)
        val state = PaneSelectionState()

        state.onSwipeItem(entries, 2)
        assertTrue(state.isInSelectMode())
        assertTrue(state.hasRangeAnchor())

        val (action, _) = state.onSwipeItem(entries, 2)
        assertEquals(SwipeSelectionAction.SINGLE_TOGGLED, action)
        assertFalse(state.isInSelectMode())
        assertFalse(state.hasRangeAnchor())
    }

    @Test
    fun rangeDeselect_clearsInclusiveRange() {
        val entries = sampleEntries(withParentUp = false)
        val state = PaneSelectionState()

        // Select item_1..item_5 (indices 0..4)
        state.onSwipeItem(entries, 0)
        state.onSwipeItem(entries, 4)

        // Swipe item_2 (index 1) -> deselects item_2 and sets deselect anchor
        val (a1, _) = state.onSwipeItem(entries, 1)
        assertEquals(SwipeSelectionAction.ANCHOR_DESELECTED, a1)
        assertTrue(state.hasRangeAnchor())
        assertFalse(state.isRangeAnchorSelecting())

        // Swipe item_4 (index 3) -> deselects item_2..item_4, leaving item_1 and item_5
        val (a2, r2) = state.onSwipeItem(entries, 3)
        assertEquals(SwipeSelectionAction.RANGE_DESELECTED, a2)
        assertEquals(1..3, r2)
        assertEquals(listOf("item_1", "item_5"), state.getSelectedEntries(entries).map { it.name })
        assertFalse(state.hasRangeAnchor())
    }

    @Test
    fun singleTapToggleAndBulkActions_resetAnchorCleanly() {
        val entries = sampleEntries(withParentUp = false)
        val state = PaneSelectionState()

        val first = entries[0] as PaneEntry.Item
        val third = entries[2] as PaneEntry.Item

        // Long-press "Multi-Select" sets anchor
        state.toggleSingle(first, setAsAnchorIfSelecting = true)
        assertTrue(state.hasRangeAnchor())

        // Tap in select mode toggles single item and clears anchor
        state.toggleSingle(third, setAsAnchorIfSelecting = false)
        assertFalse(state.hasRangeAnchor())
        assertEquals(listOf("item_1", "item_3"), state.getSelectedEntries(entries).map { it.name })

        state.selectAll(entries)
        assertEquals(8, state.getSelectedCount())
        assertFalse(state.hasRangeAnchor())

        state.clear()
        assertFalse(state.isInSelectMode())
        assertFalse(state.hasRangeAnchor())
    }
}
