package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.Items.FilterEntry
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject
import ca.pkay.rcloneexplorer.Items.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCommandBuilderTest {

    @Test
    fun syncDirectionSpinnerRoundTripCoversAllSevenModesAndLegacyInitial() {
        val expectedOrder = listOf(
            SyncDirectionObject.SYNC_LOCAL_TO_REMOTE,
            SyncDirectionObject.SYNC_REMOTE_TO_LOCAL,
            SyncDirectionObject.COPY_LOCAL_TO_REMOTE,
            SyncDirectionObject.COPY_REMOTE_TO_LOCAL,
            SyncDirectionObject.MOVE_LOCAL_TO_REMOTE,
            SyncDirectionObject.MOVE_REMOTE_TO_LOCAL,
            SyncDirectionObject.SYNC_BIDIRECTIONAL
        )
        for ((index, dir) in expectedOrder.withIndex()) {
            assertEquals(dir, SyncDirectionObject.directionFromSpinnerPosition(index))
            assertEquals(index, SyncDirectionObject.spinnerPositionFromDirection(dir))
        }
        assertEquals(6, SyncDirectionObject.spinnerPositionFromDirection(SyncDirectionObject.SYNC_BIDIRECTIONAL_INITIAL))
        assertEquals(SyncDirectionObject.SYNC_LOCAL_TO_REMOTE, SyncDirectionObject.directionFromSpinnerPosition(-1))
        assertEquals(SyncDirectionObject.SYNC_LOCAL_TO_REMOTE, SyncDirectionObject.directionFromSpinnerPosition(99))
    }

    @Test
    fun buildSyncArgsSupportsSyncCopyMoveAndOverwritePolicies() {
        val task = Task(1L).apply {
            remoteId = "alist"
            localPath = "/storage/emulated/0/Photos"
            remotePath = "Photos"
            direction = SyncDirectionObject.MOVE_LOCAL_TO_REMOTE
            md5sum = true
            deleteExcluded = true
            overwriteMode = Task.OVERWRITE_UPDATE_NEWER
            transfers = 4
            dryRun = false
            backupDir = "/_trash"
        }
        val filters = listOf(
            FilterEntry(FilterEntry.FILTER_EXCLUDE, "*.tmp"),
            FilterEntry(FilterEntry.FILTER_INCLUDE, "*.jpg")
        )

        val moveArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "alist",
            localRemotePath = "",
            remoteSection = "alist:Photos",
            localPath = "/storage/emulated/0/Photos",
            task = task,
            filters = filters,
            forceDryRun = true
        )!!

        assertEquals("move", moveArgs[0])
        assertEquals("/storage/emulated/0/Photos", moveArgs[1])
        assertEquals("alist:Photos", moveArgs[2])
        assertTrue(moveArgs.contains("--transfers"))
        assertEquals("4", moveArgs[moveArgs.indexOf("--transfers") + 1])
        assertTrue(moveArgs.contains("--checksum"))
        assertTrue(moveArgs.contains("--dry-run"))
        assertTrue(moveArgs.contains("--update"))
        assertFalse(moveArgs.contains("--ignore-existing"))
        assertTrue(moveArgs.contains("--delete-excluded"))
        assertEquals("alist:_trash", moveArgs[moveArgs.indexOf("--backup-dir") + 1])
        assertTrue(moveArgs.contains("- *.tmp"))
        assertTrue(moveArgs.contains("+ *.jpg"))

        task.direction = SyncDirectionObject.MOVE_REMOTE_TO_LOCAL
        task.overwriteMode = Task.OVERWRITE_IGNORE_EXISTING
        task.dryRun = false
        task.transfers = 99
        task.backupDir = "_trash"

        val moveDownRelativeTrashArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "alist",
            localRemotePath = "",
            remoteSection = "alist:Photos",
            localPath = "/storage/emulated/0/Photos",
            task = task,
            filters = emptyList(),
            forceDryRun = false
        )!!
        assertEquals("/storage/emulated/0/_trash", moveDownRelativeTrashArgs[moveDownRelativeTrashArgs.indexOf("--backup-dir") + 1])

        task.backupDir = "/storage/emulated/0/Trash"
        val moveDownArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "alist",
            localRemotePath = "",
            remoteSection = "alist:Photos",
            localPath = "/storage/emulated/0/Photos",
            task = task,
            filters = emptyList(),
            forceDryRun = false
        )!!
        assertEquals("move", moveDownArgs[0])
        assertEquals("alist:Photos", moveDownArgs[1])
        assertEquals("/storage/emulated/0/Photos", moveDownArgs[2])
        assertEquals("32", moveDownArgs[moveDownArgs.indexOf("--transfers") + 1])
        assertFalse(moveDownArgs.contains("--dry-run"))
        assertTrue(moveDownArgs.contains("--ignore-existing"))
        assertEquals("/storage/emulated/0/Trash", moveDownArgs[moveDownArgs.indexOf("--backup-dir") + 1])

        task.direction = SyncDirectionObject.COPY_LOCAL_TO_REMOTE
        val copyArgs = SyncCommandBuilder.buildSyncArgs("alist", "", "alist:Photos", "/local", task, emptyList())!!
        assertEquals("copy", copyArgs[0])

        task.direction = 999
        assertNull(SyncCommandBuilder.buildSyncArgs("alist", "", "alist:Photos", "/local", task, emptyList()))
    }

    @Test
    fun buildSyncArgsSupportsBisyncInitialResyncAndConflictPolicies() {
        val task = Task(42L).apply {
            remoteId = "gdrive"
            localPath = "/storage/emulated/0/Docs"
            remotePath = "Docs"
            direction = SyncDirectionObject.SYNC_BIDIRECTIONAL
            conflictResolve = Task.CONFLICT_RESOLVE_NEWER
            conflictLoser = Task.CONFLICT_LOSER_PATHNAME
            transfers = 8
            backupDir = "remote_trash"
        }

        val initialArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "gdrive",
            localRemotePath = "",
            remoteSection = "gdrive:Docs",
            localPath = "/storage/emulated/0/Docs",
            task = task,
            filters = emptyList(),
            forceDryRun = false,
            bisyncWorkDir = "/data/user/0/app/files/bisync/task_42",
            bisyncNeedsResync = true,
            bisyncFiltersFile = "/data/user/0/app/files/bisync/task_42/filters.txt"
        )!!

        assertEquals("bisync", initialArgs[0])
        assertEquals("/storage/emulated/0/Docs", initialArgs[1])
        assertEquals("gdrive:Docs", initialArgs[2])
        assertTrue(initialArgs.contains("--resilient"))
        assertTrue(initialArgs.contains("--recover"))
        assertEquals("/data/user/0/app/files/bisync/task_42", initialArgs[initialArgs.indexOf("--workdir") + 1])
        assertEquals("newer", initialArgs[initialArgs.indexOf("--conflict-resolve") + 1])
        assertEquals("pathname", initialArgs[initialArgs.indexOf("--conflict-loser") + 1])
        assertTrue(initialArgs.contains("--resync"))
        assertEquals("newer", initialArgs[initialArgs.indexOf("--resync-mode") + 1])
        assertEquals("/data/user/0/app/files/bisync/task_42/filters.txt", initialArgs[initialArgs.indexOf("--filters-file") + 1])
        assertEquals("/storage/emulated/0/remote_trash", initialArgs[initialArgs.indexOf("--backup-dir1") + 1])
        assertEquals("gdrive:remote_trash", initialArgs[initialArgs.indexOf("--backup-dir2") + 1])

        task.backupDir = "gdrive:ArchiveTrash"
        val remoteOnlyTrashArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "gdrive",
            localRemotePath = "",
            remoteSection = "gdrive:Docs",
            localPath = "/storage/emulated/0/Docs",
            task = task,
            filters = emptyList(),
            forceDryRun = false,
            bisyncWorkDir = "/data/user/0/app/files/bisync/task_42",
            bisyncNeedsResync = false,
            bisyncFiltersFile = null
        )!!
        assertFalse(remoteOnlyTrashArgs.contains("--backup-dir1"))
        assertEquals("gdrive:ArchiveTrash", remoteOnlyTrashArgs[remoteOnlyTrashArgs.indexOf("--backup-dir2") + 1])

        task.backupDir = "/storage/emulated/0/DocsTrash"
        task.conflictResolve = Task.CONFLICT_RESOLVE_NONE
        val repeatArgs = SyncCommandBuilder.buildSyncArgs(
            remoteName = "gdrive",
            localRemotePath = "",
            remoteSection = "gdrive:Docs",
            localPath = "/storage/emulated/0/Docs",
            task = task,
            filters = emptyList(),
            forceDryRun = false,
            bisyncWorkDir = "/data/user/0/app/files/bisync/task_42",
            bisyncNeedsResync = false,
            bisyncFiltersFile = null
        )!!

        assertNotNull(repeatArgs)
        assertFalse(repeatArgs.contains("--resync"))
        assertFalse(repeatArgs.contains("--resync-mode"))
        assertFalse(repeatArgs.contains("--filters-file"))
        assertEquals("/storage/emulated/0/DocsTrash", repeatArgs[repeatArgs.indexOf("--backup-dir1") + 1])
        assertFalse(repeatArgs.contains("--backup-dir2"))
    }

    @Test
    fun pathsOverlapAndBackupDirValidationCatchUnsafeConfigs() {
        assertTrue(SyncCommandBuilder.pathsOverlap("/storage/emulated/0/Docs", "/storage/emulated/0/Docs/_trash"))
        assertFalse(SyncCommandBuilder.pathsOverlap("/storage/emulated/0/Docs", "/storage/emulated/0/Docs2"))
        assertTrue(SyncCommandBuilder.pathsOverlap("gdrive:", "gdrive:_trash"))
        assertFalse(SyncCommandBuilder.pathsOverlap("gdrive:Docs", "gdrive:_trash"))

        assertEquals(
            BackupDirValidationError.REMOTE_SPEC_NOT_ALLOWED_FOR_LOCAL_DEST,
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.MOVE_REMOTE_TO_LOCAL,
                "alist",
                "",
                "alist:Photos",
                "/storage/emulated/0/Photos",
                "alist:_trash"
            )
        )
        assertEquals(
            BackupDirValidationError.OVERLAPS_SYNC_FOLDER,
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.SYNC_LOCAL_TO_REMOTE,
                "alist",
                "",
                "alist:Photos",
                "/storage/emulated/0/Photos",
                "Photos/_trash"
            )
        )
        assertEquals(
            BackupDirValidationError.OVERLAPS_SYNC_FOLDER,
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.SYNC_BIDIRECTIONAL,
                "gdrive",
                "",
                "gdrive:",
                "/storage/emulated/0/Docs",
                "_trash"
            )
        )
        assertNull(
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.SYNC_BIDIRECTIONAL,
                "gdrive",
                "",
                "gdrive:Docs",
                "/storage/emulated/0/Docs",
                "_trash"
            )
        )
    }

    @Test
    fun bwLimitNormalizationValidationAndArgsEmissionWorkCorrectly() {
        assertEquals("", SyncCommandBuilder.normalizeBwLimit(""))
        assertEquals("", SyncCommandBuilder.normalizeBwLimit("0"))
        assertEquals("", SyncCommandBuilder.normalizeBwLimit("OFF"))
        assertEquals("", SyncCommandBuilder.normalizeBwLimit("-5M"))
        assertEquals("5M", SyncCommandBuilder.normalizeBwLimit(" 5M "))
        assertEquals("5M:10M", SyncCommandBuilder.normalizeBwLimit("5M:10M"))

        assertTrue(SyncCommandBuilder.isValidBwLimit(""))
        assertTrue(SyncCommandBuilder.isValidBwLimit("0"))
        assertTrue(SyncCommandBuilder.isValidBwLimit("off"))
        assertTrue(SyncCommandBuilder.isValidBwLimit("5M"))
        assertTrue(SyncCommandBuilder.isValidBwLimit("500K"))
        assertTrue(SyncCommandBuilder.isValidBwLimit("1.5M"))
        assertTrue(SyncCommandBuilder.isValidBwLimit("5M:10M"))

        assertFalse(SyncCommandBuilder.isValidBwLimit("-5M"))
        assertFalse(SyncCommandBuilder.isValidBwLimit("abc"))
        assertFalse(SyncCommandBuilder.isValidBwLimit("5M:10M:2M"))
        assertFalse(SyncCommandBuilder.isValidBwLimit("5M:"))

        val task = Task(88L).apply {
            remoteId = "alist"
            localPath = "/storage/emulated/0/Sync"
            remotePath = "Sync"
            direction = SyncDirectionObject.COPY_LOCAL_TO_REMOTE
            bwLimit = "5M:10M"
        }
        val limitedArgs = SyncCommandBuilder.buildSyncArgs("alist", "", "alist:Sync", "/storage/emulated/0/Sync", task, emptyList())!!
        assertTrue(limitedArgs.contains("--bwlimit"))
        assertEquals("5M:10M", limitedArgs[limitedArgs.indexOf("--bwlimit") + 1])

        task.bwLimit = "0"
        val unlimitedArgs = SyncCommandBuilder.buildSyncArgs("alist", "", "alist:Sync", "/storage/emulated/0/Sync", task, emptyList())!!
        assertFalse(unlimitedArgs.contains("--bwlimit"))
    }

    @Test
    fun validateBackupDirAndBuildSyncArgsSupportCloudToCloudEndpoints() {
        assertNull(
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.COPY_REMOTE_TO_LOCAL,
                "gdrive",
                "",
                "gdrive:Backup",
                "openlist:Source",
                "openlist:_trash"
            )
        )
        assertEquals(
            BackupDirValidationError.OVERLAPS_SYNC_FOLDER,
            SyncCommandBuilder.validateBackupDir(
                SyncDirectionObject.SYNC_REMOTE_TO_LOCAL,
                "gdrive",
                "",
                "gdrive:Backup",
                "openlist:Source",
                "_trash"
            )
        )

        val task = Task(99L).apply {
            remoteId = "gdrive"
            localPath = "openlist:Source"
            remotePath = "Backup"
            direction = SyncDirectionObject.SYNC_REMOTE_TO_LOCAL
            backupDir = "openlist:_trash"
            bwLimit = "2M"
        }
        val args = SyncCommandBuilder.buildSyncArgs("gdrive", "", "gdrive:Backup", "openlist:Source", task, emptyList())!!
        assertEquals("sync", args[0])
        assertEquals("gdrive:Backup", args[1])
        assertEquals("openlist:Source", args[2])
        assertEquals("openlist:_trash", args[args.indexOf("--backup-dir") + 1])
        assertEquals("2M", args[args.indexOf("--bwlimit") + 1])
    }
}
