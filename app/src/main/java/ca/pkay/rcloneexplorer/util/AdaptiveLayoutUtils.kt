package ca.pkay.rcloneexplorer.util

import android.content.Context
import android.view.View
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * Window-width driven layout helpers for responsive phone, foldable, split-screen, and tablet UIs.
 */
object AdaptiveLayoutUtils {

    /**
     * Computes a responsive grid column count from the container's current width in dp.
     */
    @JvmStatic
    fun calculateSpanCount(availableWidthDp: Int, minItemWidthDp: Int, maxColumns: Int): Int {
        if (availableWidthDp <= 0 || minItemWidthDp <= 0 || maxColumns <= 1) {
            return 1
        }
        return (availableWidthDp / minItemWidthDp).coerceIn(1, maxColumns)
    }

    /**
     * Attaches a [GridLayoutManager] whose span count automatically adapts to the actual
     * measured width of [recyclerView] (including split-screen, multi-window, and side-pane layouts).
     */
    @JvmStatic
    fun setupAdaptiveGridLayout(
        recyclerView: RecyclerView,
        minItemWidthDp: Int,
        maxColumns: Int
    ): GridLayoutManager {
        val context = recyclerView.context
        val initialWidthDp = resolveInitialWidthDp(recyclerView, context)
        val initialSpan = calculateSpanCount(initialWidthDp, minItemWidthDp, maxColumns)
        val layoutManager = GridLayoutManager(context, initialSpan)
        recyclerView.layoutManager = layoutManager
        attachSpanResizeListener(recyclerView, layoutManager, minItemWidthDp, maxColumns)
        return layoutManager
    }

    /**
     * Updates [layoutManager]'s span count whenever [recyclerView]'s width changes.
     */
    @JvmStatic
    fun attachSpanResizeListener(
        recyclerView: RecyclerView,
        layoutManager: GridLayoutManager,
        minItemWidthDp: Int,
        maxColumns: Int
    ) {
        val existing = recyclerView.getTag(ca.pkay.rcloneexplorer.R.id.tag_adaptive_grid_listener)
        if (existing is View.OnLayoutChangeListener) {
            recyclerView.removeOnLayoutChangeListener(existing)
        }
        val listener = View.OnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            val newWidthPx = right - left
            val oldWidthPx = oldRight - oldLeft
            if (newWidthPx <= 0) {
                return@OnLayoutChangeListener
            }
            if (newWidthPx != oldWidthPx || layoutManager.spanCount == 1) {
                val contentWidthPx = (newWidthPx - view.paddingStart - view.paddingEnd).coerceAtLeast(0)
                val density = view.resources.displayMetrics.density
                val widthDp = if (density > 0f) (contentWidthPx / density).toInt() else 0
                val targetSpan = calculateSpanCount(widthDp, minItemWidthDp, maxColumns)
                if (layoutManager.spanCount != targetSpan) {
                    layoutManager.spanCount = targetSpan
                }
            }
        }
        recyclerView.setTag(ca.pkay.rcloneexplorer.R.id.tag_adaptive_grid_listener, listener)
        recyclerView.addOnLayoutChangeListener(listener)
    }

    private fun resolveInitialWidthDp(recyclerView: RecyclerView, context: Context): Int {
        val measuredPx = recyclerView.width
        if (measuredPx > 0) {
            val contentPx = (measuredPx - recyclerView.paddingStart - recyclerView.paddingEnd).coerceAtLeast(0)
            val density = context.resources.displayMetrics.density
            if (density > 0f) {
                return (contentPx / density).toInt()
            }
        }
        return context.resources.configuration.screenWidthDp
    }
}
