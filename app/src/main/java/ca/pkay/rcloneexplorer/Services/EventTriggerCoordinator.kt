package ca.pkay.rcloneexplorer.Services

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.util.SyncCommandBuilder
import ca.pkay.rcloneexplorer.workmanager.EventChargingBackupWorker
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object EventTriggerCoordinator {

    private const val TAG = "EventTriggerCoordinator"
    const val PREFS_EVENT_TRIGGER_STATE = "event_trigger_state"
    private const val CHARGING_BACKUP_WORK_NAME = "event_charging_backup"
    private const val POST_SYNC_SUPPRESS_MS = 15_000L

    private val activeLocalWriteTasks = ConcurrentHashMap<Long, String>()
    private val recentLocalWriteFinished = ConcurrentHashMap<Long, Pair<String, Long>>()

    @JvmStatic
    fun markLocalWriteStarted(taskId: Long, localPath: String) {
        val normalized = localPath.trim().trimEnd('/').ifEmpty { "/" }
        activeLocalWriteTasks[taskId] = normalized
    }

    @JvmStatic
    @JvmOverloads
    fun markLocalWriteFinished(
        taskId: Long,
        localPath: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        activeLocalWriteTasks.remove(taskId)
        val normalized = localPath.trim().trimEnd('/').ifEmpty { "/" }
        recentLocalWriteFinished[taskId] = Pair(normalized, nowMs)
    }

    @JvmStatic
    @JvmOverloads
    fun isSuppressedForFileEvent(
        taskId: Long,
        watchPath: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (activeLocalWriteTasks.containsKey(taskId)) {
            return true
        }
        val normalizedWatch = watchPath.trim()
        if (normalizedWatch.isNotEmpty()) {
            for (activePath in activeLocalWriteTasks.values) {
                if (SyncCommandBuilder.pathsOverlap(activePath, normalizedWatch)) {
                    return true
                }
            }
        }
        val iterator = recentLocalWriteFinished.entries.iterator()
        var suppressed = false
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val (finishedPath, finishedAt) = entry.value
            val elapsed = nowMs - finishedAt
            if (elapsed >= POST_SYNC_SUPPRESS_MS) {
                iterator.remove()
                continue
            }
            if (elapsed >= 0L &&
                (entry.key == taskId ||
                    (normalizedWatch.isNotEmpty() && SyncCommandBuilder.pathsOverlap(finishedPath, normalizedWatch)))
            ) {
                suppressed = true
            }
        }
        return suppressed
    }

    @JvmStatic
    fun clearLocalWriteStateForTesting() {
        activeLocalWriteTasks.clear()
        recentLocalWriteFinished.clear()
    }

    @JvmStatic
    fun syncEventTriggers(context: Context) {
        val appContext = context.applicationContext
        val db = DatabaseHandler(appContext)
        val hasTasks = db.allTasks.isNotEmpty()
        val enabledEventTriggers = if (hasTasks) {
            db.allTrigger.filter { it.isEnabled && it.isEventTrigger() }
        } else {
            emptyList()
        }

        val workManager = WorkManager.getInstance(appContext)
        val hasChargingTriggers = enabledEventTriggers.any { it.type == Trigger.TRIGGER_TYPE_CHARGING }

        if (hasChargingTriggers) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .build()
            val backupRequest = PeriodicWorkRequestBuilder<EventChargingBackupWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniquePeriodicWork(
                CHARGING_BACKUP_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                backupRequest
            )
        } else {
            workManager.cancelUniqueWork(CHARGING_BACKUP_WORK_NAME)
        }

        if (enabledEventTriggers.isNotEmpty()) {
            startMonitorService(appContext)
        } else {
            appContext.stopService(Intent(appContext, EventMonitorService::class.java))
        }
    }

    @JvmStatic
    fun startMonitorService(context: Context) {
        val appContext = context.applicationContext
        val intent = Intent(appContext, EventMonitorService::class.java).apply {
            action = EventMonitorService.ACTION_REFRESH_TRIGGERS
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (e: Exception) {
            FLog.e(TAG, "Unable to start EventMonitorService", e)
        }
    }
}
