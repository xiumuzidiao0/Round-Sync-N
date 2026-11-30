package ca.pkay.rcloneexplorer.util

import android.content.Context
import ca.pkay.rcloneexplorer.Items.FilterEntry
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlin.math.abs

data class PreparedBisyncFilters(
    val filtersFilePath: String?,
    val changed: Boolean
)

object BisyncStateHelper {

    @JvmStatic
    fun getWorkDir(context: Context, taskId: Long): File {
        return if (taskId > 0L) {
            File(context.filesDir, "bisync/task_$taskId")
        } else {
            File(context.cacheDir, "bisync/ephemeral_${abs(taskId)}")
        }
    }

    @JvmStatic
    fun hasPriorListings(workDir: File): Boolean {
        if (!workDir.isDirectory) {
            return false
        }
        val files = workDir.listFiles() ?: return false
        val hasPath1 = files.any { it.isFile && it.name.endsWith(".path1.lst") }
        val hasPath2 = files.any { it.isFile && it.name.endsWith(".path2.lst") }
        return hasPath1 && hasPath2
    }

    @JvmStatic
    @JvmOverloads
    fun prepareFiltersFile(
        workDir: File,
        filters: List<FilterEntry>,
        dryRun: Boolean = false
    ): PreparedBisyncFilters {
        if (!dryRun && !workDir.exists()) {
            workDir.mkdirs()
        }
        val filtersFile = File(workDir, "filters.txt")
        val md5File = File(workDir, "filters.txt.md5")
        val dryFiltersFile = File(workDir, "filters-dry.txt")

        if (filters.isEmpty()) {
            val hadFilters = filtersFile.exists() || md5File.exists()
            if (!dryRun) {
                if (filtersFile.exists()) {
                    filtersFile.delete()
                }
                if (md5File.exists()) {
                    md5File.delete()
                }
                if (dryFiltersFile.exists()) {
                    dryFiltersFile.delete()
                }
            }
            return PreparedBisyncFilters(null, hadFilters)
        }

        val content = buildString {
            for (entry in filters) {
                append(if (entry.filterType == FilterEntry.FILTER_INCLUDE) "+ " else "- ")
                append(entry.filter)
                append('\n')
            }
        }
        val newMd5 = md5Hex(content)
        val existingMd5 = if (md5File.isFile) md5File.readText(StandardCharsets.UTF_8).trim() else ""
        val changed = !md5File.isFile || !existingMd5.equals(newMd5, ignoreCase = true)

        if (dryRun) {
            if (!changed && filtersFile.isFile) {
                return PreparedBisyncFilters(filtersFile.absolutePath, false)
            }
            if (!workDir.exists()) {
                workDir.mkdirs()
            }
            dryFiltersFile.writeText(content, StandardCharsets.UTF_8)
            return PreparedBisyncFilters(dryFiltersFile.absolutePath, true)
        }

        if (dryFiltersFile.exists()) {
            dryFiltersFile.delete()
        }
        filtersFile.writeText(content, StandardCharsets.UTF_8)
        return PreparedBisyncFilters(filtersFile.absolutePath, changed)
    }

    @JvmStatic
    fun clearTaskState(context: Context, taskId: Long) {
        val workDir = getWorkDir(context, taskId)
        if (workDir.exists()) {
            workDir.deleteRecursively()
        }
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
