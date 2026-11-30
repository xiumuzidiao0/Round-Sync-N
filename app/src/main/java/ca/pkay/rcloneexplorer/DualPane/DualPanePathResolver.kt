package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.RemoteConfig.SmbConfigUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TransferValidationError {
    EMPTY_SELECTION,
    TARGET_IS_SMB_SERVER_ROOT,
    SOURCE_CONTAINS_TARGET,
    SAME_DIRECTORY_MOVE
}

object DualPanePathResolver {

    /**
     * Computes parent location for `..` and bottom `↑` action. Returns null if already at root.
     */
    @JvmStatic
    fun parentLocation(current: PaneLocation): PaneLocation? {
        if (current.isAtRoot()) {
            return null
        }
        return when (val src = current.source) {
            is PaneSource.Local -> {
                val normRoot = src.volumeRoot.trimEnd('/').ifEmpty { "/" }
                val normPath = current.path.trimEnd('/').ifEmpty { "/" }
                if (normPath == normRoot || normPath == "/") {
                    null
                } else {
                    val parent = File(normPath).parent ?: return null
                    val clampedParent = if (parent.length < normRoot.length && normRoot.startsWith(parent)) {
                        normRoot
                    } else {
                        parent
                    }
                    current.copy(path = clampedParent)
                }
            }
            is PaneSource.Remote -> {
                val remoteRoot = "//${src.remoteItem.name}"
                val p = current.path.trimEnd('/')
                if (p.isEmpty() || p == remoteRoot || (current.startAtRoot && p == "/")) {
                    null
                } else {
                    val slashIdx = p.lastIndexOf('/')
                    val nextPath = when {
                        current.startAtRoot && slashIdx <= 0 -> "/"
                        slashIdx <= 0 -> remoteRoot
                        else -> p.substring(0, slashIdx)
                    }
                    current.copy(path = nextPath)
                }
            }
        }
    }

    /**
     * Resolves child path inside [location] for a new or existing child [childName].
     */
    @JvmStatic
    fun childPath(location: PaneLocation, childName: String): String {
        val cleanName = childName.trim('/')
        return when (val src = location.source) {
            is PaneSource.Local -> {
                val base = location.path.trimEnd('/')
                if (base.isEmpty()) "/$cleanName" else "$base/$cleanName"
            }
            is PaneSource.Remote -> {
                val remoteRoot = "//${src.remoteItem.name}"
                when {
                    location.path.isEmpty() || location.path == remoteRoot -> {
                        if (location.startAtRoot) "/$cleanName" else cleanName
                    }
                    location.path == "/" -> "/$cleanName"
                    else -> "${location.path.trimEnd('/')}/$cleanName"
                }
            }
        }
    }

    /**
     * Builds an exact rclone CLI endpoint spec (either local absolute path or `remote:path`).
     */
    @JvmStatic
    fun toRcloneSpec(
        location: PaneLocation,
        entry: PaneEntry.Item? = null,
        localRemotePrefix: String = ""
    ): String {
        return when (val src = location.source) {
            is PaneSource.Local -> {
                entry?.path ?: location.path
            }
            is PaneSource.Remote -> {
                val remote = src.remoteItem
                val prefix = if (
                    remote.isRemoteType(RemoteItem.LOCAL) &&
                    !remote.isAlias &&
                    !remote.isCrypt &&
                    !remote.isCache &&
                    localRemotePrefix.isNotEmpty()
                ) {
                    localRemotePrefix.trimEnd('/') + "/"
                } else {
                    ""
                }
                val remoteRoot = "//${remote.name}"
                val rawPath = entry?.path ?: location.path
                val effectivePath = when {
                    rawPath == remoteRoot || rawPath.isEmpty() -> if (location.startAtRoot) "/" else ""
                    location.startAtRoot && !rawPath.startsWith("/") -> "/$rawPath"
                    else -> rawPath
                }
                "${remote.name}:$prefix$effectivePath"
            }
        }
    }

    /**
     * Builds the destination rclone spec for copying/moving [entry] into [targetLocation] (optionally with [overrideName]).
     */
    @JvmStatic
    fun buildTargetSpecForEntry(
        targetLocation: PaneLocation,
        entry: PaneEntry.Item,
        overrideName: String? = null,
        targetLocalRemotePrefix: String = ""
    ): String {
        val targetName = (overrideName ?: entry.name).trim('/')
        val baseDirSpec = toRcloneSpec(targetLocation, null, targetLocalRemotePrefix)
        return when (targetLocation.source) {
            is PaneSource.Local -> {
                val trimmed = baseDirSpec.trimEnd('/')
                if (trimmed.isEmpty()) "/$targetName" else "$trimmed/$targetName"
            }
            is PaneSource.Remote -> {
                when {
                    baseDirSpec.endsWith(":") || baseDirSpec.endsWith("/") -> "$baseDirSpec$targetName"
                    else -> "$baseDirSpec/$targetName"
                }
            }
        }
    }

    /**
     * Validates whether transferring [sources] from [sourceLocation] to [targetLocation] is safe.
     */
    @JvmStatic
    fun validateTransferTarget(
        sources: List<PaneEntry.Item>,
        sourceLocation: PaneLocation,
        targetLocation: PaneLocation,
        isMove: Boolean
    ): TransferValidationError? {
        if (sources.isEmpty()) {
            return TransferValidationError.EMPTY_SELECTION
        }
        val targetSource = targetLocation.source
        if (targetSource is PaneSource.Remote &&
            SmbConfigUtils.isAtSmbServerRoot(targetSource.remoteItem, targetLocation.path)
        ) {
            return TransferValidationError.TARGET_IS_SMB_SERVER_ROOT
        }

        val sameEndpoint = sourceLocation.source.sameEndpointAs(targetLocation.source)
        if (!sameEndpoint) {
            return null
        }

        val normSourceDir = normalizeComparablePath(sourceLocation)
        val normTargetDir = normalizeComparablePath(targetLocation)
        if (isMove && normSourceDir == normTargetDir) {
            return TransferValidationError.SAME_DIRECTORY_MOVE
        }

        for (item in sources) {
            if (!item.isDir) continue
            val normItem = normalizeEntryComparablePath(sourceLocation, item)
            if (normTargetDir == normItem || normTargetDir.startsWith("$normItem/")) {
                return TransferValidationError.SOURCE_CONTAINS_TARGET
            }
        }
        return null
    }

    private fun normalizeComparablePath(location: PaneLocation): String {
        return when (val src = location.source) {
            is PaneSource.Local -> location.path.trimEnd('/').ifEmpty { "/" }
            is PaneSource.Remote -> {
                val root = "//${src.remoteItem.name}"
                if (location.path == root || location.path.isEmpty()) {
                    ""
                } else {
                    location.path.trim('/')
                }
            }
        }
    }

    private fun normalizeEntryComparablePath(location: PaneLocation, item: PaneEntry.Item): String {
        return when (location.source) {
            is PaneSource.Local -> item.path.trimEnd('/').ifEmpty { "/" }
            is PaneSource.Remote -> item.path.trim('/')
        }
    }

    /**
     * Generates a non-conflicting duplicate name inside the same directory (e.g. `photo (1).jpg`).
     */
    @JvmStatic
    fun suggestDuplicateName(originalName: String, isDir: Boolean, existingNames: Set<String>): String {
        val dotIndex = if (!isDir) originalName.lastIndexOf('.') else -1
        val stem = if (dotIndex > 0) originalName.substring(0, dotIndex) else originalName
        val ext = if (dotIndex > 0) originalName.substring(dotIndex) else ""
        var counter = 1
        while (counter < 1000) {
            val candidate = "$stem ($counter)$ext"
            if (candidate !in existingNames) {
                return candidate
            }
            counter++
        }
        return "${stem}_copy$ext"
    }

    @JvmStatic
    fun formatCompactTime(modTimeMillis: Long): String {
        if (modTimeMillis <= 0L) {
            return ""
        }
        val sdf = SimpleDateFormat("yy-MM-dd HH:mm", Locale.getDefault())
        return sdf.format(Date(modTimeMillis))
    }

    @JvmStatic
    fun formatHumanSize(bytes: Long): String {
        if (bytes < 0L) return ""
        val unit = 1024.0
        if (bytes < 1024L) return "$bytes B"
        val exp = (Math.log(bytes.toDouble()) / Math.log(unit)).toInt().coerceIn(1, 6)
        val suffix = "KMGTPE"[exp - 1]
        return String.format(Locale.US, "%.1f %sB", bytes / Math.pow(unit, exp.toDouble()), suffix)
    }
}
