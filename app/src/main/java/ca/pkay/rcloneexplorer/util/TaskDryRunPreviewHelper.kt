package ca.pkay.rcloneexplorer.util

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.Items.FilterEntry
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.workmanager.SyncManager
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Interactive --dry-run preview runner and rclone JSON-log parser for Sync Tasks.
 */
object TaskDryRunPreviewHelper {

    private const val MAX_PREVIEW_LINES = 80
    private val jsonMapper = ObjectMapper()

    data class DryRunSummary(
        val copies: List<String>,
        val deletes: List<String>,
        val moves: List<String>,
        val errors: List<String>,
        val exitCode: Int
    ) {
        val totalPlannedChanges: Int get() = copies.size + deletes.size + moves.size
    }

    /**
     * Pure JVM-testable parser for rclone --dry-run --use-json-log lines.
     */
    @JvmStatic
    fun parseDryRunLines(lines: List<String>, exitCode: Int = 0): DryRunSummary {
        val copies = ArrayList<String>()
        val deletes = ArrayList<String>()
        val moves = ArrayList<String>()
        val errors = ArrayList<String>()

        var lastNonEmptyLine = ""
        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue
            lastNonEmptyLine = trimmed
            var level = ""
            var msg = trimmed
            var objName = ""
            if (trimmed.startsWith("{")) {
                try {
                    val node = jsonMapper.readTree(trimmed)
                    if (node != null && node.isObject) {
                        level = node.path("level").asText("").lowercase(Locale.ROOT)
                        msg = node.path("msg").asText("")
                        objName = node.path("object").asText("")
                    }
                } catch (_: Exception) {
                }
            }
            val lowerMsg = msg.lowercase(Locale.ROOT)
            val label = objName.ifBlank { msg }

            when {
                level == "error" -> errors.add(if (objName.isNotBlank()) "$objName: $msg" else msg)
                lowerMsg.contains("skipped delete") || lowerMsg.contains("not deleting as --dry-run") -> {
                    deletes.add(label)
                }
                lowerMsg.contains("skipped move") || lowerMsg.contains("not moving as --dry-run") -> {
                    moves.add(label)
                }
                lowerMsg.contains("skipped copy") ||
                    lowerMsg.contains("skipped update") ||
                    lowerMsg.contains("not copying as --dry-run") ||
                    lowerMsg.contains("skipped make directory") -> {
                    copies.add(label)
                }
            }
        }
        if (exitCode != 0 && errors.isEmpty()) {
            val fallback = if (lastNonEmptyLine.isNotEmpty() && !lastNonEmptyLine.startsWith("{")) {
                lastNonEmptyLine
            } else {
                "rclone exited with code $exitCode"
            }
            errors.add(fallback)
        }
        return DryRunSummary(copies, deletes, moves, errors, exitCode)
    }

    @JvmStatic
    fun runInteractiveDryRun(context: Context, task: Task) {
        val activity = context as? Activity
        val cancelled = AtomicBoolean(false)
        val activeProc = AtomicReference<Process?>(null)

        val loadingDialog = MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog)
            .setTitle(context.getString(R.string.task_dry_run_preview_title, task.title))
            .setMessage(R.string.task_dry_run_running)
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
        loadingDialog.show()

        val appCtx = context.applicationContext
        AppExecutors.io().execute {
            val rclone = Rclone(appCtx)
            val remoteItem = rclone.getRemoteItemFromName(task.remoteId)
            if (remoteItem == null) {
                AppExecutors.runOnMain {
                    if (loadingDialog.isShowing) loadingDialog.dismiss()
                    if (activity == null || (!activity.isFinishing && !activity.isDestroyed)) {
                        Toasty.error(context, context.getString(R.string.remote_not_found), Toast.LENGTH_SHORT, true).show()
                    }
                }
                return@execute
            }

            val filters = ArrayList<FilterEntry>()
            val filterId = task.filterId
            if (filterId != null && filterId > 0L) {
                val filter = DatabaseHandler(appCtx).getFilter(filterId)
                if (filter != null) {
                    filters.addAll(filter.getFilters())
                }
            }

            val process = rclone.sync(remoteItem, task, filters, true, false)
            activeProc.set(process)
            if (process == null) {
                AppExecutors.runOnMain {
                    if (loadingDialog.isShowing) loadingDialog.dismiss()
                    if (activity == null || (!activity.isFinishing && !activity.isDestroyed)) {
                        Toasty.error(context, context.getString(R.string.task_dry_run_failed), Toast.LENGTH_SHORT, true).show()
                    }
                }
                return@execute
            }
            if (cancelled.get()) {
                activeProc.getAndSet(null)?.destroy()
                return@execute
            }

            val capturedLines = ArrayList<String>()
            val exitCode = try {
                BufferedReader(InputStreamReader(process.errorStream)).use { errReader ->
                    var line: String?
                    while (errReader.readLine().also { line = it } != null) {
                        if (cancelled.get()) {
                            process.destroy()
                            break
                        }
                        line?.let { capturedLines.add(it) }
                    }
                }
                process.waitFor()
            } catch (_: Exception) {
                process.destroy()
                -1
            } finally {
                activeProc.compareAndSet(process, null)
            }

            val summary = parseDryRunLines(capturedLines, exitCode)
            AppExecutors.runOnMain {
                if (loadingDialog.isShowing) loadingDialog.dismiss()
                if (cancelled.get()) return@runOnMain
                if (activity != null && (activity.isFinishing || activity.isDestroyed)) return@runOnMain
                showDryRunResultDialog(context, task, summary)
            }
        }
    }

    private fun showDryRunResultDialog(context: Context, task: Task, summary: DryRunSummary) {
        val sb = StringBuilder()
        sb.appendLine(
            context.getString(
                R.string.task_dry_run_summary_header,
                summary.copies.size,
                summary.deletes.size,
                summary.moves.size,
                summary.errors.size
            )
        )
        sb.appendLine()

        if (summary.totalPlannedChanges == 0 && summary.errors.isEmpty()) {
            sb.appendLine(context.getString(R.string.task_dry_run_no_changes))
        } else {
            var shown = 0
            fun appendBucket(prefix: String, items: List<String>) {
                for (item in items) {
                    if (shown >= MAX_PREVIEW_LINES) return
                    sb.append(prefix).append(' ').appendLine(item)
                    shown++
                }
            }
            appendBucket(context.getString(R.string.task_dry_run_tag_delete), summary.deletes)
            appendBucket(context.getString(R.string.task_dry_run_tag_copy), summary.copies)
            appendBucket(context.getString(R.string.task_dry_run_tag_move), summary.moves)
            appendBucket(context.getString(R.string.task_dry_run_tag_error), summary.errors)

            val totalListed = summary.totalPlannedChanges + summary.errors.size
            if (totalListed > shown) {
                sb.appendLine()
                sb.appendLine(context.getString(R.string.task_dry_run_more_omitted, totalListed - shown))
            }
        }

        val pad = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            16f,
            context.resources.displayMetrics
        ).toInt()
        val tv = TextView(context).apply {
            text = sb.toString().trimEnd()
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val scroll = ScrollView(context).apply { addView(tv) }

        MaterialAlertDialogBuilder(context, R.style.RoundedCornersDialog)
            .setTitle(context.getString(R.string.task_dry_run_preview_title, task.title))
            .setView(scroll)
            .setPositiveButton(R.string.task_dry_run_execute_now) { _, _ ->
                SyncManager(context).queue(task)
            }
            .setNegativeButton(R.string.ok, null)
            .show()
    }
}
