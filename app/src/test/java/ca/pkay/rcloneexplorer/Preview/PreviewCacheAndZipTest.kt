package ca.pkay.rcloneexplorer.Preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PreviewCacheAndZipTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun previewCachePrune_evictsExpiredAndOldestOverBudget() {
        val dir = tempFolder.newFolder("cache")
        val now = 1_700_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L

        val expired = File(dir, "expired.bin").apply {
            writeBytes(ByteArray(100))
            setLastModified(now - 10 * dayMs)
            setReadOnly()
        }
        val older = File(dir, "older.bin").apply {
            writeBytes(ByteArray(300))
            setLastModified(now - 2 * dayMs)
        }
        val newer = File(dir, "newer.bin").apply {
            writeBytes(ByteArray(300))
            setLastModified(now - 1 * dayMs)
        }

        val freed = PreviewCacheManager.pruneDirectory(
            dir = dir,
            maxTotalBytes = 400L,
            maxAgeMs = 7 * dayMs,
            nowMs = now
        )

        assertFalse(expired.exists())
        assertFalse(older.exists())
        assertTrue(newer.exists())
        assertEquals(400L, freed)
    }

    @Test
    fun zipHelper_rejectsZipSlipPaths() {
        val dest = tempFolder.newFolder("extract")
        assertNull(ZipArchiveHelper.resolveSafeEntryFile(dest, "../outside.txt"))
        assertNull(ZipArchiveHelper.resolveSafeEntryFile(dest, "sub/../../outside.txt"))
        assertNull(ZipArchiveHelper.resolveSafeEntryFile(dest, "..\\windows_escape.txt"))
        assertNull(ZipArchiveHelper.resolveSafeEntryFile(dest, ""))

        val valid = ZipArchiveHelper.resolveSafeEntryFile(dest, "docs/hello.txt")
        assertNotNull(valid)
        assertTrue(valid!!.canonicalPath.startsWith(dest.canonicalPath + File.separator))
    }

    @Test
    fun zipHelper_extractSingleAndAllWorksSafely() {
        val zipFile = tempFolder.newFile("sample.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("folder/"))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("folder/readme.txt"))
            zos.write("hello round sync n".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("../evil.txt"))
            zos.write("should be skipped".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        assertTrue(ZipArchiveHelper.isExtractableZip("sample.zip"))
        assertTrue(ZipArchiveHelper.isExtractableZip("comic.CBZ"))
        assertFalse(ZipArchiveHelper.isExtractableZip("archive.rar"))
        assertEquals("sample", ZipArchiveHelper.defaultExtractFolderName("sample.zip"))

        val singleOut = tempFolder.newFolder("single")
        val extractedSingle = ZipArchiveHelper.extractSingleEntry(zipFile, "folder/readme.txt", singleOut)
        assertNotNull(extractedSingle)
        assertEquals("hello round sync n", extractedSingle!!.readText(StandardCharsets.UTF_8))

        // Exceeding maxEntryBytes should reject extraction
        assertNull(ZipArchiveHelper.extractSingleEntry(zipFile, "folder/readme.txt", singleOut, maxEntryBytes = 4L))

        val allOut = tempFolder.newFolder("all")
        val res = ZipArchiveHelper.extractAll(
            zipFile = zipFile,
            destDir = allOut,
            onProgress = { _, _, _ -> },
            isCancelled = { false }
        )
        assertTrue(res.success)
        assertEquals(1, res.extractedFiles)
        assertEquals("hello round sync n", File(allOut, "folder/readme.txt").readText(StandardCharsets.UTF_8))
        assertFalse(File(allOut.parentFile, "evil.txt").exists())
    }
}
