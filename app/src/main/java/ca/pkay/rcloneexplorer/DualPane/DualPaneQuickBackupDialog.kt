package ca.pkay.rcloneexplorer.DualPane

import android.app.Activity
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import ca.pkay.rcloneexplorer.Activities.TaskActivity
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.workmanager.SyncManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty

/**
 * Quick Backup Task creation dialog launched directly from Dual-Pane folders.
 * Allows picking folders on both panes across different storage sources (Local <-> Remote or Remote A <-> Remote B),
 * choosing a strategy, and saving / running immediately or opening TaskActivity pre-filled.
 */
object DualPaneQuickBackupDialog {

    fun show(
        activity: Activity,
        sourceLocation: PaneLocation,
        targetLocation: PaneLocation,
        selectedSourceFolder: PaneEntry.Item? = null,
        selectedTargetFolder: PaneEntry.Item? = null,
        repository: PaneStorageRepository
    ) {
        val plan = DualPaneTransferPlanner.planQuickBackupTask(
            sourceLocation = sourceLocation,
            targetLocation = targetLocation,
            selectedSourceFolder = selectedSourceFolder,
            selectedTargetFolder = selectedTargetFolder,
            localRemotePrefixProvider = { remote -> repository.getLocalRemotePrefix(remote) }
        )

        val error = plan.error
        if (error != null) {
            val msgRes = when (error) {
                QuickBackupValidationError.NO_REMOTE_ENDPOINT -> R.string.dual_pane_quick_backup_need_remote
                QuickBackupValidationError.SAME_ENDPOINT_AND_PATH -> R.string.dual_pane_quick_backup_same_folder
                QuickBackupValidationError.SMB_SERVER_ROOT_NOT_ALLOWED -> R.string.smb_open_share_first
            }
            Toasty.info(activity, activity.getString(msgRes), Toast.LENGTH_LONG, true).show()
            return
        }

        val draft = plan.draft ?: return
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_dual_pane_quick_backup, null)

        val sourceLabelTv = view.findViewById<TextView>(R.id.qb_source_label)
        val targetLabelTv = view.findViewById<TextView>(R.id.qb_target_label)
        val arrowTv = view.findViewById<TextView>(R.id.qb_arrow_label)
        val swapBtn = view.findViewById<ImageButton>(R.id.qb_swap_direction)
        val titleEdit = view.findViewById<EditText>(R.id.qb_task_title)
        val strategySpinner = view.findViewById<Spinner>(R.id.qb_strategy_spinner)
        val strategyDescTv = view.findViewById<TextView>(R.id.qb_strategy_desc)
        val wifiOnlyCb = view.findViewById<CheckBox>(R.id.qb_wifi_only)
        val btnAdvanced = view.findViewById<Button>(R.id.qb_btn_advanced)
        val btnSave = view.findViewById<Button>(R.id.qb_btn_save)
        val btnSaveAndRun = view.findViewById<Button>(R.id.qb_btn_save_and_run)

        var reversed = false
        val strategies = arrayOf(
            BackupStrategyOption.COPY,
            BackupStrategyOption.SYNC,
            BackupStrategyOption.BISYNC,
            BackupStrategyOption.MOVE
        )
        val strategyLabels = arrayOf(
            activity.getString(R.string.dual_pane_strategy_copy),
            activity.getString(R.string.dual_pane_strategy_sync),
            activity.getString(R.string.dual_pane_strategy_bisync),
            activity.getString(R.string.dual_pane_strategy_move)
        )
        val strategyDescs = arrayOf(
            activity.getString(R.string.dual_pane_strategy_copy_desc),
            activity.getString(R.string.dual_pane_strategy_sync_desc),
            activity.getString(R.string.dual_pane_strategy_bisync_desc),
            activity.getString(R.string.dual_pane_strategy_move_desc)
        )

        strategySpinner.adapter = ArrayAdapter(
            activity,
            android.R.layout.simple_spinner_dropdown_item,
            strategyLabels
        )

        fun updateDirectionPreview() {
            val currentStrategy = strategies[strategySpinner.selectedItemPosition.coerceIn(0, strategies.lastIndex)]
            val isBisync = currentStrategy == BackupStrategyOption.BISYNC
            val topEndpoint = if (!reversed) draft.sourceLabel else draft.targetLabel
            val bottomEndpoint = if (!reversed) draft.targetLabel else draft.sourceLabel
            if (isBisync) {
                sourceLabelTv.text = "${activity.getString(R.string.dual_pane_endpoint_a)}: $topEndpoint"
                targetLabelTv.text = "${activity.getString(R.string.dual_pane_endpoint_b)}: $bottomEndpoint"
                arrowTv.text = "⇅"
            } else {
                sourceLabelTv.text = "${activity.getString(R.string.task_item_label_from)} $topEndpoint"
                targetLabelTv.text = "${activity.getString(R.string.task_item_label_to)} $bottomEndpoint"
                arrowTv.text = "↓"
            }
            strategyDescTv.text = strategyDescs[strategySpinner.selectedItemPosition.coerceIn(0, strategyDescs.lastIndex)]
        }

        titleEdit.setText(draft.title)
        updateDirectionPreview()

        strategySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                updateDirectionPreview()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        swapBtn.setOnClickListener {
            reversed = !reversed
            updateDirectionPreview()
        }

        val dialog: AlertDialog = MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
            .setView(view)
            .create()

        fun currentStrategy(): BackupStrategyOption {
            return strategies[strategySpinner.selectedItemPosition.coerceIn(0, strategies.lastIndex)]
        }

        btnSave.setOnClickListener {
            val task = draft.buildTask(
                titleOverride = titleEdit.text.toString(),
                strategy = currentStrategy(),
                wifiOnly = wifiOnlyCb.isChecked,
                reverseDirection = reversed
            )
            DatabaseHandler(activity).createTask(task)
            Toasty.success(
                activity,
                activity.getString(R.string.dual_pane_quick_backup_saved, task.title),
                Toast.LENGTH_SHORT,
                true
            ).show()
            dialog.dismiss()
        }

        btnSaveAndRun.setOnClickListener {
            val task = draft.buildTask(
                titleOverride = titleEdit.text.toString(),
                strategy = currentStrategy(),
                wifiOnly = wifiOnlyCb.isChecked,
                reverseDirection = reversed
            )
            val savedTask = DatabaseHandler(activity).createTask(task)
            SyncManager(activity).queue(savedTask)
            Toasty.success(
                activity,
                activity.getString(R.string.dual_pane_quick_backup_saved_and_started, savedTask.title),
                Toast.LENGTH_SHORT,
                true
            ).show()
            dialog.dismiss()
        }

        btnAdvanced.setOnClickListener {
            val task = draft.buildTask(
                titleOverride = titleEdit.text.toString(),
                strategy = currentStrategy(),
                wifiOnly = wifiOnlyCb.isChecked,
                reverseDirection = reversed
            )
            val intent = Intent(activity, TaskActivity::class.java).apply {
                putExtra(TaskActivity.EXTRA_PREFILL_TITLE, task.title)
                putExtra(TaskActivity.EXTRA_PREFILL_LOCAL_PATH, task.localPath)
                putExtra(TaskActivity.EXTRA_PREFILL_REMOTE_NAME, task.remoteId)
                putExtra(TaskActivity.EXTRA_PREFILL_REMOTE_PATH, task.remotePath)
                putExtra(TaskActivity.EXTRA_PREFILL_DIRECTION, task.direction)
                putExtra(TaskActivity.EXTRA_PREFILL_WIFI_ONLY, task.wifionly)
            }
            dialog.dismiss()
            activity.startActivity(intent)
        }

        dialog.show()
    }
}
