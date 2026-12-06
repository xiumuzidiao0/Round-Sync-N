package ca.pkay.rcloneexplorer.DualPane

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import ca.pkay.rcloneexplorer.Preview.ZipArchiveHelper
import ca.pkay.rcloneexplorer.R
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * MT-Manager-style 2-column directional context menu dialog.
 * Items marked with `·` perform cross-pane actions on tap and single-pane actions on long press.
 */
object DualPaneActionDialog {

    interface Callbacks {
        fun onCopyCrossPane(entries: List<PaneEntry.Item>)
        fun onCopySinglePane(entry: PaneEntry.Item)
        fun onMoveCrossPane(entries: List<PaneEntry.Item>)
        fun onMoveSinglePane(entries: List<PaneEntry.Item>)
        fun onDelete(entries: List<PaneEntry.Item>)
        fun onRename(entry: PaneEntry.Item)
        fun onCreateBackupTask(selectedFolder: PaneEntry.Item?)
        fun onToggleMultiSelect(entry: PaneEntry.Item)
        fun onProperties(entry: PaneEntry.Item)
        fun onShareOrLink(entry: PaneEntry.Item)
        fun onOpenWith(entry: PaneEntry.Item)
        fun onAddBookmark(entry: PaneEntry.Item?)
        fun onCompareFolders(selectedFolder: PaneEntry.Item?)
        fun onCopyEntryPath(entry: PaneEntry.Item)
        fun onExtractZip(entry: PaneEntry.Item)
        fun onCalculateFolderSize(entries: List<PaneEntry.Item>)
    }

    fun show(
        context: Context,
        activeSide: PaneSide,
        sourceLocation: PaneLocation,
        targetLocation: PaneLocation,
        entries: List<PaneEntry.Item>,
        callbacks: Callbacks
    ) {
        if (entries.isEmpty()) return

        val view = LayoutInflater.from(context).inflate(R.layout.dialog_dual_pane_actions, null)
        val dialog: AlertDialog = MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog)
            .setView(view)
            .create()

        val primaryEntry = entries.first()
        val isSingle = entries.size == 1
        val isSingleFile = isSingle && !primaryEntry.isDir
        val isSingleDir = isSingle && primaryEntry.isDir

        val summaryTv = view.findViewById<TextView>(R.id.dp_action_target_summary)
        summaryTv.text = if (isSingle) {
            primaryEntry.name
        } else {
            context.getString(R.string.dual_pane_selected_count_summary, entries.size)
        }

        val accentColor = MaterialColors.getColor(
            view,
            com.google.android.material.R.attr.colorPrimary,
            context.getColor(R.color.md_theme_light_primary)
        )

        // Hint text with colored dot
        val hintTv = view.findViewById<TextView>(R.id.dp_action_hint)
        val rawHint = context.getString(R.string.dual_pane_action_long_press_hint)
        hintTv.text = highlightDot(rawHint, accentColor)

        view.findViewById<View>(R.id.dp_action_close).setOnClickListener { dialog.dismiss() }

        // Row 1 Left: Directional Copy / Download / Upload ·
        val copyVerb = DualPaneTransferPlanner.resolveCopyVerb(sourceLocation.source, targetLocation.source)
        val copyBaseLabel = when (copyVerb) {
            CopyVerb.DOWNLOAD -> context.getString(R.string.download)
            CopyVerb.UPLOAD -> context.getString(R.string.dual_pane_upload)
            CopyVerb.COPY -> context.getString(R.string.copy)
        }
        val copyIcon = view.findViewById<ImageView>(R.id.dp_act_copy_icon)
        copyIcon.setImageResource(
            when (copyVerb) {
                CopyVerb.DOWNLOAD -> R.drawable.ic_file_download
                CopyVerb.UPLOAD -> R.drawable.ic_file_upload
                CopyVerb.COPY -> R.drawable.ic_content_copy_24
            }
        )
        val copyText = view.findViewById<TextView>(R.id.dp_act_copy_text)
        copyText.text = withSinglePaneDot(
            DualPaneTransferPlanner.formatDirectionalLabel(activeSide, copyBaseLabel),
            accentColor
        )
        val copyBtn = view.findViewById<View>(R.id.dp_act_copy)
        copyBtn.setOnClickListener {
            dialog.dismiss()
            callbacks.onCopyCrossPane(entries)
        }
        copyBtn.setOnLongClickListener {
            dialog.dismiss()
            callbacks.onCopySinglePane(primaryEntry)
            true
        }

        // Row 1 Right: Directional Move ·
        val moveText = view.findViewById<TextView>(R.id.dp_act_move_text)
        moveText.text = withSinglePaneDot(
            DualPaneTransferPlanner.formatDirectionalLabel(activeSide, context.getString(R.string.move)),
            accentColor
        )
        val moveBtn = view.findViewById<View>(R.id.dp_act_move)
        moveBtn.setOnClickListener {
            dialog.dismiss()
            callbacks.onMoveCrossPane(entries)
        }
        moveBtn.setOnLongClickListener {
            dialog.dismiss()
            callbacks.onMoveSinglePane(entries)
            true
        }

        // Row 2: Delete | Rename
        view.findViewById<View>(R.id.dp_act_delete).setOnClickListener {
            dialog.dismiss()
            callbacks.onDelete(entries)
        }
        val renameBtn = view.findViewById<View>(R.id.dp_act_rename)
        setActionEnabled(renameBtn, isSingle)
        if (isSingle) {
            renameBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onRename(primaryEntry)
            }
        }

        // Row 3: Quick Backup Task | Multi-Select
        val backupBtn = view.findViewById<View>(R.id.dp_act_backup_task)
        backupBtn.setOnClickListener {
            dialog.dismiss()
            callbacks.onCreateBackupTask(if (isSingleDir) primaryEntry else null)
        }

        view.findViewById<View>(R.id.dp_act_multiselect).setOnClickListener {
            dialog.dismiss()
            callbacks.onToggleMultiSelect(primaryEntry)
        }

        // Row 4: Properties | Share / Link
        val propBtn = view.findViewById<View>(R.id.dp_act_properties)
        setActionEnabled(propBtn, isSingle)
        if (isSingle) {
            propBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onProperties(primaryEntry)
            }
        }

        val shareBtn = view.findViewById<View>(R.id.dp_act_share)
        val shareText = view.findViewById<TextView>(R.id.dp_act_share_text)
        val canShare = when (val src = sourceLocation.source) {
            is PaneSource.Local -> {
                shareText.setText(R.string.dual_pane_action_share)
                isSingleFile
            }
            is PaneSource.Remote -> {
                shareText.setText(R.string.link)
                isSingle && src.remoteItem.hasLinkSupport()
            }
        }
        setActionEnabled(shareBtn, canShare)
        if (canShare) {
            shareBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onShareOrLink(primaryEntry)
            }
        }

        // Row 5: Open With | Add Bookmark
        val openBtn = view.findViewById<View>(R.id.dp_act_open_with)
        setActionEnabled(openBtn, isSingleFile)
        if (isSingleFile) {
            openBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onOpenWith(primaryEntry)
            }
        }

        view.findViewById<View>(R.id.dp_act_bookmark).setOnClickListener {
            dialog.dismiss()
            callbacks.onAddBookmark(if (isSingleDir) primaryEntry else null)
        }

        // Row 6: Compare Folders | Copy Path
        view.findViewById<View>(R.id.dp_act_compare).setOnClickListener {
            dialog.dismiss()
            callbacks.onCompareFolders(if (isSingleDir) primaryEntry else null)
        }

        val copyPathBtn = view.findViewById<View>(R.id.dp_act_copy_path)
        setActionEnabled(copyPathBtn, isSingle)
        if (isSingle) {
            copyPathBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onCopyEntryPath(primaryEntry)
            }
        }

        // Row 7: Extract ZIP | Folder Size
        val extractZipBtn = view.findViewById<View>(R.id.dp_act_extract_zip)
        val canExtractZip = isSingleFile && ZipArchiveHelper.isExtractableZip(primaryEntry.name)
        setActionEnabled(extractZipBtn, canExtractZip)
        if (canExtractZip) {
            extractZipBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onExtractZip(primaryEntry)
            }
        }

        val folderSizeBtn = view.findViewById<View>(R.id.dp_act_folder_size)
        val canCalcSize = isSingleDir || entries.size > 1
        setActionEnabled(folderSizeBtn, canCalcSize)
        if (canCalcSize) {
            folderSizeBtn.setOnClickListener {
                dialog.dismiss()
                callbacks.onCalculateFolderSize(entries)
            }
        }

        dialog.show()
    }

    private fun setActionEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        view.isClickable = enabled
        view.alpha = if (enabled) 1.0f else 0.38f
    }

    private fun withSinglePaneDot(label: String, dotColor: Int): CharSequence {
        val sb = SpannableStringBuilder(label).append(" ·")
        sb.setSpan(
            ForegroundColorSpan(dotColor),
            sb.length - 1,
            sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return sb
    }

    private fun highlightDot(text: String, dotColor: Int): CharSequence {
        val idx = text.indexOf('·')
        if (idx < 0) return text
        val sb = SpannableStringBuilder(text)
        sb.setSpan(
            ForegroundColorSpan(dotColor),
            idx,
            idx + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return sb
    }
}
