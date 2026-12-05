package ca.pkay.rcloneexplorer.DualPane

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Preview.FilePreviewClassifier
import ca.pkay.rcloneexplorer.Preview.FilePreviewLauncher
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Services.StreamingService
import ca.pkay.rcloneexplorer.util.ActivityHelper
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Handles remote HTTP media streaming via [StreamingService] and lightweight built-in text preview
 * inside Dual-Pane File Manager.
 */
object DualPaneMediaPreviewHelper {

    private const val MAX_PREVIEWABLE_TEXT_BYTES = 512L * 1024L
    private const val MAX_READ_BYTES = 256 * 1024

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "mov", "webm", "avi", "m4v", "ts", "flv", "3gp"
    )
    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "wav", "m4a", "ogg", "opus", "aac"
    )
    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "json", "xml", "yaml", "yml",
        "ini", "conf", "cfg", "properties", "log", "sh",
        "py", "kt", "java", "js", "ts", "html", "css", "csv", "toml", "gradle", "sql"
    )
    private val TEXT_MIMES = setOf(
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-javascript",
        "application/x-sh"
    )

    @JvmStatic
    fun isStreamableMedia(fileName: String, mimeType: String): Boolean {
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        if (lowerMime.startsWith("video/") || lowerMime.startsWith("audio/")) {
            return true
        }
        val ext = extractExtension(fileName)
        return ext in VIDEO_EXTENSIONS || ext in AUDIO_EXTENSIONS
    }

    @JvmStatic
    fun isPreviewableText(fileName: String, mimeType: String, sizeBytes: Long): Boolean {
        if (sizeBytes < 0L || sizeBytes > MAX_PREVIEWABLE_TEXT_BYTES) {
            return false
        }
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        if (lowerMime.startsWith("text/") || lowerMime in TEXT_MIMES) {
            return true
        }
        val ext = extractExtension(fileName)
        return ext in TEXT_EXTENSIONS
    }

    @JvmStatic
    fun resolveStreamMimeType(fileName: String, mimeType: String): String {
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        val ext = extractExtension(fileName)
        return when {
            lowerMime.startsWith("video/") || ext in VIDEO_EXTENSIONS -> "video/*"
            lowerMime.startsWith("audio/") || ext in AUDIO_EXTENSIONS -> "audio/*"
            else -> "*/*"
        }
    }

    private fun extractExtension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot >= fileName.length - 1) return ""
        return fileName.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun startRemoteStream(
        activity: Activity,
        remote: RemoteItem,
        entry: PaneEntry.Item,
        ioExecutor: ExecutorService,
        mainHandler: Handler,
        useBuiltInPreview: Boolean = true
    ) {
        val cancelled = AtomicBoolean(false)
        val serveIntent = Intent(activity, StreamingService::class.java)

        val progressDialog: AlertDialog = MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
            .setTitle(entry.name)
            .setMessage(activity.getString(R.string.dual_pane_starting_stream))
            .setCancelable(true)
            .setNegativeButton(R.string.cancel) { _, _ ->
                cancelled.set(true)
                activity.stopService(Intent(activity, StreamingService::class.java))
            }
            .setOnCancelListener {
                cancelled.set(true)
                activity.stopService(Intent(activity, StreamingService::class.java))
            }
            .create()
        progressDialog.show()

        ioExecutor.execute {
            val port = allocatePort(8080)
            serveIntent.putExtra(StreamingService.SERVE_PATH_ARG, entry.path)
            serveIntent.putExtra(StreamingService.REMOTE_ARG, remote)
            serveIntent.putExtra(StreamingService.SHOW_NOTIFICATION_TEXT, false)
            serveIntent.putExtra(StreamingService.SERVE_PORT, port)
            serveIntent.putExtra(StreamingService.SERVE_PROTOCOL, StreamingService.SERVE_HTTP)

            mainHandler.post {
                if (!cancelled.get() && !activity.isFinishing) {
                    activity.stopService(Intent(activity, StreamingService::class.java))
                    ActivityHelper.tryStartService(activity, serveIntent)
                }
            }

            val streamUri = Uri.parse("http://127.0.0.1:$port")
                .buildUpon()
                .appendPath(entry.name)
                .build()

            val client = OkHttpClient.Builder().build()
            val headRequest = Request.Builder().url(streamUri.toString()).head().build()

            var ready = false
            var remainingMs = 15_000L
            while (remainingMs > 0L && !cancelled.get()) {
                val startNs = System.nanoTime()
                try {
                    client.newCall(headRequest).execute().use { resp ->
                        if (resp.code == 200) {
                            ready = true
                        }
                    }
                } catch (_: Exception) {
                }
                if (ready) break
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    break
                }
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(250L)
                remainingMs -= elapsedMs
            }

            mainHandler.post {
                if (progressDialog.isShowing) {
                    progressDialog.dismiss()
                }
                if (cancelled.get() || activity.isFinishing || activity.isDestroyed) {
                    activity.stopService(Intent(activity, StreamingService::class.java))
                    return@post
                }
                if (!ready) {
                    activity.stopService(Intent(activity, StreamingService::class.java))
                    Toasty.error(activity, activity.getString(R.string.streaming_task_failed), Toast.LENGTH_LONG, true).show()
                    return@post
                }
                if (useBuiltInPreview) {
                    FilePreviewLauncher.openStream(
                        context = activity,
                        streamUrl = streamUri.toString(),
                        displayName = entry.name,
                        mimeType = entry.mimeType,
                        fileSize = entry.size,
                        ownsStreamingService = true
                    )
                } else {
                    val launched = FilePreviewLauncher.openStreamWithExternalApp(
                        context = activity,
                        streamUrl = streamUri.toString(),
                        displayName = entry.name,
                        mimeType = entry.mimeType,
                        forceChooser = true
                    )
                    if (!launched) {
                        activity.stopService(Intent(activity, StreamingService::class.java))
                    }
                }
            }
        }
    }

    fun showTextPreviewDialog(
        activity: Activity,
        title: String,
        file: File,
        onOpenExternally: () -> Unit,
        ioExecutor: ExecutorService,
        mainHandler: Handler
    ) {
        ioExecutor.execute {
            val content = try {
                readPreviewText(file, activity.getString(R.string.dual_pane_text_preview_truncated))
            } catch (_: Exception) {
                null
            }
            mainHandler.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (content == null) {
                    onOpenExternally()
                    return@post
                }
                val pad = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    16f,
                    activity.resources.displayMetrics
                ).toInt()
                val tv = TextView(activity).apply {
                    text = content
                    typeface = Typeface.MONOSPACE
                    textSize = 12f
                    setTextIsSelectable(true)
                    setPadding(pad, pad / 2, pad, pad / 2)
                    setTextColor(
                        MaterialColors.getColor(
                            this,
                            com.google.android.material.R.attr.colorOnSurface,
                            activity.getColor(R.color.md_theme_light_onSurface)
                        )
                    )
                }
                val scroll = ScrollView(activity).apply {
                    addView(tv)
                }
                MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
                    .setTitle(title)
                    .setView(scroll)
                    .setNeutralButton(R.string.dual_pane_copy_content) { _, _ ->
                        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(title, content))
                        Toasty.info(activity, activity.getString(R.string.dual_pane_copied_to_clipboard), Toast.LENGTH_SHORT, true).show()
                    }
                    .setNegativeButton(R.string.dual_pane_open_external) { _, _ ->
                        onOpenExternally()
                    }
                    .setPositiveButton(R.string.ok, null)
                    .show()
            }
        }
    }

    private fun readPreviewText(file: File, truncatedNotice: String): String {
        FileInputStream(file).use { input ->
            val buf = ByteArray(MAX_READ_BYTES + 1)
            var total = 0
            while (total < buf.size) {
                val read = input.read(buf, total, buf.size - total)
                if (read <= 0) break
                total += read
            }
            val truncated = total > MAX_READ_BYTES
            val len = if (truncated) MAX_READ_BYTES else total
            val text = String(buf, 0, len, StandardCharsets.UTF_8)
            return if (truncated) "$text\n\n$truncatedNotice" else text
        }
    }

    private fun allocatePort(fallback: Int): Int {
        return try {
            ServerSocket(0).use { socket -> socket.localPort }
        } catch (_: Exception) {
            fallback
        }
    }
}
