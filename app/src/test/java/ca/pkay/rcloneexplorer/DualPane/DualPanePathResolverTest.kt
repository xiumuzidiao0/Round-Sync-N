package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.RemoteItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DualPanePathResolverTest {

    private val localSource = PaneSource.Local("/storage/emulated/0", "Internal")
    private val webdavRemote = RemoteItem("nas_dav", RemoteItem.WEBDAV, "webdav")
    private val smbRemote = RemoteItem("home_smb", RemoteItem.SMB, "smb")
    private val localRemote = RemoteItem("my_local", RemoteItem.LOCAL, "local")

    @Test
    fun parentLocation_localAndRootClamping() {
        val sub = PaneLocation(localSource, "/storage/emulated/0/Download/Docs")
        val parent = DualPanePathResolver.parentLocation(sub)
        assertEquals("/storage/emulated/0/Download", parent?.path)

        val topChild = PaneLocation(localSource, "/storage/emulated/0/Download")
        assertEquals("/storage/emulated/0", DualPanePathResolver.parentLocation(topChild)?.path)

        val root = PaneLocation(localSource, "/storage/emulated/0")
        assertNull(DualPanePathResolver.parentLocation(root))
    }

    @Test
    fun parentLocation_remoteNormalAndStartAtRoot() {
        val deep = PaneLocation(PaneSource.Remote(webdavRemote), "Photos/2026/Trips")
        assertEquals("Photos/2026", DualPanePathResolver.parentLocation(deep)?.path)

        val firstLevel = PaneLocation(PaneSource.Remote(webdavRemote), "Photos")
        assertEquals("//nas_dav", DualPanePathResolver.parentLocation(firstLevel)?.path)

        val root = PaneLocation(PaneSource.Remote(webdavRemote), "//nas_dav")
        assertNull(DualPanePathResolver.parentLocation(root))

        val sftpSub = PaneLocation(PaneSource.Remote(webdavRemote), "/var/www", startAtRoot = true)
        assertEquals("/var", DualPanePathResolver.parentLocation(sftpSub)?.path)

        val sftpTop = PaneLocation(PaneSource.Remote(webdavRemote), "/var", startAtRoot = true)
        assertEquals("/", DualPanePathResolver.parentLocation(sftpTop)?.path)

        val sftpRoot = PaneLocation(PaneSource.Remote(webdavRemote), "/", startAtRoot = true)
        assertNull(DualPanePathResolver.parentLocation(sftpRoot))
    }

    @Test
    fun childPath_andRcloneSpecs() {
        val localLoc = PaneLocation(localSource, "/storage/emulated/0/Music")
        assertEquals("/storage/emulated/0/Music/New", DualPanePathResolver.childPath(localLoc, "New"))

        val davRoot = PaneLocation(PaneSource.Remote(webdavRemote), "//nas_dav")
        assertEquals("Backup", DualPanePathResolver.childPath(davRoot, "Backup"))
        assertEquals("nas_dav:", DualPanePathResolver.toRcloneSpec(davRoot))

        val davSub = PaneLocation(PaneSource.Remote(webdavRemote), "Backup")
        val fileEntry = PaneEntry.Item("a.txt", "Backup/a.txt", false, 100L, 0L, "text/plain")
        assertEquals("nas_dav:Backup/a.txt", DualPanePathResolver.toRcloneSpec(davSub, fileEntry))
        assertEquals(
            "/storage/emulated/0/Music/a.txt",
            DualPanePathResolver.buildTargetSpecForEntry(localLoc, fileEntry)
        )
        assertEquals(
            "nas_dav:Backup/copy_a.txt",
            DualPanePathResolver.buildTargetSpecForEntry(davSub, fileEntry, overrideName = "copy_a.txt")
        )

        val localRemoteLoc = PaneLocation(PaneSource.Remote(localRemote), "DCIM")
        assertEquals(
            "my_local:/storage/emulated/0/DCIM",
            DualPanePathResolver.toRcloneSpec(localRemoteLoc, null, "/storage/emulated/0")
        )
    }

    @Test
    fun validateTransferTarget_catchesGuards() {
        val localDir = PaneLocation(localSource, "/storage/emulated/0/Work")
        val localSub = PaneLocation(localSource, "/storage/emulated/0/Work/Sub/Inner")
        val dirEntry = PaneEntry.Item("Sub", "/storage/emulated/0/Work/Sub", true, 0L, 0L, "inode/directory")
        val fileEntry = PaneEntry.Item("doc.pdf", "/storage/emulated/0/Work/doc.pdf", false, 10L, 0L, "application/pdf")

        assertEquals(
            TransferValidationError.EMPTY_SELECTION,
            DualPanePathResolver.validateTransferTarget(emptyList(), localDir, localSub, false)
        )
        assertEquals(
            TransferValidationError.SAME_DIRECTORY_MOVE,
            DualPanePathResolver.validateTransferTarget(listOf(fileEntry), localDir, localDir, true)
        )
        assertNull(
            DualPanePathResolver.validateTransferTarget(listOf(fileEntry), localDir, localDir, false)
        )
        assertEquals(
            TransferValidationError.SOURCE_CONTAINS_TARGET,
            DualPanePathResolver.validateTransferTarget(listOf(dirEntry), localDir, localSub, false)
        )

        val smbRoot = PaneLocation(PaneSource.Remote(smbRemote), "//home_smb")
        assertEquals(
            TransferValidationError.TARGET_IS_SMB_SERVER_ROOT,
            DualPanePathResolver.validateTransferTarget(listOf(fileEntry), localDir, smbRoot, false)
        )

        val smbShare = PaneLocation(PaneSource.Remote(smbRemote), "share1/docs")
        assertNull(
            DualPanePathResolver.validateTransferTarget(listOf(fileEntry), localDir, smbShare, false)
        )
    }

    @Test
    fun suggestDuplicateName_avoidsCollisions() {
        assertEquals(
            "photo (1).jpg",
            DualPanePathResolver.suggestDuplicateName("photo.jpg", false, setOf("photo.jpg"))
        )
        assertEquals(
            "photo (2).jpg",
            DualPanePathResolver.suggestDuplicateName("photo.jpg", false, setOf("photo.jpg", "photo (1).jpg"))
        )
        assertEquals(
            "archive.v1 (1)",
            DualPanePathResolver.suggestDuplicateName("archive.v1", true, setOf("archive.v1"))
        )
    }

    @Test
    fun formatHumanSize_formatsUnits() {
        assertEquals("512 B", DualPanePathResolver.formatHumanSize(512L))
        assertEquals("1.5 KB", DualPanePathResolver.formatHumanSize(1536L))
        assertEquals("2.0 MB", DualPanePathResolver.formatHumanSize(2L * 1024L * 1024L))
    }
}
