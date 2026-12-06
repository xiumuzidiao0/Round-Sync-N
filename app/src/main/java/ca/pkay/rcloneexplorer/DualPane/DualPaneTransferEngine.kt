package ca.pkay.rcloneexplorer.DualPane

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.Rclone
import ca.pkay.rcloneexplorer.notifications.support.StatusObject
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.util.NotificationUtils
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class DualPaneTransferRequest(
    val entries: List<PaneEntry.Item>,
    val sourceLocation: PaneLocation,
    val targetLocation: PaneLocation,
    val isMove: Boolean,
    val conflictPolicy: TransferConflictPolicy,
    val singleTargetNameOverride: String? = null,
    val targetLocationsPerEntry: List<PaneLocation>? = null
)

data class DualPaneTransferProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentName: String,
    val percent: Int,
    val speedText: String,
    val detailText: String
)

data class DualPaneTransferResult(
    val succeeded: Int,
    val failed: Int,
    val cancelled: Boolean,
    val errorSummary: String = ""
)

interface DualPaneTransferListener {
    fun onProgress(progress: DualPaneTransferProgress)
    fun onFinished(result: DualPaneTransferResult)
}

/**
 * Executes cross-pane Copy/Move operations across all 4 storage combinations:
 * Local <-> Local (native filesystem fast-path), Local <-> Remote, and Remote A <-> Remote B (via rclone).
 */
class DualPaneTransferEngine(context: Context) {

    private val appContext = context.applicationContext
    private val rclone = Rclone(appContext)
    private val repository = PaneStorageRepository(appContext)
    private val executor = Executors.newSingleThreadExecutor()

    private val cancelled = AtomicBoolean(false)
    private val activeProcess = AtomicReference<Process?>(null)
    private val backgroundNotificationMode = AtomicBoolean(false)
    private val notificationId = 29410

    companion object {
        private const val TAG = "DualPaneTransferEngine"
        private const val CHANNEL_ID = "ca.pkay.rcexplorer.dual_pane_transfer"
        const val ACTION_DUAL_PANE_TRANSFER_DONE = "ca.pkay.rcloneexplorer.DUAL_PANE_TRANSFER_DONE"
    }

    fun enableBackgroundNotification() {
        backgroundNotificationMode.set(true)
        NotificationUtils.createNotificationChannel(
            appContext,
            CHANNEL_ID,
            appContext.getString(R.string.dual_pane_title),
            NotificationManager.IMPORTANCE_LOW,
            appContext.getString(R.string.dual_pane_transfer_channel_desc)
        )
    }

    fun cancel() {
        cancelled.set(true)
        activeProcess.getAndSet(null)?.destroy()
    }

    fun execute(request: DualPaneTransferRequest, listener: DualPaneTransferListener) {
        cancelled.set(false)
        executor.execute {
            var succeeded = 0
            var failed = 0
            var lastError = ""
            val total = request.entries.size

            for ((index, entry) in request.entries.withIndex()) {
                if (cancelled.get()) {
                    break
                }
                val itemNum = index + 1
                val initialProgress = DualPaneTransferProgress(
                    currentIndex = itemNum,
                    totalCount = total,
                    currentName = entry.name,
                    percent = ((index * 100) / total.coerceAtLeast(1)),
                    speedText = "",
                    detailText = "$itemNum / $total"
                )
                dispatchProgress(initialProgress, listener)

                val overrideName = if (request.entries.size == 1) request.singleTargetNameOverride else null
                val itemError = transferSingleEntry(request, entry, overrideName, itemNum, total, listener)
                if (cancelled.get()) {
                    break
                }
                if (itemError == null) {
                    succeeded++
                } else {
                    failed++
                    lastError = itemError
                }
            }

            val result = DualPaneTransferResult(
                succeeded = succeeded,
                failed = failed,
                cancelled = cancelled.get(),
                errorSummary = lastError
            )

            if (backgroundNotificationMode.get()) {
                postCompletionNotification(request, result)
            }

            LocalBroadcastManager.getInstance(appContext)
                .sendBroadcast(Intent(ACTION_DUAL_PANE_TRANSFER_DONE))

            listener.onFinished(result)
        }
    }

    private fun transferSingleEntry(
        request: DualPaneTransferRequest,
        entry: PaneEntry.Item,
        overrideName: String?,
        itemNum: Int,
        total: Int,
        listener: DualPaneTransferListener
    ): String? {
        val src = request.sourceLocation.source
        val effectiveTargetLocation = request.targetLocationsPerEntry?.getOrNull(itemNum - 1) ?: request.targetLocation
        val dst = effectiveTargetLocation.source

        if (src is PaneSource.Local && dst is PaneSource.Local) {
            return transferLocalToLocal(
                sourceFile = File(entry.path),
                targetDir = File(effectiveTargetLocation.path),
                targetName = overrideName ?: entry.name,
                isMove = request.isMove,
                policy = request.conflictPolicy,
                itemNum = itemNum,
                total = total,
                listener = listener
            )
        }

        val srcPrefix = if (src is PaneSource.Remote) repository.getLocalRemotePrefix(src.remoteItem) else ""
        val dstPrefix = if (dst is PaneSource.Remote) repository.getLocalRemotePrefix(dst.remoteItem) else ""

        val sourceSpec = DualPanePathResolver.toRcloneSpec(request.sourceLocation, entry, srcPrefix)
        val targetSpec = DualPanePathResolver.buildTargetSpecForEntry(
            effectiveTargetLocation,
            entry,
            overrideName,
            dstPrefix
        )
        val extraFlags = DualPaneTransferPlanner.conflictFlags(request.conflictPolicy)

        val process = rclone.crossTransfer(
            sourceSpec,
            targetSpec,
            request.isMove,
            entry.isDir,
            extraFlags
        ) ?: return appContext.getString(R.string.dual_pane_transfer_start_failed)

        activeProcess.set(process)
        val statusObject = StatusObject(appContext)
        var lastErrorMsg = ""

        try {
            BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (cancelled.get()) {
                        process.destroy()
                        break
                    }
                    val raw = line ?: continue
                    try {
                        val json = JSONObject(raw)
                        val level = json.optString("level", "")
                        if (level == "error") {
                            lastErrorMsg = json.optString("msg", raw)
                            statusObject.parseLoglineToStatusObject(json)
                        } else if (level == "warning" || level == "notice" || json.has("stats")) {
                            statusObject.parseLoglineToStatusObject(json)
                        }
                        val pct = statusObject.notificationPercent.coerceIn(0, 100)
                        val speed = statusObject.getLastItemAverageSpeed()
                        val detail = statusObject.notificationContent.ifBlank { "$itemNum / $total" }
                        dispatchProgress(
                            DualPaneTransferProgress(
                                currentIndex = itemNum,
                                totalCount = total,
                                currentName = entry.name,
                                percent = pct,
                                speedText = speed,
                                detailText = detail
                            ),
                            listener
                        )
                    } catch (_: JSONException) {
                        if (raw.contains("ERROR", ignoreCase = true)) {
                            lastErrorMsg = raw
                        }
                    }
                }
            }
            val exitCode = process.waitFor()
            if (cancelled.get()) {
                return null
            }
            return if (exitCode == 0) {
                null
            } else {
                lastErrorMsg.ifBlank { "rclone exit code $exitCode" }
            }
        } catch (e: Exception) {
            FLog.e(TAG, "transferSingleEntry failed", e)
            return e.message ?: "Transfer failed"
        } finally {
            activeProcess.compareAndSet(process, null)
        }
    }

    private fun transferLocalToLocal(
        sourceFile: File,
        targetDir: File,
        targetName: String,
        isMove: Boolean,
        policy: TransferConflictPolicy,
        itemNum: Int,
        total: Int,
        listener: DualPaneTransferListener
    ): String? {
        if (!sourceFile.exists()) {
            return appContext.getString(R.string.dual_pane_error_dir_not_found)
        }
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return appContext.getString(R.string.dual_pane_error_permission_denied)
        }
        val destFile = File(targetDir, targetName)

        // Fast-path atomic rename when moving on same filesystem and no existing conflict (or overwrite)
        if (isMove && !destFile.exists()) {
            if (sourceFile.renameTo(destFile)) {
                dispatchProgress(
                    DualPaneTransferProgress(itemNum, total, sourceFile.name, 100, "", "$itemNum / $total"),
                    listener
                )
                return null
            }
        }

        val totalBytes = calculateLocalSize(sourceFile).coerceAtLeast(1L)
        val copiedBytes = LongArray(1)
        val ok = copyLocalRecursive(
            src = sourceFile,
            dst = destFile,
            policy = policy,
            totalBytes = totalBytes,
            copiedBytes = copiedBytes,
            itemNum = itemNum,
            total = total,
            listener = listener
        )
        if (cancelled.get()) {
            return null
        }
        if (!ok) {
            return appContext.getString(R.string.dual_pane_transfer_failed_generic, sourceFile.name)
        }
        if (isMove) {
            sourceFile.deleteRecursively()
        }
        return null
    }

    private fun copyLocalRecursive(
        src: File,
        dst: File,
        policy: TransferConflictPolicy,
        totalBytes: Long,
        copiedBytes: LongArray,
        itemNum: Int,
        total: Int,
        listener: DualPaneTransferListener
    ): Boolean {
        if (cancelled.get()) return false
        if (src.isDirectory) {
            if (!dst.exists() && !dst.mkdirs()) {
                return false
            }
            val children = src.listFiles() ?: return true
            for (child in children) {
                if (cancelled.get()) return false
                if (!copyLocalRecursive(child, File(dst, child.name), policy, totalBytes, copiedBytes, itemNum, total, listener)) {
                    return false
                }
            }
            return true
        }

        if (dst.exists()) {
            when (policy) {
                TransferConflictPolicy.SKIP_EXISTING -> {
                    copiedBytes[0] += src.length()
                    return true
                }
                TransferConflictPolicy.UPDATE_NEWER -> {
                    if (dst.lastModified() >= src.lastModified()) {
                        copiedBytes[0] += src.length()
                        return true
                    }
                }
                TransferConflictPolicy.OVERWRITE -> Unit
            }
        }

        return try {
            val buffer = ByteArray(64 * 1024)
            var lastUpdate = 0L
            FileInputStream(src).use { input ->
                FileOutputStream(dst).use { output ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        if (cancelled.get()) {
                            dst.delete()
                            return false
                        }
                        output.write(buffer, 0, read)
                        copiedBytes[0] = copiedBytes[0] + read.toLong()
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate >= 200L) {
                            lastUpdate = now
                            val pct = ((copiedBytes[0] * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            dispatchProgress(
                                DualPaneTransferProgress(
                                    currentIndex = itemNum,
                                    totalCount = total,
                                    currentName = src.name,
                                    percent = pct,
                                    speedText = "",
                                    detailText = "${DualPanePathResolver.formatHumanSize(copiedBytes[0])} / ${DualPanePathResolver.formatHumanSize(totalBytes)}"
                                ),
                                listener
                            )
                        }
                    }
                }
            }
            dst.setLastModified(src.lastModified())
            true
        } catch (e: Exception) {
            FLog.e(TAG, "copyLocalRecursive failed for %s", e, src.absolutePath)
            false
        }
    }

    private fun calculateLocalSize(file: File): Long {
        if (!file.isDirectory) return file.length()
        var sum = 0L
        val children = file.listFiles() ?: return 0L
        for (child in children) {
            sum += calculateLocalSize(child)
        }
        return sum
    }

    @Volatile
    private var lastNotificationTimeMs: Long = 0L

    private fun dispatchProgress(progress: DualPaneTransferProgress, listener: DualPaneTransferListener) {
        listener.onProgress(progress)
        if (backgroundNotificationMode.get()) {
            val now = System.currentTimeMillis()
            if (progress.percent < 100 && now - lastNotificationTimeMs < 450L) {
                return
            }
            lastNotificationTimeMs = now
            val speedSuffix = if (progress.speedText.isNotBlank()) " · ${progress.speedText}" else ""
            val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_rclone_logo)
                .setContentTitle("${appContext.getString(R.string.dual_pane_transferring_title)} (${progress.percent}%)")
                .setContentText("${progress.currentName} (${progress.currentIndex}/${progress.totalCount})$speedSuffix")
                .setProgress(100, progress.percent, progress.percent == 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            NotificationUtils.createNotification(appContext, notificationId, builder.build())
        }
    }

    private fun postCompletionNotification(request: DualPaneTransferRequest, result: DualPaneTransferResult) {
        NotificationManagerCompat.from(appContext).cancel(notificationId)
        val title = when {
            result.cancelled -> appContext.getString(R.string.dual_pane_transfer_cancelled)
            result.failed == 0 -> appContext.getString(R.string.dual_pane_transfer_done_title)
            else -> appContext.getString(R.string.dual_pane_transfer_done_with_errors_title)
        }
        val verb = if (request.isMove) appContext.getString(R.string.move) else appContext.getString(R.string.copy)
        val text = appContext.getString(R.string.dual_pane_transfer_summary, verb, result.succeeded, result.failed)
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(if (result.failed == 0) R.drawable.ic_twotone_cloud_done_24 else R.drawable.ic_twotone_cloud_error_24)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        NotificationUtils.createNotification(appContext, notificationId + 1, builder.build())
    }
}
