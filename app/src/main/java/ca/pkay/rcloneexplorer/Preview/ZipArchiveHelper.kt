package ca.pkay.rcloneexplorer.Preview

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Safe ZIP archive helper with Zip-Slip path traversal protection and size bounds.
 */
object ZipArchiveHelper {

    const val DEFAULT_MAX_SINGLE_ENTRY_BYTES = 64L * 1024L * 1024L // 64 MB
    private val EXTRACTABLE_EXTENSIONS = setOf("zip", "jar", "cbz")

    data class ExtractResult(
        val success: Boolean,
        val extractedFiles: Int,
        val cancelled: Boolean = false,
        val errorMessage: String? = null
    )

    @JvmStatic
    fun isExtractableZip(fileName: String): Boolean {
        val ext = FilePreviewClassifier.extractExtension(fileName)
        return ext in EXTRACTABLE_EXTENSIONS
    }

    @JvmStatic
    fun defaultExtractFolderName(zipFileName: String): String {
        val base = zipFileName.substringAfterLast('/')
        val dot = base.lastIndexOf('.')
        val stripped = if (dot > 0) base.substring(0, dot) else base
        return stripped.ifBlank { "extracted" }
    }

    /**
     * Resolves [entryName] strictly inside [destDir], returning null on any path traversal attempt (Zip-Slip).
     */
    @JvmStatic
    fun resolveSafeEntryFile(destDir: File, entryName: String): File? {
        if (entryName.isBlank()) return null
        val normalized = entryName.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) return null

        val destCanonical = destDir.canonicalFile
        val target = File(destCanonical, normalized).canonicalFile
        val destPrefix = destCanonical.path.trimEnd(File.separatorChar) + File.separatorChar
        if (target.path != destCanonical.path && !target.path.startsWith(destPrefix)) {
            return null
        }
        return target
    }

    @JvmStatic
    @JvmOverloads
    fun extractSingleEntry(
        zipFile: File,
        entryName: String,
        destDir: File,
        maxEntryBytes: Long = DEFAULT_MAX_SINGLE_ENTRY_BYTES
    ): File? {
        if (!zipFile.exists() || !zipFile.isFile) return null
        if (!destDir.exists()) destDir.mkdirs()

        return try {
            ZipFile(zipFile).use { zip ->
                val entry = zip.getEntry(entryName) ?: return null
                if (entry.isDirectory) return null
                if (entry.size > maxEntryBytes) return null

                val safeBaseName = entryName.replace('\\', '/')
                    .substringAfterLast('/')
                    .ifBlank { "entry" }
                val archiveBucket = File(destDir, "${zipFile.name.hashCode().toUInt().toString(16)}")
                if (!archiveBucket.exists()) archiveBucket.mkdirs()
                val outFile = resolveSafeEntryFile(archiveBucket, safeBaseName) ?: return null
                if (outFile.exists()) {
                    outFile.setWritable(true)
                    outFile.delete()
                }

                var exceededLimit = false
                zip.getInputStream(entry).use { input ->
                    BufferedOutputStream(FileOutputStream(outFile)).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            copied += read
                            if (copied > maxEntryBytes) {
                                exceededLimit = true
                                break
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (exceededLimit) {
                    outFile.delete()
                    return null
                }
                outFile
            }
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun extractAll(
        zipFile: File,
        destDir: File,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit,
        isCancelled: () -> Boolean
    ): ExtractResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            return ExtractResult(success = false, extractedFiles = 0, errorMessage = "Archive not found")
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            return ExtractResult(success = false, extractedFiles = 0, errorMessage = "Cannot create target directory")
        }

        return try {
            ZipFile(zipFile).use { zip ->
                val allEntries = zip.entries().toList()
                val total = allEntries.size.coerceAtLeast(1)
                var done = 0
                var extractedFiles = 0
                val buffer = ByteArray(16 * 1024)

                for (entry in allEntries) {
                    if (isCancelled()) {
                        return ExtractResult(success = false, extractedFiles = extractedFiles, cancelled = true)
                    }
                    done++
                    val target = resolveSafeEntryFile(destDir, entry.name)
                        ?: continue
                    onProgress(done, total, entry.name)

                    if (entry.isDirectory) {
                        if (!target.exists()) target.mkdirs()
                        continue
                    }

                    target.parentFile?.let { parent ->
                        if (!parent.exists()) parent.mkdirs()
                    }
                    if (target.exists()) {
                        target.setWritable(true)
                    }
                    var cancelledMidFile = false
                    zip.getInputStream(entry).use { input ->
                        BufferedOutputStream(FileOutputStream(target)).use { output ->
                            while (true) {
                                if (isCancelled()) {
                                    cancelledMidFile = true
                                    break
                                }
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    if (cancelledMidFile) {
                        target.delete()
                        return ExtractResult(success = false, extractedFiles = extractedFiles, cancelled = true)
                    }
                    extractedFiles++
                }
                ExtractResult(success = true, extractedFiles = extractedFiles)
            }
        } catch (e: Exception) {
            ExtractResult(success = false, extractedFiles = 0, errorMessage = e.message)
        }
    }

    @JvmStatic
    fun normalizedEntryLabel(entryName: String): String {
        return entryName.trimEnd('/').lowercase(Locale.ROOT)
    }
}
