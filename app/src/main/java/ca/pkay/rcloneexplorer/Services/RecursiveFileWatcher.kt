package ca.pkay.rcloneexplorer.Services

import android.os.Build
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import ca.pkay.rcloneexplorer.util.EventTriggerUtils
import ca.pkay.rcloneexplorer.util.FLog
import java.io.File
import java.util.ArrayDeque

class RecursiveFileWatcher @JvmOverloads constructor(
    private val rootDir: File,
    private val debounceSeconds: Int,
    private val onDebouncedChange: () -> Unit,
    private val shouldIgnoreEvent: (() -> Boolean)? = null
) {
    companion object {
        private const val TAG = "RecursiveFileWatcher"
        private const val MAX_WATCHED_DIRS = 256
        private const val WATCH_MASK = FileObserver.CLOSE_WRITE or
            FileObserver.MOVED_TO or
            FileObserver.MOVED_FROM or
            FileObserver.DELETE or
            FileObserver.CREATE
    }

    private val handler = Handler(Looper.getMainLooper())
    private val observers = LinkedHashMap<String, FileObserver>()
    private val lock = Any()
    @Volatile
    private var started = false
    private val pendingTrigger = Runnable {
        if (synchronized(lock) { started }) {
            onDebouncedChange()
        }
    }

    fun start() {
        synchronized(lock) {
            if (started) {
                return
            }
            if (!rootDir.exists() || !rootDir.isDirectory) {
                FLog.w(TAG, "Watch directory does not exist: ${rootDir.absolutePath}")
                return
            }
            started = true
            val queue = ArrayDeque<File>()
            queue.add(rootDir)
            while (started && queue.isNotEmpty() && observers.size < MAX_WATCHED_DIRS) {
                val dir = queue.removeFirst()
                attachObserverLocked(dir)
                val children = dir.listFiles() ?: continue
                for (child in children) {
                    if (child.isDirectory && !child.name.startsWith(".")) {
                        queue.addLast(child)
                    }
                }
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            started = false
            handler.removeCallbacks(pendingTrigger)
            for (observer in observers.values) {
                try {
                    observer.stopWatching()
                } catch (ignored: Exception) {
                }
            }
            observers.clear()
        }
    }

    private fun attachObserverLocked(dir: File) {
        val key = dir.absolutePath
        if (observers.containsKey(key) || observers.size >= MAX_WATCHED_DIRS) {
            return
        }
        val observer = createObserver(dir)
        try {
            observer.startWatching()
            observers[key] = observer
        } catch (e: Exception) {
            FLog.e(TAG, "Failed to watch directory $key", e)
        }
    }

    private fun createObserver(dir: File): FileObserver {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(dir, WATCH_MASK) {
                override fun onEvent(event: Int, path: String?) {
                    handleRawEvent(dir, event, path)
                }
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(dir.absolutePath, WATCH_MASK) {
                override fun onEvent(event: Int, path: String?) {
                    handleRawEvent(dir, event, path)
                }
            }
        }
    }

    private fun handleRawEvent(dir: File, event: Int, path: String?) {
        if (EventTriggerUtils.isIgnoredFileName(path)) {
            return
        }
        if ((event and FileObserver.CREATE) != 0 || (event and FileObserver.MOVED_TO) != 0) {
            if (path != null) {
                val created = File(dir, path)
                if (created.isDirectory && !created.name.startsWith(".")) {
                    synchronized(lock) {
                        if (started) {
                            attachObserverLocked(created)
                        }
                    }
                }
            }
        }
        if (shouldIgnoreEvent?.invoke() == true) {
            return
        }
        val delayMs = debounceSeconds.coerceAtLeast(1) * 1000L
        synchronized(lock) {
            if (!started) {
                return
            }
            handler.removeCallbacks(pendingTrigger)
            handler.postDelayed(pendingTrigger, delayMs)
        }
    }
}
