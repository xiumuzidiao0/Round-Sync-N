package ca.pkay.rcloneexplorer.DualPane

import ca.pkay.rcloneexplorer.Items.FileItem
import ca.pkay.rcloneexplorer.Items.RemoteItem
import kotlinx.serialization.Serializable
import java.io.File

enum class PaneSide {
    LEFT,
    RIGHT;

    fun opposite(): PaneSide = if (this == LEFT) RIGHT else LEFT
}

sealed class PaneSource {
    data class Local(
        val volumeRoot: String,
        val displayName: String
    ) : PaneSource()

    data class Remote(
        val remoteItem: RemoteItem
    ) : PaneSource()

    val label: String
        get() = when (this) {
            is Local -> displayName
            is Remote -> remoteItem.displayName
        }

    val isLocal: Boolean
        get() = this is Local

    fun sameEndpointAs(other: PaneSource): Boolean {
        return when {
            this is Local && other is Local -> volumeRoot == other.volumeRoot
            this is Remote && other is Remote -> remoteItem.name == other.remoteItem.name
            else -> false
        }
    }
}

data class PaneLocation(
    val source: PaneSource,
    val path: String,
    val startAtRoot: Boolean = false
) {
    fun cacheKey(): String = when (source) {
        is PaneSource.Local -> "local:${source.volumeRoot}|$path"
        is PaneSource.Remote -> "remote:${source.remoteItem.name}|$path|$startAtRoot"
    }

    fun isAtRoot(): Boolean = when (source) {
        is PaneSource.Local -> {
            val normRoot = source.volumeRoot.trimEnd('/').ifEmpty { "/" }
            val normPath = path.trimEnd('/').ifEmpty { "/" }
            normPath == normRoot || normPath == "/"
        }
        is PaneSource.Remote -> {
            val remoteRoot = "//${source.remoteItem.name}"
            path.isEmpty() || path == remoteRoot || (startAtRoot && path == "/")
        }
    }

    fun displayPath(): String = when (source) {
        is PaneSource.Local -> path
        is PaneSource.Remote -> {
            val remoteRoot = "//${source.remoteItem.name}"
            when {
                path == remoteRoot || path.isEmpty() -> "/"
                path.startsWith("/") -> path
                else -> "/$path"
            }
        }
    }

    fun shortFolderName(): String {
        val disp = displayPath().trimEnd('/')
        if (disp.isEmpty() || disp == "/") {
            return source.label
        }
        val idx = disp.lastIndexOf('/')
        return if (idx >= 0 && idx < disp.length - 1) disp.substring(idx + 1) else disp
    }
}

sealed class PaneEntry {
    object ParentUp : PaneEntry()

    data class Item(
        val name: String,
        val path: String,
        val isDir: Boolean,
        val size: Long,
        val modTimeMillis: Long,
        val mimeType: String,
        val rawFileItem: FileItem? = null,
        val rawLocalFile: File? = null
    ) : PaneEntry() {
        val uniqueKey: String
            get() = "$path|$name|$isDir"
    }
}

enum class TransferConflictPolicy {
    OVERWRITE,
    SKIP_EXISTING,
    UPDATE_NEWER
}

enum class PaneSortMode(val code: Int) {
    NAME_ASC(0),
    NAME_DESC(1),
    DATE_DESC(2),
    DATE_ASC(3),
    SIZE_DESC(4),
    SIZE_ASC(5);

    companion object {
        fun fromCode(code: Int): PaneSortMode = values().firstOrNull { it.code == code } ?: NAME_ASC
    }
}

@Serializable
data class PaneBookmark(
    val id: String,
    val title: String,
    val isLocal: Boolean,
    val volumeRoot: String = "",
    val remoteName: String = "",
    val path: String
)

@Serializable
data class SavedPaneLocation(
    val isLocal: Boolean,
    val volumeRoot: String = "",
    val displayName: String = "",
    val remoteName: String = "",
    val path: String = "",
    val startAtRoot: Boolean = false
)
