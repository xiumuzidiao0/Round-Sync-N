package ca.pkay.rcloneexplorer.Services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ca.pkay.rcloneexplorer.Activities.MainActivity
import ca.pkay.rcloneexplorer.Database.DatabaseHandler
import ca.pkay.rcloneexplorer.Items.Trigger
import ca.pkay.rcloneexplorer.R
import ca.pkay.rcloneexplorer.util.EventTriggerUtils
import ca.pkay.rcloneexplorer.util.FLog
import ca.pkay.rcloneexplorer.util.WifiConnectivitiyUtil
import ca.pkay.rcloneexplorer.workmanager.SyncManager
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class EventMonitorService : Service() {

    companion object {
        private const val TAG = "EventMonitorService"
        const val ACTION_REFRESH_TRIGGERS = "ca.pkay.rcloneexplorer.ACTION_REFRESH_EVENT_TRIGGERS"
        private const val EVENT_TRIGGER_CHANNEL_ID = "event_trigger_monitor"
        private const val NOTIFICATION_ID = 43
        private const val INITIAL_WIFI_BASELINE_WINDOW_MS = 3_000L

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var lastKnownWifiSsid: String = ""
            private set
    }

    private val stateLock = Any()
    private var activeEventTriggers: List<Trigger> = emptyList()
    private val fileWatchers = ArrayList<RecursiveFileWatcher>()
    private val lastWifiMatchedState = HashMap<Long, Boolean>()
    private val lastChargingWifiMatchedState = HashMap<Long, Boolean>()
    private var lastChargingState = false
    @Volatile
    private var skipInitialConnectedSnapshotUntilMs = 0L
    private var powerReceiverRegistered = false
    private var networkCallbackRegistered = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val watcherExecutor = Executors.newSingleThreadExecutor()
    private val reloadGeneration = AtomicLong(0L)

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED -> onChargingConnected()
                Intent.ACTION_POWER_DISCONNECTED -> {
                    synchronized(stateLock) {
                        lastChargingState = false
                        for (key in lastChargingWifiMatchedState.keys.toList()) {
                            lastChargingWifiMatchedState[key] = false
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForegroundCompat(0)
        val charging = WifiConnectivitiyUtil.isCharging(this)
        synchronized(stateLock) {
            lastChargingState = charging
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val activeCount = reloadTriggersAndWatchers()
        if (activeCount == 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        registerPowerReceiver()
        registerWifiCallback()
        startForegroundCompat(activeCount)
        return START_STICKY
    }

    override fun onTimeout(startId: Int) {
        if (Build.VERSION.SDK_INT >= 34) {
            super.onTimeout(startId)
        }
        FLog.w(TAG, "EventMonitorService foreground timeout reached; stopping")
        stopSelf(startId)
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        lastKnownWifiSsid = ""
        skipInitialConnectedSnapshotUntilMs = 0L
        reloadGeneration.incrementAndGet()
        synchronized(stateLock) {
            stopAllFileWatchersLocked()
            activeEventTriggers = emptyList()
            lastWifiMatchedState.clear()
            lastChargingWifiMatchedState.clear()
        }
        watcherExecutor.shutdownNow()
        unregisterPowerReceiver()
        unregisterWifiCallback()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(activeCount: Int) {
        val notification = buildNotification(activeCount)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(activeCount: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 0, openIntent, pendingFlags)

        val contentText = if (activeCount > 0) {
            getString(R.string.event_monitor_notification_text, activeCount)
        } else {
            getString(R.string.event_monitor_notification_channel_desc)
        }

        return NotificationCompat.Builder(this, EVENT_TRIGGER_CHANNEL_ID)
            .setContentTitle(getString(R.string.event_monitor_notification_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                EVENT_TRIGGER_CHANNEL_ID,
                getString(R.string.event_monitor_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.event_monitor_notification_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun reloadTriggersAndWatchers(): Int {
        val generation = reloadGeneration.incrementAndGet()
        val db = DatabaseHandler(this)
        val tasksById = db.allTasks.associateBy { it.id }
        val newTriggers = db.allTrigger.filter {
            it.isEnabled && it.isEventTrigger() && tasksById.containsKey(it.triggerTarget)
        }

        val currentWifiConnected = WifiConnectivitiyUtil.isWifiConnected(this)
        val currentSsid = if (currentWifiConnected) {
            val known = EventTriggerUtils.normalizeSsid(lastKnownWifiSsid)
            known.ifEmpty { WifiConnectivitiyUtil.getCurrentWifiSsid(this) }
        } else {
            ""
        }
        val currentCharging = WifiConnectivitiyUtil.isCharging(this)

        val watchTargets = ArrayList<Pair<Trigger, String>>()
        synchronized(stateLock) {
            activeEventTriggers = newTriggers
            lastChargingState = currentCharging
            val currentIds = newTriggers.map { it.id }.toSet()
            lastWifiMatchedState.keys.retainAll(currentIds)
            lastChargingWifiMatchedState.keys.retainAll(currentIds)

            for (trigger in newTriggers) {
                when (trigger.type) {
                    Trigger.TRIGGER_TYPE_WIFI_SSID -> {
                        if (!lastWifiMatchedState.containsKey(trigger.id)) {
                            val baselineMatch = currentWifiConnected &&
                                currentSsid.isNotEmpty() &&
                                EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)
                            lastWifiMatchedState[trigger.id] = baselineMatch
                        }
                    }
                    Trigger.TRIGGER_TYPE_CHARGING -> {
                        if (trigger.wifiSsid.isNotBlank() && !lastChargingWifiMatchedState.containsKey(trigger.id)) {
                            val baselineMatch = currentCharging &&
                                currentWifiConnected &&
                                currentSsid.isNotEmpty() &&
                                EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)
                            lastChargingWifiMatchedState[trigger.id] = baselineMatch
                        }
                    }
                    Trigger.TRIGGER_TYPE_FILE_CHANGE -> {
                        val task = tasksById[trigger.triggerTarget]
                        val resolvedPath = EventTriggerUtils.resolveWatchPath(trigger, task)
                        if (resolvedPath.isNotEmpty()) {
                            watchTargets.add(Pair(trigger, resolvedPath))
                        }
                    }
                }
            }
        }

        if (!watcherExecutor.isShutdown) {
            watcherExecutor.execute {
                synchronized(stateLock) {
                    stopAllFileWatchersLocked()
                    if (!isRunning || reloadGeneration.get() != generation) {
                        return@execute
                    }
                }
                val builtWatchers = ArrayList<RecursiveFileWatcher>()
                for ((trigger, resolvedPath) in watchTargets) {
                    if (!isRunning || reloadGeneration.get() != generation) {
                        for (watcher in builtWatchers) {
                            watcher.stop()
                        }
                        return@execute
                    }
                    val watcher = RecursiveFileWatcher(
                        rootDir = File(resolvedPath),
                        debounceSeconds = trigger.debounceSeconds,
                        onDebouncedChange = { onFileChangeTriggered(trigger, resolvedPath) },
                        shouldIgnoreEvent = {
                            EventTriggerCoordinator.isSuppressedForFileEvent(trigger.triggerTarget, resolvedPath)
                        }
                    )
                    watcher.start()
                    builtWatchers.add(watcher)
                }
                synchronized(stateLock) {
                    if (!isRunning || reloadGeneration.get() != generation) {
                        for (watcher in builtWatchers) {
                            watcher.stop()
                        }
                    } else {
                        fileWatchers.addAll(builtWatchers)
                    }
                }
            }
        }

        return newTriggers.size
    }

    private fun stopAllFileWatchersLocked() {
        for (watcher in fileWatchers) {
            watcher.stop()
        }
        fileWatchers.clear()
    }

    private fun onChargingConnected() {
        val currentSsid = WifiConnectivitiyUtil.getCurrentWifiSsid(this)
        val isWifiNow = WifiConnectivitiyUtil.isWifiConnected(this)
        val toDispatch = ArrayList<Pair<Trigger, Int>>()
        synchronized(stateLock) {
            lastChargingState = true
            for (trigger in activeEventTriggers) {
                if (trigger.type == Trigger.TRIGGER_TYPE_CHARGING) {
                    val wifiOk = if (trigger.wifiSsid.isBlank()) {
                        true
                    } else {
                        isWifiNow && EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)
                    }
                    if (trigger.wifiSsid.isNotBlank()) {
                        lastChargingWifiMatchedState[trigger.id] = wifiOk
                    }
                    if (wifiOk) {
                        toDispatch.add(Pair(trigger, trigger.debounceSeconds.coerceAtLeast(10)))
                    }
                }
            }
        }
        for ((trigger, cooldown) in toDispatch) {
            tryDispatchTrigger(trigger, cooldown)
        }
    }

    private fun onWifiStateEvaluated(isWifiConnected: Boolean, detectedSsid: String) {
        val normalizedDetected = EventTriggerUtils.normalizeSsid(detectedSsid)
        val currentSsid = if (!isWifiConnected) {
            lastKnownWifiSsid = ""
            skipInitialConnectedSnapshotUntilMs = 0L
            ""
        } else {
            val resolved = normalizedDetected.ifEmpty {
                WifiConnectivitiyUtil.getCurrentWifiSsid(this)
            }
            if (resolved.isNotEmpty()) {
                lastKnownWifiSsid = resolved
            }
            resolved
        }

        val isChargingNow = WifiConnectivitiyUtil.isCharging(this)
        val nowMs = System.currentTimeMillis()
        val windowEndMs = skipInitialConnectedSnapshotUntilMs
        val isInitialBaselineSnapshot = isWifiConnected && windowEndMs > 0L && nowMs <= windowEndMs
        if (isWifiConnected && windowEndMs > 0L && (currentSsid.isNotEmpty() || nowMs > windowEndMs)) {
            skipInitialConnectedSnapshotUntilMs = 0L
        }

        val toDispatch = ArrayList<Pair<Trigger, Int>>()
        synchronized(stateLock) {
            lastChargingState = isChargingNow
            for (trigger in activeEventTriggers) {
                if (trigger.type == Trigger.TRIGGER_TYPE_WIFI_SSID) {
                    val matches = isWifiConnected &&
                        EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)
                    val prevMatched = lastWifiMatchedState[trigger.id] ?: false
                    lastWifiMatchedState[trigger.id] = matches
                    if (!isInitialBaselineSnapshot && matches && !prevMatched) {
                        if (!trigger.requireCharging || isChargingNow) {
                            toDispatch.add(Pair(trigger, trigger.debounceSeconds.coerceAtLeast(10)))
                        }
                    }
                } else if (trigger.type == Trigger.TRIGGER_TYPE_CHARGING &&
                    trigger.wifiSsid.isNotBlank()
                ) {
                    val matches = isWifiConnected &&
                        isChargingNow &&
                        EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)
                    val prevMatched = lastChargingWifiMatchedState[trigger.id] ?: false
                    lastChargingWifiMatchedState[trigger.id] = matches
                    if (!isInitialBaselineSnapshot && matches && !prevMatched) {
                        toDispatch.add(Pair(trigger, trigger.debounceSeconds.coerceAtLeast(10)))
                    }
                }
            }
        }

        for ((trigger, cooldown) in toDispatch) {
            tryDispatchTrigger(trigger, cooldown)
        }
    }

    private fun onFileChangeTriggered(trigger: Trigger, resolvedPath: String) {
        if (EventTriggerCoordinator.isSuppressedForFileEvent(trigger.triggerTarget, resolvedPath)) {
            return
        }
        if (trigger.requireCharging && !WifiConnectivitiyUtil.isCharging(this)) {
            return
        }
        if (trigger.wifiSsid.isNotBlank()) {
            val currentSsid = WifiConnectivitiyUtil.getCurrentWifiSsid(this)
            if (!EventTriggerUtils.matchesSsidFilter(currentSsid, trigger.wifiSsid)) {
                return
            }
        }
        tryDispatchTrigger(trigger, trigger.debounceSeconds.coerceAtLeast(5))
    }

    private fun tryDispatchTrigger(trigger: Trigger, minCooldownSeconds: Int) {
        val prefs = getSharedPreferences(EventTriggerCoordinator.PREFS_EVENT_TRIGGER_STATE, MODE_PRIVATE)
        val key = "last_trigger_${trigger.id}"
        val nowMs = System.currentTimeMillis()
        val lastMs = prefs.getLong(key, 0L)
        if (!EventTriggerUtils.shouldTriggerWithCooldown(lastMs, nowMs, minCooldownSeconds)) {
            return
        }
        prefs.edit().putLong(key, nowMs).apply()
        SyncManager(this).queue(trigger)
    }

    private fun registerPowerReceiver() {
        if (powerReceiverRegistered) {
            return
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, powerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        powerReceiverRegistered = true
    }

    private fun unregisterPowerReceiver() {
        if (!powerReceiverRegistered) {
            return
        }
        try {
            unregisterReceiver(powerReceiver)
        } catch (ignored: IllegalArgumentException) {
        }
        powerReceiverRegistered = false
    }

    private fun registerWifiCallback() {
        if (networkCallbackRegistered) {
            return
        }
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            createNetworkCallbackS()
        } else {
            createNetworkCallbackLegacy()
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        skipInitialConnectedSnapshotUntilMs = if (WifiConnectivitiyUtil.isWifiConnected(this)) {
            System.currentTimeMillis() + INITIAL_WIFI_BASELINE_WINDOW_MS
        } else {
            0L
        }
        try {
            cm.registerNetworkCallback(request, callback)
            networkCallback = callback
            networkCallbackRegistered = true
        } catch (e: Exception) {
            skipInitialConnectedSnapshotUntilMs = 0L
            FLog.e(TAG, "Failed to register Wi-Fi NetworkCallback", e)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun createNetworkCallbackS(): ConnectivityManager.NetworkCallback {
        return object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val info = networkCapabilities.transportInfo as? WifiInfo
                val ssid = EventTriggerUtils.normalizeSsid(info?.ssid)
                onWifiStateEvaluated(true, ssid)
            }

            override fun onLost(network: Network) {
                onWifiStateEvaluated(false, "")
            }
        }
    }

    private fun createNetworkCallbackLegacy(): ConnectivityManager.NetworkCallback {
        return object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onWifiStateEvaluated(true, WifiConnectivitiyUtil.getCurrentWifiSsid(this@EventMonitorService))
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val info = networkCapabilities.transportInfo as? WifiInfo
                    EventTriggerUtils.normalizeSsid(info?.ssid)
                } else {
                    ""
                }
                onWifiStateEvaluated(true, ssid)
            }

            override fun onLost(network: Network) {
                onWifiStateEvaluated(false, "")
            }
        }
    }

    private fun unregisterWifiCallback() {
        if (!networkCallbackRegistered) {
            return
        }
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            try {
                cm.unregisterNetworkCallback(cb)
            } catch (ignored: Exception) {
            }
        }
        networkCallback = null
        networkCallbackRegistered = false
    }
}
