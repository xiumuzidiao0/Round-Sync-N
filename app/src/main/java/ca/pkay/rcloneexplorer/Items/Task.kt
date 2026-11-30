package ca.pkay.rcloneexplorer.Items

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNames
import org.json.JSONObject

@Serializable
data class Task(var id: Long) {
    // Alternatives are kept for backwards compatibility with old, manual parser
    @JsonNames("name") var title = ""
    var remoteId = ""
    var remoteType = 0
    var remotePath = ""
    var localPath = ""
    @JsonNames("syncDirection") var direction = 0
    var md5sum = TASK_MD5SUM_DEFAULT
    var wifionly = TASK_WIFIONLY_DEFAULT
    var filterId: Long? = null
    var deleteExcluded = false
    var onFailFollowup: Long? = null
    var onSuccessFollowup: Long? = null
    var overwriteMode: Int = OVERWRITE_DEFAULT
    var conflictResolve: String = CONFLICT_RESOLVE_NONE
    var conflictLoser: String = CONFLICT_LOSER_NUM
    var transfers: Int = TASK_TRANSFERS_DEFAULT
    var dryRun: Boolean = false
    var backupDir: String = ""
    var bwLimit: String = ""
    var lastRunTime: Long = 0L
    var lastRunStatus: Int = LAST_RUN_NONE
    var lastRunTransferred: Int = 0
    var lastRunBytes: Long = 0L
    var lastRunDurationMs: Long = 0L

    override fun toString(): String {
        return "$title: $remoteId: $remoteType: $remotePath: $localPath: $direction"
    }

    companion object {
        var TABLE_NAME = "task_table"
        var COLUMN_NAME_ID = "task_id"
        var COLUMN_NAME_TITLE = "task_title"
        var COLUMN_NAME_REMOTE_ID = "task_remote_id"
        var COLUMN_NAME_REMOTE_TYPE = "task_remote_type"
        var COLUMN_NAME_REMOTE_PATH = "task_remote_path"
        var COLUMN_NAME_LOCAL_PATH = "task_local_path"
        var COLUMN_NAME_SYNC_DIRECTION = "task_direction"
        var COLUMN_NAME_MD5SUM = "task_use_md5sum"
        var COLUMN_NAME_WIFI_ONLY = "task_use_only_wifi"
        var COLUMN_NAME_FILTER_ID = "task_filter_id"
        var COLUMN_NAME_DELETE_EXCLUDED = "task_delete_excluded"
        var COLUMN_NAME_ONFAIL_FOLLOWUP = "task_onFailFollowupTask"
        var COLUMN_NAME_ONSUCCESS_FOLLOWUP = "task_onSuccessFollowupTask"
        var COLUMN_NAME_OVERWRITE_MODE = "task_overwrite_mode"
        var COLUMN_NAME_CONFLICT_RESOLVE = "task_conflict_resolve"
        var COLUMN_NAME_CONFLICT_LOSER = "task_conflict_loser"
        var COLUMN_NAME_TRANSFERS = "task_transfers"
        var COLUMN_NAME_DRY_RUN = "task_dry_run"
        var COLUMN_NAME_BACKUP_DIR = "task_backup_dir"
        var COLUMN_NAME_BW_LIMIT = "task_bw_limit"
        var COLUMN_NAME_LAST_RUN_TIME = "task_last_run_time"
        var COLUMN_NAME_LAST_RUN_STATUS = "task_last_run_status"
        var COLUMN_NAME_LAST_RUN_TRANSFERRED = "task_last_run_transferred"
        var COLUMN_NAME_LAST_RUN_BYTES = "task_last_run_bytes"
        var COLUMN_NAME_LAST_RUN_DURATION_MS = "task_last_run_duration_ms"

        const val LAST_RUN_NONE = 0
        const val LAST_RUN_SUCCESS = 1
        const val LAST_RUN_FAILED = 2
        const val LAST_RUN_CANCELLED = 3

        const val TASK_MD5SUM_DEFAULT = false
        const val TASK_WIFIONLY_DEFAULT = false
        const val TASK_TRANSFERS_DEFAULT = 1

        const val OVERWRITE_DEFAULT = 0
        const val OVERWRITE_UPDATE_NEWER = 1
        const val OVERWRITE_IGNORE_EXISTING = 2

        const val CONFLICT_RESOLVE_NONE = "none"
        const val CONFLICT_RESOLVE_NEWER = "newer"
        const val CONFLICT_RESOLVE_OLDER = "older"
        const val CONFLICT_RESOLVE_LARGER = "larger"
        const val CONFLICT_RESOLVE_SMALLER = "smaller"
        const val CONFLICT_RESOLVE_PATH1 = "path1"
        const val CONFLICT_RESOLVE_PATH2 = "path2"

        const val CONFLICT_LOSER_NUM = "num"
        const val CONFLICT_LOSER_PATHNAME = "pathname"
        const val CONFLICT_LOSER_DELETE = "delete"

        val TRANSFER_PRESETS = intArrayOf(1, 2, 4, 8, 16)
        val CONFLICT_RESOLVE_VALUES = arrayOf(
            CONFLICT_RESOLVE_NONE,
            CONFLICT_RESOLVE_NEWER,
            CONFLICT_RESOLVE_OLDER,
            CONFLICT_RESOLVE_LARGER,
            CONFLICT_RESOLVE_SMALLER,
            CONFLICT_RESOLVE_PATH1,
            CONFLICT_RESOLVE_PATH2
        )
        val CONFLICT_LOSER_VALUES = arrayOf(
            CONFLICT_LOSER_NUM,
            CONFLICT_LOSER_PATHNAME,
            CONFLICT_LOSER_DELETE
        )

        private val jsonCodec = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        fun fromString(json: String): Task {
            return jsonCodec.decodeFromString(json)
        }
    }

    fun toJsonString(): String {
        return jsonCodec.encodeToString(this)
    }

    fun asJSON(): JSONObject {
        return JSONObject(toJsonString())
    }
}