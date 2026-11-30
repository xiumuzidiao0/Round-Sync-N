package ca.pkay.rcloneexplorer.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveLayoutUtilsTest {

    @Test
    fun calculateSpanCount_adaptsAcrossCompactMediumExpandedWidths() {
        // Compact phone (< 600dp)
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(360, 300, 3))
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(411, 300, 3))

        // Medium tablet / split-screen (600dp - 839dp)
        assertEquals(2, AdaptiveLayoutUtils.calculateSpanCount(600, 300, 3))
        assertEquals(2, AdaptiveLayoutUtils.calculateSpanCount(768, 300, 3))

        // Expanded tablet landscape (900dp+)
        assertEquals(3, AdaptiveLayoutUtils.calculateSpanCount(960, 300, 3))
        assertEquals(3, AdaptiveLayoutUtils.calculateSpanCount(1400, 300, 3))
    }

    @Test
    fun calculateSpanCount_handlesFileExplorerGridAndEdgeCases() {
        // File Explorer grid tiles (min 170dp, max 6 columns)
        assertEquals(2, AdaptiveLayoutUtils.calculateSpanCount(360, 170, 6))
        assertEquals(3, AdaptiveLayoutUtils.calculateSpanCount(600, 170, 6))
        assertEquals(5, AdaptiveLayoutUtils.calculateSpanCount(920, 170, 6))
        assertEquals(6, AdaptiveLayoutUtils.calculateSpanCount(1280, 170, 6))

        // Invalid or tiny dimensions safely clamp to 1
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(0, 300, 3))
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(-100, 300, 3))
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(800, 0, 3))
        assertEquals(1, AdaptiveLayoutUtils.calculateSpanCount(800, 300, 1))
    }
}
