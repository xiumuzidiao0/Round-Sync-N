package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.RemoteItem
import org.junit.Assert.assertEquals
import org.junit.Test

class DualPaneFolderCompareEngineTest {

    @Test
    fun toRelativePathHandlesLocalAndRemoteRootsAndSubfolders() {
        val localRoot = PaneLocation(PaneSource.Local("/storage/emulated/0", "Internal"), "/storage/emulated/0/Docs")
        assertEquals("a.txt", DualPaneFolderCompareEngine.toRelativePath(localRoot, "/storage/emulated/0/Docs/a.txt"))
        assertEquals("sub/b.txt", DualPaneFolderCompareEngine.toRelativePath(localRoot, "/storage/emulated/0/Docs/sub/b.txt"))
        assertEquals("", DualPaneFolderCompareEngine.toRelativePath(localRoot, "/storage/emulated/0/Docs"))

        val remote = RemoteItem("nas", "webdav")
        val remoteAtRoot = PaneLocation(PaneSource.Remote(remote), "//nas")
        assertEquals("file.txt", DualPaneFolderCompareEngine.toRelativePath(remoteAtRoot, "file.txt"))
        assertEquals("sub/c.txt", DualPaneFolderCompareEngine.toRelativePath(remoteAtRoot, "sub/c.txt"))

        val remoteSub = PaneLocation(PaneSource.Remote(remote), "Backup/Docs")
        assertEquals("c.txt", DualPaneFolderCompareEngine.toRelativePath(remoteSub, "Backup/Docs/c.txt"))
        assertEquals("nested/d.txt", DualPaneFolderCompareEngine.toRelativePath(remoteSub, "Backup/Docs/nested/d.txt"))
    }

    @Test
    fun resolveTargetLocationPreservesNestedSubdirectories() {
        val localBase = PaneLocation(PaneSource.Local("/storage/emulated/0", "Internal"), "/storage/emulated/0/Target")
        assertEquals(localBase, DualPaneFolderCompareEngine.resolveTargetLocationForRelativePath(localBase, "root.txt"))

        val nestedLocal = DualPaneFolderCompareEngine.resolveTargetLocationForRelativePath(localBase, "sub/a/file.txt")
        assertEquals("/storage/emulated/0/Target/sub/a", nestedLocal.path)
        assertEquals("sub/a", DualPaneFolderCompareEngine.relativeParentDir("sub/a/file.txt"))
        assertEquals("", DualPaneFolderCompareEngine.relativeParentDir("root.txt"))

        val remote = RemoteItem("gdrive", "drive")
        val remoteBase = PaneLocation(PaneSource.Remote(remote), "//gdrive")
        val nestedRemote = DualPaneFolderCompareEngine.resolveTargetLocationForRelativePath(remoteBase, "photos/2026/img.jpg")
        assertEquals("photos/2026", nestedRemote.path)
    }

    @Test
    fun compareListsClassifiesDifferencesIgnoresDirsAndSortsPredictably() {
        val leftLoc = PaneLocation(PaneSource.Local("/storage/emulated/0", "Internal"), "/storage/emulated/0/Src")
        val rightLoc = PaneLocation(PaneSource.Remote(RemoteItem("alist", "openlist")), "Dst")

        fun item(name: String, path: String, size: Long, modTimeMs: Long, isDir: Boolean = false) = PaneEntry.Item(
            name = name,
            path = path,
            isDir = isDir,
            size = size,
            modTimeMillis = modTimeMs,
            mimeType = "application/octet-stream"
        )

        val leftEntries = listOf(
            item("ignored_dir", "/storage/emulated/0/Src/ignored_dir", 0L, 10_000L, isDir = true),
            item("only_left.txt", "/storage/emulated/0/Src/only_left.txt", 10L, 10_000L),
            item("newer_left.txt", "/storage/emulated/0/Src/a/newer_left.txt", 20L, 20_000L),
            item("newer_right.txt", "/storage/emulated/0/Src/newer_right.txt", 20L, 10_000L),
            item("size_diff.bin", "/storage/emulated/0/Src/size_diff.bin", 100L, 10_000L),
            item("within_tol.txt", "/storage/emulated/0/Src/within_tol.txt", 50L, 10_500L),
            item("same.txt", "/storage/emulated/0/Src/same.txt", 50L, 10_000L)
        )
        val rightEntries = listOf(
            item("ignored_dir", "Dst/ignored_dir", 0L, 10_000L, isDir = true),
            item("only_right.txt", "Dst/only_right.txt", 15L, 10_000L),
            item("newer_left.txt", "Dst/a/newer_left.txt", 20L, 10_000L),
            item("newer_right.txt", "Dst/newer_right.txt", 20L, 25_000L),
            item("size_diff.bin", "Dst/size_diff.bin", 200L, 11_000L),
            item("within_tol.txt", "Dst/within_tol.txt", 50L, 12_000L),
            item("same.txt", "Dst/same.txt", 50L, 10_000L)
        )

        val summary = DualPaneFolderCompareEngine.compareLists(leftEntries, rightEntries, leftLoc, rightLoc)
        assertEquals(1, summary.leftOnly)
        assertEquals(1, summary.rightOnly)
        assertEquals(3, summary.different)
        assertEquals(2, summary.same)
        assertEquals(5, summary.totalDifferences)
        assertEquals(7, summary.items.size)

        assertEquals(
            listOf(
                CompareStatus.LEFT_ONLY,
                CompareStatus.LEFT_NEWER,
                CompareStatus.RIGHT_NEWER,
                CompareStatus.SIZE_DIFF,
                CompareStatus.RIGHT_ONLY,
                CompareStatus.SAME,
                CompareStatus.SAME
            ),
            summary.items.map { it.status }
        )
    }
}
