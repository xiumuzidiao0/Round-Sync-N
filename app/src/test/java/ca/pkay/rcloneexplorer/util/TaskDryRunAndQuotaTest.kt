package ca.pkay.rcloneexplorer.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDryRunAndQuotaTest {

    @Test
    fun parseDryRunLines_categorizesJsonAndPlainOutputs() {
        val lines = listOf(
            """{"level":"notice","msg":"Skipped copy as --dry-run is set (size 12Ki)","object":"docs/a.txt"}""",
            """{"level":"notice","msg":"Skipped delete as --dry-run is set (size 4Ki)","object":"old/b.txt"}""",
            """{"level":"notice","msg":"Skipped move as --dry-run is set","object":"tmp/c.txt"}""",
            """{"level":"error","msg":"permission denied","object":"secret/d.txt"}""",
            """{"level":"info","msg":"There was nothing to transfer"}"""
        )

        val summary = TaskDryRunPreviewHelper.parseDryRunLines(lines, exitCode = 0)
        assertEquals(listOf("docs/a.txt"), summary.copies)
        assertEquals(listOf("old/b.txt"), summary.deletes)
        assertEquals(listOf("tmp/c.txt"), summary.moves)
        assertEquals(1, summary.errors.size)
        assertTrue(summary.errors.first().contains("secret/d.txt"))
        assertEquals(3, summary.totalPlannedChanges)
    }

    @Test
    fun parseDryRunLines_recordsFallbackErrorOnNonZeroExit() {
        val summary = TaskDryRunPreviewHelper.parseDryRunLines(
            listOf("Failed to create file system for remote: token expired"),
            exitCode = 1
        )
        assertEquals(0, summary.totalPlannedChanges)
        assertEquals(1, summary.errors.size)
        assertTrue(summary.errors.first().contains("token expired"))
    }

    @Test
    fun remoteQuota_percentAndFormatting() {
        assertEquals(0, RemoteQuotaCache.computeUsagePercent(0L, 100L))
        assertEquals(0, RemoteQuotaCache.computeUsagePercent(50L, 0L))
        assertEquals(42, RemoteQuotaCache.computeUsagePercent(42L, 100L))
        assertEquals(100, RemoteQuotaCache.computeUsagePercent(150L, 100L))

        val formatted = RemoteQuotaCache.formatQuotaSummary(512L * 1024 * 1024, 1024L * 1024 * 1024, 512L * 1024 * 1024)
        assertEquals("512.0 MB / 1.0 GB (50%)", formatted)
        assertEquals("", RemoteQuotaCache.formatQuotaSummary(-1L, -1L, -1L))
    }
}
