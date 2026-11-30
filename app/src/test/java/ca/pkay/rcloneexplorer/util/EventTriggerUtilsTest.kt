package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.Items.FilterEntry
import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.Services.EventTriggerCoordinator
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventTriggerUtilsTest {

    @Test
    fun normalizeAndParseSsidHandlesQuotesUnknownAndMultipleDelimiters() {
        assertEquals("HomeWiFi", EventTriggerUtils.normalizeSsid("\"HomeWiFi\""))
        assertEquals("Office_5G", EventTriggerUtils.normalizeSsid("  Office_5G  "))
        assertEquals("", EventTriggerUtils.normalizeSsid("<unknown ssid>"))
        assertEquals("", EventTriggerUtils.normalizeSsid("  \"\" "))
        assertEquals("", EventTriggerUtils.normalizeSsid(null))

        assertEquals(
            listOf("HomeWiFi", "Office5G", "Studio"),
            EventTriggerUtils.parseSsidList("\"HomeWiFi\", Office5G，;Studio\n")
        )
    }

    @Test
    fun matchesSsidFilterChecksExactMatchAndEmptyWildcard() {
        assertTrue(EventTriggerUtils.matchesSsidFilter("AnyNet", ""))
        assertTrue(EventTriggerUtils.matchesSsidFilter(null, "  "))
        assertTrue(EventTriggerUtils.matchesSsidFilter("\"HomeWiFi\"", "Office, HomeWiFi"))
        assertFalse(EventTriggerUtils.matchesSsidFilter("CoffeeShop", "Office, HomeWiFi"))
        assertFalse(EventTriggerUtils.matchesSsidFilter("<unknown ssid>", "HomeWiFi"))
    }

    @Test
    fun cooldownTempFilesAndWatchPathResolutionWorkCorrectly() {
        assertTrue(EventTriggerUtils.shouldTriggerWithCooldown(0L, 1000L, 30))
        assertFalse(EventTriggerUtils.shouldTriggerWithCooldown(10_000L, 25_000L, 30))
        assertTrue(EventTriggerUtils.shouldTriggerWithCooldown(10_000L, 40_000L, 30))

        assertTrue(EventTriggerUtils.isIgnoredFileName(null))
        assertTrue(EventTriggerUtils.isIgnoredFileName(".pending-123-photo.jpg"))
        assertTrue(EventTriggerUtils.isIgnoredFileName("upload.tmp"))
        assertTrue(EventTriggerUtils.isIgnoredFileName("movie.mp4.partial"))
        assertFalse(EventTriggerUtils.isIgnoredFileName("IMG_2026.jpg"))

        val task = Task(5L).apply { localPath = "/storage/emulated/0/DCIM" }
        val defaultWatchTrigger = Trigger(1L).apply { watchPath = "" }
        assertEquals("/storage/emulated/0/DCIM", EventTriggerUtils.resolveWatchPath(defaultWatchTrigger, task))

        val customWatchTrigger = Trigger(2L).apply { watchPath = " /storage/emulated/0/Docs " }
        assertEquals("/storage/emulated/0/Docs", EventTriggerUtils.resolveWatchPath(customWatchTrigger, task))
    }

    @Test
    fun selfTriggerSuppressionAndDryRunBisyncFilterPrepBehaveSafely() {
        EventTriggerCoordinator.clearLocalWriteStateForTesting()
        try {
            EventTriggerCoordinator.markLocalWriteStarted(10L, "/storage/emulated/0/Docs")
            assertTrue(EventTriggerCoordinator.isSuppressedForFileEvent(10L, "/storage/emulated/0/Docs", 1_000L))
            assertTrue(EventTriggerCoordinator.isSuppressedForFileEvent(99L, "/storage/emulated/0/Docs/sub", 1_000L))
            assertFalse(EventTriggerCoordinator.isSuppressedForFileEvent(20L, "/storage/emulated/0/Music", 1_000L))

            EventTriggerCoordinator.markLocalWriteFinished(10L, "/storage/emulated/0/Docs", nowMs = 1_000L)
            assertTrue(EventTriggerCoordinator.isSuppressedForFileEvent(10L, "/storage/emulated/0/Docs", 10_000L))
            assertFalse(EventTriggerCoordinator.isSuppressedForFileEvent(10L, "/storage/emulated/0/Docs", 16_000L))
        } finally {
            EventTriggerCoordinator.clearLocalWriteStateForTesting()
        }

        val workDir = Files.createTempDirectory("bisync_prep_test").toFile()
        try {
            val initialFilters = listOf(FilterEntry(FilterEntry.FILTER_EXCLUDE, "*.tmp"))
            val firstReal = BisyncStateHelper.prepareFiltersFile(workDir, initialFilters, dryRun = false)
            assertTrue(firstReal.changed)
            val filtersFile = File(workDir, "filters.txt")
            val md5File = File(workDir, "filters.txt.md5")
            md5File.writeText(
                MessageDigestHexHelper.md5(filtersFile.readText())
            )

            val unchangedDry = BisyncStateHelper.prepareFiltersFile(workDir, initialFilters, dryRun = true)
            assertFalse(unchangedDry.changed)
            assertEquals(filtersFile.absolutePath, unchangedDry.filtersFilePath)

            val emptyDry = BisyncStateHelper.prepareFiltersFile(workDir, emptyList(), dryRun = true)
            assertTrue(emptyDry.changed)
            assertNull(emptyDry.filtersFilePath)
            assertTrue(filtersFile.exists())
            assertTrue(md5File.exists())

            val changedFilters = listOf(FilterEntry(FilterEntry.FILTER_EXCLUDE, "*.bak"))
            val changedDry = BisyncStateHelper.prepareFiltersFile(workDir, changedFilters, dryRun = true)
            assertTrue(changedDry.changed)
            assertEquals(File(workDir, "filters-dry.txt").absolutePath, changedDry.filtersFilePath)
            assertEquals("- *.tmp\n", filtersFile.readText())
        } finally {
            workDir.deleteRecursively()
        }
    }

    private object MessageDigestHexHelper {
        fun md5(text: String): String {
            val digest = java.security.MessageDigest.getInstance("MD5").digest(text.toByteArray())
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
