package ca.pkay.rcloneexplorer.Preview

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import ca.pkay.rcloneexplorer.BuildConfig
import ca.pkay.rcloneexplorer.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import es.dmoral.toasty.Toasty
import java.io.File

/**
 * Unified entry point for built-in file previews, image gallery swiping, inline remote editing,
 * external-app handoff, and unsupported format dialogs.
 */
object FilePreviewLauncher {

    @JvmStatic
    @JvmOverloads
    fun openLocal(
        context: Context,
        file: File,
        displayName: String = file.name,
        mimeType: String? = null,
        forceType: FilePreviewType? = null,
        remoteSpec: String? = null
    ) {
        val intent = Intent(context, FilePreviewActivity::class.java).apply {
            putExtra(FilePreviewActivity.EXTRA_FILE_PATH, file.absolutePath)
            putExtra(FilePreviewActivity.EXTRA_DISPLAY_NAME, displayName)
            putExtra(FilePreviewActivity.EXTRA_MIME_TYPE, mimeType ?: "")
            putExtra(FilePreviewActivity.EXTRA_FILE_SIZE, file.length())
            if (forceType != null) {
                putExtra(FilePreviewActivity.EXTRA_FORCE_TYPE, forceType.name)
            }
            if (!remoteSpec.isNullOrBlank()) {
                putExtra(FilePreviewActivity.EXTRA_REMOTE_SPEC, remoteSpec)
            }
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }

    @JvmStatic
    fun openLocalGallery(
        context: Context,
        filePaths: ArrayList<String>,
        displayNames: ArrayList<String>,
        startIndex: Int
    ) {
        if (filePaths.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, filePaths.lastIndex)
        val firstFile = File(filePaths[safeIndex])
        val firstName = displayNames.getOrNull(safeIndex) ?: firstFile.name
        val intent = Intent(context, FilePreviewActivity::class.java).apply {
            putExtra(FilePreviewActivity.EXTRA_FILE_PATH, firstFile.absolutePath)
            putExtra(FilePreviewActivity.EXTRA_DISPLAY_NAME, firstName)
            putExtra(FilePreviewActivity.EXTRA_MIME_TYPE, "image/*")
            putExtra(FilePreviewActivity.EXTRA_FILE_SIZE, firstFile.length())
            putExtra(FilePreviewActivity.EXTRA_FORCE_TYPE, FilePreviewType.IMAGE.name)
            putStringArrayListExtra(FilePreviewActivity.EXTRA_GALLERY_PATHS, filePaths)
            putStringArrayListExtra(FilePreviewActivity.EXTRA_GALLERY_NAMES, displayNames)
            putExtra(FilePreviewActivity.EXTRA_GALLERY_INDEX, safeIndex)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }

    @JvmStatic
    fun openStream(
        context: Context,
        streamUrl: String,
        displayName: String,
        mimeType: String?,
        fileSize: Long,
        ownsStreamingService: Boolean
    ) {
        val intent = Intent(context, FilePreviewActivity::class.java).apply {
            putExtra(FilePreviewActivity.EXTRA_STREAM_URL, streamUrl)
            putExtra(FilePreviewActivity.EXTRA_DISPLAY_NAME, displayName)
            putExtra(FilePreviewActivity.EXTRA_MIME_TYPE, mimeType ?: "")
            putExtra(FilePreviewActivity.EXTRA_FILE_SIZE, fileSize)
            putExtra(FilePreviewActivity.EXTRA_OWNS_STREAM, ownsStreamingService)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }

    @JvmStatic
    @JvmOverloads
    fun openWithExternalApp(
        context: Context,
        file: File,
        mimeType: String?,
        forceChooser: Boolean = true
    ): Boolean {
        val uri = try {
            FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
        } catch (_: Exception) {
            Toasty.error(context, context.getString(R.string.file_preview_cannot_share_path), Toast.LENGTH_SHORT, true).show()
            return false
        }

        val resolvedMime = FilePreviewClassifier.resolveExternalMimeType(file.name, mimeType)
        if (tryLaunchView(context, uri, resolvedMime, forceChooser, grantRead = true)) {
            return true
        }
        if (resolvedMime != "*/*" && tryLaunchView(context, uri, "*/*", forceChooser = true, grantRead = true)) {
            return true
        }
        Toasty.info(context, context.getString(R.string.dual_pane_no_app_to_open), Toast.LENGTH_SHORT, true).show()
        return false
    }

    @JvmStatic
    @JvmOverloads
    fun openStreamWithExternalApp(
        context: Context,
        streamUrl: String,
        displayName: String,
        mimeType: String?,
        forceChooser: Boolean = true
    ): Boolean {
        val uri = Uri.parse(streamUrl)
        val type = FilePreviewClassifier.classify(displayName, mimeType)
        val streamMime = when (type) {
            FilePreviewType.VIDEO -> "video/*"
            FilePreviewType.AUDIO -> "audio/*"
            else -> FilePreviewClassifier.resolveExternalMimeType(displayName, mimeType)
        }
        if (tryLaunchView(context, uri, streamMime, forceChooser, grantRead = false)) {
            return true
        }
        if (streamMime != "*/*" && tryLaunchView(context, uri, "*/*", forceChooser = true, grantRead = false)) {
            return true
        }
        Toasty.info(context, context.getString(R.string.dual_pane_no_app_to_open), Toast.LENGTH_SHORT, true).show()
        return false
    }

    @JvmStatic
    fun shareLocalFile(context: Context, file: File, mimeType: String?) {
        try {
            val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val resolvedMime = FilePreviewClassifier.resolveExternalMimeType(file.name, mimeType)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, context.getString(R.string.file_preview_share))
            if (context !is Activity) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } catch (_: Exception) {
            Toasty.info(context, context.getString(R.string.dual_pane_no_app_to_open), Toast.LENGTH_SHORT, true).show()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showUnsupportedFormatDialog(
        activity: Activity,
        fileName: String,
        mimeType: String?,
        sizeBytes: Long,
        isRemote: Boolean,
        onOpenExternal: Runnable,
        onTryTextPreview: Runnable? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val typeLabel = FilePreviewClassifier.formatDisplayType(fileName, mimeType)
        val sizeLabel = FilePreviewClassifier.formatFileSize(sizeBytes)
        val detail = if (sizeLabel.isNotEmpty()) "$typeLabel · $sizeLabel" else typeLabel
        val messageRes = if (isRemote) {
            R.string.file_preview_unsupported_message_remote
        } else {
            R.string.file_preview_unsupported_message_local
        }
        val positiveRes = if (isRemote) {
            R.string.file_preview_download_and_open_other
        } else {
            R.string.file_preview_open_other_app
        }

        val builder = MaterialAlertDialogBuilder(activity, R.style.RoundedCornersDialog)
            .setTitle(R.string.file_preview_unsupported_title)
            .setMessage(activity.getString(messageRes, fileName, detail))
            .setPositiveButton(positiveRes) { _, _ -> onOpenExternal.run() }
            .setNegativeButton(R.string.cancel, null)

        if (onTryTextPreview != null && FilePreviewClassifier.canAttemptTextFallback(sizeBytes)) {
            builder.setNeutralButton(R.string.file_preview_try_as_text) { _, _ ->
                onTryTextPreview.run()
            }
        }

        builder.show()
    }

    private fun tryLaunchView(
        context: Context,
        uri: Uri,
        mimeType: String,
        forceChooser: Boolean,
        grantRead: Boolean
    ): Boolean {
        return try {
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                if (grantRead) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val finalIntent = if (forceChooser) {
                Intent.createChooser(viewIntent, context.getString(R.string.file_preview_open_other_app))
            } else {
                viewIntent
            }
            if (context !is Activity) {
                finalIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(finalIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
