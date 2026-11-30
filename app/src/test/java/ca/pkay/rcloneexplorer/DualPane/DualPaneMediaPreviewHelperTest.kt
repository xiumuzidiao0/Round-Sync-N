package ca.pkay.rcloneexplorer.DualPane

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPaneMediaPreviewHelperTest {

    @Test
    fun detectsStreamableMediaByMimeAndExtension() {
        assertTrue(DualPaneMediaPreviewHelper.isStreamableMedia("movie.bin", "video/mp4"))
        assertTrue(DualPaneMediaPreviewHelper.isStreamableMedia("song.bin", "audio/flac"))
        assertTrue(DualPaneMediaPreviewHelper.isStreamableMedia("clip.MKV", "application/octet-stream"))
        assertTrue(DualPaneMediaPreviewHelper.isStreamableMedia("track.opus", "*/*"))
        assertFalse(DualPaneMediaPreviewHelper.isStreamableMedia("notes.txt", "text/plain"))
        assertFalse(DualPaneMediaPreviewHelper.isStreamableMedia("archive.zip", "application/zip"))
    }

    @Test
    fun detectsPreviewableTextAndRespectsSizeBounds() {
        val maxBytes = 512L * 1024L
        assertTrue(DualPaneMediaPreviewHelper.isPreviewableText("readme.md", "application/octet-stream", 0L))
        assertTrue(DualPaneMediaPreviewHelper.isPreviewableText("config.json", "application/json", maxBytes))
        assertTrue(DualPaneMediaPreviewHelper.isPreviewableText("unknown.dat", "text/plain", 1024L))

        assertFalse(DualPaneMediaPreviewHelper.isPreviewableText("huge.log", "text/plain", maxBytes + 1L))
        assertFalse(DualPaneMediaPreviewHelper.isPreviewableText("neg.txt", "text/plain", -1L))
        assertFalse(DualPaneMediaPreviewHelper.isPreviewableText("photo.png", "image/png", 1024L))
        assertFalse(DualPaneMediaPreviewHelper.isPreviewableText("bundle.zip", "application/zip", 1024L))
    }

    @Test
    fun resolvesStreamMimeTypesAndClampsSplitRatio() {
        assertEquals("video/*", DualPaneMediaPreviewHelper.resolveStreamMimeType("a.mp4", "application/octet-stream"))
        assertEquals("audio/*", DualPaneMediaPreviewHelper.resolveStreamMimeType("b.flac", "application/octet-stream"))
        assertEquals("video/*", DualPaneMediaPreviewHelper.resolveStreamMimeType("raw", "video/x-matroska"))
        assertEquals("*/*", DualPaneMediaPreviewHelper.resolveStreamMimeType("doc.pdf", "application/pdf"))

        assertEquals(0.25f, DualPaneStateStore.clampSplitRatio(0.10f), 0.0001f)
        assertEquals(0.50f, DualPaneStateStore.clampSplitRatio(0.50f), 0.0001f)
        assertEquals(0.75f, DualPaneStateStore.clampSplitRatio(0.95f), 0.0001f)
    }
}
