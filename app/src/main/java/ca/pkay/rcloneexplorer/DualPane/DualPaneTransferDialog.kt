package ca.pkay.rcloneexplorer.DualPane

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import ca.pkay.rcloneexplorer.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty

/**
 * Confirmation + Live Progress dialog for Dual-Pane cross-window or single-window Copy/Move transfers.
 */
object DualPaneTransferDialog {

    interface BackgroundCallbacks {
        fun onMovedToBackground(engine: DualPaneTransferEngine, verbLabel: String)
        fun onBackgroundProgress(progress: DualPaneTransferProgress)
        fun onBackgroundFinished(result: DualPaneTransferResult)
    }

    fun show(
        activity: Activity,
        entries: List<PaneEntry.Item>,
        sourceLocation: PaneLocation,
        targetLocation: PaneLocation,
        isMove: Boolean,
        singleTargetNameOverride: String? = null,
        targetLocationsPerEntry: List<PaneLocation>? = null,
        backgroundCallbacks: BackgroundCallbacks? = null,
        onCompleted: (DualPaneTransferResult) -> Unit
    ) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_dual_pane_transfer, null)
        val titleTv = view.findViewById<TextView>(R.id.dp_transfer_title)
        val routeTv = view.findViewById<TextView>(R.id.dp_transfer_route)
        val confirmSection = view.findViewById<View>(R.id.dp_transfer_confirm_section)
        val progressSection = view.findViewById<View>(R.id.dp_transfer_progress_section)
        val conflictGroup = view.findViewById<RadioGroup>(R.id.dp_conflict_group)
        val currentFileTv = view.findViewById<TextView>(R.id.dp_transfer_current_file)
        val progressBar = view.findViewById<ProgressBar>(R.id.dp_transfer_progress_bar)
        val detailTv = view.findViewById<TextView>(R.id.dp_transfer_detail)
        val speedTv = view.findViewById<TextView>(R.id.dp_transfer_speed)
        val btnSecondary = view.findViewById<Button>(R.id.dp_transfer_btn_secondary)
        val btnPrimary = view.findViewById<Button>(R.id.dp_transfer_btn_primary)

        val verbLabel = if (isMove) {
            activity.getString(R.string.move)
        } else {
            when (DualPaneTransferPlanner.resolveCopyVerb(sourceLocation.source, targetLocation.source)) {
                CopyVerb.DOWNLOAD -> activity.getString(R.string.download)
                CopyVerb.UPLOAD -> activity.getString(R.string.dual_pane_upload)
                CopyVerb.COPY -> activity.getString(R.string.copy)
            }
        }
        titleTv.text = activity.getString(R.string.dual_pane_transfer_confirm_title, verbLabel, entries.size)
        val targetDisplay = if (!singleTargetNameOverride.isNullOrBlank()) {
            "${targetLocation.source.label}:${targetLocation.displayPath().trimEnd('/')}/$singleTargetNameOverride"
        } else {
            "${targetLocation.source.label}:${targetLocation.displayPath()}"
        }
        routeTv.text = "${sourceLocation.source.label}:${sourceLocation.displayPath()}  →  $targetDisplay"

        val dialog: AlertDialog = MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
            .setView(view)
            .setCancelable(true)
            .create()

        var started = false
        var movedToBackground = false
        val engine = DualPaneTransferEngine(activity)

        btnSecondary.setOnClickListener {
            if (!started) {
                dialog.dismiss()
            } else {
                engine.cancel()
                btnSecondary.isEnabled = false
                detailTv.text = activity.getString(R.string.dual_pane_transfer_cancelling)
            }
        }

        btnPrimary.setOnClickListener {
            if (!started) {
                started = true
                val policy = when (conflictGroup.checkedRadioButtonId) {
                    R.id.dp_conflict_skip -> TransferConflictPolicy.SKIP_EXISTING
                    R.id.dp_conflict_update -> TransferConflictPolicy.UPDATE_NEWER
                    else -> TransferConflictPolicy.OVERWRITE
                }
                confirmSection.visibility = View.GONE
                progressSection.visibility = View.VISIBLE
                dialog.setCancelable(false)
                titleTv.text = activity.getString(R.string.dual_pane_transferring_title)
                btnPrimary.text = activity.getString(R.string.dual_pane_run_in_background)
                btnSecondary.text = activity.getString(R.string.cancel)

                val request = DualPaneTransferRequest(
                    entries = entries,
                    sourceLocation = sourceLocation,
                    targetLocation = targetLocation,
                    isMove = isMove,
                    conflictPolicy = policy,
                    singleTargetNameOverride = singleTargetNameOverride,
                    targetLocationsPerEntry = targetLocationsPerEntry
                )

                engine.execute(request, object : DualPaneTransferListener {
                    override fun onProgress(progress: DualPaneTransferProgress) {
                        activity.runOnUiThread {
                            if (movedToBackground) {
                                backgroundCallbacks?.onBackgroundProgress(progress)
                            }
                            if (!dialog.isShowing) return@runOnUiThread
                            currentFileTv.text = progress.currentName
                            progressBar.isIndeterminate = progress.percent == 0
                            progressBar.progress = progress.percent
                            detailTv.text = "${progress.currentIndex}/${progress.totalCount} · ${progress.detailText}"
                            speedTv.text = progress.speedText
                        }
                    }

                    override fun onFinished(result: DualPaneTransferResult) {
                        activity.runOnUiThread {
                            if (movedToBackground) {
                                backgroundCallbacks?.onBackgroundFinished(result)
                            }
                            if (dialog.isShowing) {
                                dialog.dismiss()
                            }
                            if (!activity.isFinishing) {
                                when {
                                    result.cancelled -> Toasty.info(
                                        activity,
                                        activity.getString(R.string.dual_pane_transfer_cancelled),
                                        Toast.LENGTH_SHORT,
                                        true
                                    ).show()
                                    result.failed == 0 -> Toasty.success(
                                        activity,
                                        activity.getString(
                                            R.string.dual_pane_transfer_summary,
                                            verbLabel,
                                            result.succeeded,
                                            result.failed
                                        ),
                                        Toast.LENGTH_SHORT,
                                        true
                                    ).show()
                                    else -> Toasty.error(
                                        activity,
                                        activity.getString(
                                            R.string.dual_pane_transfer_failed_detail,
                                            result.succeeded,
                                            result.failed,
                                            result.errorSummary
                                        ),
                                        Toast.LENGTH_LONG,
                                        true
                                    ).show()
                                }
                            }
                            onCompleted(result)
                        }
                    }
                })
            } else {
                // Switch to background notification + in-app mini progress capsule
                movedToBackground = true
                engine.enableBackgroundNotification()
                backgroundCallbacks?.onMovedToBackground(engine, verbLabel)
                Toasty.info(
                    activity,
                    activity.getString(R.string.dual_pane_moved_to_background),
                    Toast.LENGTH_SHORT,
                    true
                ).show()
                dialog.dismiss()
            }
        }

        dialog.show()
    }
}
