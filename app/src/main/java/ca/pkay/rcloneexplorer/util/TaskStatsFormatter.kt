package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.DualPane.DualPanePathResolver
import ca.pkay.rcloneexplorer.Items.Task
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats compact execution statistics for display on Task cards.
 */
object TaskStatsFormatter {

    @JvmStatic
    fun formatDuration(durationMs: Long): String {
        val safeMs = durationMs.coerceAtLeast(0L)
        if (safeMs < 1000L) return "<1s"
        val totalSec = safeMs / 1000L
        val hours = totalSec / 3600L
        val minutes = (totalSec % 3600L) / 60L
        val seconds = totalSec % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> "${seconds}s"
        }
    }

    @JvmStatic
    fun formatBytes(bytes: Long): String {
        return DualPanePathResolver.formatHumanSize(bytes.coerceAtLeast(0L))
    }

    @JvmStatic
    fun formatTimestamp(timeMs: Long): String {
        if (timeMs <= 0L) return ""
        val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
        return sdf.format(Date(timeMs))
    }

    @JvmStatic
    fun formatCompactSummary(
        status: Int,
        timeStr: String,
        transferred: Int,
        bytes: Long,
        durationMs: Long,
        successLabel: String,
        failedLabel: String,
        cancelledLabel: String,
        filesUnit: String
    ): String {
        val statusLabel = when (status) {
            Task.LAST_RUN_SUCCESS -> successLabel
            Task.LAST_RUN_FAILED -> failedLabel
            Task.LAST_RUN_CANCELLED -> cancelledLabel
            else -> return ""
        }
        val sizePart = if (bytes > 0L) " / ${formatBytes(bytes)}" else ""
        val timePrefix = if (timeStr.isNotEmpty()) "$timeStr · " else ""
        return "$timePrefix$statusLabel · $transferred $filesUnit$sizePart · ${formatDuration(durationMs)}"
    }
}
