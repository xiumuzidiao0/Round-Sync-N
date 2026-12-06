package ca.pkay.rcloneexplorer.Preview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.text.HtmlCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.Services.StreamingService
import ca.pkay.rcloneexplorer.util.ActivityHelper
import ca.pkay.rcloneexplorer.util.AppExecutors
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import es.dmoral.toasty.Toasty
import org.markdownj.MarkdownProcessor
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

/**
 * Full-screen built-in previewer supporting:
 * - Image gallery swipe + pinch/double-tap zoom + tap-to-toggle immersive fullscreen
 * - PDF native paging (PdfRenderer)
 * - Markdown (rendered/raw toggle) & Text/Code viewer with inline Edit & Save (including remote upload-back)
 * - Video & Audio (local & remote HTTP streaming with seamless external handoff)
 * - ZIP/JAR/APK/EPUB archive listing with tap-to-preview extracted entries
 */
class FilePreviewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val EXTRA_STREAM_URL = "extra_stream_url"
        const val EXTRA_DISPLAY_NAME = "extra_display_name"
        const val EXTRA_MIME_TYPE = "extra_mime_type"
        const val EXTRA_FILE_SIZE = "extra_file_size"
        const val EXTRA_FORCE_TYPE = "extra_force_type"
        const val EXTRA_OWNS_STREAM = "extra_owns_stream"
        const val EXTRA_REMOTE_SPEC = "extra_remote_spec"
        const val EXTRA_GALLERY_PATHS = "extra_gallery_paths"
        const val EXTRA_GALLERY_NAMES = "extra_gallery_names"
        const val EXTRA_GALLERY_INDEX = "extra_gallery_index"

        private const val MAX_ARCHIVE_DISPLAY_ENTRIES = 2000
        private const val MAX_PDF_BITMAP_CACHE_KB = 20 * 1024
    }

    private lateinit var appBarLayout: AppBarLayout
    private lateinit var toolbar: Toolbar
    private lateinit var loadingView: ProgressBar
    private lateinit var errorContainer: View
    private lateinit var errorMessageView: TextView
    private lateinit var errorOpenExternalBtn: MaterialButton

    private lateinit var imageContainer: View
    private lateinit var imagePager: RecyclerView
    private lateinit var galleryCounter: TextView

    private lateinit var textContainer: View
    private lateinit var textBanner: TextView
    private lateinit var textScrollWrapped: View
    private lateinit var textViewWrapped: TextView
    private lateinit var textScrollUnwrapped: View
    private lateinit var textViewUnwrapped: TextView
    private lateinit var textEditorScroll: View
    private lateinit var textEditor: EditText

    private lateinit var pdfRecycler: RecyclerView

    private lateinit var videoContainer: View
    private lateinit var videoView: VideoView

    private lateinit var audioContainer: View
    private lateinit var audioTitle: TextView
    private lateinit var audioSubtitle: TextView
    private lateinit var audioSeekBar: SeekBar
    private lateinit var audioElapsed: TextView
    private lateinit var audioDuration: TextView
    private lateinit var audioPlayPause: FloatingActionButton

    private lateinit var archiveContainer: View
    private lateinit var archiveSummary: TextView
    private lateinit var archiveRecycler: RecyclerView

    private val mainHandler = Handler(Looper.getMainLooper())

    private var localFile: File? = null
    private var streamUrl: String? = null
    private var remoteSpec: String? = null
    private var displayName: String = ""
    private var mimeType: String = ""
    private var fileSize: Long = -1L
    private var ownsStreamingService: Boolean = false
    private var handedOffStreamToExternal: Boolean = false
    private var previewType: FilePreviewType = FilePreviewType.UNSUPPORTED

    // Image gallery & immersive state
    private data class GalleryItem(val file: File, val displayName: String)
    private var galleryItems: List<GalleryItem> = emptyList()
    private var galleryIndex: Int = 0
    private var isImmersiveFullscreen: Boolean = false

    // Text / Markdown & editor state
    private var rawTextContent: String? = null
    private var renderedMarkdownHtml: CharSequence? = null
    private var showRenderedMarkdown: Boolean = false
    private var wordWrapEnabled: Boolean = true
    private var textWasTruncated: Boolean = false
    private var isEditMode: Boolean = false
    private var isSavingText: Boolean = false

    // PDF state
    private val pdfLock = Any()
    private var pdfDescriptor: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    @Volatile
    private var pdfClosed: Boolean = false
    private val pdfBitmapCache = object : LruCache<Int, Bitmap>(MAX_PDF_BITMAP_CACHE_KB) {
        override fun sizeOf(key: Int, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    // Audio state
    private var mediaPlayer: MediaPlayer? = null
    private var audioPrepared: Boolean = false
    private var userSeekingAudio: Boolean = false
    private val audioProgressUpdater = object : Runnable {
        override fun run() {
            val mp = mediaPlayer ?: return
            if (audioPrepared && !userSeekingAudio) {
                try {
                    val pos = mp.currentPosition
                    audioSeekBar.progress = pos
                    audioElapsed.text = FilePreviewClassifier.formatDuration(pos.toLong())
                } catch (_: IllegalStateException) {
                }
            }
            if (!isFinishing && !isDestroyed) {
                mainHandler.postDelayed(this, 350L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ActivityHelper.applyTheme(this)
        setContentView(R.layout.activity_file_preview)
        ca.pkay.rcloneexplorer.util.EdgeToEdgeHelper.enable(this)

        bindViews()
        readExtras()
        setupToolbar()
        setupBackNavigation()
        startPreview()
    }

    private fun bindViews() {
        appBarLayout = findViewById(R.id.preview_appbar)
        toolbar = findViewById(R.id.preview_toolbar)
        loadingView = findViewById(R.id.preview_loading)
        errorContainer = findViewById(R.id.preview_error_container)
        errorMessageView = findViewById(R.id.preview_error_message)
        errorOpenExternalBtn = findViewById(R.id.preview_error_open_external)

        imageContainer = findViewById(R.id.preview_image_container)
        imagePager = findViewById(R.id.preview_image_pager)
        galleryCounter = findViewById(R.id.preview_gallery_counter)

        textContainer = findViewById(R.id.preview_text_container)
        textBanner = findViewById(R.id.preview_text_banner)
        textScrollWrapped = findViewById(R.id.preview_text_scroll_wrapped)
        textViewWrapped = findViewById(R.id.preview_text_view_wrapped)
        textScrollUnwrapped = findViewById(R.id.preview_text_scroll_unwrapped)
        textViewUnwrapped = findViewById(R.id.preview_text_view_unwrapped)
        textEditorScroll = findViewById(R.id.preview_text_editor_scroll)
        textEditor = findViewById(R.id.preview_text_editor)

        pdfRecycler = findViewById(R.id.preview_pdf_recycler)

        videoContainer = findViewById(R.id.preview_video_container)
        videoView = findViewById(R.id.preview_video_view)

        audioContainer = findViewById(R.id.preview_audio_container)
        audioTitle = findViewById(R.id.preview_audio_title)
        audioSubtitle = findViewById(R.id.preview_audio_subtitle)
        audioSeekBar = findViewById(R.id.preview_audio_seekbar)
        audioElapsed = findViewById(R.id.preview_audio_elapsed)
        audioDuration = findViewById(R.id.preview_audio_duration)
        audioPlayPause = findViewById(R.id.preview_audio_play_pause)

        archiveContainer = findViewById(R.id.preview_archive_container)
        archiveSummary = findViewById(R.id.preview_archive_summary)
        archiveRecycler = findViewById(R.id.preview_archive_recycler)

        errorOpenExternalBtn.setOnClickListener { openInExternalApp() }
    }

    private fun readExtras() {
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH)
        localFile = if (!filePath.isNullOrBlank()) File(filePath) else null
        streamUrl = intent.getStringExtra(EXTRA_STREAM_URL)
        remoteSpec = intent.getStringExtra(EXTRA_REMOTE_SPEC)?.takeIf { it.isNotBlank() }
        displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME)
            ?: localFile?.name
            ?: getString(R.string.file_preview_title)
        mimeType = intent.getStringExtra(EXTRA_MIME_TYPE) ?: ""
        fileSize = intent.getLongExtra(EXTRA_FILE_SIZE, localFile?.length() ?: -1L)
        ownsStreamingService = intent.getBooleanExtra(EXTRA_OWNS_STREAM, false)

        val paths = intent.getStringArrayListExtra(EXTRA_GALLERY_PATHS)
        val names = intent.getStringArrayListExtra(EXTRA_GALLERY_NAMES)
        if (!paths.isNullOrEmpty()) {
            galleryItems = paths.mapIndexed { idx, p ->
                val f = File(p)
                GalleryItem(f, names?.getOrNull(idx) ?: f.name)
            }
            galleryIndex = intent.getIntExtra(EXTRA_GALLERY_INDEX, 0).coerceIn(0, galleryItems.lastIndex)
            val current = galleryItems[galleryIndex]
            localFile = current.file
            displayName = current.displayName
            fileSize = current.file.length()
        }

        val forced = intent.getStringExtra(EXTRA_FORCE_TYPE)
        previewType = if (!forced.isNullOrBlank()) {
            try {
                FilePreviewType.valueOf(forced)
            } catch (_: IllegalArgumentException) {
                FilePreviewClassifier.classify(displayName, mimeType)
            }
        } else {
            FilePreviewClassifier.classify(displayName, mimeType)
        }
    }

    private fun setupToolbar() {
        setSupportActionBar(toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setDisplayShowHomeEnabled(true)
            title = displayName
            subtitle = buildDefaultSubtitle()
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isEditMode) {
                    confirmExitEditMode(finishAfter = false)
                } else {
                    finish()
                }
            }
        })
    }

    private fun buildDefaultSubtitle(): String {
        val typeLabel = FilePreviewClassifier.formatDisplayType(displayName, mimeType)
        val sizeLabel = FilePreviewClassifier.formatFileSize(fileSize)
        return if (sizeLabel.isNotEmpty()) "$typeLabel · $sizeLabel" else typeLabel
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_file_preview, menu)
        val isTextual = previewType == FilePreviewType.TEXT || previewType == FilePreviewType.MARKDOWN
        val canEdit = isTextual && localFile != null && !textWasTruncated && rawTextContent != null

        menu.findItem(R.id.action_preview_save)?.isVisible = isEditMode
        menu.findItem(R.id.action_preview_cancel_edit)?.isVisible = isEditMode
        menu.findItem(R.id.action_preview_edit)?.isVisible = canEdit && !isEditMode
        menu.findItem(R.id.action_preview_open_external)?.isVisible = !isEditMode
        menu.findItem(R.id.action_preview_share)?.isVisible = localFile != null && !isEditMode
        menu.findItem(R.id.action_preview_copy)?.isVisible = isTextual && !isEditMode
        menu.findItem(R.id.action_preview_toggle_wrap)?.isVisible = isTextual && !isEditMode && !showRenderedMarkdown
        menu.findItem(R.id.action_preview_toggle_markdown)?.apply {
            isVisible = previewType == FilePreviewType.MARKDOWN && !isEditMode
            title = if (showRenderedMarkdown) {
                getString(R.string.file_preview_toggle_source)
            } else {
                getString(R.string.file_preview_toggle_rendered)
            }
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                if (isEditMode) {
                    confirmExitEditMode(finishAfter = false)
                } else {
                    finish()
                }
                true
            }
            R.id.action_preview_edit -> {
                enterEditMode()
                true
            }
            R.id.action_preview_save -> {
                saveEditedText()
                true
            }
            R.id.action_preview_cancel_edit -> {
                confirmExitEditMode(finishAfter = false)
                true
            }
            R.id.action_preview_open_external -> {
                openInExternalApp()
                true
            }
            R.id.action_preview_share -> {
                localFile?.let { FilePreviewLauncher.shareLocalFile(this, it, mimeType) }
                true
            }
            R.id.action_preview_copy -> {
                val content = rawTextContent
                if (!content.isNullOrEmpty()) {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText(displayName, content))
                    Toasty.info(this, getString(R.string.dual_pane_copied_to_clipboard), Toast.LENGTH_SHORT, true).show()
                }
                true
            }
            R.id.action_preview_toggle_wrap -> {
                wordWrapEnabled = !wordWrapEnabled
                renderTextState()
                true
            }
            R.id.action_preview_toggle_markdown -> {
                showRenderedMarkdown = !showRenderedMarkdown
                renderTextState()
                invalidateOptionsMenu()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun startPreview() {
        val file = localFile
        val stream = streamUrl

        if (file == null && stream.isNullOrBlank()) {
            showError(getString(R.string.file_preview_load_failed))
            return
        }

        if (file != null && !file.exists()) {
            showError(getString(R.string.file_preview_load_failed))
            return
        }

        when (previewType) {
            FilePreviewType.IMAGE -> if (file != null) loadImageGallery(file) else showUnsupported()
            FilePreviewType.PDF -> if (file != null) loadPdf(file) else showUnsupported()
            FilePreviewType.MARKDOWN -> if (file != null) loadText(file, isMarkdown = true) else showUnsupported()
            FilePreviewType.TEXT -> if (file != null) loadText(file, isMarkdown = false) else showUnsupported()
            FilePreviewType.VIDEO -> loadVideo(file, stream)
            FilePreviewType.AUDIO -> loadAudio(file, stream)
            FilePreviewType.ARCHIVE -> if (file != null) loadArchive(file) else showUnsupported()
            FilePreviewType.UNSUPPORTED -> showUnsupported()
        }
    }

    private fun showLoading(visible: Boolean) {
        loadingView.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun showUnsupported() {
        showLoading(false)
        showError(
            getString(
                R.string.file_preview_unsupported_inline,
                FilePreviewClassifier.formatDisplayType(displayName, mimeType)
            )
        )
    }

    private fun showError(message: String) {
        showLoading(false)
        imageContainer.visibility = View.GONE
        textContainer.visibility = View.GONE
        pdfRecycler.visibility = View.GONE
        videoContainer.visibility = View.GONE
        audioContainer.visibility = View.GONE
        archiveContainer.visibility = View.GONE
        errorMessageView.text = message
        errorContainer.visibility = View.VISIBLE
    }

    private fun openInExternalApp() {
        val file = localFile
        val stream = streamUrl
        if (file != null && file.exists()) {
            FilePreviewLauncher.openWithExternalApp(this, file, mimeType, forceChooser = true)
        } else if (!stream.isNullOrBlank()) {
            val launched = FilePreviewLauncher.openStreamWithExternalApp(
                this,
                stream,
                displayName,
                mimeType,
                forceChooser = true
            )
            if (launched && ownsStreamingService) {
                handedOffStreamToExternal = true
            }
        }
    }

    // ==================== Image Gallery + Immersive Fullscreen ====================

    private fun loadImageGallery(initialFile: File) {
        imageContainer.visibility = View.VISIBLE
        if (galleryItems.isEmpty()) {
            galleryItems = listOf(GalleryItem(initialFile, displayName))
            galleryIndex = 0
        }

        val lm = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        imagePager.layoutManager = lm
        imagePager.adapter = GalleryAdapter(galleryItems)

        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(imagePager)

        imagePager.scrollToPosition(galleryIndex)
        updateGalleryHeader(galleryIndex, dimensionsText = null)

        imagePager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val snapView = snapHelper.findSnapView(lm) ?: return
                    val pos = lm.getPosition(snapView)
                    if (pos != RecyclerView.NO_POSITION && pos != galleryIndex) {
                        galleryIndex = pos
                        updateGalleryHeader(pos, dimensionsText = null)
                    }
                }
            }
        })
    }

    private fun updateGalleryHeader(index: Int, dimensionsText: String?) {
        val item = galleryItems.getOrNull(index) ?: return
        localFile = item.file
        displayName = item.displayName
        fileSize = item.file.length()

        supportActionBar?.title = item.displayName
        val sizeLabel = FilePreviewClassifier.formatFileSize(fileSize)
        val subtitle = when {
            !dimensionsText.isNullOrBlank() && sizeLabel.isNotEmpty() -> "$dimensionsText · $sizeLabel"
            !dimensionsText.isNullOrBlank() -> dimensionsText
            else -> buildDefaultSubtitle()
        }
        supportActionBar?.subtitle = subtitle

        if (galleryItems.size > 1) {
            galleryCounter.text = getString(R.string.file_preview_gallery_counter, index + 1, galleryItems.size)
            if (!isImmersiveFullscreen) {
                galleryCounter.visibility = View.VISIBLE
            }
        } else {
            galleryCounter.visibility = View.GONE
        }
    }

    private fun toggleImmersiveFullscreen() {
        isImmersiveFullscreen = !isImmersiveFullscreen
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isImmersiveFullscreen) {
            appBarLayout.visibility = View.GONE
            galleryCounter.visibility = View.GONE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            appBarLayout.visibility = View.VISIBLE
            if (galleryItems.size > 1) {
                galleryCounter.visibility = View.VISIBLE
            }
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private inner class GalleryAdapter(private val items: List<GalleryItem>) :
        RecyclerView.Adapter<GalleryAdapter.GalleryViewHolder>() {

        inner class GalleryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val zoomImage: ZoomableImageView = view.findViewById(R.id.gallery_zoom_image)
            val progress: ProgressBar = view.findViewById(R.id.gallery_image_loading)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): GalleryViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_preview_gallery_image, parent, false)
            return GalleryViewHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: GalleryViewHolder, position: Int) {
            val item = items[position]
            holder.zoomImage.onSingleTapListener = { toggleImmersiveFullscreen() }
            holder.progress.visibility = View.VISIBLE

            Glide.with(this@FilePreviewActivity)
                .load(item.file)
                .downsample(DownsampleStrategy.CENTER_INSIDE)
                .override(2048, 2048)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .skipMemoryCache(true)
                .listener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean
                    ): Boolean {
                        mainHandler.post {
                            if (!isFinishing && !isDestroyed) {
                                holder.progress.visibility = View.GONE
                                if (items.size == 1) {
                                    showError(getString(R.string.file_preview_image_load_failed))
                                } else {
                                    Toasty.warning(
                                        this@FilePreviewActivity,
                                        getString(R.string.file_preview_image_load_failed),
                                        Toast.LENGTH_SHORT,
                                        true
                                    ).show()
                                }
                            }
                        }
                        return false
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        mainHandler.post {
                            if (!isFinishing && !isDestroyed) {
                                holder.progress.visibility = View.GONE
                                if (holder.bindingAdapterPosition == galleryIndex) {
                                    val dims = "${resource.intrinsicWidth}×${resource.intrinsicHeight}"
                                    updateGalleryHeader(galleryIndex, dims)
                                }
                            }
                        }
                        return false
                    }
                })
                .into(holder.zoomImage)
        }
    }

    // ==================== Text / Markdown + Inline Editor ====================

    private fun loadText(file: File, isMarkdown: Boolean) {
        textContainer.visibility = View.VISIBLE
        showLoading(true)
        showRenderedMarkdown = isMarkdown
        AppExecutors.io().execute {
            val result = try {
                readLimitedBytes(file, FilePreviewClassifier.MAX_TEXT_READ_BYTES)
            } catch (_: Exception) {
                null
            }
            if (result == null) {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        showError(getString(R.string.file_preview_load_failed))
                    }
                }
                return@execute
            }
            val decoded = FilePreviewClassifier.decodeTextBytes(result.bytes)
            val mdSpanned = if (isMarkdown) renderMarkdownSafely(decoded) else null
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                showLoading(false)
                rawTextContent = decoded
                textWasTruncated = result.truncated
                renderedMarkdownHtml = mdSpanned
                if (mdSpanned == null) {
                    showRenderedMarkdown = false
                }
                if (result.truncated) {
                    textBanner.text = getString(
                        R.string.file_preview_text_truncated_banner,
                        FilePreviewClassifier.formatFileSize(FilePreviewClassifier.MAX_TEXT_READ_BYTES.toLong())
                    )
                    textBanner.visibility = View.VISIBLE
                } else {
                    textBanner.visibility = View.GONE
                }
                renderTextState()
                invalidateOptionsMenu()
            }
        }
    }

    private fun renderMarkdownSafely(text: String): CharSequence? {
        return try {
            val html = MarkdownProcessor().markdown(text)
            HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
        } catch (_: Exception) {
            null
        }
    }

    private fun enterEditMode() {
        if (isEditMode || textWasTruncated) return
        isEditMode = true
        textEditor.setText(rawTextContent ?: "")
        textEditor.setSelection(textEditor.text?.length ?: 0)
        renderTextState()
        supportActionBar?.subtitle = if (remoteSpec != null) {
            getString(R.string.file_preview_editing_remote)
        } else {
            getString(R.string.file_preview_editing_local)
        }
        invalidateOptionsMenu()
        textEditor.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(textEditor, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hasUnsavedEdits(): Boolean {
        if (!isEditMode) return false
        return textEditor.text?.toString() != (rawTextContent ?: "")
    }

    private fun confirmExitEditMode(finishAfter: Boolean) {
        if (!hasUnsavedEdits()) {
            exitEditMode()
            if (finishAfter) finish()
            return
        }
        MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
            .setTitle(R.string.file_preview_unsaved_title)
            .setMessage(R.string.file_preview_unsaved_message)
            .setPositiveButton(R.string.file_preview_save) { _, _ -> saveEditedText() }
            .setNeutralButton(R.string.file_preview_discard) { _, _ ->
                exitEditMode()
                if (finishAfter) finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exitEditMode() {
        isEditMode = false
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(textEditor.windowToken, 0)
        renderTextState()
        supportActionBar?.subtitle = buildDefaultSubtitle()
        invalidateOptionsMenu()
    }

    private fun saveEditedText() {
        if (isSavingText) return
        val file = localFile ?: return
        val newText = textEditor.text?.toString() ?: ""
        isSavingText = true

        val uploadingRemote = !remoteSpec.isNullOrBlank()
        var progressDialog: AlertDialog? = null
        if (uploadingRemote) {
            progressDialog = MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                .setTitle(displayName)
                .setMessage(R.string.file_preview_saving_remote)
                .setCancelable(false)
                .create()
            progressDialog.show()
        }

        AppExecutors.io().execute {
            var writeOk = false
            try {
                if (file.exists()) {
                    file.setWritable(true)
                }
                FileOutputStream(file, false).use { out ->
                    out.write(newText.toByteArray(StandardCharsets.UTF_8))
                    out.flush()
                }
                writeOk = true
            } catch (_: Exception) {
                writeOk = false
            }

            var remoteOk = true
            val spec = remoteSpec
            if (writeOk && !spec.isNullOrBlank()) {
                val proc = Rclone(this).crossTransfer(
                    file.absolutePath,
                    spec,
                    false,
                    false,
                    emptyList()
                )
                remoteOk = if (proc != null) {
                    try {
                        proc.waitFor() == 0
                    } catch (_: InterruptedException) {
                        proc.destroy()
                        false
                    }
                } else {
                    false
                }
            }

            val updatedMd = if (writeOk && previewType == FilePreviewType.MARKDOWN) {
                renderMarkdownSafely(newText)
            } else {
                null
            }

            mainHandler.post {
                isSavingText = false
                if (progressDialog?.isShowing == true) {
                    progressDialog.dismiss()
                }
                if (isFinishing || isDestroyed) return@post

                if (writeOk && remoteOk) {
                    rawTextContent = newText
                    fileSize = file.length()
                    if (previewType == FilePreviewType.MARKDOWN) {
                        renderedMarkdownHtml = updatedMd
                    }
                    exitEditMode()
                    val msgRes = if (uploadingRemote) {
                        R.string.file_preview_saved_remote
                    } else {
                        R.string.file_preview_saved_local
                    }
                    Toasty.success(this, getString(msgRes), Toast.LENGTH_SHORT, true).show()
                } else {
                    val errRes = if (!writeOk) {
                        R.string.file_preview_save_failed
                    } else {
                        R.string.file_preview_save_remote_failed
                    }
                    Toasty.error(this, getString(errRes), Toast.LENGTH_LONG, true).show()
                }
            }
        }
    }

    private fun renderTextState() {
        val raw = rawTextContent ?: ""
        if (isEditMode) {
            textScrollWrapped.visibility = View.GONE
            textScrollUnwrapped.visibility = View.GONE
            textEditorScroll.visibility = View.VISIBLE
            return
        }
        textEditorScroll.visibility = View.GONE
        if (showRenderedMarkdown && renderedMarkdownHtml != null) {
            textScrollWrapped.visibility = View.VISIBLE
            textScrollUnwrapped.visibility = View.GONE
            textViewWrapped.typeface = Typeface.SANS_SERIF
            textViewWrapped.textSize = 15f
            textViewWrapped.text = renderedMarkdownHtml
        } else if (wordWrapEnabled) {
            textScrollWrapped.visibility = View.VISIBLE
            textScrollUnwrapped.visibility = View.GONE
            textViewWrapped.typeface = Typeface.MONOSPACE
            textViewWrapped.textSize = 13f
            textViewWrapped.text = raw
        } else {
            textScrollWrapped.visibility = View.GONE
            textScrollUnwrapped.visibility = View.VISIBLE
            textViewUnwrapped.typeface = Typeface.MONOSPACE
            textViewUnwrapped.textSize = 13f
            textViewUnwrapped.text = raw
        }
    }

    private data class ReadResult(val bytes: ByteArray, val truncated: Boolean)

    private fun readLimitedBytes(file: File, maxBytes: Int): ReadResult {
        FileInputStream(file).use { input ->
            val buf = ByteArray(maxBytes + 1)
            var total = 0
            while (total < buf.size) {
                val n = input.read(buf, total, buf.size - total)
                if (n <= 0) break
                total += n
            }
            val truncated = total > maxBytes
            val len = if (truncated) maxBytes else total
            return ReadResult(buf.copyOf(len), truncated)
        }
    }

    // ==================== PDF ====================

    private fun loadPdf(file: File) {
        pdfRecycler.visibility = View.VISIBLE
        showLoading(true)
        AppExecutors.io().execute {
            try {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(pfd)
                val pageCount = renderer.pageCount
                if (pageCount <= 0) {
                    renderer.close()
                    pfd.close()
                    mainHandler.post {
                        if (!isFinishing && !isDestroyed) {
                            showError(getString(R.string.file_preview_pdf_load_failed))
                        }
                    }
                    return@execute
                }
                synchronized(pdfLock) {
                    if (pdfClosed || isDestroyed) {
                        renderer.close()
                        pfd.close()
                        return@execute
                    }
                    pdfDescriptor = pfd
                    pdfRenderer = renderer
                }
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    showLoading(false)
                    val lm = LinearLayoutManager(this)
                    pdfRecycler.layoutManager = lm
                    pdfRecycler.adapter = PdfPageAdapter(pageCount)
                    supportActionBar?.subtitle = getString(R.string.file_preview_pdf_page_counter, 1, pageCount)
                    pdfRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                            val first = lm.findFirstVisibleItemPosition()
                            if (first != RecyclerView.NO_POSITION) {
                                supportActionBar?.subtitle = getString(
                                    R.string.file_preview_pdf_page_counter,
                                    first + 1,
                                    pageCount
                                )
                            }
                        }
                    })
                }
            } catch (_: SecurityException) {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        showError(getString(R.string.file_preview_pdf_encrypted))
                    }
                }
            } catch (_: Exception) {
                mainHandler.post {
                    if (!isFinishing && !isDestroyed) {
                        showError(getString(R.string.file_preview_pdf_load_failed))
                    }
                }
            }
        }
    }

    private inner class PdfPageAdapter(private val pageCount: Int) :
        RecyclerView.Adapter<PdfPageAdapter.PageViewHolder>() {

        inner class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val label: TextView = view.findViewById(R.id.pdf_page_label)
            val image: ImageView = view.findViewById(R.id.pdf_page_image)
            var boundPage: Int = -1
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_pdf_page, parent, false)
            return PageViewHolder(view)
        }

        override fun getItemCount(): Int = pageCount

        override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
            holder.boundPage = position
            holder.label.text = getString(R.string.file_preview_pdf_page_counter, position + 1, pageCount)

            val cached = pdfBitmapCache.get(position)
            if (cached != null && !cached.isRecycled) {
                holder.image.setImageBitmap(cached)
                return
            }

            holder.image.setImageDrawable(null)
            val targetWidth = (resources.displayMetrics.widthPixels - dp(24)).coerceIn(480, 1800)
            AppExecutors.io().execute {
                val bmp = renderPdfPage(position, targetWidth)
                if (bmp != null) {
                    pdfBitmapCache.put(position, bmp)
                    mainHandler.post {
                        if (!isFinishing && !isDestroyed && holder.boundPage == position) {
                            holder.image.setImageBitmap(bmp)
                        }
                    }
                }
            }
        }
    }

    private fun renderPdfPage(pageIndex: Int, targetWidth: Int): Bitmap? {
        synchronized(pdfLock) {
            if (pdfClosed) return null
            val renderer = pdfRenderer ?: return null
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) return null
            return try {
                renderer.openPage(pageIndex).use { page ->
                    val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val height = (page.height * scale).toInt().coerceIn(200, 3200)
                    val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    // ==================== Video ====================

    private fun loadVideo(file: File?, stream: String?) {
        videoContainer.visibility = View.VISIBLE
        showLoading(true)

        val uri = when {
            file != null -> Uri.fromFile(file)
            !stream.isNullOrBlank() -> Uri.parse(stream)
            else -> {
                showError(getString(R.string.file_preview_media_load_failed))
                return
            }
        }

        val controller = MediaController(this)
        controller.setAnchorView(videoView)
        videoView.setMediaController(controller)
        videoView.setOnPreparedListener { mp ->
            showLoading(false)
            val dur = FilePreviewClassifier.formatDuration(mp.duration.toLong())
            val sizeLabel = FilePreviewClassifier.formatFileSize(fileSize)
            supportActionBar?.subtitle = if (sizeLabel.isNotEmpty()) "$dur · $sizeLabel" else dur
            videoView.start()
        }
        videoView.setOnErrorListener { _, _, _ ->
            showError(getString(R.string.file_preview_media_load_failed))
            true
        }
        videoView.setVideoURI(uri)
        videoView.requestFocus()
    }

    // ==================== Audio ====================

    private fun loadAudio(file: File?, stream: String?) {
        audioContainer.visibility = View.VISIBLE
        showLoading(true)
        audioTitle.text = displayName
        audioSubtitle.text = buildDefaultSubtitle()
        audioElapsed.text = FilePreviewClassifier.formatDuration(0L)
        audioDuration.text = FilePreviewClassifier.formatDuration(0L)
        audioPlayPause.isEnabled = false

        audioPlayPause.setOnClickListener {
            val mp = mediaPlayer ?: return@setOnClickListener
            if (!audioPrepared) return@setOnClickListener
            if (mp.isPlaying) {
                mp.pause()
                mainHandler.removeCallbacks(audioProgressUpdater)
                audioPlayPause.setImageResource(R.drawable.ic_preview_play_24)
            } else {
                mp.start()
                audioPlayPause.setImageResource(R.drawable.ic_preview_pause_24)
                mainHandler.removeCallbacks(audioProgressUpdater)
                mainHandler.post(audioProgressUpdater)
            }
        }

        audioSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    audioElapsed.text = FilePreviewClassifier.formatDuration(progress.toLong())
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                userSeekingAudio = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                userSeekingAudio = false
                if (audioPrepared) {
                    try {
                        mediaPlayer?.seekTo(seekBar?.progress ?: 0)
                    } catch (_: IllegalStateException) {
                    }
                }
            }
        })

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                if (file != null) {
                    setDataSource(file.absolutePath)
                } else if (!stream.isNullOrBlank()) {
                    setDataSource(this@FilePreviewActivity, Uri.parse(stream))
                } else {
                    throw IllegalStateException("No audio data source")
                }
                setOnPreparedListener { player ->
                    if (isFinishing || isDestroyed) return@setOnPreparedListener
                    showLoading(false)
                    audioPrepared = true
                    audioPlayPause.isEnabled = true
                    val dur = player.duration.coerceAtLeast(0)
                    audioSeekBar.max = dur
                    audioDuration.text = FilePreviewClassifier.formatDuration(dur.toLong())
                    player.start()
                    audioPlayPause.setImageResource(R.drawable.ic_preview_pause_24)
                    mainHandler.post(audioProgressUpdater)
                }
                setOnCompletionListener {
                    audioPlayPause.setImageResource(R.drawable.ic_preview_play_24)
                    audioSeekBar.progress = audioSeekBar.max
                    audioElapsed.text = audioDuration.text
                }
                setOnErrorListener { _, _, _ ->
                    if (!isFinishing && !isDestroyed) {
                        showError(getString(R.string.file_preview_media_load_failed))
                    }
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            showError(getString(R.string.file_preview_media_load_failed))
        }
    }

    // ==================== Archive (ZIP / JAR / APK / EPUB / CBZ) ====================

    private data class ArchiveRow(val name: String, val isDir: Boolean, val size: Long)

    private fun loadArchive(file: File) {
        archiveContainer.visibility = View.VISIBLE
        showLoading(true)
        AppExecutors.io().execute {
            val rows = ArrayList<ArchiveRow>()
            var totalCount = 0
            var totalUncompressed = 0L
            val ok = try {
                ZipFile(file).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        totalCount++
                        if (!e.isDirectory && e.size > 0L) {
                            totalUncompressed += e.size
                        }
                        if (rows.size < MAX_ARCHIVE_DISPLAY_ENTRIES) {
                            rows.add(ArchiveRow(e.name, e.isDirectory, e.size))
                        }
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
            rows.sortWith(compareBy<ArchiveRow> { !it.isDir }.thenBy { it.name.lowercase() })

            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                showLoading(false)
                if (!ok) {
                    showError(getString(R.string.file_preview_archive_load_failed))
                    return@post
                }
                val summary = if (totalCount > MAX_ARCHIVE_DISPLAY_ENTRIES) {
                    getString(
                        R.string.file_preview_archive_summary_truncated,
                        totalCount,
                        FilePreviewClassifier.formatFileSize(totalUncompressed),
                        MAX_ARCHIVE_DISPLAY_ENTRIES
                    )
                } else {
                    getString(
                        R.string.file_preview_archive_summary,
                        totalCount,
                        FilePreviewClassifier.formatFileSize(totalUncompressed)
                    )
                }
                archiveSummary.text = summary
                archiveRecycler.layoutManager = LinearLayoutManager(this)
                archiveRecycler.addItemDecoration(DividerItemDecoration(this, DividerItemDecoration.VERTICAL))
                archiveRecycler.adapter = ArchiveAdapter(file, rows)
            }
        }
    }

    private fun openArchiveEntry(archiveFile: File, row: ArchiveRow) {
        if (row.isDir) return
        val entryDisplayName = row.name.replace('\\', '/').substringAfterLast('/').ifBlank { row.name }
        val entryType = FilePreviewClassifier.classify(entryDisplayName, null)

        val extractAndRun: ((File) -> Unit) -> Unit = { onExtracted ->
            val dialog = MaterialAlertDialogBuilder(this, R.style.RoundedCornersDialog)
                .setTitle(entryDisplayName)
                .setMessage(R.string.file_preview_archive_extracting_entry)
                .setCancelable(false)
                .create()
            dialog.show()
            AppExecutors.io().execute {
                val destDir = PreviewCacheManager.getArchivePreviewDir(this)
                val extracted = ZipArchiveHelper.extractSingleEntry(archiveFile, row.name, destDir)
                PreviewCacheManager.autoPruneAsync(this)
                mainHandler.post {
                    if (dialog.isShowing) dialog.dismiss()
                    if (isFinishing || isDestroyed) return@post
                    if (extracted != null && extracted.exists()) {
                        onExtracted(extracted)
                    } else {
                        Toasty.error(
                            this,
                            getString(R.string.file_preview_archive_extract_entry_failed),
                            Toast.LENGTH_SHORT,
                            true
                        ).show()
                    }
                }
            }
        }

        if (entryType != FilePreviewType.UNSUPPORTED) {
            extractAndRun { extracted ->
                FilePreviewLauncher.openLocal(this, extracted, entryDisplayName, null)
            }
        } else {
            FilePreviewLauncher.showUnsupportedFormatDialog(
                activity = this,
                fileName = entryDisplayName,
                mimeType = null,
                sizeBytes = row.size,
                isRemote = false,
                onOpenExternal = {
                    extractAndRun { extracted ->
                        FilePreviewLauncher.openWithExternalApp(this, extracted, null, forceChooser = true)
                    }
                },
                onTryTextPreview = {
                    extractAndRun { extracted ->
                        FilePreviewLauncher.openLocal(this, extracted, entryDisplayName, null, FilePreviewType.TEXT)
                    }
                }
            )
        }
    }

    private inner class ArchiveAdapter(
        private val archiveFile: File,
        private val items: List<ArchiveRow>
    ) : RecyclerView.Adapter<ArchiveAdapter.ArchiveViewHolder>() {

        inner class ArchiveViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.archive_entry_icon)
            val name: TextView = view.findViewById(R.id.archive_entry_name)
            val meta: TextView = view.findViewById(R.id.archive_entry_meta)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ArchiveViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_archive_entry, parent, false)
            return ArchiveViewHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: ArchiveViewHolder, position: Int) {
            val item = items[position]
            holder.icon.setImageResource(if (item.isDir) R.drawable.ic_folder else R.drawable.ic_file)
            holder.name.text = item.name
            holder.meta.text = if (item.isDir) {
                getString(R.string.file_preview_archive_folder)
            } else {
                FilePreviewClassifier.formatFileSize(item.size.coerceAtLeast(0L))
            }
            if (!item.isDir) {
                holder.itemView.isClickable = true
                holder.itemView.setOnClickListener { openArchiveEntry(archiveFile, item) }
            } else {
                holder.itemView.isClickable = false
                holder.itemView.setOnClickListener(null)
            }
        }
    }

    // ==================== Lifecycle ====================

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(audioProgressUpdater)
        if (videoView.isPlaying) {
            videoView.pause()
        }
        val mp = mediaPlayer
        if (mp != null && audioPrepared) {
            try {
                if (mp.isPlaying) {
                    mp.pause()
                    audioPlayPause.setImageResource(R.drawable.ic_preview_play_24)
                }
            } catch (_: IllegalStateException) {
            }
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            videoView.stopPlayback()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        synchronized(pdfLock) {
            pdfClosed = true
            try {
                pdfRenderer?.close()
            } catch (_: Exception) {
            }
            try {
                pdfDescriptor?.close()
            } catch (_: Exception) {
            }
            pdfRenderer = null
            pdfDescriptor = null
        }
        pdfBitmapCache.evictAll()
        if (ownsStreamingService && !handedOffStreamToExternal) {
            stopService(Intent(this, StreamingService::class.java))
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
