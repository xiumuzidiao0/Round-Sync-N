package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPaneTransferPlannerTest {

    private val localSource = PaneSource.Local("/storage/emulated/0", "Internal")
    private val webdav = RemoteItem("my_webdav", RemoteItem.WEBDAV, "webdav")
    private val openlist = RemoteItem("my_openlist", RemoteItem.OPENLIST, "openlist")
    private val smb = RemoteItem("nas_smb", RemoteItem.SMB, "smb")

    @Test
    fun resolveCopyVerb_andDirectionalLabels() {
        assertEquals(CopyVerb.UPLOAD, DualPaneTransferPlanner.resolveCopyVerb(localSource, PaneSource.Remote(webdav)))
        assertEquals(CopyVerb.DOWNLOAD, DualPaneTransferPlanner.resolveCopyVerb(PaneSource.Remote(webdav), localSource))
        assertEquals(CopyVerb.COPY, DualPaneTransferPlanner.resolveCopyVerb(localSource, localSource))
        assertEquals(
            CopyVerb.COPY,
            DualPaneTransferPlanner.resolveCopyVerb(PaneSource.Remote(webdav), PaneSource.Remote(openlist))
        )

        assertEquals("Upload ->", DualPaneTransferPlanner.formatDirectionalLabel(PaneSide.LEFT, "Upload"))
        assertEquals("<- Download", DualPaneTransferPlanner.formatDirectionalLabel(PaneSide.RIGHT, "Download"))

        assertEquals(emptyList<String>(), DualPaneTransferPlanner.conflictFlags(TransferConflictPolicy.OVERWRITE))
        assertEquals(
            listOf("--ignore-existing"),
            DualPaneTransferPlanner.conflictFlags(TransferConflictPolicy.SKIP_EXISTING)
        )
        assertEquals(
            listOf("--update"),
            DualPaneTransferPlanner.conflictFlags(TransferConflictPolicy.UPDATE_NEWER)
        )
    }

    @Test
    fun planQuickBackupTask_localToRemote_withSelectedSubfolder() {
        val localLoc = PaneLocation(localSource, "/storage/emulated/0/DCIM")
        val remoteLoc = PaneLocation(PaneSource.Remote(webdav), "Backups/Phone")
        val selectedFolder = PaneEntry.Item(
            name = "Camera",
            path = "/storage/emulated/0/DCIM/Camera",
            isDir = true,
            size = 0L,
            modTimeMillis = 0L,
            mimeType = "inode/directory"
        )

        val result = DualPaneTransferPlanner.planQuickBackupTask(localLoc, remoteLoc, selectedFolder)
        assertNull(result.error)
        val draft = result.draft
        assertNotNull(draft)
        assertFalse(draft!!.isRemoteToRemote)
        assertEquals("/storage/emulated/0/DCIM/Camera", draft.localPathField)
        assertEquals("my_webdav", draft.remoteItem.name)
        assertEquals("Backups/Phone", draft.remotePathField)

        val copyTask = draft.buildTask("", BackupStrategyOption.COPY, wifiOnly = true)
        assertEquals(SyncDirectionObject.COPY_LOCAL_TO_REMOTE, copyTask.direction)
        assertTrue(copyTask.wifionly)

        val reversedTask = draft.buildTask("Pull Camera", BackupStrategyOption.SYNC, wifiOnly = false, reverseDirection = true)
        assertEquals("Pull Camera", reversedTask.title)
        assertEquals(SyncDirectionObject.SYNC_REMOTE_TO_LOCAL, reversedTask.direction)

        val bisyncTask = draft.buildTask("", BackupStrategyOption.BISYNC, wifiOnly = false)
        assertEquals(SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL, bisyncTask.direction)
    }

    @Test
    fun planQuickBackupTask_remoteToLocal() {
        val remoteLoc = PaneLocation(PaneSource.Remote(openlist), "Media/Books")
        val localLoc = PaneLocation(localSource, "/storage/emulated/0/Books")

        val result = DualPaneTransferPlanner.planQuickBackupTask(remoteLoc, localLoc)
        assertNull(result.error)
        val draft = result.draft!!
        assertEquals("/storage/emulated/0/Books", draft.localPathField)
        assertEquals("my_openlist", draft.remoteItem.name)
        assertEquals("Media/Books", draft.remotePathField)

        val task = draft.buildTask("", BackupStrategyOption.COPY, wifiOnly = false)
        assertEquals(SyncDirectionObject.COPY_REMOTE_TO_LOCAL, task.direction)

        val reversed = draft.buildTask("", BackupStrategyOption.MOVE, wifiOnly = false, reverseDirection = true)
        assertEquals(SyncDirectionObject.MOVE_LOCAL_TO_REMOTE, reversed.direction)
    }

    @Test
    fun planQuickBackupTask_remoteToRemote_andGuards() {
        val srcRemote = PaneLocation(PaneSource.Remote(webdav), "Docs/2026")
        val dstRemote = PaneLocation(PaneSource.Remote(openlist), "Archive")

        val result = DualPaneTransferPlanner.planQuickBackupTask(srcRemote, dstRemote)
        assertNull(result.error)
        val draft = result.draft!!
        assertTrue(draft.isRemoteToRemote)
        assertEquals("my_webdav:Docs/2026", draft.localPathField)
        assertEquals("my_openlist", draft.remoteItem.name)
        assertEquals("Archive", draft.remotePathField)

        val task = draft.buildTask("", BackupStrategyOption.SYNC, wifiOnly = true)
        assertEquals(SyncDirectionObject.SYNC_LOCAL_TO_REMOTE, task.direction)

        // Local <-> Local should be rejected
        val localA = PaneLocation(localSource, "/storage/emulated/0/A")
        val localB = PaneLocation(localSource, "/storage/emulated/0/B")
        assertEquals(
            QuickBackupValidationError.NO_REMOTE_ENDPOINT,
            DualPaneTransferPlanner.planQuickBackupTask(localA, localB).error
        )

        // Same remote + same path should be rejected
        assertEquals(
            QuickBackupValidationError.SAME_ENDPOINT_AND_PATH,
            DualPaneTransferPlanner.planQuickBackupTask(srcRemote, srcRemote).error
        )

        // SMB server root should be rejected
        val smbRoot = PaneLocation(PaneSource.Remote(smb), "//nas_smb")
        assertEquals(
            QuickBackupValidationError.SMB_SERVER_ROOT_NOT_ALLOWED,
            DualPaneTransferPlanner.planQuickBackupTask(localA, smbRoot).error
        )
    }

    @Test
    fun planQuickBackupTask_bothSidesSelectedFolders_fillsBothLocalAndRemotePaths() {
        val localRoot = PaneLocation(localSource, "/storage/emulated/0")
        val remoteRoot = PaneLocation(PaneSource.Remote(webdav), "//my_webdav")
        val leftFolder = PaneEntry.Item(
            name = "Audiobooks",
            path = "/storage/emulated/0/Audiobooks",
            isDir = true,
            size = 0L,
            modTimeMillis = 0L,
            mimeType = "inode/directory"
        )
        val rightFolder = PaneEntry.Item(
            name = "debug",
            path = "debug",
            isDir = true,
            size = 0L,
            modTimeMillis = 0L,
            mimeType = "inode/directory"
        )

        val result = DualPaneTransferPlanner.planQuickBackupTask(
            sourceLocation = localRoot,
            targetLocation = remoteRoot,
            selectedSourceFolder = leftFolder,
            selectedTargetFolder = rightFolder
        )
        assertNull(result.error)
        val draft = result.draft!!
        assertEquals("/storage/emulated/0/Audiobooks", draft.localPathField)
        assertEquals("my_webdav", draft.remoteItem.name)
        assertEquals("debug", draft.remotePathField)
        assertEquals("Audiobooks → my_webdav/debug", draft.title)

        // Reverse order (Remote active with selected folder -> Local opposite with selected folder)
        val reverseResult = DualPaneTransferPlanner.planQuickBackupTask(
            sourceLocation = remoteRoot,
            targetLocation = localRoot,
            selectedSourceFolder = rightFolder,
            selectedTargetFolder = leftFolder
        )
        assertNull(reverseResult.error)
        val reverseDraft = reverseResult.draft!!
        assertEquals("/storage/emulated/0/Audiobooks", reverseDraft.localPathField)
        assertEquals("debug", reverseDraft.remotePathField)
        assertEquals(
            SyncDirectionObject.COPY_REMOTE_TO_LOCAL,
            reverseDraft.buildTask("", BackupStrategyOption.COPY, wifiOnly = false).direction
        )
    }
}
