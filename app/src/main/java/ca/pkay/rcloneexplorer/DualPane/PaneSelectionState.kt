package ca.pkay.rcloneexplorer.DualPane

/**
 * Result of an MT-Manager-style horizontal swipe selection gesture on an entry.
 */
enum class SwipeSelectionAction {
    NONE,
    ANCHOR_SELECTED,
    ANCHOR_DESELECTED,
    RANGE_SELECTED,
    RANGE_DESELECTED,
    SINGLE_TOGGLED
}

/**
 * Pure selection state machine implementing MT-Manager-style swipe multi-select & range-select:
 * - Swiping an item left/right selects (or deselects) it and sets it as the pending range anchor.
 * - Swiping a second item fills (or clears) the entire inclusive range between anchor and target,
 *   then resets the anchor so subsequent swipes can start a new disjoint range.
 * - Swiping the anchor item itself cancels/toggles it back and clears the anchor.
 * - Tapping in select mode toggles a single item and clears any pending range anchor.
 */
class PaneSelectionState {

    private val selectedKeys = LinkedHashSet<String>()
    private var rangeAnchorKey: String? = null
    private var rangeAnchorSelecting: Boolean = true

    fun isInSelectMode(): Boolean = selectedKeys.isNotEmpty()

    fun getSelectedCount(): Int = selectedKeys.size

    fun isSelected(uniqueKey: String): Boolean = selectedKeys.contains(uniqueKey)

    fun hasRangeAnchor(): Boolean = rangeAnchorKey != null

    fun isRangeAnchor(uniqueKey: String): Boolean = rangeAnchorKey == uniqueKey

    fun isRangeAnchorSelecting(): Boolean = rangeAnchorSelecting

    fun getSelectedEntries(entries: List<PaneEntry>): List<PaneEntry.Item> {
        return entries.filterIsInstance<PaneEntry.Item>().filter { selectedKeys.contains(it.uniqueKey) }
    }

    fun retainValidKeys(entries: List<PaneEntry>) {
        val validKeys = entries.filterIsInstance<PaneEntry.Item>().mapTo(HashSet()) { it.uniqueKey }
        selectedKeys.retainAll(validKeys)
        if (rangeAnchorKey != null && rangeAnchorKey !in validKeys) {
            rangeAnchorKey = null
        }
    }

    /**
     * Handles a left/right swipe gesture on the entry at [position].
     * Returns the resulting action along with the affected inclusive adapter index range (or null if none).
     */
    fun onSwipeItem(entries: List<PaneEntry>, position: Int): Pair<SwipeSelectionAction, IntRange?> {
        val target = entries.getOrNull(position) as? PaneEntry.Item
            ?: return SwipeSelectionAction.NONE to null

        val anchorKey = rangeAnchorKey
        val anchorIdx = if (anchorKey != null) {
            entries.indexOfFirst { it is PaneEntry.Item && it.uniqueKey == anchorKey }
        } else {
            -1
        }

        if (anchorIdx >= 0) {
            // Swiping the exact same anchor row again toggles it back and clears anchor
            if (anchorIdx == position) {
                if (!selectedKeys.add(target.uniqueKey)) {
                    selectedKeys.remove(target.uniqueKey)
                }
                rangeAnchorKey = null
                return SwipeSelectionAction.SINGLE_TOGGLED to (position..position)
            }

            val start = minOf(anchorIdx, position)
            val end = maxOf(anchorIdx, position)
            val rangeItems = (start..end).mapNotNull { entries[it] as? PaneEntry.Item }

            if (rangeAnchorSelecting) {
                val hasUnselected = rangeItems.any { !selectedKeys.contains(it.uniqueKey) }
                if (hasUnselected) {
                    for (item in rangeItems) {
                        selectedKeys.add(item.uniqueKey)
                    }
                    rangeAnchorKey = null
                    return SwipeSelectionAction.RANGE_SELECTED to (start..end)
                } else {
                    // Entire range is already selected: start a new deselect anchor at target
                    selectedKeys.remove(target.uniqueKey)
                    if (selectedKeys.isNotEmpty()) {
                        rangeAnchorKey = target.uniqueKey
                        rangeAnchorSelecting = false
                        return SwipeSelectionAction.ANCHOR_DESELECTED to (position..position)
                    } else {
                        rangeAnchorKey = null
                        return SwipeSelectionAction.SINGLE_TOGGLED to (position..position)
                    }
                }
            } else {
                val hasSelected = rangeItems.any { selectedKeys.contains(it.uniqueKey) }
                if (hasSelected) {
                    for (item in rangeItems) {
                        selectedKeys.remove(item.uniqueKey)
                    }
                    rangeAnchorKey = null
                    return SwipeSelectionAction.RANGE_DESELECTED to (start..end)
                } else {
                    // Entire range is already unselected: start a new select anchor at target
                    selectedKeys.add(target.uniqueKey)
                    rangeAnchorKey = target.uniqueKey
                    rangeAnchorSelecting = true
                    return SwipeSelectionAction.ANCHOR_SELECTED to (position..position)
                }
            }
        }

        // No active anchor: toggle target and set as new range anchor
        return if (selectedKeys.add(target.uniqueKey)) {
            rangeAnchorKey = target.uniqueKey
            rangeAnchorSelecting = true
            SwipeSelectionAction.ANCHOR_SELECTED to (position..position)
        } else {
            selectedKeys.remove(target.uniqueKey)
            if (selectedKeys.isNotEmpty()) {
                rangeAnchorKey = target.uniqueKey
                rangeAnchorSelecting = false
                SwipeSelectionAction.ANCHOR_DESELECTED to (position..position)
            } else {
                rangeAnchorKey = null
                SwipeSelectionAction.SINGLE_TOGGLED to (position..position)
            }
        }
    }

    /**
     * Toggles a single entry (used for taps while in select mode or long-press "Multi-Select").
     */
    fun toggleSingle(entry: PaneEntry.Item, setAsAnchorIfSelecting: Boolean = false) {
        val added = selectedKeys.add(entry.uniqueKey)
        if (!added) {
            selectedKeys.remove(entry.uniqueKey)
            rangeAnchorKey = null
        } else if (setAsAnchorIfSelecting) {
            rangeAnchorKey = entry.uniqueKey
            rangeAnchorSelecting = true
        } else {
            rangeAnchorKey = null
        }
    }

    fun selectAll(entries: List<PaneEntry>) {
        selectedKeys.clear()
        rangeAnchorKey = null
        for (entry in entries) {
            if (entry is PaneEntry.Item) {
                selectedKeys.add(entry.uniqueKey)
            }
        }
    }

    fun invertSelection(entries: List<PaneEntry>) {
        rangeAnchorKey = null
        for (entry in entries) {
            if (entry is PaneEntry.Item) {
                if (!selectedKeys.add(entry.uniqueKey)) {
                    selectedKeys.remove(entry.uniqueKey)
                }
            }
        }
    }

    fun clear(): Boolean {
        val hadState = selectedKeys.isNotEmpty() || rangeAnchorKey != null
        selectedKeys.clear()
        rangeAnchorKey = null
        return hadState
    }
}
