package ca.pkay.rcloneexplorer.DualPane

import kotlin.math.abs

enum class CompareStatus {
    LEFT_ONLY,
    RIGHT_ONLY,
    LEFT_NEWER,
    RIGHT_NEWER,
    SIZE_DIFF,
    SAME
}

data class ComparedEntry(
    val relativePath: String,
    val name: String,
    val isDir: Boolean,
    val leftItem: PaneEntry.Item?,
    val rightItem: PaneEntry.Item?,
    val status: CompareStatus
)

data class FolderCompareSummary(
    val leftOnly: Int,
    val rightOnly: Int,
    val different: Int,
    val same: Int,
    val items: List<ComparedEntry>
) {
    val totalDifferences: Int
        get() = leftOnly + rightOnly + different
}

/**
 * Pure directory comparison engine comparing relative file paths, sizes, and modification times
 * across any combination of Local / Remote PaneLocations.
 */
object DualPaneFolderCompareEngine {

    private val STATUS_SORT_ORDER = mapOf(
        CompareStatus.LEFT_ONLY to 0,
        CompareStatus.LEFT_NEWER to 1,
        CompareStatus.RIGHT_NEWER to 2,
        CompareStatus.SIZE_DIFF to 3,
        CompareStatus.RIGHT_ONLY to 4,
        CompareStatus.SAME to 5
    )

    @JvmStatic
    fun toRelativePath(location: PaneLocation, entryPath: String): String {
        return when (val src = location.source) {
            is PaneSource.Local -> {
                val rootNorm = location.path.trimEnd('/')
                val entryNorm = entryPath.trimEnd('/')
                when {
                    rootNorm.isEmpty() -> entryNorm.trimStart('/')
                    entryNorm.startsWith("$rootNorm/") -> entryNorm.substring(rootNorm.length + 1)
                    entryNorm == rootNorm -> ""
                    else -> entryNorm.trimStart('/')
                }
            }
            is PaneSource.Remote -> {
                val remoteRoot = "//${src.remoteItem.name}"
                val rootNorm = when {
                    location.path.isEmpty() || location.path == remoteRoot -> ""
                    else -> location.path.trim('/')
                }
                val entryNorm = entryPath.trim('/')
                when {
                    rootNorm.isEmpty() -> entryNorm
                    entryNorm.startsWith("$rootNorm/") -> entryNorm.substring(rootNorm.length + 1)
                    entryNorm == rootNorm -> ""
                    else -> entryNorm
                }
            }
        }
    }

    @JvmStatic
    fun relativeParentDir(relativePath: String): String {
        val slash = relativePath.lastIndexOf('/')
        return if (slash > 0) relativePath.substring(0, slash) else ""
    }

    @JvmStatic
    fun resolveTargetLocationForRelativePath(
        baseLocation: PaneLocation,
        relativePath: String
    ): PaneLocation {
        val relParent = relativeParentDir(relativePath)
        if (relParent.isEmpty()) return baseLocation
        return baseLocation.copy(path = DualPanePathResolver.childPath(baseLocation, relParent))
    }

    @JvmStatic
    fun compareLists(
        leftItems: List<PaneEntry.Item>,
        rightItems: List<PaneEntry.Item>,
        leftLocation: PaneLocation,
        rightLocation: PaneLocation,
        timeToleranceMs: Long = 2_000L
    ): FolderCompareSummary {
        val leftMap = LinkedHashMap<String, PaneEntry.Item>()
        for (item in leftItems) {
            if (item.isDir) continue
            val rel = toRelativePath(leftLocation, item.path)
            if (rel.isNotEmpty()) {
                leftMap[rel] = item
            }
        }

        val rightMap = LinkedHashMap<String, PaneEntry.Item>()
        for (item in rightItems) {
            if (item.isDir) continue
            val rel = toRelativePath(rightLocation, item.path)
            if (rel.isNotEmpty()) {
                rightMap[rel] = item
            }
        }

        val allKeys = LinkedHashSet<String>(leftMap.size + rightMap.size)
        allKeys.addAll(leftMap.keys)
        allKeys.addAll(rightMap.keys)

        var leftOnly = 0
        var rightOnly = 0
        var different = 0
        var same = 0
        val entries = ArrayList<ComparedEntry>(allKeys.size)

        for (rel in allKeys) {
            val l = leftMap[rel]
            val r = rightMap[rel]
            val status = when {
                l != null && r == null -> {
                    leftOnly++
                    CompareStatus.LEFT_ONLY
                }
                l == null && r != null -> {
                    rightOnly++
                    CompareStatus.RIGHT_ONLY
                }
                l != null && r != null -> {
                    val timeDiff = l.modTimeMillis - r.modTimeMillis
                    val timesAvailable = l.modTimeMillis > 0L && r.modTimeMillis > 0L
                    when {
                        timesAvailable && abs(timeDiff) > timeToleranceMs -> {
                            different++
                            if (timeDiff > 0L) CompareStatus.LEFT_NEWER else CompareStatus.RIGHT_NEWER
                        }
                        l.size != r.size -> {
                            different++
                            CompareStatus.SIZE_DIFF
                        }
                        else -> {
                            same++
                            CompareStatus.SAME
                        }
                    }
                }
                else -> CompareStatus.SAME
            }
            val displayName = (l ?: r)?.name ?: rel.substringAfterLast('/')
            entries.add(
                ComparedEntry(
                    relativePath = rel,
                    name = displayName,
                    isDir = false,
                    leftItem = l,
                    rightItem = r,
                    status = status
                )
            )
        }

        entries.sortWith(
            compareBy<ComparedEntry> { STATUS_SORT_ORDER[it.status] ?: Int.MAX_VALUE }
                .thenBy { it.relativePath.lowercase() }
        )

        return FolderCompareSummary(
            leftOnly = leftOnly,
            rightOnly = rightOnly,
            different = different,
            same = same,
            items = entries
        )
    }
}
