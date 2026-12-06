package ca.pkay.rcloneexplorer.DualPane

import android.content.Context
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.preference.PreferenceManager
import ca.pkay.rcloneexplorer.Items.FileItem
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.RemoteConfig.SmbConfigUtils
import java.io.File
import java.util.Locale

/**
 * Unified read/write storage repository for Dual-Pane browsing across both local filesystems and rclone remotes.
 */
class PaneStorageRepository(private val context: Context) {

    private val appContext = context.applicationContext
    private val rclone = Rclone(appContext)

    companion object {
        private val FEATURED_REMOTE_TYPES = mapOf(
            "webdav" to 0,
            "smb" to 1,
            "openlist" to 2,
            "ftp" to 3,
            "sftp" to 4
        )
    }

    data class FolderStats(
        val totalBytes: Long,
        val fileCount: Long,
        val folderCount: Long
    )

    fun computeFolderStats(
        location: PaneLocation,
        entries: List<PaneEntry.Item>,
        isCancelled: () -> Boolean
    ): Result<FolderStats> {
        return try {
            var totalBytes = 0L
            var fileCount = 0L
            var folderCount = 0L

            when (val src = location.source) {
                is PaneSource.Local -> {
                    fun walk(f: File) {
                        if (isCancelled()) return
                        if (f.isDirectory) {
                            folderCount++
                            val children = f.listFiles() ?: return
                            for (child in children) {
                                walk(child)
                            }
                        } else if (f.isFile) {
                            fileCount++
                            totalBytes += f.length().coerceAtLeast(0L)
                        }
                    }
                    for (entry in entries) {
                        if (isCancelled()) break
                        val f = entry.rawLocalFile ?: File(entry.path)
                        if (f.isDirectory) {
                            val children = f.listFiles()
                            if (children != null) {
                                for (child in children) walk(child)
                            }
                        } else if (f.isFile) {
                            fileCount++
                            totalBytes += f.length().coerceAtLeast(0L)
                        }
                    }
                }
                is PaneSource.Remote -> {
                    val localPrefix = getLocalRemotePrefix(src.remoteItem)
                    for (entry in entries) {
                        if (isCancelled()) break
                        if (entry.isDir) {
                            val spec = DualPanePathResolver.toRcloneSpec(location, entry, localPrefix)
                            val res = rclone.sizeRemoteSpec(spec)
                                ?: return Result.failure(IllegalStateException("rclone size failed"))
                            fileCount += res[0]
                            totalBytes += res[1]
                        } else {
                            fileCount++
                            totalBytes += entry.size.coerceAtLeast(0L)
                        }
                    }
                }
            }
            Result.success(FolderStats(totalBytes, fileCount, folderCount))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getLocalVolumes(): List<PaneSource.Local> {
        val result = ArrayList<PaneSource.Local>()
        val seen = HashSet<String>()

        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists()) {
            val rootPath = primary.absolutePath
            seen.add(rootPath)
            result.add(
                PaneSource.Local(
                    volumeRoot = rootPath,
                    displayName = appContext.getString(R.string.dual_pane_internal_storage)
                )
            )
        }

        val externalDirs = appContext.getExternalFilesDirs(null)
        var sdIndex = 1
        for (dir in externalDirs) {
            if (dir == null) continue
            val abs = dir.absolutePath
            val androidIdx = abs.indexOf("/Android/")
            val volumeRoot = if (androidIdx > 0) abs.substring(0, androidIdx) else abs
            val rootFile = File(volumeRoot)
            if (seen.add(volumeRoot) && rootFile.exists() && rootFile.canRead()) {
                val label = if (sdIndex == 1) {
                    appContext.getString(R.string.dual_pane_sd_card)
                } else {
                    "${appContext.getString(R.string.dual_pane_sd_card)} $sdIndex"
                }
                sdIndex++
                result.add(PaneSource.Local(volumeRoot = volumeRoot, displayName = label))
            }
        }

        if (result.isEmpty()) {
            result.add(
                PaneSource.Local(
                    volumeRoot = "/storage/emulated/0",
                    displayName = appContext.getString(R.string.dual_pane_internal_storage)
                )
            )
        }
        return result
    }

    fun getConfiguredRemotes(): List<RemoteItem> {
        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(appContext)
        val hiddenRemotes = sharedPreferences.getStringSet(
            appContext.getString(R.string.shared_preferences_hidden_remotes),
            emptySet()
        ) ?: emptySet()
        val remotes = rclone.remotes
            .filterNot { hiddenRemotes.contains(it.name) }
            .toMutableList()
        RemoteItem.prepareDisplay(appContext, remotes)
        return remotes.sortedWith(
            compareBy<RemoteItem> { !it.isPinned }
                .thenBy { FEATURED_REMOTE_TYPES[it.typeReadable?.lowercase(Locale.ROOT)] ?: Int.MAX_VALUE }
                .thenBy { it.displayName.lowercase(Locale.ROOT) }
        )
    }

    fun defaultRemoteLocation(remote: RemoteItem): PaneLocation {
        val defaultPath = if (remote.isRemoteType(RemoteItem.SMB) &&
            !remote.isAlias && !remote.isCrypt && !remote.isCache
        ) {
            val savedShare = SmbConfigUtils.getDefaultShare(appContext, remote.name)
            if (savedShare.isNotEmpty()) savedShare else "//${remote.name}"
        } else {
            "//${remote.name}"
        }
        return PaneLocation(source = PaneSource.Remote(remote), path = defaultPath)
    }

    fun listEntries(
        location: PaneLocation,
        sortMode: PaneSortMode,
        showHidden: Boolean
    ): Result<List<PaneEntry.Item>> {
        return when (val src = location.source) {
            is PaneSource.Local -> listLocalEntries(src, location.path, sortMode, showHidden)
            is PaneSource.Remote -> listRemoteEntries(src.remoteItem, location, sortMode, showHidden)
        }
    }

    private fun listLocalEntries(
        source: PaneSource.Local,
        path: String,
        sortMode: PaneSortMode,
        showHidden: Boolean
    ): Result<List<PaneEntry.Item>> {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) {
            return Result.failure(IllegalStateException(appContext.getString(R.string.dual_pane_error_dir_not_found)))
        }
        val children = dir.listFiles()
            ?: return Result.failure(SecurityException(appContext.getString(R.string.dual_pane_error_permission_denied)))

        val items = children.asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .map { file ->
                val isDir = file.isDirectory
                val mime = if (isDir) "inode/directory" else guessMimeType(file.name)
                PaneEntry.Item(
                    name = file.name,
                    path = file.absolutePath,
                    isDir = isDir,
                    size = if (isDir) 0L else file.length(),
                    modTimeMillis = file.lastModified(),
                    mimeType = mime,
                    rawLocalFile = file
                )
            }
            .toList()
        return Result.success(sortEntries(items, sortMode))
    }

    private fun listRemoteEntries(
        remote: RemoteItem,
        location: PaneLocation,
        sortMode: PaneSortMode,
        showHidden: Boolean
    ): Result<List<PaneEntry.Item>> {
        val list: List<FileItem>? = rclone.getDirectoryContent(remote, location.path, location.startAtRoot)
            ?: return Result.failure(IllegalStateException(appContext.getString(R.string.error_getting_dir_content)))
        val items = list!!.asSequence()
            .filter { showHidden || !it.name.startsWith(".") }
            .map { item ->
                PaneEntry.Item(
                    name = item.name,
                    path = item.path,
                    isDir = item.isDir,
                    size = item.size,
                    modTimeMillis = item.modTime,
                    mimeType = item.mimeType ?: "application/octet-stream",
                    rawFileItem = item
                )
            }
            .toList()
        return Result.success(sortEntries(items, sortMode))
    }

    fun sortEntries(entries: List<PaneEntry.Item>, mode: PaneSortMode): List<PaneEntry.Item> {
        val comparator = when (mode) {
            PaneSortMode.NAME_ASC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            PaneSortMode.NAME_DESC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenByDescending { it.name.lowercase(Locale.ROOT) }
            PaneSortMode.DATE_DESC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenByDescending { it.modTimeMillis }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            PaneSortMode.DATE_ASC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenBy { it.modTimeMillis }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            PaneSortMode.SIZE_DESC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenByDescending { it.size }
                .thenBy { it.name.lowercase(Locale.ROOT) }
            PaneSortMode.SIZE_ASC -> compareBy<PaneEntry.Item> { !it.isDir }
                .thenBy { it.size }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        }
        return entries.sortedWith(comparator)
    }

    fun createDirectory(location: PaneLocation, folderName: String): Boolean {
        val trimmed = folderName.trim()
        if (trimmed.isEmpty()) return false
        return when (val src = location.source) {
            is PaneSource.Local -> {
                val target = File(location.path, trimmed)
                target.mkdirs()
            }
            is PaneSource.Remote -> {
                if (SmbConfigUtils.isAtSmbServerRoot(src.remoteItem, location.path)) {
                    return false
                }
                val newDir = DualPanePathResolver.childPath(location, trimmed)
                rclone.makeDirectory(src.remoteItem, newDir)
            }
        }
    }

    fun createEmptyLocalFile(location: PaneLocation, fileName: String): Boolean {
        val trimmed = fileName.trim()
        if (trimmed.isEmpty() || location.source !is PaneSource.Local) return false
        return try {
            File(location.path, trimmed).createNewFile()
        } catch (_: Exception) {
            false
        }
    }

    fun renameEntry(location: PaneLocation, entry: PaneEntry.Item, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == entry.name) return false
        return when (val src = location.source) {
            is PaneSource.Local -> {
                val oldFile = File(entry.path)
                val newFile = File(oldFile.parentFile ?: File(location.path), trimmed)
                !newFile.exists() && oldFile.renameTo(newFile)
            }
            is PaneSource.Remote -> {
                val newPath = DualPanePathResolver.childPath(location, trimmed)
                rclone.moveTo(src.remoteItem, entry.path, newPath)
            }
        }
    }

    fun deleteEntries(location: PaneLocation, entries: List<PaneEntry.Item>): Pair<Int, Int> {
        var success = 0
        var failed = 0
        for (entry in entries) {
            val ok = when (val src = location.source) {
                is PaneSource.Local -> File(entry.path).deleteRecursively()
                is PaneSource.Remote -> {
                    val fileItem = entry.rawFileItem ?: FileItem(
                        src.remoteItem,
                        entry.path,
                        entry.name,
                        entry.size,
                        "",
                        entry.mimeType,
                        entry.isDir,
                        location.startAtRoot
                    )
                    val proc = rclone.deleteItems(src.remoteItem, fileItem)
                    if (proc != null) {
                        val exit = try {
                            proc.waitFor()
                        } catch (_: InterruptedException) {
                            proc.destroy()
                            -1
                        }
                        exit == 0
                    } else {
                        false
                    }
                }
            }
            if (ok) success++ else failed++
        }
        return success to failed
    }

    fun getLocalRemotePrefix(remote: RemoteItem): String {
        return if (remote.isRemoteType(RemoteItem.LOCAL) && !remote.isAlias && !remote.isCrypt && !remote.isCache) {
            Rclone.getLocalRemotePathPrefix(remote, appContext)
        } else {
            ""
        }
    }

    fun getPublicLink(remote: RemoteItem, path: String): String? {
        return rclone.link(remote, path)
    }

    fun listEntriesRecursive(
        location: PaneLocation,
        showHidden: Boolean,
        maxDepth: Int = 4
    ): Result<List<PaneEntry.Item>> {
        return when (val src = location.source) {
            is PaneSource.Local -> {
                val rootDir = File(location.path)
                if (!rootDir.exists() || !rootDir.isDirectory) {
                    return Result.failure(IllegalStateException(appContext.getString(R.string.dual_pane_error_dir_not_found)))
                }
                val collected = ArrayList<PaneEntry.Item>()
                collectLocalRecursive(rootDir, 0, maxDepth.coerceAtLeast(1), showHidden, collected)
                Result.success(collected)
            }
            is PaneSource.Remote -> {
                val list = rclone.getDirectoryContentRecursive(
                    src.remoteItem,
                    location.path,
                    location.startAtRoot,
                    maxDepth.coerceAtLeast(1)
                ) ?: return Result.failure(IllegalStateException(appContext.getString(R.string.error_getting_dir_content)))
                val items = list.asSequence()
                    .filter { showHidden || !hasHiddenPathSegment(it.path) }
                    .map { item ->
                        PaneEntry.Item(
                            name = item.name,
                            path = item.path,
                            isDir = item.isDir,
                            size = item.size,
                            modTimeMillis = item.modTime,
                            mimeType = item.mimeType ?: "application/octet-stream",
                            rawFileItem = item
                        )
                    }
                    .toList()
                Result.success(items)
            }
        }
    }

    private fun collectLocalRecursive(
        dir: File,
        depth: Int,
        maxDepth: Int,
        showHidden: Boolean,
        out: MutableList<PaneEntry.Item>
    ) {
        if (depth >= maxDepth) return
        val children = dir.listFiles() ?: return
        for (file in children) {
            if (!showHidden && file.name.startsWith(".")) continue
            val isDir = file.isDirectory
            val mime = if (isDir) "inode/directory" else guessMimeType(file.name)
            out.add(
                PaneEntry.Item(
                    name = file.name,
                    path = file.absolutePath,
                    isDir = isDir,
                    size = if (isDir) 0L else file.length(),
                    modTimeMillis = file.lastModified(),
                    mimeType = mime,
                    rawLocalFile = file
                )
            )
            if (isDir) {
                collectLocalRecursive(file, depth + 1, maxDepth, showHidden, out)
            }
        }
    }

    private fun hasHiddenPathSegment(path: String): Boolean {
        return path.split('/').any { it.startsWith(".") && it != "." && it != ".." }
    }

    private fun guessMimeType(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot >= fileName.length - 1) return "application/octet-stream"
        val ext = fileName.substring(dot + 1).lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
