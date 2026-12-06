package ca.pkay.rcloneexplorer.DualPane

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import ca.pkay.rcloneexplorer.R
import com.google.android.material.color.MaterialColors
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Self-contained controller for a single pane (LEFT or RIGHT) inside DualPaneActivity.
 */
class PaneController(
    val side: PaneSide,
    private val paneRoot: View,
    private val repository: PaneStorageRepository,
    private val callbacks: Callbacks
) : DualPaneAdapter.Listener {

    interface Callbacks {
        fun onPaneActivated(side: PaneSide)
        fun onPaneHeaderClicked(side: PaneSide)
        fun onPaneStateChanged(side: PaneSide)
        fun onFileClicked(side: PaneSide, location: PaneLocation, entry: PaneEntry.Item)
        fun onEntryLongClicked(side: PaneSide, location: PaneLocation, entry: PaneEntry.Item)
    }

    private data class CachedDir(
        val items: List<PaneEntry.Item>,
        val timestampMs: Long
    )

    private val activeIndicator: View = paneRoot.findViewById(R.id.pane_active_indicator)
    private val headerBar: View = paneRoot.findViewById(R.id.pane_header_bar)
    private val sourceBadge: TextView = paneRoot.findViewById(R.id.pane_source_badge)
    private val shortPathView: TextView = paneRoot.findViewById(R.id.pane_short_path)
    private val swipeRefresh: SwipeRefreshLayout = paneRoot.findViewById(R.id.pane_swipe_refresh)
    private val recyclerView: RecyclerView = paneRoot.findViewById(R.id.pane_recycler)
    private val statusContainer: View = paneRoot.findViewById(R.id.pane_status_container)
    private val statusText: TextView = paneRoot.findViewById(R.id.pane_status_text)
    private val statusAction: Button = paneRoot.findViewById(R.id.pane_status_action)

    private val layoutManager = LinearLayoutManager(paneRoot.context)
    private val adapter = DualPaneAdapter(this)
    private val history = PaneHistoryStack()
    private val cache = HashMap<String, CachedDir>()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val loadGeneration = AtomicLong(0L)

    private var allItems: List<PaneEntry.Item> = emptyList()
    private var searchQuery: String = ""
    private var sortMode: PaneSortMode = PaneSortMode.NAME_ASC
    private var showHidden: Boolean = true
    private var isActive: Boolean = false
    private var destroyed: Boolean = false

    val currentLocation: PaneLocation?
        get() = history.current

    val folderCount: Int
        get() = allItems.count { it.isDir }

    val fileCount: Int
        get() = allItems.count { !it.isDir }

    init {
        recyclerView.layoutManager = layoutManager
        recyclerView.adapter = adapter
        recyclerView.itemAnimator = null

        swipeRefresh.setOnRefreshListener {
            callbacks.onPaneActivated(side)
            refresh(forceReload = true)
        }

        headerBar.setOnClickListener {
            callbacks.onPaneActivated(side)
            callbacks.onPaneHeaderClicked(side)
        }

        recyclerView.addOnItemTouchListener(
            DualPaneSwipeSelectTouchListener(
                context = paneRoot.context,
                side = side,
                canSwipePosition = { pos -> adapter.isSwipeablePosition(pos) },
                onPaneTouched = {
                    if (!isActive) {
                        callbacks.onPaneActivated(side)
                    }
                },
                onItemSwiped = { pos ->
                    if (!isActive) {
                        callbacks.onPaneActivated(side)
                    }
                    val action = adapter.handleItemSwiped(pos)
                    if (action != SwipeSelectionAction.NONE) {
                        callbacks.onPaneStateChanged(side)
                    }
                }
            )
        )

        statusAction.setOnClickListener {
            callbacks.onPaneActivated(side)
            refresh(forceReload = true)
        }
    }

    fun setActive(active: Boolean) {
        this.isActive = active
        activeIndicator.visibility = if (active) View.VISIBLE else View.INVISIBLE
        sourceBadge.isActivated = active
        val surfaceColor = MaterialColors.getColor(
            paneRoot,
            com.google.android.material.R.attr.colorSurface,
            Color.WHITE
        )
        val inactiveColor = MaterialColors.getColor(
            paneRoot,
            com.google.android.material.R.attr.colorSurfaceVariant,
            surfaceColor
        )
        if (active) {
            paneRoot.setBackgroundColor(surfaceColor)
            headerBar.alpha = 1.0f
        } else {
            val blended = blendColors(surfaceColor, inactiveColor, 0.35f)
            paneRoot.setBackgroundColor(blended)
            headerBar.alpha = 0.80f
        }
    }

    fun configureDisplayOptions(sortMode: PaneSortMode, showHidden: Boolean) {
        val hiddenChanged = this.showHidden != showHidden
        this.sortMode = sortMode
        this.showHidden = showHidden
        if (hiddenChanged) {
            cache.clear()
            refresh(forceReload = true)
        } else {
            allItems = repository.sortEntries(allItems, sortMode)
            renderCurrentItems()
        }
    }

    fun openInitial(location: PaneLocation) {
        history.reset(location)
        adapter.clearSelection()
        searchQuery = ""
        updateHeader(location)
        loadLocation(location, forceReload = false, scrollToPos = 0)
    }

    fun navigateTo(location: PaneLocation, forceReload: Boolean = false) {
        val currentPos = layoutManager.findFirstVisibleItemPosition().coerceAtLeast(0)
        history.navigateTo(location, currentPos)
        adapter.clearSelection()
        searchQuery = ""
        updateHeader(location)
        loadLocation(location, forceReload = forceReload, scrollToPos = 0)
    }

    fun navigateUp(): Boolean {
        val cur = currentLocation ?: return false
        val parent = DualPanePathResolver.parentLocation(cur) ?: return false
        navigateTo(parent, forceReload = false)
        return true
    }

    fun jumpToRoot(): Boolean {
        val cur = currentLocation ?: return false
        if (cur.isAtRoot()) return false
        val rootLoc = when (val src = cur.source) {
            is PaneSource.Local -> cur.copy(path = src.volumeRoot)
            is PaneSource.Remote -> cur.copy(path = if (cur.startAtRoot) "/" else "//${src.remoteItem.name}")
        }
        navigateTo(rootLoc, forceReload = false)
        return true
    }

    fun goBack(): Boolean {
        val curPos = layoutManager.findFirstVisibleItemPosition().coerceAtLeast(0)
        val prev = history.goBack(curPos) ?: return false
        adapter.clearSelection()
        searchQuery = ""
        updateHeader(prev)
        loadLocation(prev, forceReload = false, scrollToPos = history.getSavedScrollPosition(prev))
        return true
    }

    fun goForward(): Boolean {
        val curPos = layoutManager.findFirstVisibleItemPosition().coerceAtLeast(0)
        val next = history.goForward(curPos) ?: return false
        adapter.clearSelection()
        searchQuery = ""
        updateHeader(next)
        loadLocation(next, forceReload = false, scrollToPos = history.getSavedScrollPosition(next))
        return true
    }

    fun canGoBack(): Boolean = history.canGoBack()

    fun canGoForward(): Boolean = history.canGoForward()

    fun canGoUp(): Boolean = currentLocation?.let { !it.isAtRoot() } ?: false

    fun refresh(forceReload: Boolean = true) {
        val loc = currentLocation ?: return
        if (forceReload) {
            cache.remove(loc.cacheKey())
        }
        val pos = layoutManager.findFirstVisibleItemPosition().coerceAtLeast(0)
        loadLocation(loc, forceReload = forceReload, scrollToPos = pos)
    }

    fun invalidateCache() {
        cache.clear()
    }

    fun setSearchFilter(query: String) {
        searchQuery = query.trim()
        renderCurrentItems()
    }

    fun isInSelectMode(): Boolean = adapter.isInSelectMode()

    fun hasRangeAnchor(): Boolean = adapter.hasRangeAnchor()

    fun isRangeAnchorSelecting(): Boolean = adapter.isRangeAnchorSelecting()

    fun getSelectedEntries(): List<PaneEntry.Item> = adapter.getSelectedEntries()

    fun getVisibleItems(): List<PaneEntry.Item> = adapter.getVisibleItems()

    fun getSelectedCount(): Int = adapter.getSelectedCount()

    fun getExistingNames(): Set<String> = allItems.mapTo(HashSet()) { it.name }

    fun toggleSelection(entry: PaneEntry.Item, setAsAnchorIfSelecting: Boolean = false) {
        adapter.toggleSelection(entry, setAsAnchorIfSelecting)
        callbacks.onPaneStateChanged(side)
    }

    fun selectAll() {
        adapter.selectAll()
        callbacks.onPaneStateChanged(side)
    }

    fun invertSelection() {
        adapter.invertSelection()
        callbacks.onPaneStateChanged(side)
    }

    fun clearSelection() {
        adapter.clearSelection()
        callbacks.onPaneStateChanged(side)
    }

    fun destroy() {
        destroyed = true
        loadGeneration.incrementAndGet()
        executor.shutdownNow()
    }

    private fun updateHeader(location: PaneLocation) {
        sourceBadge.text = location.source.label
        shortPathView.text = location.displayPath()
    }

    private fun loadLocation(location: PaneLocation, forceReload: Boolean, scrollToPos: Int) {
        val key = location.cacheKey()
        val cached = cache[key]
        val cacheValidMs = 300_000L
        if (!forceReload && cached != null && (System.currentTimeMillis() - cached.timestampMs) < cacheValidMs) {
            allItems = repository.sortEntries(cached.items, sortMode)
            swipeRefresh.isRefreshing = false
            statusContainer.visibility = View.GONE
            renderCurrentItems(scrollToPos)
            callbacks.onPaneStateChanged(side)
            return
        }

        val gen = loadGeneration.incrementAndGet()
        swipeRefresh.isRefreshing = true
        statusContainer.visibility = View.GONE

        executor.execute {
            val result = repository.listEntries(location, sortMode, showHidden)
            mainHandler.post {
                if (destroyed || loadGeneration.get() != gen) {
                    return@post
                }
                swipeRefresh.isRefreshing = false
                result.onSuccess { items ->
                    cache[key] = CachedDir(items, System.currentTimeMillis())
                    allItems = items
                    renderCurrentItems(scrollToPos)
                    callbacks.onPaneStateChanged(side)
                }.onFailure { err ->
                    allItems = emptyList()
                    val entries = ArrayList<PaneEntry>()
                    if (!location.isAtRoot()) {
                        entries.add(PaneEntry.ParentUp)
                    }
                    adapter.submitEntries(entries)
                    statusText.text = err.message ?: paneRoot.context.getString(R.string.error_getting_dir_content)
                    statusAction.visibility = View.VISIBLE
                    statusContainer.visibility = View.VISIBLE
                    callbacks.onPaneStateChanged(side)
                }
            }
        }
    }

    private fun renderCurrentItems(scrollToPos: Int? = null) {
        val loc = currentLocation ?: return
        val filtered = if (searchQuery.isEmpty()) {
            allItems
        } else {
            val needle = searchQuery.lowercase(Locale.ROOT)
            allItems.filter { it.name.lowercase(Locale.ROOT).contains(needle) }
        }

        val displayList = ArrayList<PaneEntry>(filtered.size + 1)
        if (!loc.isAtRoot()) {
            displayList.add(PaneEntry.ParentUp)
        }
        displayList.addAll(filtered)
        adapter.submitEntries(displayList)

        if (filtered.isEmpty()) {
            statusText.text = if (searchQuery.isNotEmpty()) {
                paneRoot.context.getString(R.string.no_search_results)
            } else {
                paneRoot.context.getString(R.string.empty_directory)
            }
            statusAction.visibility = View.GONE
            statusContainer.visibility = View.VISIBLE
        } else {
            statusContainer.visibility = View.GONE
        }

        if (scrollToPos != null && scrollToPos >= 0) {
            layoutManager.scrollToPositionWithOffset(scrollToPos.coerceAtMost((displayList.size - 1).coerceAtLeast(0)), 0)
        }
    }

    override fun onPaneInteracted() {
        callbacks.onPaneActivated(side)
    }

    override fun onParentUpClicked() {
        navigateUp()
    }

    override fun onEntryClicked(entry: PaneEntry.Item, position: Int) {
        val loc = currentLocation ?: return
        if (entry.isDir) {
            history.saveScrollPosition(loc, position)
            navigateTo(loc.copy(path = entry.path), forceReload = false)
        } else {
            callbacks.onFileClicked(side, loc, entry)
        }
    }

    override fun onEntryLongClicked(entry: PaneEntry.Item) {
        val loc = currentLocation ?: return
        callbacks.onEntryLongClicked(side, loc, entry)
    }

    override fun onEntrySelectionToggled(entry: PaneEntry.Item) {
        toggleSelection(entry, setAsAnchorIfSelecting = false)
    }

    private fun blendColors(color1: Int, color2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        val r = (Color.red(color1) * inv + Color.red(color2) * ratio).toInt()
        val g = (Color.green(color1) * inv + Color.green(color2) * ratio).toInt()
        val b = (Color.blue(color1) * inv + Color.blue(color2) * ratio).toInt()
        return Color.rgb(r, g, b)
    }
}
