package ca.pkay.rcloneexplorer.workmanager

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.Services.EventMonitorService
import ca.pkay.rcloneexplorer.Services.EventTriggerCoordinator
import ca.pkay.rcloneexplorer.util.EventTriggerUtils
import ca.pkay.rcloneexplorer.util.WifiConnectivitiyUtil

class EventChargingBackupWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        if (!WifiConnectivitiyUtil.isCharging(appContext)) {
            return Result.success()
        }

        val db = DatabaseHandler(appContext)
        val validTaskIds = db.allTasks.map { it.id }.toSet()
        val chargingTriggers = db.allTrigger.filter {
            it.isEnabled &&
                it.type == Trigger.TRIGGER_TYPE_CHARGING &&
                validTaskIds.contains(it.triggerTarget)
        }
        if (chargingTriggers.isEmpty()) {
            return Result.success()
        }

        if (!EventMonitorService.isRunning) {
            EventTriggerCoordinator.startMonitorService(appContext)
            val currentSsid = WifiConnectivitiyUtil.getCurrentWifiSsid(appContext)
            val prefs = appContext.getSharedPreferences(
                EventTriggerCoordinator.PREFS_EVENT_TRIGGER_STATE,
                Context.MODE_PRIVATE
            )
            val nowMs = System.currentTimeMillis()
            val syncManager = SyncManager(appContext)
            for (trigger in chargingTriggers) {
                if (!EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)) {
                    continue
                }
                val lastMs = prefs.getLong("last_trigger_${trigger.id}", 0L)
                val cooldown = maxOf(trigger.debounceSeconds, 6 * 3600)
                if (EventTriggerUtils.shouldTriggerWithCooldown(lastMs, nowMs, cooldown)) {
                    prefs.edit().putLong("last_trigger_${trigger.id}", nowMs).apply()
                    syncManager.queue(trigger)
                }
            }
        }
        return Result.success()
    }
}
