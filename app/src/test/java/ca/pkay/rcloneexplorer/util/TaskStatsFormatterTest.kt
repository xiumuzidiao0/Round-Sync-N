package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.Items.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskStatsFormatterTest {

    @Test
    fun formatsDurationsBytesAndTimestamps() {
        assertEquals("<1s", TaskStatsFormatter.formatDuration(0L))
        assertEquals("<1s", TaskStatsFormatter.formatDuration(999L))
        assertEquals("5s", TaskStatsFormatter.formatDuration(5_000L))
        assertEquals("2m 05s", TaskStatsFormatter.formatDuration(125_000L))
        assertEquals("1h 01m", TaskStatsFormatter.formatDuration(3_665_000L))

        assertTrue(TaskStatsFormatter.formatBytes(1024L).contains("1"))
        assertEquals("", TaskStatsFormatter.formatTimestamp(0L))
        assertTrue(TaskStatsFormatter.formatTimestamp(1_700_000_000_000L).isNotEmpty())
    }

    @Test
    fun formatsCompactSummaryAcrossAllStatuses() {
        assertEquals(
            "",
            TaskStatsFormatter.formatCompactSummary(
                Task.LAST_RUN_NONE,
                "11-30 12:00",
                0,
                0L,
                0L,
                "Success",
                "Failed",
                "Cancelled",
                "files"
            )
        )

        val success = TaskStatsFormatter.formatCompactSummary(
            Task.LAST_RUN_SUCCESS,
            "11-30 12:00",
            12,
            2048L,
            65_000L,
            "Success",
            "Failed",
            "Cancelled",
            "files"
        )
        assertTrue(success.startsWith("11-30 12:00 · Success · 12 files / "))
        assertTrue(success.endsWith("· 1m 05s"))

        val failedNoBytes = TaskStatsFormatter.formatCompactSummary(
            Task.LAST_RUN_FAILED,
            "",
            0,
            0L,
            400L,
            "Success",
            "Failed",
            "Cancelled",
            "files"
        )
        assertEquals("Failed · 0 files · <1s", failedNoBytes)
    }
}
