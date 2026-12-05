package ca.pkay.rcloneexplorer.Preview

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

enum class FilePreviewType {
    IMAGE,
    PDF,
    MARKDOWN,
    TEXT,
    VIDEO,
    AUDIO,
    ARCHIVE,
    UNSUPPORTED
}

object FilePreviewClassifier {

    const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024L
    const val MAX_TEXT_READ_BYTES = 512 * 1024

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "ico"
    )

    private val PDF_EXTENSIONS = setOf("pdf")

    private val MARKDOWN_EXTENSIONS = setOf("md", "markdown", "mdown", "mkd")

    private val TEXT_EXTENSIONS = setOf(
        "txt", "log", "json", "jsonl", "xml", "yaml", "yml", "toml",
        "ini", "conf", "cfg", "properties", "env", "csv", "tsv",
        "sh", "bash", "zsh", "fish", "bat", "cmd", "ps1",
        "py", "kt", "kts", "java", "c", "h", "cpp", "cc", "cxx", "hpp",
        "cs", "go", "rs", "rb", "php", "swift", "dart", "lua", "r",
        "js", "mjs", "cjs", "jsx", "ts", "tsx", "vue", "svelte",
        "html", "htm", "css", "scss", "sass", "less", "svg",
        "sql", "gradle", "cmake", "mk", "tex", "srt", "vtt", "ass", "ssa",
        "gitignore", "gitattributes", "editorconfig", "dockerignore", "nfo"
    )

    private val KNOWN_TEXT_FILENAMES = setOf(
        "readme", "license", "licence", "copying", "notice", "authors",
        "changelog", "makefile", "dockerfile", "vagrantfile", "gemfile",
        "podfile", "procfile", "rakefile", "cmakelists.txt", ".gitignore",
        ".gitattributes", ".editorconfig", ".env", ".bashrc", ".zshrc", ".profile"
    )

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "webm", "mkv", "mov", "3gp", "3gpp", "ts", "avi", "flv", "wmv"
    )

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "wav", "m4a", "ogg", "oga", "opus", "aac", "amr", "mid", "midi", "wma"
    )

    private val ARCHIVE_EXTENSIONS = setOf(
        "zip", "jar", "apk", "epub", "cbz"
    )

    private val TEXT_MIMES = setOf(
        "application/json",
        "application/ld+json",
        "application/xml",
        "application/xhtml+xml",
        "application/javascript",
        "application/x-javascript",
        "application/ecmascript",
        "application/x-sh",
        "application/x-shellscript",
        "application/x-yaml",
        "application/yaml",
        "application/toml",
        "application/sql",
        "image/svg+xml"
    )

    private val EXTENSION_TO_MIME = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "svg" to "image/svg+xml",
        "pdf" to "application/pdf",
        "md" to "text/markdown",
        "markdown" to "text/markdown",
        "txt" to "text/plain",
        "log" to "text/plain",
        "csv" to "text/csv",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "json" to "application/json",
        "xml" to "application/xml",
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "ts" to "video/mp2t",
        "flv" to "video/x-flv",
        "mp3" to "audio/mpeg",
        "flac" to "audio/flac",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "aac" to "audio/aac",
        "zip" to "application/zip",
        "jar" to "application/java-archive",
        "apk" to "application/vnd.android.package-archive",
        "epub" to "application/epub+zip",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "bz2" to "application/x-bzip2",
        "xz" to "application/x-xz",
        "rtf" to "application/rtf",
        "psd" to "image/vnd.adobe.photoshop",
        "iso" to "application/x-iso9660-image"
    )

    @JvmStatic
    fun classify(fileName: String, mimeType: String?): FilePreviewType {
        val ext = extractExtension(fileName)
        val lowerName = fileName.lowercase(Locale.ROOT)
        val normalizedMime = normalizeMime(mimeType)

        if (ext in PDF_EXTENSIONS || normalizedMime == "application/pdf") {
            return FilePreviewType.PDF
        }
        if (ext in MARKDOWN_EXTENSIONS || normalizedMime == "text/markdown" || normalizedMime == "text/x-markdown") {
            return FilePreviewType.MARKDOWN
        }
        if (ext in IMAGE_EXTENSIONS) {
            return FilePreviewType.IMAGE
        }
        if (ext in VIDEO_EXTENSIONS) {
            return FilePreviewType.VIDEO
        }
        if (ext in AUDIO_EXTENSIONS) {
            return FilePreviewType.AUDIO
        }
        if (ext in ARCHIVE_EXTENSIONS) {
            return FilePreviewType.ARCHIVE
        }
        if (ext in TEXT_EXTENSIONS || lowerName in KNOWN_TEXT_FILENAMES) {
            return FilePreviewType.TEXT
        }

        return when {
            normalizedMime == "image/svg+xml" -> FilePreviewType.TEXT
            normalizedMime.startsWith("image/") -> FilePreviewType.IMAGE
            normalizedMime.startsWith("video/") -> FilePreviewType.VIDEO
            normalizedMime.startsWith("audio/") -> FilePreviewType.AUDIO
            normalizedMime.startsWith("text/") || normalizedMime in TEXT_MIMES -> FilePreviewType.TEXT
            normalizedMime == "application/zip" ||
                normalizedMime == "application/vnd.android.package-archive" ||
                normalizedMime == "application/epub+zip" -> FilePreviewType.ARCHIVE
            else -> FilePreviewType.UNSUPPORTED
        }
    }

    @JvmStatic
    fun isBuiltInSupported(fileName: String, mimeType: String?): Boolean {
        return classify(fileName, mimeType) != FilePreviewType.UNSUPPORTED
    }

    @JvmStatic
    fun isStreamableMedia(fileName: String, mimeType: String?): Boolean {
        val type = classify(fileName, mimeType)
        return type == FilePreviewType.VIDEO || type == FilePreviewType.AUDIO
    }

    @JvmStatic
    fun canAttemptTextFallback(sizeBytes: Long): Boolean {
        return sizeBytes in 0L..MAX_TEXT_PREVIEW_BYTES
    }

    @JvmStatic
    fun extractExtension(fileName: String): String {
        val slash = fileName.lastIndexOf('/')
        val base = if (slash >= 0) fileName.substring(slash + 1) else fileName
        val dot = base.lastIndexOf('.')
        if (dot <= 0 || dot >= base.length - 1) return ""
        return base.substring(dot + 1).lowercase(Locale.ROOT)
    }

    @JvmStatic
    fun resolveExternalMimeType(fileName: String, mimeType: String?): String {
        val normalized = normalizeMime(mimeType)
        if (normalized.isNotEmpty() && normalized != "application/octet-stream" && normalized != "*/*") {
            return normalized
        }
        val ext = extractExtension(fileName)
        return EXTENSION_TO_MIME[ext] ?: "*/*"
    }

    @JvmStatic
    fun formatDisplayType(fileName: String, mimeType: String?): String {
        val ext = extractExtension(fileName)
        if (ext.isNotEmpty()) {
            return ".${ext.uppercase(Locale.ROOT)}"
        }
        val normalized = normalizeMime(mimeType)
        if (normalized.isNotEmpty() && normalized != "application/octet-stream") {
            return normalized
        }
        return "UNKNOWN"
    }

    @JvmStatic
    fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            // Fall through to GB18030 for legacy GBK/GB2312 Chinese text files
        }
        return try {
            String(bytes, Charset.forName("GB18030"))
        } catch (_: Exception) {
            String(bytes, StandardCharsets.UTF_8)
        }
    }

    @JvmStatic
    fun formatFileSize(bytes: Long): String {
        if (bytes < 0L) return ""
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(exp.toDouble())
        return String.format(Locale.US, "%.1f %s", value, units[exp])
    }

    @JvmStatic
    fun formatDuration(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    private fun normalizeMime(mimeType: String?): String {
        if (mimeType.isNullOrBlank()) return ""
        return mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    }
}
