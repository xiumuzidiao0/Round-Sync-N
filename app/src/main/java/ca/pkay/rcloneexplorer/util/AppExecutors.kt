package ca.pkay.rcloneexplorer.util

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared application executors replacing deprecated background task helpers.
 */
object AppExecutors {

    private val ioThreadCounter = AtomicInteger(1)

    private val ioExecutor: ExecutorService = Executors.newCachedThreadPool(
        ThreadFactory { runnable ->
            Thread(runnable, "rs-io-${ioThreadCounter.getAndIncrement()}").apply {
                isDaemon = true
            }
        }
    )

    private val logExecutor: ExecutorService = Executors.newSingleThreadExecutor(
        ThreadFactory { runnable ->
            Thread(runnable, "rs-log").apply {
                isDaemon = true
            }
        }
    )

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val mainExecutor = Executor { runnable -> runOnMain(runnable) }

    @JvmStatic
    fun io(): ExecutorService = ioExecutor

    @JvmStatic
    fun log(): ExecutorService = logExecutor

    @JvmStatic
    fun main(): Executor = mainExecutor

    @JvmStatic
    fun runOnMain(runnable: Runnable) {
        val mainLooper = Looper.getMainLooper()
        if (mainLooper != null && Looper.myLooper() == mainLooper) {
            runnable.run()
        } else {
            mainHandler.post(runnable)
        }
    }
}
