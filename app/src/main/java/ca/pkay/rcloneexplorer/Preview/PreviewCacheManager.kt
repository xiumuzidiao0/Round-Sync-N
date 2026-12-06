package ca.pkay.rcloneexplorer.Preview

import android.content.Context
import ca.pkay.rcloneexplorer.util.AppExecutors
import java.io.File

/**
 * Manages temporary preview/archive caches with automatic LRU + age pruning and manual cleanup.
 */
object PreviewCacheManager {

    const val DEFAULT_MAX_CACHE_BYTES = 200L * 1024L * 1024L // 200 MB
    const val DEFAULT_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L // 7 days

    private const val DIR_DUAL_PANE_PREVIEW = "dual_pane_preview"
    private const val DIR_ARCHIVE_PREVIEW = "archive_preview"

    @JvmStatic
    fun getDualPanePreviewDir(context: Context): File {
        val base = context.externalCacheDir ?: context.cacheDir
        return File(base, DIR_DUAL_PANE_PREVIEW).apply {
            if (!exists()) mkdirs()
        }
    }

    @JvmStatic
    fun getArchivePreviewDir(context: Context): File {
        val base = context.externalCacheDir ?: context.cacheDir
        return File(base, DIR_ARCHIVE_PREVIEW).apply {
            if (!exists()) mkdirs()
        }
    }

    @JvmStatic
    fun autoPruneAsync(context: Context) {
        val appContext = context.applicationContext
        AppExecutors.io().execute {
            pruneAll(appContext)
        }
    }

    @JvmStatic
    fun pruneAll(
        context: Context,
        maxTotalBytes: Long = DEFAULT_MAX_CACHE_BYTES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS
    ) {
        val now = System.currentTimeMillis()
        val files = collectManagedFiles(context)
        pruneFiles(files, maxTotalBytes, maxAgeMs, now)
        removeEmptySubdirs(File(context.externalCacheDir ?: context.cacheDir, DIR_ARCHIVE_PREVIEW))
        removeEmptySubdirs(File(context.cacheDir, DIR_ARCHIVE_PREVIEW))
    }

    @JvmStatic
    fun calculateCacheSizeBytes(context: Context): Long {
        return collectManagedFiles(context).sumOf { if (it.isFile) it.length().coerceAtLeast(0L) else 0L }
    }

    @JvmStatic
    fun clearAllPreviewCache(context: Context): Long {
        var freed = 0L
        for (file in collectManagedFiles(context)) {
            val size = if (file.isFile) file.length().coerceAtLeast(0L) else 0L
            if (safeDelete(file)) {
                freed += size
            }
        }
        removeEmptySubdirs(File(context.externalCacheDir ?: context.cacheDir, DIR_ARCHIVE_PREVIEW))
        removeEmptySubdirs(File(context.cacheDir, DIR_ARCHIVE_PREVIEW))
        return freed
    }

    /**
     * Pure JVM-testable pruning algorithm: deletes files older than [maxAgeMs],
     * then evicts oldest-modified files until total size <= [maxTotalBytes].
     */
    @JvmStatic
    fun pruneDirectory(
        dir: File,
        maxTotalBytes: Long = DEFAULT_MAX_CACHE_BYTES,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        val files = ArrayList<File>()
        collectRecursive(dir, files)
        return pruneFiles(files, maxTotalBytes, maxAgeMs, nowMs)
    }

    internal fun pruneFiles(
        files: List<File>,
        maxTotalBytes: Long,
        maxAgeMs: Long,
        nowMs: Long
    ): Long {
        var freed = 0L
        val surviving = ArrayList<File>()
        for (file in files) {
            if (!file.isFile) continue
            val age = nowMs - file.lastModified()
            if (maxAgeMs > 0L && age > maxAgeMs) {
                val len = file.length().coerceAtLeast(0L)
                if (safeDelete(file)) {
                    freed += len
                }
            } else {
                surviving.add(file)
            }
        }

        var totalBytes = surviving.sumOf { it.length().coerceAtLeast(0L) }
        if (totalBytes > maxTotalBytes) {
            surviving.sortBy { it.lastModified() }
            for (file in surviving) {
                if (totalBytes <= maxTotalBytes) break
                val len = file.length().coerceAtLeast(0L)
                if (safeDelete(file)) {
                    totalBytes -= len
                    freed += len
                }
            }
        }
        return freed
    }

    private fun collectManagedFiles(context: Context): List<File> {
        val result = ArrayList<File>()
        val seen = HashSet<String>()

        fun addFile(file: File) {
            if (file.isFile && seen.add(file.absolutePath)) {
                result.add(file)
            }
        }

        val subDirs = listOfNotNull(
            context.externalCacheDir?.let { File(it, DIR_DUAL_PANE_PREVIEW) },
            context.externalCacheDir?.let { File(it, DIR_ARCHIVE_PREVIEW) },
            File(context.cacheDir, DIR_DUAL_PANE_PREVIEW),
            File(context.cacheDir, DIR_ARCHIVE_PREVIEW)
        )
        for (dir in subDirs) {
            if (dir.exists() && dir.isDirectory) {
                val tmp = ArrayList<File>()
                collectRecursive(dir, tmp)
                tmp.forEach(::addFile)
            }
        }

        // Loose downloaded preview files saved directly under externalCacheDir by FileExplorerFragment
        val extCache = context.externalCacheDir
        if (extCache != null && extCache.isDirectory) {
            extCache.listFiles()?.forEach { child ->
                if (child.isFile) {
                    addFile(child)
                }
            }
        }
        return result
    }

    private fun collectRecursive(dir: File, out: MutableList<File>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                collectRecursive(child, out)
            } else if (child.isFile) {
                out.add(child)
            }
        }
    }

    private fun removeEmptySubdirs(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                removeEmptySubdirs(child)
                if (child.listFiles().isNullOrEmpty()) {
                    child.delete()
                }
            }
        }
    }

    private fun safeDelete(file: File): Boolean {
        if (!file.exists()) return false
        file.setWritable(true)
        return file.delete()
    }
}
