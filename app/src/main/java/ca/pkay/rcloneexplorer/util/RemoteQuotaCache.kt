package ca.pkay.rcloneexplorer.util

import android.content.Context
import ca.pkay.rcloneexplorer.Items.RemoteItem
import ca.pkay.rcloneexplorer.Preview.FilePreviewClassifier
import ca.pkay.rcloneexplorer.Rclone
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight TTL cache for asynchronous `rclone about` remote storage quota bars.
 */
object RemoteQuotaCache {

    private const val CACHE_TTL_MS = 5L * 60L * 1000L // 5 minutes

    data class QuotaEntry(
        val usedBytes: Long,
        val totalBytes: Long,
        val freeBytes: Long,
        val supported: Boolean,
        val fetchedAtMs: Long
    ) {
        val hasBarData: Boolean get() = supported && totalBytes > 0L && usedBytes >= 0L
        val usagePercent: Int get() = computeUsagePercent(usedBytes, totalBytes)
    }

    private val cache = ConcurrentHashMap<String, QuotaEntry>()
    private val pendingLock = Any()
    private val pendingCallbacks = HashMap<String, MutableList<QuotaCallback>>()

    @JvmStatic
    fun computeUsagePercent(usedBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L || usedBytes <= 0L) return 0
        return ((usedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }

    @JvmStatic
    fun formatQuotaSummary(usedBytes: Long, totalBytes: Long, freeBytes: Long): String {
        return when {
            totalBytes > 0L && usedBytes >= 0L -> {
                val pct = computeUsagePercent(usedBytes, totalBytes)
                "${FilePreviewClassifier.formatFileSize(usedBytes)} / ${FilePreviewClassifier.formatFileSize(totalBytes)} ($pct%)"
            }
            usedBytes >= 0L -> FilePreviewClassifier.formatFileSize(usedBytes)
            freeBytes >= 0L -> FilePreviewClassifier.formatFileSize(freeBytes)
            else -> ""
        }
    }

    @JvmStatic
    fun getCached(remoteName: String): QuotaEntry? {
        val entry = cache[remoteName] ?: return null
        if (System.currentTimeMillis() - entry.fetchedAtMs > CACHE_TTL_MS) {
            return null
        }
        return entry
    }

    fun interface QuotaCallback {
        fun onQuotaLoaded(entry: QuotaEntry)
    }

    @JvmStatic
    fun fetchAsync(
        context: Context,
        remote: RemoteItem,
        callback: QuotaCallback
    ) {
        val key = remote.name
        val existing = getCached(key)
        if (existing != null) {
            callback.onQuotaLoaded(existing)
            return
        }
        // Skip protocols that do not expose `rclone about` cleanly to avoid wasted latency
        val type = remote.typeReadable?.lowercase() ?: ""
        if (type == "http" || type == "ftp") {
            val unsupported = QuotaEntry(-1L, -1L, -1L, false, System.currentTimeMillis())
            cache[key] = unsupported
            callback.onQuotaLoaded(unsupported)
            return
        }
        val shouldStartFetch: Boolean
        synchronized(pendingLock) {
            val existingWaiters = pendingCallbacks[key]
            if (existingWaiters != null) {
                existingWaiters.add(callback)
                shouldStartFetch = false
            } else {
                pendingCallbacks[key] = mutableListOf(callback)
                shouldStartFetch = true
            }
        }
        if (!shouldStartFetch) {
            return
        }
        val appCtx = context.applicationContext
        AppExecutors.io().execute {
            val entry = try {
                val about = Rclone(appCtx).aboutRemote(remote)
                if (about != null && !about.hasFailed() && (about.total > 0L || about.used >= 0L || about.free >= 0L)) {
                    QuotaEntry(about.used, about.total, about.free, true, System.currentTimeMillis())
                } else {
                    QuotaEntry(-1L, -1L, -1L, false, System.currentTimeMillis())
                }
            } catch (_: Exception) {
                QuotaEntry(-1L, -1L, -1L, false, System.currentTimeMillis())
            }
            cache[key] = entry
            val waiters: List<QuotaCallback> = synchronized(pendingLock) {
                pendingCallbacks.remove(key)?.toList() ?: emptyList()
            }
            AppExecutors.runOnMain {
                for (waiter in waiters) {
                    waiter.onQuotaLoaded(entry)
                }
            }
        }
    }
}
