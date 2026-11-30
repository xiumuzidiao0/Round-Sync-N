package ca.pkay.rcloneexplorer.DualPane

/**
 * Per-pane independent Back (<) / Forward (>) navigation history and scroll position cache.
 */
class PaneHistoryStack(private val maxDepth: Int = 64) {

    private val backStack = ArrayDeque<PaneLocation>()
    private val forwardStack = ArrayDeque<PaneLocation>()
    private val scrollPositions = HashMap<String, Int>()

    var current: PaneLocation? = null
        private set

    fun reset(initial: PaneLocation) {
        backStack.clear()
        forwardStack.clear()
        current = initial
    }

    fun navigateTo(target: PaneLocation, currentScrollPosition: Int = 0) {
        val cur = current
        if (cur != null) {
            if (cur == target) {
                return
            }
            scrollPositions[cur.cacheKey()] = currentScrollPosition
            backStack.addLast(cur)
            while (backStack.size > maxDepth) {
                backStack.removeFirst()
            }
        }
        forwardStack.clear()
        current = target
    }

    fun goBack(currentScrollPosition: Int = 0): PaneLocation? {
        if (backStack.isEmpty()) {
            return null
        }
        val cur = current
        if (cur != null) {
            scrollPositions[cur.cacheKey()] = currentScrollPosition
            forwardStack.addLast(cur)
        }
        val prev = backStack.removeLast()
        current = prev
        return prev
    }

    fun goForward(currentScrollPosition: Int = 0): PaneLocation? {
        if (forwardStack.isEmpty()) {
            return null
        }
        val cur = current
        if (cur != null) {
            scrollPositions[cur.cacheKey()] = currentScrollPosition
            backStack.addLast(cur)
        }
        val next = forwardStack.removeLast()
        current = next
        return next
    }

    fun canGoBack(): Boolean = backStack.isNotEmpty()

    fun canGoForward(): Boolean = forwardStack.isNotEmpty()

    fun getSavedScrollPosition(location: PaneLocation): Int {
        return scrollPositions[location.cacheKey()] ?: 0
    }

    fun saveScrollPosition(location: PaneLocation, position: Int) {
        scrollPositions[location.cacheKey()] = position
    }
}
