package ca.pkay.rcloneexplorer.DualPane

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.FileProvider
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ca.pkay.rcloneexplorer.BuildConfig
import ca.pkay.rcloneexplorer.Dialogs.FilePropertiesDialog
import ca.pkay.rcloneexplorer.Dialogs.LinkDialog
import ca.pkay.rcloneexplorer.Items.FileItem
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Preview.FilePreviewClassifier
import ca.pkay.rcloneexplorer.Preview.FilePreviewLauncher
import ca.pkay.rcloneexplorer.Preview.FilePreviewType
import ca.pkay.rcloneexplorer.Preview.PreviewCacheManager
import ca.pkay.rcloneexplorer.Preview.ZipArchiveHelper
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.util.ActivityHelper
import ca.pkay.rcloneexplorer.util.AppExecutors
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * MT-Manager-inspired dual-pane file manager supporting Local <-> Local, Local <-> Remote,
 * and Remote A <-> Remote B browsing, directional cross-pane operations, single-pane long-press
 * operations, bookmarks, and quick backup task creation from both panes.
 */
class DualPaneActivity : AppCompatActivity(), PaneController.Callbacks, DualPaneActionDialog.Callbacks {

    companion object {
        const val EXTRA_INITIAL_REMOTE_NAME = "ca.pkay.rcloneexplorer.DualPane.INITIAL_REMOTE_NAME"
        const val EXTRA_INITIAL_REMOTE_PATH = "ca.pkay.rcloneexplorer.DualPane.INITIAL_REMOTE_PATH"
        private const val STATE_ACTIVE_SIDE = "state_active_side"
    }

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var toolbar: Toolbar
    private lateinit var titleContainer: View
    private lateinit var activePathView: TextView
    private lateinit var activeStatsView: TextView

    private lateinit var searchBar: View
    private lateinit var searchInput: EditText
    private lateinit var searchClose: ImageButton

    private lateinit var bgTransferBar: View
    private lateinit var bgTransferText: TextView
    private lateinit var bgTransferProgress: ProgressBar
    private lateinit var bgTransferCancel: ImageButton
    private var activeBackgroundEngine: DualPaneTransferEngine? = null
    private var activeBackgroundVerb: String = ""

    private lateinit var bottomNavBar: View
    private lateinit var bottomSelectionBar: View
    private lateinit var splitContainer: LinearLayout
    private lateinit var paneLeftView: View
    private lateinit var paneRightView: View
    private lateinit var dividerHandle: View
    private lateinit var btnBack: ImageButton
    private lateinit var btnForward: ImageButton
    private lateinit var btnAdd: ImageButton
    private lateinit var btnSyncPanes: ImageButton
    private lateinit var btnParent: ImageButton

    private lateinit var tvBatchCopy: TextView
    private lateinit var tvBatchMove: TextView

    private lateinit var drawerTargetHint: TextView
    private lateinit var btnDrawerTargetLeft: Button
    private lateinit var btnDrawerTargetRight: Button
    private lateinit var drawerSourcesContainer: LinearLayout

    private lateinit var repository: PaneStorageRepository
    private lateinit var stateStore: DualPaneStateStore
    private lateinit var leftPane: PaneController
    private lateinit var rightPane: PaneController

    private var activeSide: PaneSide = PaneSide.LEFT
    private var drawerTargetSide: PaneSide = PaneSide.LEFT
    private var currentSortMode: PaneSortMode = PaneSortMode.NAME_ASC
    private var showHiddenFiles: Boolean = true
    private var currentSplitRatio: Float = 0.5f
    private var pendingRefreshAfterEdit: Boolean = false

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val detailDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private val transferDoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshBothPanes()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityHelper.applyTheme(this)
        setContentView(R.layout.activity_dual_pane)
        ca.pkay.rcloneexplorer.util.EdgeToEdgeHelper.enable(
            this,
            lightStatusBarOverride = false,
            coloredTopBarId = R.id.dual_pane_appbar
        )

        repository = PaneStorageRepository(this)
        stateStore = DualPaneStateStore(this)
        currentSortMode = stateStore.getSortMode()
        showHiddenFiles = stateStore.isShowHidden()

        bindViews()
        setupToolbar()
        setupSearchBar()
        setupBottomBars()
        setupDrawerControls()
        setupSplitDivider()

        leftPane = PaneController(PaneSide.LEFT, findViewById(R.id.pane_left), repository, this)
        rightPane = PaneController(PaneSide.RIGHT, findViewById(R.id.pane_right), repository, this)
        leftPane.configureDisplayOptions(currentSortMode, showHiddenFiles)
        rightPane.configureDisplayOptions(currentSortMode, showHiddenFiles)

        if (savedInstanceState != null) {
            val sideName = savedInstanceState.getString(STATE_ACTIVE_SIDE)
            activeSide = if (sideName == PaneSide.RIGHT.name) PaneSide.RIGHT else PaneSide.LEFT
        }

        initializePaneLocations()

        LocalBroadcastManager.getInstance(this).registerReceiver(
            transferDoneReceiver,
            IntentFilter(DualPaneTransferEngine.ACTION_DUAL_PANE_TRANSFER_DONE)
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_ACTIVE_SIDE, activeSide.name)
        leftPane.currentLocation?.let { stateStore.savePaneLocation(PaneSide.LEFT, it) }
        rightPane.currentLocation?.let { stateStore.savePaneLocation(PaneSide.RIGHT, it) }
    }

    override fun onPause() {
        super.onPause()
        leftPane.currentLocation?.let { stateStore.savePaneLocation(PaneSide.LEFT, it) }
        rightPane.currentLocation?.let { stateStore.savePaneLocation(PaneSide.RIGHT, it) }
    }

    override fun onResume() {
        super.onResume()
        if (pendingRefreshAfterEdit) {
            pendingRefreshAfterEdit = false
            activePane().refresh(forceReload = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(transferDoneReceiver)
        leftPane.destroy()
        rightPane.destroy()
        ioExecutor.shutdownNow()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.dual_pane_menu, menu)
        menu.findItem(R.id.action_dp_toggle_hidden)?.isChecked = showHiddenFiles
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_dp_toggle_hidden)?.isChecked = showHiddenFiles
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_dp_quick_backup -> {
                openQuickBackupDialog(selectedFolder = null)
                true
            }
            R.id.action_dp_compare -> {
                openFolderCompareDialog(explicitFolder = null)
                true
            }
            R.id.action_dp_search -> {
                toggleSearchBar(show = searchBar.visibility != View.VISIBLE)
                true
            }
            R.id.action_dp_sort -> {
                showSortDialog()
                true
            }
            R.id.action_dp_refresh -> {
                refreshBothPanes()
                true
            }
            R.id.action_dp_toggle_hidden -> {
                showHiddenFiles = !showHiddenFiles
                item.isChecked = showHiddenFiles
                stateStore.setShowHidden(showHiddenFiles)
                leftPane.configureDisplayOptions(currentSortMode, showHiddenFiles)
                rightPane.configureDisplayOptions(currentSortMode, showHiddenFiles)
                true
            }
            R.id.action_dp_mirror_pane -> {
                mirrorOppositePane()
                true
            }
            R.id.action_dp_swap_panes -> {
                swapPanes()
                true
            }
            R.id.action_dp_add_bookmark -> {
                onAddBookmark(entry = null)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
            return
        }
        if (searchBar.visibility == View.VISIBLE) {
            toggleSearchBar(show = false)
            return
        }
        val active = activePane()
        if (active.isInSelectMode()) {
            active.clearSelection()
            return
        }
        if (active.navigateUp()) {
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun bindViews() {
        drawerLayout = findViewById(R.id.dual_pane_drawer)
        toolbar = findViewById(R.id.dual_pane_toolbar)
        titleContainer = findViewById(R.id.dual_pane_title_container)
        activePathView = findViewById(R.id.dual_pane_active_path)
        activeStatsView = findViewById(R.id.dual_pane_active_stats)

        searchBar = findViewById(R.id.dual_pane_search_bar)
        searchInput = findViewById(R.id.dual_pane_search_input)
        searchClose = findViewById(R.id.dual_pane_search_close)

        bgTransferBar = findViewById(R.id.dual_pane_bg_transfer_bar)
        bgTransferText = findViewById(R.id.dp_bg_transfer_text)
        bgTransferProgress = findViewById(R.id.dp_bg_transfer_progress)
        bgTransferCancel = findViewById(R.id.dp_bg_transfer_cancel)
        bgTransferCancel.setOnClickListener {
            activeBackgroundEngine?.cancel()
            bgTransferCancel.isEnabled = false
            bgTransferText.text = getString(R.string.dual_pane_transfer_cancelling)
        }

        bottomNavBar = findViewById(R.id.dual_pane_bottom_nav_bar)
        bottomSelectionBar = findViewById(R.id.dual_pane_bottom_selection_bar)
        splitContainer = findViewById(R.id.dual_pane_split_container)
        paneLeftView = findViewById(R.id.pane_left)
        paneRightView = findViewById(R.id.pane_right)
        dividerHandle = findViewById(R.id.dual_pane_divider_handle)
        btnBack = findViewById(R.id.btn_dp_back)
        btnForward = findViewById(R.id.btn_dp_forward)
        btnAdd = findViewById(R.id.btn_dp_add)
        btnSyncPanes = findViewById(R.id.btn_dp_sync_panes)
        btnParent = findViewById(R.id.btn_dp_parent)

        tvBatchCopy = findViewById(R.id.tv_dp_batch_copy)
        tvBatchMove = findViewById(R.id.tv_dp_batch_move)

        drawerTargetHint = findViewById(R.id.drawer_target_pane_hint)
        btnDrawerTargetLeft = findViewById(R.id.btn_drawer_target_left)
        btnDrawerTargetRight = findViewById(R.id.btn_drawer_target_right)
        drawerSourcesContainer = findViewById(R.id.drawer_sources_container)
    }

    private fun setupToolbar() {
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        toolbar.setNavigationOnClickListener {
            val active = activePane()
            if (active.isInSelectMode()) {
                active.clearSelection()
            } else {
                openStorageDrawer(activeSide)
            }
        }
        titleContainer.setOnClickListener {
            showPathActionsDialog()
        }
    }

    private fun setupSearchBar() {
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                activePane().setSearchFilter(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        searchClose.setOnClickListener {
            toggleSearchBar(show = false)
        }
    }

    private fun setupBottomBars() {
        btnBack.setOnClickListener {
            activePane().goBack()
            updateChrome()
        }
        btnForward.setOnClickListener {
            activePane().goForward()
            updateChrome()
        }
        btnAdd.setOnClickListener {
            showQuickCreateMenu()
        }
        btnSyncPanes.setOnClickListener {
            mirrorOppositePane()
        }
        btnSyncPanes.setOnLongClickListener {
            swapPanes()
            true
        }
        btnParent.setOnClickListener {
            activePane().navigateUp()
            updateChrome()
        }
        btnParent.setOnLongClickListener {
            activePane().jumpToRoot()
            updateChrome()
            true
        }

        findViewById<View>(R.id.btn_dp_batch_copy).setOnClickListener {
            val selected = activePane().getSelectedEntries()
            if (selected.isNotEmpty()) onCopyCrossPane(selected)
        }
        findViewById<View>(R.id.btn_dp_batch_move).setOnClickListener {
            val selected = activePane().getSelectedEntries()
            if (selected.isNotEmpty()) onMoveCrossPane(selected)
        }
        findViewById<View>(R.id.btn_dp_batch_delete).setOnClickListener {
            val selected = activePane().getSelectedEntries()
            if (selected.isNotEmpty()) onDelete(selected)
        }
        val selectAllBtn = findViewById<View>(R.id.btn_dp_batch_select_all)
        selectAllBtn.setOnClickListener {
            activePane().selectAll()
        }
        selectAllBtn.setOnLongClickListener {
            activePane().invertSelection()
            true
        }
        findViewById<View>(R.id.btn_dp_batch_more).setOnClickListener {
            val selected = activePane().getSelectedEntries()
            val srcLoc = activePane().currentLocation
            val dstLoc = oppositePane().currentLocation
            if (selected.isNotEmpty() && srcLoc != null && dstLoc != null) {
                DualPaneActionDialog.show(this, activeSide, srcLoc, dstLoc, selected, this)
            }
        }
    }

    private fun setupDrawerControls() {
        btnDrawerTargetLeft.setOnClickListener {
            drawerTargetSide = PaneSide.LEFT
            updateDrawerTargetHeader()
        }
        btnDrawerTargetRight.setOnClickListener {
            drawerTargetSide = PaneSide.RIGHT
            updateDrawerTargetHeader()
        }
        findViewById<View>(R.id.btn_drawer_quick_backup).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openQuickBackupDialog(selectedFolder = null)
        }
        findViewById<View>(R.id.btn_drawer_exit_dual_pane).setOnClickListener {
            finish()
        }
    }

    private fun setupSplitDivider() {
        applySplitRatio(stateStore.getSplitRatio())
        var lastTapUpTime = 0L
        var dragged = false
        var downRawX = 0f

        dividerHandle.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragged = false
                    downRawX = event.rawX
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val containerWidth = splitContainer.width.toFloat()
                    if (containerWidth > 0f) {
                        if (kotlin.math.abs(event.rawX - downRawX) > dp(6)) {
                            dragged = true
                        }
                        if (dragged) {
                            val loc = IntArray(2)
                            splitContainer.getLocationOnScreen(loc)
                            val rawRatio = (event.rawX - loc[0]) / containerWidth
                            applySplitRatio(DualPaneStateStore.clampSplitRatio(rawRatio))
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (dragged) {
                        stateStore.setSplitRatio(currentSplitRatio)
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapUpTime <= 320L) {
                            lastTapUpTime = 0L
                            applySplitRatio(0.5f)
                            stateStore.setSplitRatio(0.5f)
                            Toasty.info(this, getString(R.string.dual_pane_split_reset), Toast.LENGTH_SHORT, true).show()
                        } else {
                            lastTapUpTime = now
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun applySplitRatio(ratio: Float) {
        val clamped = DualPaneStateStore.clampSplitRatio(ratio)
        currentSplitRatio = clamped
        val leftLp = paneLeftView.layoutParams as? LinearLayout.LayoutParams ?: return
        val rightLp = paneRightView.layoutParams as? LinearLayout.LayoutParams ?: return
        leftLp.weight = clamped
        rightLp.weight = 1f - clamped
        paneLeftView.layoutParams = leftLp
        paneRightView.layoutParams = rightLp
    }

    private fun initializePaneLocations() {
        val localVolumes = repository.getLocalVolumes()
        val remotes = repository.getConfiguredRemotes()
        val defaultLocal = PaneLocation(source = localVolumes.first(), path = localVolumes.first().volumeRoot)
        val defaultRemote = remotes.firstOrNull()?.let { repository.defaultRemoteLocation(it) } ?: defaultLocal

        val requestedRemoteName = intent.getStringExtra(EXTRA_INITIAL_REMOTE_NAME)
        val requestedRemotePath = intent.getStringExtra(EXTRA_INITIAL_REMOTE_PATH)

        var leftLoc: PaneLocation? = null
        var rightLoc: PaneLocation? = null

        if (!requestedRemoteName.isNullOrBlank()) {
            val targetRemote = remotes.firstOrNull { it.name == requestedRemoteName }
            if (targetRemote != null) {
                val baseLoc = repository.defaultRemoteLocation(targetRemote)
                val targetPath = if (!requestedRemotePath.isNullOrBlank()) requestedRemotePath else baseLoc.path
                rightLoc = PaneLocation(source = PaneSource.Remote(targetRemote), path = targetPath)
                leftLoc = restoreSavedLocation(stateStore.loadPaneLocation(PaneSide.LEFT), localVolumes, remotes)
                    ?: defaultLocal
                activeSide = PaneSide.RIGHT
            }
        }

        if (leftLoc == null) {
            leftLoc = restoreSavedLocation(stateStore.loadPaneLocation(PaneSide.LEFT), localVolumes, remotes)
                ?: defaultLocal
        }
        if (rightLoc == null) {
            rightLoc = restoreSavedLocation(stateStore.loadPaneLocation(PaneSide.RIGHT), localVolumes, remotes)
                ?: defaultRemote
        }

        leftPane.openInitial(leftLoc)
        rightPane.openInitial(rightLoc)
        setActivePane(activeSide)
    }

    private fun restoreSavedLocation(
        saved: SavedPaneLocation?,
        localVolumes: List<PaneSource.Local>,
        remotes: List<ca.pkay.rcloneexplorer.Items.RemoteItem>
    ): PaneLocation? {
        if (saved == null) return null
        return if (saved.isLocal) {
            val volume = localVolumes.firstOrNull { it.volumeRoot == saved.volumeRoot }
                ?: localVolumes.firstOrNull()
                ?: return null
            val targetDir = File(saved.path)
            val safePath = if (targetDir.exists() && targetDir.isDirectory) targetDir.absolutePath else volume.volumeRoot
            PaneLocation(source = volume, path = safePath)
        } else {
            val remote = remotes.firstOrNull { it.name == saved.remoteName } ?: return null
            val path = saved.path.ifBlank { repository.defaultRemoteLocation(remote).path }
            PaneLocation(source = PaneSource.Remote(remote), path = path, startAtRoot = saved.startAtRoot)
        }
    }

    private fun activePane(): PaneController = if (activeSide == PaneSide.LEFT) leftPane else rightPane

    private fun oppositePane(): PaneController = if (activeSide == PaneSide.LEFT) rightPane else leftPane

    private fun setActivePane(side: PaneSide) {
        activeSide = side
        leftPane.setActive(side == PaneSide.LEFT)
        rightPane.setActive(side == PaneSide.RIGHT)
        if (searchBar.visibility == View.VISIBLE) {
            activePane().setSearchFilter(searchInput.text?.toString() ?: "")
            oppositePane().setSearchFilter("")
        }
        updateChrome()
    }

    private fun updateChrome() {
        val active = activePane()
        val opposite = oppositePane()
        val loc = active.currentLocation
        val oppLoc = opposite.currentLocation

        if (loc != null) {
            activePathView.text = "${loc.source.label} ${loc.displayPath()}"
        } else {
            activePathView.text = getString(R.string.dual_pane_title)
        }

        val selectMode = active.isInSelectMode()
        if (selectMode) {
            toolbar.setNavigationIcon(R.drawable.ic_close)
            activeStatsView.text = if (active.hasRangeAnchor()) {
                val hintRes = if (active.isRangeAnchorSelecting()) {
                    R.string.dual_pane_selected_range_select_hint
                } else {
                    R.string.dual_pane_selected_range_deselect_hint
                }
                getString(hintRes, active.getSelectedCount())
            } else {
                getString(R.string.dual_pane_selected_count_summary, active.getSelectedCount())
            }
            bottomNavBar.visibility = View.GONE
            bottomSelectionBar.visibility = View.VISIBLE
            if (loc != null && oppLoc != null) {
                val copyVerb = DualPaneTransferPlanner.resolveCopyVerb(loc.source, oppLoc.source)
                val baseCopy = when (copyVerb) {
                    CopyVerb.DOWNLOAD -> getString(R.string.download)
                    CopyVerb.UPLOAD -> getString(R.string.dual_pane_upload)
                    CopyVerb.COPY -> getString(R.string.copy)
                }
                tvBatchCopy.text = DualPaneTransferPlanner.formatDirectionalLabel(activeSide, baseCopy)
                tvBatchMove.text = DualPaneTransferPlanner.formatDirectionalLabel(activeSide, getString(R.string.move))
            }
        } else {
            toolbar.setNavigationIcon(R.drawable.ic_menu)
            activeStatsView.text = getString(
                R.string.dual_pane_folder_file_stats,
                active.folderCount,
                active.fileCount
            )
            bottomSelectionBar.visibility = View.GONE
            bottomNavBar.visibility = View.VISIBLE
        }

        setNavButtonEnabled(btnBack, active.canGoBack())
        setNavButtonEnabled(btnForward, active.canGoForward())
        setNavButtonEnabled(btnParent, active.canGoUp())
    }

    private fun setNavButtonEnabled(button: ImageButton, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1.0f else 0.35f
    }

    private fun toggleSearchBar(show: Boolean) {
        if (show) {
            searchBar.visibility = View.VISIBLE
            searchInput.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        } else {
            searchInput.setText("")
            leftPane.setSearchFilter("")
            rightPane.setSearchFilter("")
            searchBar.visibility = View.GONE
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        }
    }

    private fun openStorageDrawer(targetSide: PaneSide) {
        drawerTargetSide = targetSide
        updateDrawerTargetHeader()
        rebuildDrawerContent()
        drawerLayout.openDrawer(GravityCompat.START)
    }

    private fun updateDrawerTargetHeader() {
        val sideLabel = if (drawerTargetSide == PaneSide.LEFT) {
            getString(R.string.dual_pane_left_pane)
        } else {
            getString(R.string.dual_pane_right_pane)
        }
        drawerTargetHint.text = getString(R.string.dual_pane_drawer_target_hint, sideLabel)
        btnDrawerTargetLeft.alpha = if (drawerTargetSide == PaneSide.LEFT) 1.0f else 0.55f
        btnDrawerTargetRight.alpha = if (drawerTargetSide == PaneSide.RIGHT) 1.0f else 0.55f
    }

    private fun rebuildDrawerContent() {
        drawerSourcesContainer.removeAllViews()

        val localVolumes = repository.getLocalVolumes()
        addDrawerSectionHeader(getString(R.string.dual_pane_drawer_local))
        for (volume in localVolumes) {
            addDrawerRow(
                iconRes = R.drawable.ic_sd_storage,
                title = volume.displayName,
                subtitle = volume.volumeRoot,
                onClick = {
                    val target = if (drawerTargetSide == PaneSide.LEFT) leftPane else rightPane
                    target.navigateTo(PaneLocation(source = volume, path = volume.volumeRoot))
                    setActivePane(drawerTargetSide)
                    drawerLayout.closeDrawer(GravityCompat.START)
                }
            )
        }

        val remotes = repository.getConfiguredRemotes()
        addDrawerSectionHeader(getString(R.string.dual_pane_drawer_remotes))
        if (remotes.isEmpty()) {
            addDrawerEmptyNote(getString(R.string.dual_pane_no_remotes_configured))
        } else {
            for (remote in remotes) {
                addDrawerRow(
                    iconRes = remote.remoteIcon,
                    title = remote.displayName,
                    subtitle = remote.typeReadable ?: "",
                    onClick = {
                        val target = if (drawerTargetSide == PaneSide.LEFT) leftPane else rightPane
                        target.navigateTo(repository.defaultRemoteLocation(remote))
                        setActivePane(drawerTargetSide)
                        drawerLayout.closeDrawer(GravityCompat.START)
                    }
                )
            }
        }

        val bookmarks = stateStore.getBookmarks()
        if (bookmarks.isNotEmpty()) {
            addDrawerSectionHeader(getString(R.string.dual_pane_drawer_bookmarks))
            for (bm in bookmarks) {
                addDrawerRow(
                    iconRes = R.drawable.ic_bookmark_add_24,
                    title = bm.title,
                    subtitle = if (bm.isLocal) bm.path else "${bm.remoteName}:${bm.path}",
                    onClick = {
                        val resolved = resolveBookmark(bm, localVolumes, remotes)
                        if (resolved != null) {
                            val target = if (drawerTargetSide == PaneSide.LEFT) leftPane else rightPane
                            target.navigateTo(resolved)
                            setActivePane(drawerTargetSide)
                            drawerLayout.closeDrawer(GravityCompat.START)
                        } else {
                            Toasty.error(this, getString(R.string.dual_pane_bookmark_invalid), Toast.LENGTH_SHORT, true).show()
                        }
                    },
                    onLongClick = {
                        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                            .setTitle(R.string.dual_pane_delete_bookmark_title)
                            .setMessage(bm.title)
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.delete) { _, _ ->
                                stateStore.removeBookmark(bm.id)
                                rebuildDrawerContent()
                            }
                            .show()
                    }
                )
            }
        }
    }

    private fun resolveBookmark(
        bm: PaneBookmark,
        localVolumes: List<PaneSource.Local>,
        remotes: List<ca.pkay.rcloneexplorer.Items.RemoteItem>
    ): PaneLocation? {
        return if (bm.isLocal) {
            val vol = localVolumes.firstOrNull { it.volumeRoot == bm.volumeRoot } ?: localVolumes.firstOrNull() ?: return null
            if (!File(bm.path).exists()) return null
            PaneLocation(source = vol, path = bm.path)
        } else {
            val remote = remotes.firstOrNull { it.name == bm.remoteName } ?: return null
            PaneLocation(source = PaneSource.Remote(remote), path = bm.path)
        }
    }

    private fun addDrawerSectionHeader(title: String) {
        val tv = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary, getColor(R.color.md_theme_light_primary)))
            setPadding(dp(16), dp(12), dp(16), dp(4))
        }
        drawerSourcesContainer.addView(tv)
    }

    private fun addDrawerEmptyNote(message: String) {
        val tv = TextView(this).apply {
            text = message
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, getColor(R.color.md_theme_light_onSurfaceVariant)))
            setPadding(dp(16), dp(6), dp(16), dp(8))
        }
        drawerSourcesContainer.addView(tv)
    }

    private fun addDrawerRow(
        iconRes: Int,
        title: String,
        subtitle: String,
        onClick: () -> Unit,
        onLongClick: (() -> Unit)? = null
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            isClickable = true
            isFocusable = true
            val outValue = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            setOnClickListener { onClick() }
            if (onLongClick != null) {
                setOnLongClickListener {
                    onLongClick()
                    true
                }
            }
        }

        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            setImageResource(iconRes)
            imageTintList = android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, getColor(R.color.md_theme_light_onSurfaceVariant))
            )
        }
        row.addView(icon)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface, getColor(R.color.md_theme_light_onSurface)))
            maxLines = 1
        }
        textCol.addView(titleTv)
        if (subtitle.isNotBlank()) {
            val subTv = TextView(this).apply {
                text = subtitle
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, getColor(R.color.md_theme_light_onSurfaceVariant)))
                maxLines = 1
            }
            textCol.addView(subTv)
        }
        row.addView(textCol)
        drawerSourcesContainer.addView(row)
    }

    private fun mirrorOppositePane() {
        val activeLoc = activePane().currentLocation ?: return
        oppositePane().navigateTo(activeLoc, forceReload = false)
        Toasty.info(this, getString(R.string.dual_pane_synced_opposite), Toast.LENGTH_SHORT, true).show()
    }

    private fun swapPanes() {
        val leftLoc = leftPane.currentLocation ?: return
        val rightLoc = rightPane.currentLocation ?: return
        leftPane.navigateTo(rightLoc, forceReload = false)
        rightPane.navigateTo(leftLoc, forceReload = false)
        Toasty.info(this, getString(R.string.dual_pane_swapped_panes), Toast.LENGTH_SHORT, true).show()
    }

    private fun refreshBothPanes() {
        leftPane.refresh(forceReload = true)
        rightPane.refresh(forceReload = true)
    }

    private fun showQuickCreateMenu() {
        val loc = activePane().currentLocation ?: return
        val isLocal = loc.source is PaneSource.Local
        val options = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()

        options.add(getString(R.string.dual_pane_new_folder))
        actions.add { promptCreateFolder(loc) }

        if (isLocal) {
            options.add(getString(R.string.dual_pane_new_file))
            actions.add { promptCreateEmptyFile(loc) }
        }

        options.add(getString(R.string.dual_pane_quick_backup_task))
        actions.add { openQuickBackupDialog(selectedFolder = null) }

        options.add(getString(R.string.dual_pane_switch_source))
        actions.add { openStorageDrawer(activeSide) }

        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.dual_pane_quick_actions_title)
            .setItems(options.toTypedArray()) { _, which ->
                actions[which].invoke()
            }
            .show()
    }

    private fun promptCreateFolder(loc: PaneLocation) {
        val input = EditText(this).apply {
            hint = getString(R.string.dual_pane_folder_name_hint)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.dual_pane_new_folder)
            .setView(wrapDialogInput(input))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                ioExecutor.execute {
                    val ok = repository.createDirectory(loc, name)
                    mainHandler.post {
                        if (ok) {
                            activePane().refresh(forceReload = true)
                        } else {
                            Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun promptCreateEmptyFile(loc: PaneLocation) {
        val input = EditText(this).apply {
            hint = getString(R.string.dual_pane_file_name_hint)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.dual_pane_new_file)
            .setView(wrapDialogInput(input))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                ioExecutor.execute {
                    val ok = repository.createEmptyLocalFile(loc, name)
                    mainHandler.post {
                        if (ok) {
                            activePane().refresh(forceReload = true)
                        } else {
                            Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun showPathActionsDialog() {
        val loc = activePane().currentLocation ?: return
        val fullDisplay = "${loc.source.label}:${loc.displayPath()}"
        val input = EditText(this).apply {
            setText(loc.path)
            setSingleLine(true)
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(fullDisplay)
            .setView(wrapDialogInput(input))
            .setNeutralButton(R.string.dual_pane_copy_path) { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("path", loc.path))
                Toasty.info(this, getString(R.string.dual_pane_path_copied), Toast.LENGTH_SHORT, true).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.dual_pane_go_to_path) { _, _ ->
                val typed = input.text.toString().trim()
                if (typed.isNotEmpty()) {
                    val isSftp = loc.source is PaneSource.Remote &&
                        loc.source.remoteItem.isRemoteType(ca.pkay.rcloneexplorer.Items.RemoteItem.SFTP)
                    val targetLoc = if (isSftp) {
                        loc.copy(path = typed, startAtRoot = typed.startsWith("/"))
                    } else {
                        loc.copy(path = typed)
                    }
                    activePane().navigateTo(targetLoc, forceReload = true)
                }
            }
            .show()
    }

    private fun showSortDialog() {
        val modes = PaneSortMode.entries.toTypedArray()
        val labels = arrayOf(
            getString(R.string.dual_pane_sort_name_asc),
            getString(R.string.dual_pane_sort_name_desc),
            getString(R.string.dual_pane_sort_date_desc),
            getString(R.string.dual_pane_sort_date_asc),
            getString(R.string.dual_pane_sort_size_desc),
            getString(R.string.dual_pane_sort_size_asc)
        )
        val checked = modes.indexOf(currentSortMode).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.sort)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                currentSortMode = modes[which]
                stateStore.setSortMode(currentSortMode)
                leftPane.configureDisplayOptions(currentSortMode, showHiddenFiles)
                rightPane.configureDisplayOptions(currentSortMode, showHiddenFiles)
                dialog.dismiss()
            }
            .show()
    }

    private fun openQuickBackupDialog(selectedFolder: PaneEntry.Item?) {
        val active = activePane()
        val opposite = oppositePane()
        val srcLoc = active.currentLocation ?: return
        val dstLoc = opposite.currentLocation ?: return

        val resolvedSourceFolder = selectedFolder?.takeIf { it.isDir }
            ?: active.getSelectedEntries().singleOrNull()?.takeIf { it.isDir }
        val resolvedTargetFolder = opposite.getSelectedEntries().singleOrNull()?.takeIf { it.isDir }

        DualPaneQuickBackupDialog.show(
            activity = this,
            sourceLocation = srcLoc,
            targetLocation = dstLoc,
            selectedSourceFolder = resolvedSourceFolder,
            selectedTargetFolder = resolvedTargetFolder,
            repository = repository
        )
    }

    private fun openFolderCompareDialog(explicitFolder: PaneEntry.Item?) {
        val leftLocBase = leftPane.currentLocation ?: return
        val rightLocBase = rightPane.currentLocation ?: return

        val leftSelected = if (activeSide == PaneSide.LEFT && explicitFolder != null && explicitFolder.isDir) {
            explicitFolder
        } else {
            leftPane.getSelectedEntries().singleOrNull()?.takeIf { it.isDir }
        }
        val rightSelected = if (activeSide == PaneSide.RIGHT && explicitFolder != null && explicitFolder.isDir) {
            explicitFolder
        } else {
            rightPane.getSelectedEntries().singleOrNull()?.takeIf { it.isDir }
        }

        val leftTarget = if (leftSelected != null) leftLocBase.copy(path = leftSelected.path) else leftLocBase
        val rightTarget = if (rightSelected != null) rightLocBase.copy(path = rightSelected.path) else rightLocBase

        DualPaneCompareDialog.show(
            activity = this,
            leftLocation = leftTarget,
            rightLocation = rightTarget,
            showHidden = showHiddenFiles,
            repository = repository,
            onRefreshNeeded = { refreshBothPanes() }
        )
    }

    // ---- PaneController.Callbacks ----

    override fun onPaneActivated(side: PaneSide) {
        if (activeSide != side) {
            setActivePane(side)
        }
    }

    override fun onPaneHeaderClicked(side: PaneSide) {
        openStorageDrawer(side)
    }

    override fun onPaneStateChanged(side: PaneSide) {
        if (side == activeSide) {
            updateChrome()
        }
    }

    override fun onFileClicked(side: PaneSide, location: PaneLocation, entry: PaneEntry.Item) {
        if (activeSide != side) {
            setActivePane(side)
        }
        openFileEntry(location, entry, forceChooser = false)
    }

    override fun onEntryLongClicked(side: PaneSide, location: PaneLocation, entry: PaneEntry.Item) {
        if (activeSide != side) {
            setActivePane(side)
        }
        val active = activePane()
        val oppLoc = oppositePane().currentLocation ?: return
        val targets = if (active.isInSelectMode()) {
            val selected = active.getSelectedEntries()
            if (selected.any { it.path == entry.path }) selected else listOf(entry)
        } else {
            listOf(entry)
        }
        DualPaneActionDialog.show(this, activeSide, location, oppLoc, targets, this)
    }

    // ---- DualPaneActionDialog.Callbacks ----

    override fun onCopyCrossPane(entries: List<PaneEntry.Item>) {
        launchCrossPaneTransfer(entries, isMove = false)
    }

    override fun onMoveCrossPane(entries: List<PaneEntry.Item>) {
        launchCrossPaneTransfer(entries, isMove = true)
    }

    private fun launchCrossPaneTransfer(entries: List<PaneEntry.Item>, isMove: Boolean) {
        val srcLoc = activePane().currentLocation ?: return
        val dstLoc = oppositePane().currentLocation ?: return
        val validationError = DualPanePathResolver.validateTransferTarget(entries, srcLoc, dstLoc, isMove)
        if (validationError != null) {
            showTransferValidationError(validationError)
            return
        }
        DualPaneTransferDialog.show(
            activity = this,
            entries = entries,
            sourceLocation = srcLoc,
            targetLocation = dstLoc,
            isMove = isMove,
            backgroundCallbacks = buildBackgroundTransferCallbacks()
        ) {
            activePane().clearSelection()
            refreshBothPanes()
        }
    }

    override fun onCopySinglePane(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        val suggested = DualPanePathResolver.suggestDuplicateName(entry.name, entry.isDir, activePane().getExistingNames())
        val input = EditText(this).apply {
            setText(suggested)
            setSingleLine(true)
            selectAll()
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.dual_pane_duplicate_title)
            .setView(wrapDialogInput(input))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty() || newName == entry.name) return@setPositiveButton
                DualPaneTransferDialog.show(
                    activity = this,
                    entries = listOf(entry),
                    sourceLocation = loc,
                    targetLocation = loc,
                    isMove = false,
                    singleTargetNameOverride = newName,
                    backgroundCallbacks = buildBackgroundTransferCallbacks()
                ) {
                    activePane().clearSelection()
                    activePane().refresh(forceReload = true)
                }
            }
            .show()
    }

    override fun onMoveSinglePane(entries: List<PaneEntry.Item>) {
        val loc = activePane().currentLocation ?: return
        val entryPaths = entries.mapTo(HashSet()) { it.path }
        val candidates = ArrayList<Pair<String, PaneLocation>>()

        DualPanePathResolver.parentLocation(loc)?.let { parentLoc ->
            candidates.add(".. (${getString(R.string.dual_pane_parent_folder)})" to parentLoc)
        }

        // Gather current pane subfolders on background thread or from cache via repository
        ioExecutor.execute {
            val list = repository.listEntries(loc, PaneSortMode.NAME_ASC, showHiddenFiles).getOrDefault(emptyList())
            for (item in list) {
                if (item.isDir && !entryPaths.contains(item.path)) {
                    candidates.add("${item.name}/" to loc.copy(path = item.path))
                }
            }
            mainHandler.post {
                if (candidates.isEmpty()) {
                    Toasty.info(this, getString(R.string.dual_pane_no_move_targets), Toast.LENGTH_SHORT, true).show()
                    return@post
                }
                val labels = candidates.map { it.first }.toTypedArray()
                MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                    .setTitle(R.string.dual_pane_single_move_title)
                    .setItems(labels) { _, which ->
                        val targetLoc = candidates[which].second
                        val err = DualPanePathResolver.validateTransferTarget(entries, loc, targetLoc, true)
                        if (err != null) {
                            showTransferValidationError(err)
                            return@setItems
                        }
                        DualPaneTransferDialog.show(
                            activity = this,
                            entries = entries,
                            sourceLocation = loc,
                            targetLocation = targetLoc,
                            isMove = true,
                            backgroundCallbacks = buildBackgroundTransferCallbacks()
                        ) {
                            activePane().clearSelection()
                            refreshBothPanes()
                        }
                    }
                    .show()
            }
        }
    }

    override fun onDelete(entries: List<PaneEntry.Item>) {
        val loc = activePane().currentLocation ?: return
        val msg = if (entries.size == 1) {
            getString(R.string.dual_pane_delete_confirm_single, entries.first().name)
        } else {
            getString(R.string.dual_pane_delete_confirm_multi, entries.size)
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.delete)
            .setMessage(msg)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                ioExecutor.execute {
                    val (okCount, failCount) = repository.deleteEntries(loc, entries)
                    mainHandler.post {
                        activePane().clearSelection()
                        if (failCount == 0) {
                            Toasty.success(
                                this,
                                getString(R.string.dual_pane_deleted_count, okCount),
                                Toast.LENGTH_SHORT,
                                true
                            ).show()
                        } else {
                            Toasty.error(
                                this,
                                getString(R.string.dual_pane_delete_partial, okCount, failCount),
                                Toast.LENGTH_LONG,
                                true
                            ).show()
                        }
                        refreshBothPanes()
                    }
                }
            }
            .show()
    }

    override fun onRename(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        val input = EditText(this).apply {
            setText(entry.name)
            setSingleLine(true)
            selectAll()
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.rename)
            .setView(wrapDialogInput(input))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.ok) { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isEmpty() || newName == entry.name) return@setPositiveButton
                ioExecutor.execute {
                    val ok = repository.renameEntry(loc, entry, newName)
                    mainHandler.post {
                        if (ok) {
                            activePane().clearSelection()
                            refreshBothPanes()
                        } else {
                            Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                        }
                    }
                }
            }
            .show()
    }

    override fun onCreateBackupTask(selectedFolder: PaneEntry.Item?) {
        openQuickBackupDialog(selectedFolder)
    }

    override fun onToggleMultiSelect(entry: PaneEntry.Item) {
        activePane().toggleSelection(entry, setAsAnchorIfSelecting = true)
    }

    override fun onProperties(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        when (val src = loc.source) {
            is PaneSource.Remote -> {
                val fileItem = entry.rawFileItem ?: FileItem(
                    src.remoteItem,
                    entry.path,
                    entry.name,
                    entry.size,
                    "",
                    entry.mimeType,
                    entry.isDir,
                    loc.startAtRoot
                )
                FilePropertiesDialog()
                    .setFile(fileItem)
                    .setRemote(src.remoteItem)
                    .withHashCalculations(true)
                    .show(supportFragmentManager, "dp_file_props")
            }
            is PaneSource.Local -> {
                val file = entry.rawLocalFile ?: File(entry.path)
                val perm = buildString {
                    append(if (file.canRead()) "r" else "-")
                    append(if (file.canWrite()) "w" else "-")
                    append(if (file.canExecute()) "x" else "-")
                }
                val sizeStr = if (entry.isDir) {
                    getString(R.string.dual_pane_folder_type)
                } else {
                    Formatter.formatFileSize(this, entry.size)
                }
                val modStr = if (entry.modTimeMillis > 0L) detailDateFormat.format(Date(entry.modTimeMillis)) else "-"
                val details = buildString {
                    appendLine("${getString(R.string.dual_pane_prop_path)}: ${entry.path}")
                    appendLine("${getString(R.string.dual_pane_prop_size)}: $sizeStr")
                    appendLine("${getString(R.string.dual_pane_prop_modified)}: $modStr")
                    appendLine("${getString(R.string.dual_pane_prop_mime)}: ${entry.mimeType}")
                    append("${getString(R.string.dual_pane_prop_permissions)}: $perm")
                }
                MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                    .setTitle(entry.name)
                    .setMessage(details)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            }
        }
    }

    override fun onShareOrLink(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        when (val src = loc.source) {
            is PaneSource.Local -> {
                if (entry.isDir) return
                val file = entry.rawLocalFile ?: File(entry.path)
                try {
                    val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = entry.mimeType.ifBlank { "*/*" }
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(shareIntent, getString(R.string.dual_pane_action_share)))
                } catch (_: Exception) {
                    Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                }
            }
            is PaneSource.Remote -> {
                Toasty.info(this, getString(R.string.dual_pane_generating_link), Toast.LENGTH_SHORT, true).show()
                ioExecutor.execute {
                    val url = repository.getPublicLink(src.remoteItem, entry.path)
                    mainHandler.post {
                        if (!url.isNullOrBlank()) {
                            LinkDialog().setLinkUrl(url).show(supportFragmentManager, "dp_link_dialog")
                        } else {
                            Toasty.error(this, getString(R.string.dual_pane_link_failed), Toast.LENGTH_SHORT, true).show()
                        }
                    }
                }
            }
        }
    }

    override fun onOpenWith(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        openFileEntry(loc, entry, forceChooser = true)
    }

    override fun onAddBookmark(entry: PaneEntry.Item?) {
        val loc = activePane().currentLocation ?: return
        val targetLoc = if (entry != null && entry.isDir) {
            loc.copy(path = entry.path)
        } else {
            loc
        }
        val saved = stateStore.addBookmark(targetLoc)
        Toasty.success(
            this,
            getString(R.string.dual_pane_bookmark_added, saved.title),
            Toast.LENGTH_SHORT,
            true
        ).show()
    }

    override fun onCompareFolders(selectedFolder: PaneEntry.Item?) {
        openFolderCompareDialog(selectedFolder)
    }

    override fun onCopyEntryPath(entry: PaneEntry.Item) {
        val loc = activePane().currentLocation ?: return
        val text = when (loc.source) {
            is PaneSource.Local -> entry.path
            is PaneSource.Remote -> DualPanePathResolver.toRcloneSpec(
                loc,
                entry,
                repository.getLocalRemotePrefix(loc.source.remoteItem)
            )
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("path", text))
        Toasty.info(this, getString(R.string.dual_pane_path_copied), Toast.LENGTH_SHORT, true).show()
    }

    private fun buildBackgroundTransferCallbacks(): DualPaneTransferDialog.BackgroundCallbacks {
        return object : DualPaneTransferDialog.BackgroundCallbacks {
            override fun onMovedToBackground(engine: DualPaneTransferEngine, verbLabel: String) {
                activeBackgroundEngine = engine
                activeBackgroundVerb = verbLabel
                bgTransferBar.visibility = View.VISIBLE
                bgTransferCancel.isEnabled = true
                bgTransferProgress.isIndeterminate = true
                bgTransferText.text = getString(R.string.dual_pane_bg_capsule_starting, verbLabel)
            }

            override fun onBackgroundProgress(progress: DualPaneTransferProgress) {
                if (isFinishing || isDestroyed) return
                bgTransferBar.visibility = View.VISIBLE
                bgTransferProgress.isIndeterminate = progress.percent == 0
                bgTransferProgress.progress = progress.percent
                val speedPart = if (progress.speedText.isNotBlank()) " · ${progress.speedText}" else ""
                bgTransferText.text = getString(
                    R.string.dual_pane_bg_capsule_progress,
                    activeBackgroundVerb,
                    progress.currentName,
                    progress.currentIndex,
                    progress.totalCount,
                    progress.percent
                ) + speedPart
            }

            override fun onBackgroundFinished(result: DualPaneTransferResult) {
                if (isFinishing || isDestroyed) return
                activeBackgroundEngine = null
                bgTransferBar.visibility = View.GONE
            }
        }
    }

    override fun onExtractZip(entry: PaneEntry.Item) {
        val srcLoc = activePane().currentLocation ?: return
        val oppLoc = oppositePane().currentLocation ?: return
        val folderName = ZipArchiveHelper.defaultExtractFolderName(entry.name)

        val options = arrayOf(
            getString(R.string.dual_pane_extract_here_option, folderName),
            getString(R.string.dual_pane_extract_other_pane_option, oppLoc.source.label, folderName)
        )
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(getString(R.string.dual_pane_extract_zip_title, entry.name))
            .setItems(options) { _, which ->
                val targetLoc = if (which == 0) srcLoc else oppLoc
                executeZipExtraction(srcLoc, entry, targetLoc, folderName)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun executeZipExtraction(
        sourceLocation: PaneLocation,
        zipEntry: PaneEntry.Item,
        targetLocation: PaneLocation,
        folderName: String
    ) {
        val cancelled = AtomicBoolean(false)
        val activeProc = AtomicReference<Process?>(null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(zipEntry.name)
            .setMessage(R.string.dual_pane_extracting_zip)
            .setCancelable(true)
            .setNegativeButton(R.string.cancel) { _, _ ->
                cancelled.set(true)
                activeProc.getAndSet(null)?.destroy()
            }
            .setOnCancelListener {
                cancelled.set(true)
                activeProc.getAndSet(null)?.destroy()
            }
            .create()
        dialog.show()

        AppExecutors.io().execute {
            var tempDownloadedZip: File? = null
            var tempExtractedDir: File? = null
            try {
                val localZip: File = when (val src = sourceLocation.source) {
                    is PaneSource.Local -> zipEntry.rawLocalFile ?: File(zipEntry.path)
                    is PaneSource.Remote -> {
                        val cacheRoot = PreviewCacheManager.getDualPanePreviewDir(this)
                        val tmpZip = File(cacheRoot, zipEntry.name.substringAfterLast('/').ifBlank { "archive.zip" })
                        if (tmpZip.exists()) {
                            tmpZip.setWritable(true)
                            tmpZip.delete()
                        }
                        val localPrefix = repository.getLocalRemotePrefix(src.remoteItem)
                        val srcSpec = DualPanePathResolver.toRcloneSpec(sourceLocation, zipEntry, localPrefix)
                        val proc = Rclone(this).crossTransfer(srcSpec, tmpZip.absolutePath, false, false, emptyList())
                        activeProc.set(proc)
                        if (cancelled.get()) {
                            activeProc.getAndSet(null)?.destroy()
                            throw IllegalStateException("Cancelled")
                        }
                        val ok = proc != null && proc.waitFor() == 0 && tmpZip.exists()
                        activeProc.compareAndSet(proc, null)
                        if (!ok || cancelled.get()) {
                            throw IllegalStateException(getString(R.string.dual_pane_operation_failed))
                        }
                        tempDownloadedZip = tmpZip
                        tmpZip
                    }
                }

                val destLocalDir: File = when (targetLocation.source) {
                    is PaneSource.Local -> File(File(targetLocation.path), folderName)
                    is PaneSource.Remote -> {
                        val staging = File(PreviewCacheManager.getArchivePreviewDir(this), "extract_${System.currentTimeMillis()}/$folderName")
                        tempExtractedDir = staging.parentFile
                        staging
                    }
                }

                val extractResult = ZipArchiveHelper.extractAll(
                    zipFile = localZip,
                    destDir = destLocalDir,
                    onProgress = { done, total, current ->
                        mainHandler.post {
                            if (dialog.isShowing) {
                                dialog.setMessage(getString(R.string.dual_pane_extracting_progress, done, total, current))
                            }
                        }
                    },
                    isCancelled = { cancelled.get() }
                )

                if (!extractResult.success) {
                    mainHandler.post {
                        if (dialog.isShowing) dialog.dismiss()
                        if (!isFinishing && !isDestroyed) {
                            if (extractResult.cancelled) {
                                Toasty.info(this, getString(R.string.dual_pane_transfer_cancelled), Toast.LENGTH_SHORT, true).show()
                            } else {
                                Toasty.error(this, getString(R.string.dual_pane_extract_failed), Toast.LENGTH_LONG, true).show()
                            }
                        }
                    }
                    return@execute
                }

                // If target pane is Remote, upload extracted folder to target remote path
                val targetSrc = targetLocation.source
                if (targetSrc is PaneSource.Remote) {
                    mainHandler.post {
                        if (dialog.isShowing) {
                            dialog.setMessage(getString(R.string.dual_pane_extract_uploading_remote))
                        }
                    }
                    val localPrefix = repository.getLocalRemotePrefix(targetSrc.remoteItem)
                    val targetFolderPath = DualPanePathResolver.childPath(targetLocation, folderName)
                    val remoteTargetSpec = DualPanePathResolver.toRcloneSpec(
                        targetLocation,
                        PaneEntry.Item(
                            name = folderName,
                            path = targetFolderPath,
                            isDir = true,
                            size = 0L,
                            modTimeMillis = 0L,
                            mimeType = "inode/directory"
                        ),
                        localPrefix
                    )
                    val uploadProc = Rclone(this).crossTransfer(
                        destLocalDir.absolutePath,
                        remoteTargetSpec,
                        false,
                        true,
                        emptyList()
                    )
                    activeProc.set(uploadProc)
                    if (cancelled.get()) {
                        activeProc.getAndSet(null)?.destroy()
                        throw IllegalStateException("Cancelled")
                    }
                    val uploadOk = uploadProc != null && uploadProc.waitFor() == 0
                    activeProc.compareAndSet(uploadProc, null)
                    if (!uploadOk || cancelled.get()) {
                        throw IllegalStateException(getString(R.string.dual_pane_extract_failed))
                    }
                }

                mainHandler.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (!isFinishing && !isDestroyed) {
                        Toasty.success(
                            this,
                            getString(R.string.dual_pane_extract_success, extractResult.extractedFiles, folderName),
                            Toast.LENGTH_SHORT,
                            true
                        ).show()
                        refreshBothPanes()
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (!isFinishing && !isDestroyed && !cancelled.get()) {
                        Toasty.error(this, getString(R.string.dual_pane_extract_failed), Toast.LENGTH_LONG, true).show()
                    }
                }
            } finally {
                tempDownloadedZip?.let { PreviewCacheManager.autoPruneAsync(this) }
                tempExtractedDir?.deleteRecursively()
            }
        }
    }

    override fun onCalculateFolderSize(entries: List<PaneEntry.Item>) {
        val loc = activePane().currentLocation ?: return
        val cancelled = AtomicBoolean(false)
        val title = if (entries.size == 1) {
            entries.first().name
        } else {
            getString(R.string.dual_pane_selected_count_summary, entries.size)
        }
        val loadingDialog = MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(title)
            .setMessage(R.string.dual_pane_calculating_folder_size)
            .setCancelable(true)
            .setNegativeButton(R.string.cancel) { _, _ -> cancelled.set(true) }
            .setOnCancelListener { cancelled.set(true) }
            .create()
        loadingDialog.show()

        AppExecutors.io().execute {
            val statsResult = repository.computeFolderStats(loc, entries) { cancelled.get() }
            mainHandler.post {
                if (loadingDialog.isShowing) loadingDialog.dismiss()
                if (cancelled.get() || isFinishing || isDestroyed) return@post
                val stats = statsResult.getOrNull()
                if (stats == null) {
                    Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                    return@post
                }
                val sizeStr = FilePreviewClassifier.formatFileSize(stats.totalBytes)
                val msg = if (loc.source is PaneSource.Local) {
                    getString(R.string.dual_pane_folder_size_result_local, sizeStr, stats.fileCount, stats.folderCount)
                } else {
                    getString(R.string.dual_pane_folder_size_result_remote, sizeStr, stats.fileCount)
                }
                MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                    .setTitle(title)
                    .setMessage(msg)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            }
        }
    }

    private fun openFileEntry(location: PaneLocation, entry: PaneEntry.Item, forceChooser: Boolean) {
        if (entry.isDir) return
        val previewType = FilePreviewClassifier.classify(entry.name, entry.mimeType)
        when (val src = location.source) {
            is PaneSource.Local -> {
                val file = entry.rawLocalFile ?: File(entry.path)
                if (forceChooser) {
                    FilePreviewLauncher.openWithExternalApp(this, file, entry.mimeType, forceChooser = true)
                } else if (previewType == FilePreviewType.IMAGE) {
                    val imageEntries = activePane().getVisibleItems().filter {
                        !it.isDir && FilePreviewClassifier.classify(it.name, it.mimeType) == FilePreviewType.IMAGE
                    }
                    val paths = ArrayList<String>(imageEntries.size)
                    val names = ArrayList<String>(imageEntries.size)
                    var startIndex = 0
                    for (img in imageEntries) {
                        val imgFile = img.rawLocalFile ?: File(img.path)
                        if (imgFile.absolutePath == file.absolutePath) {
                            startIndex = paths.size
                        }
                        paths.add(imgFile.absolutePath)
                        names.add(img.name)
                    }
                    if (paths.size > 1) {
                        FilePreviewLauncher.openLocalGallery(this, paths, names, startIndex)
                    } else {
                        FilePreviewLauncher.openLocal(this, file, entry.name, entry.mimeType)
                    }
                } else if (previewType != FilePreviewType.UNSUPPORTED) {
                    if (previewType == FilePreviewType.TEXT || previewType == FilePreviewType.MARKDOWN) {
                        pendingRefreshAfterEdit = true
                    }
                    FilePreviewLauncher.openLocal(this, file, entry.name, entry.mimeType)
                } else {
                    FilePreviewLauncher.showUnsupportedFormatDialog(
                        activity = this,
                        fileName = entry.name,
                        mimeType = entry.mimeType,
                        sizeBytes = entry.size,
                        isRemote = false,
                        onOpenExternal = {
                            FilePreviewLauncher.openWithExternalApp(this, file, entry.mimeType, forceChooser = true)
                        },
                        onTryTextPreview = {
                            pendingRefreshAfterEdit = true
                            FilePreviewLauncher.openLocal(this, file, entry.name, entry.mimeType, FilePreviewType.TEXT)
                        }
                    )
                }
            }
            is PaneSource.Remote -> {
                val localPrefix = repository.getLocalRemotePrefix(src.remoteItem)
                val remoteSpec = DualPanePathResolver.toRcloneSpec(location, entry, localPrefix)
                if (forceChooser) {
                    downloadRemoteForPreview(location, src.remoteItem, entry) { localFile ->
                        FilePreviewLauncher.openWithExternalApp(this, localFile, entry.mimeType, forceChooser = true)
                    }
                    return
                }
                if (previewType == FilePreviewType.VIDEO || previewType == FilePreviewType.AUDIO) {
                    DualPaneMediaPreviewHelper.startRemoteStream(
                        activity = this,
                        remote = src.remoteItem,
                        entry = entry,
                        ioExecutor = ioExecutor,
                        mainHandler = mainHandler,
                        useBuiltInPreview = true
                    )
                    return
                }
                if (previewType != FilePreviewType.UNSUPPORTED) {
                    downloadRemoteForPreview(location, src.remoteItem, entry) { localFile ->
                        if (previewType == FilePreviewType.TEXT || previewType == FilePreviewType.MARKDOWN) {
                            pendingRefreshAfterEdit = true
                        }
                        FilePreviewLauncher.openLocal(this, localFile, entry.name, entry.mimeType, null, remoteSpec)
                    }
                } else {
                    FilePreviewLauncher.showUnsupportedFormatDialog(
                        activity = this,
                        fileName = entry.name,
                        mimeType = entry.mimeType,
                        sizeBytes = entry.size,
                        isRemote = true,
                        onOpenExternal = {
                            downloadRemoteForPreview(location, src.remoteItem, entry) { localFile ->
                                FilePreviewLauncher.openWithExternalApp(this, localFile, entry.mimeType, forceChooser = true)
                            }
                        },
                        onTryTextPreview = {
                            downloadRemoteForPreview(location, src.remoteItem, entry) { localFile ->
                                pendingRefreshAfterEdit = true
                                FilePreviewLauncher.openLocal(this, localFile, entry.name, entry.mimeType, FilePreviewType.TEXT, remoteSpec)
                            }
                        }
                    )
                }
            }
        }
    }

    private fun downloadRemoteForPreview(
        location: PaneLocation,
        remote: RemoteItem,
        entry: PaneEntry.Item,
        onReady: (File) -> Unit
    ) {
        val cancelled = AtomicBoolean(false)
        val activeProc = AtomicReference<Process?>(null)
        val progressDialog = MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(entry.name)
            .setMessage(getString(R.string.dual_pane_downloading_preview, entry.name))
            .setCancelable(true)
            .setNegativeButton(R.string.cancel) { _, _ ->
                cancelled.set(true)
                activeProc.getAndSet(null)?.destroy()
            }
            .setOnCancelListener {
                cancelled.set(true)
                activeProc.getAndSet(null)?.destroy()
            }
            .create()
        progressDialog.show()

        AppExecutors.io().execute {
            val cacheRoot = PreviewCacheManager.getDualPanePreviewDir(this)
            val safeName = entry.name.substringAfterLast('/').ifBlank { "preview_file" }
            val localFile = File(cacheRoot, safeName)
            if (localFile.exists()) {
                localFile.setWritable(true)
                localFile.delete()
            }
            val localPrefix = repository.getLocalRemotePrefix(remote)
            val srcSpec = DualPanePathResolver.toRcloneSpec(location, entry, localPrefix)
            val proc = Rclone(this).crossTransfer(
                srcSpec,
                localFile.absolutePath,
                false,
                false,
                emptyList()
            )
            activeProc.set(proc)
            if (cancelled.get()) {
                activeProc.getAndSet(null)?.destroy()
            }
            val ok = if (proc != null && !cancelled.get()) {
                try {
                    proc.waitFor() == 0 && localFile.exists()
                } catch (_: InterruptedException) {
                    proc.destroy()
                    false
                } finally {
                    activeProc.compareAndSet(proc, null)
                }
            } else {
                false
            }
            if (ok) {
                PreviewCacheManager.autoPruneAsync(this)
            }
            mainHandler.post {
                if (progressDialog.isShowing) {
                    progressDialog.dismiss()
                }
                if (cancelled.get() || isFinishing || isDestroyed) return@post
                if (ok) {
                    onReady(localFile)
                } else {
                    Toasty.error(this, getString(R.string.dual_pane_operation_failed), Toast.LENGTH_SHORT, true).show()
                }
            }
        }
    }

    private fun showTransferValidationError(error: TransferValidationError) {
        val msgRes = when (error) {
            TransferValidationError.EMPTY_SELECTION -> R.string.dual_pane_operation_failed
            TransferValidationError.SAME_DIRECTORY_MOVE -> R.string.dual_pane_error_same_dir
            TransferValidationError.SOURCE_CONTAINS_TARGET -> R.string.dual_pane_error_into_self
            TransferValidationError.TARGET_IS_SMB_SERVER_ROOT -> R.string.smb_open_share_first
        }
        Toasty.warning(this, getString(msgRes), Toast.LENGTH_LONG, true).show()
    }

    private fun wrapDialogInput(editText: EditText): View {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        container.addView(editText)
        return container
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
