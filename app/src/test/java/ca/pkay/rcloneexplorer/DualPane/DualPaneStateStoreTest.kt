package ca.pkay.rcloneexplorer.DualPane

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPaneStateStoreTest {

    @Test
    fun encodeAndDecodeBookmarks_roundTripsCleanly() {
        val bookmarks = listOf(
            PaneBookmark(
                id = "1",
                title = "Internal · DCIM",
                isLocal = true,
                volumeRoot = "/storage/emulated/0",
                path = "/storage/emulated/0/DCIM"
            ),
            PaneBookmark(
                id = "2",
                title = "OpenList · Backup",
                isLocal = false,
                remoteName = "my_openlist",
                path = "Backup"
            )
        )

        val encoded = DualPaneStateStore.encodeBookmarks(bookmarks)
        val decoded = DualPaneStateStore.decodeBookmarks(encoded)
        assertEquals(bookmarks, decoded)
    }

    @Test
    fun decodeBookmarks_handlesEmptyOrCorruptInput() {
        assertTrue(DualPaneStateStore.decodeBookmarks(null).isEmpty())
        assertTrue(DualPaneStateStore.decodeBookmarks("").isEmpty())
        assertTrue(DualPaneStateStore.decodeBookmarks("{not valid json").isEmpty())
    }

    @Test
    fun addOrReplaceBookmark_deduplicatesAndPrepends() {
        val b1 = PaneBookmark("1", "Old Title", false, "", "dav", "Work")
        val b2 = PaneBookmark("2", "Local", true, "/storage/emulated/0", "", "/storage/emulated/0/Download")
        val replacement = PaneBookmark("3", "Updated Title", false, "", "dav", "Work")

        val updated = DualPaneStateStore.addOrReplaceBookmark(listOf(b1, b2), replacement)
        assertEquals(2, updated.size)
        assertEquals("3", updated[0].id)
        assertEquals("Updated Title", updated[0].title)
        assertEquals("2", updated[1].id)
    }
}
