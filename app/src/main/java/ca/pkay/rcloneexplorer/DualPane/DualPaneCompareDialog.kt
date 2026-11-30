package ca.pkay.rcloneexplorer.DualPane

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Displays a recursive comparison between Left and Right pane folders and allows
 * syncing differences either direction (preserving nested paths) or creating a backup task.
 */
object DualPaneCompareDialog {

    private enum class FilterMode {
        DIFFS_ONLY,
        LEFT_ONLY,
        RIGHT_ONLY,
        ALL
    }

    fun show(
        activity: Activity,
        leftLocation: PaneLocation,
        rightLocation: PaneLocation,
        showHidden: Boolean,
        repository: PaneStorageRepository,
        onRefreshNeeded: () -> Unit
    ) {
        if (leftLocation.source.sameEndpointAs(rightLocation.source) &&
            leftLocation.displayPath() == rightLocation.displayPath()
        ) {
            Toasty.info(activity, activity.getString(R.string.dual_pane_error_same_dir), Toast.LENGTH_SHORT, true).show()
            return
        }

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_dual_pane_compare, null)
        val endpointsTv = view.findViewById<TextView>(R.id.dp_cmp_endpoints)
        val summaryTv = view.findViewById<TextView>(R.id.dp_cmp_summary)
        val filterGroup = view.findViewById<RadioGroup>(R.id.dp_cmp_filter_group)
        val progressBar = view.findViewById<ProgressBar>(R.id.dp_cmp_progress)
        val recycler = view.findViewById<RecyclerView>(R.id.dp_cmp_recycler)
        val emptyTv = view.findViewById<TextView>(R.id.dp_cmp_empty)
        val btnBackup = view.findViewById<Button>(R.id.dp_cmp_btn_backup)
        val btnSyncLeft = view.findViewById<Button>(R.id.dp_cmp_btn_sync_left)
        val btnSyncRight = view.findViewById<Button>(R.id.dp_cmp_btn_sync_right)

        endpointsTv.text = "${activity.getString(R.string.dual_pane_left_pane)}: ${leftLocation.source.label}:${leftLocation.displayPath()}  |  " +
            "${activity.getString(R.string.dual_pane_right_pane)}: ${rightLocation.source.label}:${rightLocation.displayPath()}"
        summaryTv.text = activity.getString(R.string.dual_pane_cmp_scanning)

        val checkedPaths = HashSet<String>()
        var fullSummary: FolderCompareSummary? = null
        var filterMode = FilterMode.DIFFS_ONLY
        val dismissed = AtomicBoolean(false)
        val executor = Executors.newSingleThreadExecutor()

        val adapter = CompareAdapter(checkedPaths)
        recycler.layoutManager = LinearLayoutManager(activity)
        recycler.adapter = adapter

        fun renderFiltered() {
            val sum = fullSummary ?: return
            val filtered = when (filterMode) {
                FilterMode.DIFFS_ONLY -> sum.items.filter { it.status != CompareStatus.SAME }
                FilterMode.LEFT_ONLY -> sum.items.filter { it.status == CompareStatus.LEFT_ONLY }
                FilterMode.RIGHT_ONLY -> sum.items.filter { it.status == CompareStatus.RIGHT_ONLY }
                FilterMode.ALL -> sum.items
            }
            adapter.submit(filtered)
            if (filtered.isEmpty()) {
                recycler.visibility = View.GONE
                emptyTv.visibility = View.VISIBLE
            } else {
                recycler.visibility = View.VISIBLE
                emptyTv.visibility = View.GONE
            }
        }

        val dialog: AlertDialog = MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
            .setView(view)
            .setOnDismissListener {
                dismissed.set(true)
                executor.shutdownNow()
            }
            .create()

        filterGroup.setOnCheckedChangeListener { _, checkedId ->
            filterMode = when (checkedId) {
                R.id.dp_cmp_filter_left -> FilterMode.LEFT_ONLY
                R.id.dp_cmp_filter_right -> FilterMode.RIGHT_ONLY
                R.id.dp_cmp_filter_all -> FilterMode.ALL
                else -> FilterMode.DIFFS_ONLY
            }
            renderFiltered()
        }

        btnBackup.setOnClickListener {
            dialog.dismiss()
            DualPaneQuickBackupDialog.show(
                activity = activity,
                sourceLocation = leftLocation,
                targetLocation = rightLocation,
                selectedSourceFolder = null,
                selectedTargetFolder = null,
                repository = repository
            )
        }

        fun syncToRight() {
            val sum = fullSummary ?: return
            val candidates = if (checkedPaths.isNotEmpty()) {
                sum.items.filter { it.relativePath in checkedPaths && it.leftItem != null && it.status != CompareStatus.SAME }
            } else {
                sum.items.filter {
                    it.leftItem != null && (it.status == CompareStatus.LEFT_ONLY ||
                        it.status == CompareStatus.LEFT_NEWER ||
                        it.status == CompareStatus.SIZE_DIFF)
                }
            }
            if (candidates.isEmpty()) {
                Toasty.info(activity, activity.getString(R.string.dual_pane_cmp_nothing_to_sync), Toast.LENGTH_SHORT, true).show()
                return
            }
            val items = candidates.mapNotNull { it.leftItem }
            val perEntryTargets = candidates.map {
                DualPaneFolderCompareEngine.resolveTargetLocationForRelativePath(rightLocation, it.relativePath)
            }
            dialog.dismiss()
            DualPaneTransferDialog.show(
                activity = activity,
                entries = items,
                sourceLocation = leftLocation,
                targetLocation = rightLocation,
                isMove = false,
                targetLocationsPerEntry = perEntryTargets
            ) {
                onRefreshNeeded()
            }
        }

        fun syncToLeft() {
            val sum = fullSummary ?: return
            val candidates = if (checkedPaths.isNotEmpty()) {
                sum.items.filter { it.relativePath in checkedPaths && it.rightItem != null && it.status != CompareStatus.SAME }
            } else {
                sum.items.filter {
                    it.rightItem != null && (it.status == CompareStatus.RIGHT_ONLY ||
                        it.status == CompareStatus.RIGHT_NEWER ||
                        it.status == CompareStatus.SIZE_DIFF)
                }
            }
            if (candidates.isEmpty()) {
                Toasty.info(activity, activity.getString(R.string.dual_pane_cmp_nothing_to_sync), Toast.LENGTH_SHORT, true).show()
                return
            }
            val items = candidates.mapNotNull { it.rightItem }
            val perEntryTargets = candidates.map {
                DualPaneFolderCompareEngine.resolveTargetLocationForRelativePath(leftLocation, it.relativePath)
            }
            dialog.dismiss()
            DualPaneTransferDialog.show(
                activity = activity,
                entries = items,
                sourceLocation = rightLocation,
                targetLocation = leftLocation,
                isMove = false,
                targetLocationsPerEntry = perEntryTargets
            ) {
                onRefreshNeeded()
            }
        }

        btnSyncRight.setOnClickListener { syncToRight() }
        btnSyncLeft.setOnClickListener { syncToLeft() }

        dialog.show()

        executor.execute {
            val leftRes = repository.listEntriesRecursive(leftLocation, showHidden, maxDepth = 4)
            val rightRes = if (!dismissed.get()) {
                repository.listEntriesRecursive(rightLocation, showHidden, maxDepth = 4)
            } else {
                Result.success(emptyList())
            }

            activity.runOnUiThread {
                if (dismissed.get() || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                progressBar.visibility = View.GONE
                val leftErr = leftRes.exceptionOrNull()
                val rightErr = rightRes.exceptionOrNull()
                if (leftErr != null || rightErr != null) {
                    summaryTv.text = (leftErr ?: rightErr)?.message ?: activity.getString(R.string.error_getting_dir_content)
                    recycler.visibility = View.GONE
                    emptyTv.text = activity.getString(R.string.dual_pane_operation_failed)
                    emptyTv.visibility = View.VISIBLE
                    return@runOnUiThread
                }

                val summary = DualPaneFolderCompareEngine.compareLists(
                    leftItems = leftRes.getOrDefault(emptyList()),
                    rightItems = rightRes.getOrDefault(emptyList()),
                    leftLocation = leftLocation,
                    rightLocation = rightLocation
                )
                fullSummary = summary
                summaryTv.text = activity.getString(
                    R.string.dual_pane_cmp_summary,
                    summary.leftOnly,
                    summary.rightOnly,
                    summary.different,
                    summary.same
                )
                btnSyncRight.isEnabled = summary.items.any {
                    it.status == CompareStatus.LEFT_ONLY || it.status == CompareStatus.LEFT_NEWER || it.status == CompareStatus.SIZE_DIFF
                }
                btnSyncLeft.isEnabled = summary.items.any {
                    it.status == CompareStatus.RIGHT_ONLY || it.status == CompareStatus.RIGHT_NEWER || it.status == CompareStatus.SIZE_DIFF
                }
                renderFiltered()
            }
        }
    }

    private class CompareAdapter(
        private val checkedPaths: MutableSet<String>
    ) : RecyclerView.Adapter<CompareAdapter.Holder>() {

        private var items: List<ComparedEntry> = emptyList()

        fun submit(newItems: List<ComparedEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_dual_pane_compare, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = items[position]
            val ctx = holder.itemView.context
            holder.pathTv.text = entry.relativePath

            val badgeRes = when (entry.status) {
                CompareStatus.LEFT_ONLY -> R.string.dual_pane_cmp_status_left_only
                CompareStatus.RIGHT_ONLY -> R.string.dual_pane_cmp_status_right_only
                CompareStatus.LEFT_NEWER -> R.string.dual_pane_cmp_status_left_newer
                CompareStatus.RIGHT_NEWER -> R.string.dual_pane_cmp_status_right_newer
                CompareStatus.SIZE_DIFF -> R.string.dual_pane_cmp_status_size_diff
                CompareStatus.SAME -> R.string.dual_pane_cmp_status_same
            }
            holder.badgeTv.setText(badgeRes)
            val badgeColor = when (entry.status) {
                CompareStatus.SAME -> MaterialColors.getColor(holder.badgeTv, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
                CompareStatus.LEFT_ONLY, CompareStatus.LEFT_NEWER -> MaterialColors.getColor(holder.badgeTv, com.google.android.material.R.attr.colorPrimary, 0)
                else -> MaterialColors.getColor(holder.badgeTv, com.google.android.material.R.attr.colorTertiary, 0)
            }
            holder.badgeTv.setTextColor(badgeColor)

            val leftMeta = entry.leftItem?.let { DualPanePathResolver.formatHumanSize(it.size) } ?: "-"
            val rightMeta = entry.rightItem?.let { DualPanePathResolver.formatHumanSize(it.size) } ?: "-"
            holder.metaTv.text = ctx.getString(R.string.dual_pane_cmp_meta_format, leftMeta, rightMeta)

            holder.checkBox.setOnCheckedChangeListener(null)
            val selectable = entry.status != CompareStatus.SAME
            holder.checkBox.isEnabled = selectable
            holder.checkBox.isChecked = selectable && entry.relativePath in checkedPaths
            holder.checkBox.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    checkedPaths.add(entry.relativePath)
                } else {
                    checkedPaths.remove(entry.relativePath)
                }
            }
            holder.itemView.setOnClickListener {
                if (selectable) {
                    holder.checkBox.isChecked = !holder.checkBox.isChecked
                }
            }
        }

        class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val checkBox: CheckBox = itemView.findViewById(R.id.dp_cmp_item_check)
            val pathTv: TextView = itemView.findViewById(R.id.dp_cmp_item_path)
            val metaTv: TextView = itemView.findViewById(R.id.dp_cmp_item_meta)
            val badgeTv: TextView = itemView.findViewById(R.id.dp_cmp_item_badge)
        }
    }
}
