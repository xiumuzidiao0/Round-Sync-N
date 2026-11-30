package ca.pkay.rcloneexplorer.RemoteConfig

import android.content.Context
import androidx.preference.PreferenceManager
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Rclone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

data class ParsedSmbEndpoint(
    val host: String,
    val port: Int? = null,
    val share: String? = null,
    val user: String? = null,
    val domain: String? = null
)

data class SmbConfigCommand(
    val isUpdate: Boolean,
    val args: ArrayList<String>,
    val needsObscure: Boolean
)

enum class SmbErrorCategory {
    AUTH_FAILED,
    CONNECTION_REFUSED,
    TIMEOUT,
    HOST_UNRESOLVED,
    SHARE_NOT_FOUND,
    ACCESS_DENIED,
    UNKNOWN
}

object SmbConfigUtils {

    const val DEFAULT_SMB_PORT = 445
    const val DEFAULT_SMB_DOMAIN = "WORKGROUP"
    const val SMB_GUEST_USER = "guest"
    const val SMB_TEST_REMOTE_NAME = "roundsyncsmbtest"
    const val PREF_SMB_DEFAULT_SHARE_PREFIX = "pref_smb_default_share_"

    private val CORE_SMB_KEYS = setOf(
        "host",
        "port",
        "domain",
        "user",
        "pass",
        "type",
        Rclone.RCLONE_CONFIG_NAME_KEY
    )

    private val VALID_REMOTE_NAME_REGEX = Regex("^[\\p{L}\\p{N}_.+@][\\p{L}\\p{N}_.+@\\- ]*$")

    @JvmStatic
    fun parseSmbHostInput(rawInput: String): ParsedSmbEndpoint {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParsedSmbEndpoint("")
        }

        val lower = trimmed.lowercase(Locale.ROOT)
        var hasSchemeOrUnc = false
        var working = when {
            lower.startsWith("smb://") -> {
                hasSchemeOrUnc = true
                trimmed.substring(6)
            }
            lower.startsWith("cifs://") -> {
                hasSchemeOrUnc = true
                trimmed.substring(7)
            }
            trimmed.startsWith("\\\\") -> {
                hasSchemeOrUnc = true
                trimmed.substring(2)
            }
            trimmed.startsWith("//") -> {
                hasSchemeOrUnc = true
                trimmed.substring(2)
            }
            else -> trimmed
        }

        working = working.replace('\\', '/').trimStart('/')
        if (working.isEmpty()) {
            return ParsedSmbEndpoint("")
        }

        val slashIdx = working.indexOf('/')
        val authority: String
        val pathPart: String
        if (slashIdx >= 0) {
            authority = working.substring(0, slashIdx)
            pathPart = working.substring(slashIdx + 1)
        } else {
            authority = working
            pathPart = ""
        }

        var parsedUser: String? = null
        var parsedDomain: String? = null
        var hostPort = authority

        if (hasSchemeOrUnc || authority.contains('@')) {
            val atIdx = authority.lastIndexOf('@')
            if (atIdx >= 0) {
                val userInfo = authority.substring(0, atIdx)
                hostPort = authority.substring(atIdx + 1)
                if (userInfo.isNotEmpty()) {
                    val semiIdx = userInfo.indexOf(';')
                    val userOnly = if (semiIdx >= 0) {
                        val dom = userInfo.substring(0, semiIdx).trim()
                        if (dom.isNotEmpty()) {
                            parsedDomain = dom
                        }
                        userInfo.substring(semiIdx + 1)
                    } else {
                        userInfo
                    }
                    val colonIdx = userOnly.indexOf(':')
                    val cleanUser = (if (colonIdx >= 0) userOnly.substring(0, colonIdx) else userOnly).trim()
                    if (cleanUser.isNotEmpty()) {
                        parsedUser = cleanUser
                    }
                }
            }
        }

        val (host, port) = parseHostAndPort(hostPort.trim())
        val firstSegment = pathPart
            .split('/')
            .firstOrNull { it.isNotBlank() }
            ?.let { normalizeShareName(it) }
            ?.takeIf { it.isNotEmpty() }

        return ParsedSmbEndpoint(
            host = host,
            port = port,
            share = firstSegment,
            user = parsedUser,
            domain = parsedDomain
        )
    }

    private fun parseHostAndPort(hostPort: String): Pair<String, Int?> {
        if (hostPort.isEmpty()) {
            return "" to null
        }

        if (hostPort.startsWith("[")) {
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket > 1) {
                val host = hostPort.substring(1, closeBracket).trim()
                val remainder = hostPort.substring(closeBracket + 1).trim()
                val port = if (remainder.startsWith(":")) {
                    parseValidPort(remainder.substring(1).trim())
                } else {
                    null
                }
                return host to port
            }
        }

        val firstColon = hostPort.indexOf(':')
        val lastColon = hostPort.lastIndexOf(':')
        if (firstColon >= 0 && firstColon == lastColon) {
            val candidateHost = hostPort.substring(0, lastColon).trim()
            val candidatePortStr = hostPort.substring(lastColon + 1).trim()
            if (candidatePortStr.isEmpty()) {
                return candidateHost to null
            }
            if (candidatePortStr.all { it.isDigit() }) {
                return candidateHost to parseValidPort(candidatePortStr)
            }
        }

        return hostPort to null
    }

    private fun parseValidPort(portStr: String): Int? {
        val port = portStr.toIntOrNull() ?: return null
        return if (port in 1..65535) port else null
    }

    @JvmStatic
    fun isValidRemoteName(name: String): Boolean {
        if (name.isEmpty()) {
            return false
        }
        if (name.startsWith("-") || name.first().isWhitespace() || name.last().isWhitespace()) {
            return false
        }
        return VALID_REMOTE_NAME_REGEX.matches(name)
    }

    @JvmStatic
    fun isValidPort(portStr: String): Boolean {
        val trimmed = portStr.trim()
        if (trimmed.isEmpty()) {
            return true
        }
        return parseValidPort(trimmed) != null
    }

    @JvmStatic
    fun sanitizeRemoteNameSuggestion(rawName: String): String {
        val replaced = rawName.trim()
            .replace(Regex("[^\\p{L}\\p{N}_.+@\\- ]"), "_")
            .trim()
            .trimStart('-', ' ')
            .trimEnd(' ')
        if (replaced.isEmpty()) {
            return "smb"
        }
        return if (isValidRemoteName(replaced)) replaced else "smb_$replaced"
    }

    @JvmStatic
    fun normalizeShareName(rawShare: String): String {
        return rawShare.trim()
            .replace('\\', '/')
            .trim('/')
    }

    @JvmStatic
    fun buildSmbConfigArgs(
        remoteName: String,
        isEdit: Boolean,
        host: String,
        port: String,
        domain: String,
        isGuest: Boolean,
        user: String,
        newPassword: String?,
        clearPassword: Boolean,
        advancedOptions: Map<String, String> = emptyMap()
    ): SmbConfigCommand {
        val args = ArrayList<String>()
        val cleanHost = host.trim()
        val cleanPort = port.trim()
        val cleanDomain = domain.trim()
        val cleanUser = if (isGuest) SMB_GUEST_USER else user.trim()
        var needsObscure = false

        if (!isEdit) {
            args.add(remoteName)
            args.add("smb")
            args.add("host")
            args.add(cleanHost)
            if (cleanPort.isNotEmpty()) {
                args.add("port")
                args.add(cleanPort)
            }
            if (cleanDomain.isNotEmpty()) {
                args.add("domain")
                args.add(cleanDomain)
            }
            if (cleanUser.isNotEmpty()) {
                args.add("user")
                args.add(cleanUser)
            }
            if (!isGuest && !newPassword.isNullOrEmpty()) {
                args.add("pass")
                args.add(newPassword)
                needsObscure = true
            }
        } else {
            args.add(remoteName)
            args.add("host")
            args.add(cleanHost)
            args.add("port")
            args.add(cleanPort)
            args.add("domain")
            args.add(cleanDomain)
            args.add("user")
            args.add(cleanUser)

            when {
                isGuest || clearPassword -> {
                    args.add("pass")
                    args.add("")
                }
                !newPassword.isNullOrEmpty() -> {
                    args.add("pass")
                    args.add(newPassword)
                    needsObscure = true
                }
                // Otherwise omit "pass" so rclone config update keeps existing obscured password.
            }
        }

        for ((key, value) in advancedOptions) {
            if (key in CORE_SMB_KEYS) {
                continue
            }
            val cleanVal = value.trim()
            if (!isEdit && cleanVal.isEmpty()) {
                continue
            }
            args.add(key)
            args.add(cleanVal)
        }

        return SmbConfigCommand(isUpdate = isEdit, args = args, needsObscure = needsObscure)
    }

    @JvmStatic
    fun buildSmbTestEnvVars(
        host: String,
        port: String,
        domain: String,
        isGuest: Boolean,
        user: String,
        obscuredPassword: String?,
        advancedOptions: Map<String, String> = emptyMap()
    ): ArrayList<String> {
        val env = ArrayList<String>()
        val prefix = "RCLONE_CONFIG_${SMB_TEST_REMOTE_NAME.uppercase(Locale.ROOT)}_"
        env.add("${prefix}TYPE=smb")
        env.add("${prefix}HOST=${host.trim()}")

        val cleanPort = port.trim()
        if (cleanPort.isNotEmpty()) {
            env.add("${prefix}PORT=$cleanPort")
        }

        val cleanDomain = domain.trim()
        if (cleanDomain.isNotEmpty()) {
            env.add("${prefix}DOMAIN=$cleanDomain")
        }

        val cleanUser = if (isGuest) SMB_GUEST_USER else user.trim()
        if (cleanUser.isNotEmpty()) {
            env.add("${prefix}USER=$cleanUser")
        }

        if (!isGuest && !obscuredPassword.isNullOrEmpty()) {
            env.add("${prefix}PASS=$obscuredPassword")
        }

        for ((key, value) in advancedOptions) {
            if (key in CORE_SMB_KEYS) {
                continue
            }
            val cleanVal = value.trim()
            if (cleanVal.isNotEmpty()) {
                env.add("$prefix${key.uppercase(Locale.ROOT)}=$cleanVal")
            }
        }

        return env
    }

    @JvmStatic
    fun classifySmbError(stderr: String): SmbErrorCategory {
        val lower = stderr.lowercase(Locale.ROOT)
        return when {
            lower.contains("status_logon_failure") ||
                lower.contains("attempted logon is invalid") ||
                lower.contains("authentication failed") ||
                lower.contains("logon failure") ||
                lower.contains("account_disabled") ||
                lower.contains("wrong password") -> SmbErrorCategory.AUTH_FAILED

            lower.contains("status_bad_network_name") ||
                lower.contains("network name cannot be found") ||
                lower.contains("share not found") ||
                lower.contains("directory not found") -> SmbErrorCategory.SHARE_NOT_FOUND

            lower.contains("status_access_denied") ||
                lower.contains("access is denied") ||
                lower.contains("permission denied") -> SmbErrorCategory.ACCESS_DENIED

            lower.contains("connection refused") ||
                lower.contains("econnrefused") -> SmbErrorCategory.CONNECTION_REFUSED

            lower.contains("i/o timeout") ||
                lower.contains("timed out") ||
                lower.contains("deadline exceeded") -> SmbErrorCategory.TIMEOUT

            lower.contains("no such host") ||
                lower.contains("lookup ") ||
                lower.contains("name resolution") ||
                lower.contains("nodename nor servname") -> SmbErrorCategory.HOST_UNRESOLVED

            else -> SmbErrorCategory.UNKNOWN
        }
    }

    @JvmStatic
    fun parseSharesFromLsjson(jsonOutput: String): List<String> {
        val trimmed = jsonOutput.trim()
        if (trimmed.isEmpty()) {
            return emptyList()
        }
        return try {
            val array = Json.parseToJsonElement(trimmed).jsonArray
            val shares = LinkedHashSet<String>()
            for (element in array) {
                val obj = element.jsonObject
                val isDir = obj["IsDir"]?.jsonPrimitive?.booleanOrNull ?: false
                if (!isDir) {
                    continue
                }
                val rawName = obj["Name"]?.jsonPrimitive?.contentOrNull
                    ?: obj["Path"]?.jsonPrimitive?.contentOrNull
                    ?: continue
                val clean = normalizeShareName(rawName)
                if (clean.isNotEmpty()) {
                    shares.add(clean)
                }
            }
            shares.sortedWith(String.CASE_INSENSITIVE_ORDER)
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    @JvmStatic
    fun isAtSmbServerRoot(remote: RemoteItem?, currentPath: String?): Boolean {
        if (remote == null || !remote.isRemoteType(RemoteItem.SMB)) {
            return false
        }
        if (remote.isAlias || remote.isCrypt || remote.isCache) {
            return false
        }
        if (currentPath.isNullOrEmpty() || currentPath == "/") {
            return true
        }
        return currentPath == "//${remote.name}"
    }

    @JvmStatic
    fun getDefaultShare(context: Context, remoteName: String): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val raw = prefs.getString("$PREF_SMB_DEFAULT_SHARE_PREFIX$remoteName", "") ?: ""
        return normalizeShareName(raw)
    }

    @JvmStatic
    fun setDefaultShare(context: Context, remoteName: String, share: String?) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val normalized = if (share == null) "" else normalizeShareName(share)
        val editor = prefs.edit()
        val key = "$PREF_SMB_DEFAULT_SHARE_PREFIX$remoteName"
        if (normalized.isEmpty()) {
            editor.remove(key)
        } else {
            editor.putString(key, normalized)
        }
        editor.apply()
    }

    @JvmStatic
    fun removeDefaultShare(context: Context, remoteName: String) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().remove("$PREF_SMB_DEFAULT_SHARE_PREFIX$remoteName").apply()
    }
}
