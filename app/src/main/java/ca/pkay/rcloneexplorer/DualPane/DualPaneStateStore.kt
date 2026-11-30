package ca.pkay.rcloneexplorer.DualPane

import android.content.Context
import androidx.preference.PreferenceManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Persists Dual-Pane session locations, sort/hidden-file preferences, and user bookmarks in SharedPreferences.
 */
class DualPaneStateStore(context: Context) {

    private val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    companion object {
        private const val KEY_LEFT_LOCATION = "dual_pane_left_location_v1"
        private const val KEY_RIGHT_LOCATION = "dual_pane_right_location_v1"
        const val KEY_BOOKMARKS = "dual_pane_bookmarks_v1"
        const val KEY_SORT_MODE = "dual_pane_sort_mode_v1"
        const val KEY_SHOW_HIDDEN = "dual_pane_show_hidden_v1"
        const val KEY_SPLIT_RATIO = "dual_pane_split_ratio_v1"

        private val jsonCodec = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        @JvmStatic
        fun clampSplitRatio(ratio: Float): Float {
            return ratio.coerceIn(0.25f, 0.75f)
        }

        @JvmStatic
        fun encodeBookmarks(bookmarks: List<PaneBookmark>): String {
            return jsonCodec.encodeToString(bookmarks)
        }

        @JvmStatic
        fun decodeBookmarks(raw: String?): List<PaneBookmark> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                jsonCodec.decodeFromString<List<PaneBookmark>>(raw)
            } catch (_: Exception) {
                emptyList()
            }
        }

        @JvmStatic
        fun addOrReplaceBookmark(
            existing: List<PaneBookmark>,
            bookmark: PaneBookmark
        ): List<PaneBookmark> {
            val filtered = existing.filterNot {
                it.isLocal == bookmark.isLocal &&
                    it.remoteName == bookmark.remoteName &&
                    it.path == bookmark.path
            }
            return listOf(bookmark) + filtered
        }
    }

    fun savePaneLocation(side: PaneSide, location: PaneLocation) {
        val saved = when (val src = location.source) {
            is PaneSource.Local -> SavedPaneLocation(
                isLocal = true,
                volumeRoot = src.volumeRoot,
                displayName = src.displayName,
                path = location.path
            )
            is PaneSource.Remote -> SavedPaneLocation(
                isLocal = false,
                remoteName = src.remoteItem.name,
                path = location.path,
                startAtRoot = location.startAtRoot
            )
        }
        val key = if (side == PaneSide.LEFT) KEY_LEFT_LOCATION else KEY_RIGHT_LOCATION
        prefs.edit().putString(key, jsonCodec.encodeToString(saved)).apply()
    }

    fun loadPaneLocation(side: PaneSide): SavedPaneLocation? {
        val key = if (side == PaneSide.LEFT) KEY_LEFT_LOCATION else KEY_RIGHT_LOCATION
        val raw = prefs.getString(key, null) ?: return null
        return try {
            jsonCodec.decodeFromString<SavedPaneLocation>(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun getSortMode(): PaneSortMode {
        return PaneSortMode.fromCode(prefs.getInt(KEY_SORT_MODE, PaneSortMode.NAME_ASC.code))
    }

    fun setSortMode(mode: PaneSortMode) {
        prefs.edit().putInt(KEY_SORT_MODE, mode.code).apply()
    }

    fun isShowHidden(): Boolean {
        return prefs.getBoolean(KEY_SHOW_HIDDEN, true)
    }

    fun setShowHidden(showHidden: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_HIDDEN, showHidden).apply()
    }

    fun getSplitRatio(): Float {
        return clampSplitRatio(prefs.getFloat(KEY_SPLIT_RATIO, 0.5f))
    }

    fun setSplitRatio(ratio: Float) {
        prefs.edit().putFloat(KEY_SPLIT_RATIO, clampSplitRatio(ratio)).apply()
    }

    fun getBookmarks(): List<PaneBookmark> {
        return decodeBookmarks(prefs.getString(KEY_BOOKMARKS, null))
    }

    fun addBookmark(location: PaneLocation, customTitle: String? = null): PaneBookmark {
        val title = customTitle?.takeIf { it.isNotBlank() }
            ?: "${location.source.label} · ${location.shortFolderName()}"
        val bookmark = when (val src = location.source) {
            is PaneSource.Local -> PaneBookmark(
                id = UUID.randomUUID().toString(),
                title = title,
                isLocal = true,
                volumeRoot = src.volumeRoot,
                path = location.path
            )
            is PaneSource.Remote -> PaneBookmark(
                id = UUID.randomUUID().toString(),
                title = title,
                isLocal = false,
                remoteName = src.remoteItem.name,
                path = location.path
            )
        }
        val updated = addOrReplaceBookmark(getBookmarks(), bookmark)
        prefs.edit().putString(KEY_BOOKMARKS, encodeBookmarks(updated)).apply()
        return bookmark
    }

    fun removeBookmark(bookmarkId: String) {
        val updated = getBookmarks().filterNot { it.id == bookmarkId }
        prefs.edit().putString(KEY_BOOKMARKS, encodeBookmarks(updated)).apply()
    }
}
