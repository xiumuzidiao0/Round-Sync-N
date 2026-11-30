package ca.pkay.rcloneexplorer.util

import ca.pkay.rcloneexplorer.Items.Task
import ca.pkay.rcloneexplorer.Items.Trigger
import java.util.Locale

object EventTriggerUtils {

    @JvmStatic
    fun normalizeSsid(raw: String?): String {
        val trimmed = raw?.trim() ?: return ""
        if (trimmed.isEmpty()) {
            return ""
        }
        val unquoted = if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
        if (unquoted.isEmpty() ||
            unquoted.equals("<unknown ssid>", ignoreCase = true) ||
            unquoted.equals("0x", ignoreCase = true)
        ) {
            return ""
        }
        return unquoted
    }

    @JvmStatic
    fun parseSsidList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) {
            return emptyList()
        }
        return raw.split(',', '，', ';', '\n', '\r')
            .map { normalizeSsid(it) }
            .filter { it.isNotEmpty() }
    }

    @JvmStatic
    fun matchesSsidFilter(currentSsid: String?, configuredSsids: String?): Boolean {
        val targets = parseSsidList(configuredSsids)
        if (targets.isEmpty()) {
            return true
        }
        val normalizedCurrent = normalizeSsid(currentSsid)
        if (normalizedCurrent.isEmpty()) {
            return false
        }
        return targets.any { it == normalizedCurrent }
    }

    @JvmStatic
    fun shouldTriggerWithCooldown(lastTriggeredMs: Long, nowMs: Long, cooldownSeconds: Int): Boolean {
        if (lastTriggeredMs <= 0L) {
            return true
        }
        val cooldownMs = cooldownSeconds.coerceAtLeast(1) * 1000L
        return (nowMs - lastTriggeredMs) >= cooldownMs
    }

    @JvmStatic
    fun isIgnoredFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) {
            return true
        }
        val trimmed = name.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower == ".nomedia" ||
            lower.startsWith(".pending-") ||
            lower.startsWith(".trashed-") ||
            lower.endsWith(".tmp") ||
            lower.endsWith(".partial") ||
            lower.endsWith(".part") ||
            lower.endsWith(".crdownload") ||
            lower.endsWith(".rclone") ||
            lower.endsWith(".swp") ||
            lower.endsWith("~") ||
            lower.contains(".rclone")
    }

    @JvmStatic
    fun resolveWatchPath(trigger: Trigger, task: Task?): String {
        val custom = trigger.watchPath.trim()
        if (custom.isNotEmpty()) {
            return custom
        }
        return task?.localPath?.trim() ?: ""
    }
}
