package ca.pkay.rcloneexplorer.Items

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNames
import org.json.JSONObject

@Serializable
data class Trigger(var id: Long) {
    // Alternatives are kept for backwards compatibility with old, manual parser
    var title = ""
    @JsonNames("enabled") var isEnabled = true
    private var weekdays: Byte = 0b01111111 //treat as binary, so that each digit represents an boolean.
    var time = 0 //in seconds since 00:00
    @JsonNames("target", "whatToTrigger") var triggerTarget = 0L
    var type = TRIGGER_TYPE_SCHEDULE
    var wifiSsid = ""
    var requireCharging = false
    var watchPath = ""
    var debounceSeconds = DEFAULT_DEBOUNCE_SECONDS


    fun isEventTrigger(): Boolean {
        return type == TRIGGER_TYPE_CHARGING || type == TRIGGER_TYPE_WIFI_SSID || type == TRIGGER_TYPE_FILE_CHANGE
    }


    /**
     * The weekday starts with monday.
     * Therefore is 0 monday, and 6 sunday.
     * @param weekday
     * @return
     */
    fun isEnabledAtDay(weekday: Int): Boolean {
        return weekdays.toInt() shr weekday and 1 == 1
    }

    /**
     * The weekday starts with monday.
     * Therefore is 0 monday, and 6 sunday.
     * @param weekday
     * @param enabled
     */
    fun setEnabledAtDay(weekday: Int, enabled: Boolean) {
        weekdays = if (enabled) {
            (weekdays.toInt() or (1 shl weekday)).toByte()
        } else {
            (weekdays.toInt() and (1 shl weekday).inv()).toByte()
        }
    }


    fun getWeekdays(): Int {
        return weekdays.toInt()
    }

    fun setWeekdays(weekdays: Byte) {
        this.weekdays = weekdays
    }

    override fun toString(): String {
        return "Trigger{" +
                "id=" + id +
                ", title='" + title + '\'' +
                ", isEnabled=" + isEnabled +
                ", weekdays=" + weekdays +
                ", time=" + time +
                ", whatToTrigger=" + triggerTarget +
                ", type=" + type +
                '}'
    }

    private fun binary(i: Byte): String {
        return String.format("%8s", Integer.toBinaryString(i.toInt() and 0xFF)).replace(' ', '0')
    }

    fun toJsonString(): String {
        return jsonCodec.encodeToString(this)
    }

    fun asJSON(): JSONObject {
        return JSONObject(toJsonString())
    }


    companion object {
        const val TABLE_NAME = "trigger_table"
        const val COLUMN_NAME_ID = "trigger_id"
        const val COLUMN_NAME_TITLE = "trigger_title"
        const val COLUMN_NAME_TIME = "trigger_time"
        const val COLUMN_NAME_WEEKDAY = "trigger_weekday"
        const val COLUMN_NAME_ENABLED = "trigger_enabled"
        const val COLUMN_NAME_TARGET = "trigger_target"
        const val COLUMN_NAME_TYPE = "trigger_type"
        const val COLUMN_NAME_WIFI_SSID = "trigger_wifi_ssid"
        const val COLUMN_NAME_REQUIRE_CHARGING = "trigger_require_charging"
        const val COLUMN_NAME_WATCH_PATH = "trigger_watch_path"
        const val COLUMN_NAME_DEBOUNCE_SECONDS = "trigger_debounce_seconds"

        const val TRIGGER_TYPE_SCHEDULE = 0
        const val TRIGGER_TYPE_INTERVAL = 1
        const val TRIGGER_TYPE_CHARGING = 2
        const val TRIGGER_TYPE_WIFI_SSID = 3
        const val TRIGGER_TYPE_FILE_CHANGE = 4

        const val DEFAULT_DEBOUNCE_SECONDS = 30
        val DEBOUNCE_PRESETS = intArrayOf(10, 30, 60, 300)

        const val TRIGGER_ID_DOESNTEXIST = -1L

        const val TRIGGER_DAY_MON = 0
        const val TRIGGER_DAY_TUE = 1
        const val TRIGGER_DAY_WED = 2
        const val TRIGGER_DAY_THU = 3
        const val TRIGGER_DAY_FRI = 4
        const val TRIGGER_DAY_SAT = 5
        const val TRIGGER_DAY_SUN = 6

        private val jsonCodec = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        fun fromString(json: String): Trigger {
            return jsonCodec.decodeFromString(json)
        }

    }
}