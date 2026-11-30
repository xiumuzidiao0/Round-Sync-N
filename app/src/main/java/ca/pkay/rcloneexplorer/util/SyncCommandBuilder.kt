package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.Items.FilterEntry
import ca.pkay.rcloneexplorer.Items.SyncDirectionObject
import ca.pkay.rcloneexplorer.Items.Task
import java.io.File

enum class BackupDirValidationError {
    REMOTE_SPEC_NOT_ALLOWED_FOR_LOCAL_DEST,
    OVERLAPS_SYNC_FOLDER,
    UNRESOLVABLE_LOCAL_PATH
}

object SyncCommandBuilder {

    private val BWLIMIT_TOKEN_REGEX = Regex("^[0-9]+(\\.[0-9]+)?[KkMmGgTtBb]?(/[0-9]+(\\.[0-9]+)?[KkMmGgTtBb]?)?$")

    @JvmStatic
    fun normalizeBwLimit(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "0" || trimmed.equals("off", ignoreCase = true)) {
            return ""
        }
        return if (trimmed.startsWith("-")) "" else trimmed
    }

    @JvmStatic
    fun isValidBwLimit(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith("-")) return false
        val norm = normalizeBwLimit(trimmed)
        if (norm.isEmpty()) return true
        val parts = norm.split(':')
        if (parts.size > 2) return false
        return parts.all { part ->
            val clean = part.trim()
            clean.isNotEmpty() && BWLIMIT_TOKEN_REGEX.matches(clean)
        }
    }

    @JvmStatic
    fun isExplicitLocalAbsolutePath(path: String): Boolean {
        val trimmed = path.trim()
        return trimmed.startsWith("/storage/") ||
            trimmed.startsWith("/sdcard/") ||
            trimmed.startsWith("/mnt/") ||
            trimmed.startsWith("/data/")
    }

    @JvmStatic
    fun resolveRemoteBackupDir(
        remoteName: String,
        localRemotePath: String,
        rawBackupDir: String
    ): String {
        val trimmed = rawBackupDir.trim()
        if (trimmed.isEmpty()) {
            return ""
        }
        if (trimmed.contains(":")) {
            return trimmed
        }
        val cleanSub = if (localRemotePath.isEmpty() || localRemotePath.endsWith("/")) {
            trimmed.trimStart('/')
        } else {
            "/" + trimmed.trimStart('/')
        }
        return "$remoteName:$localRemotePath$cleanSub"
    }

    @JvmStatic
    fun resolveLocalBackupDir(localPath: String, rawBackupDir: String): String {
        val trimmed = rawBackupDir.trim()
        if (trimmed.isEmpty() || trimmed.contains(":")) {
            return ""
        }
        if (isExplicitLocalAbsolutePath(trimmed)) {
            return trimmed.trimEnd('/').ifEmpty { trimmed }
        }
        val cleanRel = trimmed.trim('/')
        if (cleanRel.isEmpty()) {
            return ""
        }
        val normalizedLocal = localPath.trim().trimEnd('/')
        if (normalizedLocal.isEmpty()) {
            return ""
        }
        val parent = File(normalizedLocal).parent?.trimEnd('/') ?: return ""
        if (parent.isEmpty()) {
            return ""
        }
        return "$parent/$cleanRel"
    }

    @JvmStatic
    fun pathsOverlap(pathA: String, pathB: String): Boolean {
        val aTrim = pathA.trim()
        val bTrim = pathB.trim()
        if (aTrim.isEmpty() || bTrim.isEmpty()) {
            return false
        }
        val aColon = aTrim.indexOf(':')
        val bColon = bTrim.indexOf(':')
        if ((aColon >= 0) != (bColon >= 0)) {
            return false
        }
        if (aColon >= 0) {
            val remoteA = aTrim.substring(0, aColon)
            val remoteB = bTrim.substring(0, bColon)
            if (remoteA != remoteB) {
                return false
            }
            val innerA = aTrim.substring(aColon + 1).trim('/')
            val innerB = bTrim.substring(bColon + 1).trim('/')
            return innerA == innerB ||
                innerA.isEmpty() ||
                innerB.isEmpty() ||
                innerA.startsWith("$innerB/") ||
                innerB.startsWith("$innerA/")
        }

        val normA = aTrim.trimEnd('/').ifEmpty { "/" }
        val normB = bTrim.trimEnd('/').ifEmpty { "/" }
        return normA == normB ||
            normA == "/" ||
            normB == "/" ||
            normA.startsWith("$normB/") ||
            normB.startsWith("$normA/")
    }

    @JvmStatic
    fun validateBackupDir(
        direction: Int,
        remoteName: String,
        localRemotePath: String,
        remoteSection: String,
        localPath: String,
        rawBackupDir: String
    ): BackupDirValidationError? {
        val trimmed = rawBackupDir.trim()
        if (trimmed.isEmpty()) {
            return null
        }

        if (SyncDirectionObject.isBidirectional(direction)) {
            if (trimmed.contains(":")) {
                return if (pathsOverlap(trimmed, remoteSection)) {
                    BackupDirValidationError.OVERLAPS_SYNC_FOLDER
                } else {
                    null
                }
            }
            if (isExplicitLocalAbsolutePath(trimmed)) {
                return if (pathsOverlap(trimmed, localPath)) {
                    BackupDirValidationError.OVERLAPS_SYNC_FOLDER
                } else {
                    null
                }
            }
            val localBackup = resolveLocalBackupDir(localPath, trimmed)
            val remoteBackup = resolveRemoteBackupDir(remoteName, localRemotePath, trimmed)
            if (localBackup.isNotEmpty() && pathsOverlap(localBackup, localPath)) {
                return BackupDirValidationError.OVERLAPS_SYNC_FOLDER
            }
            if (remoteBackup.isNotEmpty() && pathsOverlap(remoteBackup, remoteSection)) {
                return BackupDirValidationError.OVERLAPS_SYNC_FOLDER
            }
            return null
        }

        if (SyncDirectionObject.isRemoteSource(direction)) {
            if (localPath.contains(":")) {
                val destRemote = localPath.substringBefore(":")
                val destInner = localPath.substringAfter(":")
                val remoteBackup = if (trimmed.contains(":")) {
                    trimmed
                } else {
                    resolveRemoteBackupDir(destRemote, destInner, trimmed)
                }
                return if (pathsOverlap(remoteBackup, localPath)) {
                    BackupDirValidationError.OVERLAPS_SYNC_FOLDER
                } else {
                    null
                }
            }
            if (trimmed.contains(":")) {
                return BackupDirValidationError.REMOTE_SPEC_NOT_ALLOWED_FOR_LOCAL_DEST
            }
            val localBackup = resolveLocalBackupDir(localPath, trimmed)
            if (localBackup.isEmpty()) {
                return BackupDirValidationError.UNRESOLVABLE_LOCAL_PATH
            }
            if (pathsOverlap(localBackup, localPath)) {
                return BackupDirValidationError.OVERLAPS_SYNC_FOLDER
            }
            return null
        }

        val remoteBackup = resolveRemoteBackupDir(remoteName, localRemotePath, trimmed)
        if (pathsOverlap(remoteBackup, remoteSection)) {
            return BackupDirValidationError.OVERLAPS_SYNC_FOLDER
        }
        return null
    }

    @JvmStatic
    @JvmOverloads
    fun buildSyncArgs(
        remoteName: String,
        localRemotePath: String,
        remoteSection: String,
        localPath: String,
        task: Task,
        filters: List<FilterEntry>,
        forceDryRun: Boolean = false,
        bisyncWorkDir: String? = null,
        bisyncNeedsResync: Boolean = false,
        bisyncFiltersFile: String? = null
    ): List<String>? {
        val transfers = task.transfers.coerceIn(1, 32)
        val isDryRun = task.dryRun || forceDryRun

        val commonParams = ArrayList<String>()
        commonParams.add("--transfers")
        commonParams.add(transfers.toString())
        commonParams.add("--stats=1s")
        commonParams.add("--stats-log-level")
        commonParams.add("NOTICE")
        commonParams.add("--use-json-log")

        if (task.md5sum) {
            commonParams.add("--checksum")
        }
        val normalizedBw = normalizeBwLimit(task.bwLimit)
        if (normalizedBw.isNotEmpty() && isValidBwLimit(normalizedBw)) {
            commonParams.add("--bwlimit")
            commonParams.add(normalizedBw)
        }
        if (isDryRun) {
            commonParams.add("--dry-run")
        }

        val args = ArrayList<String>()

        if (SyncDirectionObject.isBidirectional(task.direction)) {
            args.add("bisync")
            args.add(localPath)
            args.add(remoteSection)
            args.addAll(commonParams)
            args.add("--resilient")
            args.add("--recover")

            if (!bisyncWorkDir.isNullOrBlank()) {
                args.add("--workdir")
                args.add(bisyncWorkDir)
            }

            val resolvedConflict = task.conflictResolve
                .takeIf { it in Task.CONFLICT_RESOLVE_VALUES }
                ?: Task.CONFLICT_RESOLVE_NONE
            args.add("--conflict-resolve")
            args.add(resolvedConflict)

            val resolvedLoser = task.conflictLoser
                .takeIf { it in Task.CONFLICT_LOSER_VALUES }
                ?: Task.CONFLICT_LOSER_NUM
            args.add("--conflict-loser")
            args.add(resolvedLoser)

            if (bisyncNeedsResync) {
                args.add("--resync")
                if (resolvedConflict != Task.CONFLICT_RESOLVE_NONE) {
                    args.add("--resync-mode")
                    args.add(resolvedConflict)
                }
            }

            if (!bisyncFiltersFile.isNullOrBlank()) {
                args.add("--filters-file")
                args.add(bisyncFiltersFile)
            }

            val trimmedBackup = task.backupDir.trim()
            if (trimmedBackup.isNotEmpty()) {
                when {
                    trimmedBackup.contains(":") -> {
                        args.add("--backup-dir2")
                        args.add(trimmedBackup)
                    }
                    isExplicitLocalAbsolutePath(trimmedBackup) -> {
                        args.add("--backup-dir1")
                        args.add(trimmedBackup.trimEnd('/').ifEmpty { trimmedBackup })
                    }
                    else -> {
                        val localBackup = resolveLocalBackupDir(localPath, trimmedBackup)
                        if (localBackup.isNotEmpty() && !pathsOverlap(localBackup, localPath)) {
                            args.add("--backup-dir1")
                            args.add(localBackup)
                        }
                        val remoteBackup = resolveRemoteBackupDir(remoteName, localRemotePath, trimmedBackup)
                        if (remoteBackup.isNotEmpty() && !pathsOverlap(remoteBackup, remoteSection)) {
                            args.add("--backup-dir2")
                            args.add(remoteBackup)
                        }
                    }
                }
            }
            return args
        }

        when (task.direction) {
            SyncDirectionObject.SYNC_LOCAL_TO_REMOTE -> {
                args.add("sync")
                args.add(localPath)
                args.add(remoteSection)
            }
            SyncDirectionObject.SYNC_REMOTE_TO_LOCAL -> {
                args.add("sync")
                args.add(remoteSection)
                args.add(localPath)
            }
            SyncDirectionObject.COPY_LOCAL_TO_REMOTE -> {
                args.add("copy")
                args.add(localPath)
                args.add(remoteSection)
            }
            SyncDirectionObject.COPY_REMOTE_TO_LOCAL -> {
                args.add("copy")
                args.add(remoteSection)
                args.add(localPath)
            }
            SyncDirectionObject.MOVE_LOCAL_TO_REMOTE -> {
                args.add("move")
                args.add(localPath)
                args.add(remoteSection)
            }
            SyncDirectionObject.MOVE_REMOTE_TO_LOCAL -> {
                args.add("move")
                args.add(remoteSection)
                args.add(localPath)
            }
            else -> return null
        }

        args.addAll(commonParams)

        when (task.overwriteMode) {
            Task.OVERWRITE_UPDATE_NEWER -> args.add("--update")
            Task.OVERWRITE_IGNORE_EXISTING -> args.add("--ignore-existing")
        }

        if (task.deleteExcluded) {
            args.add("--delete-excluded")
        }

        for (filter in filters) {
            args.add("--filter")
            args.add((if (filter.filterType == FilterEntry.FILTER_INCLUDE) "+ " else "- ") + filter.filter)
        }

        val trimmedBackup = task.backupDir.trim()
        if (trimmedBackup.isNotEmpty()) {
            val resolvedBackup = when {
                SyncDirectionObject.isLocalSource(task.direction) -> {
                    resolveRemoteBackupDir(remoteName, localRemotePath, trimmedBackup)
                }
                localPath.contains(":") -> {
                    val destRemote = localPath.substringBefore(":")
                    val destInner = localPath.substringAfter(":")
                    resolveRemoteBackupDir(destRemote, destInner, trimmedBackup)
                }
                else -> {
                    resolveLocalBackupDir(localPath, trimmedBackup)
                }
            }
            if (resolvedBackup.isNotEmpty()) {
                args.add("--backup-dir")
                args.add(resolvedBackup)
            }
        }

        return args
    }
}
