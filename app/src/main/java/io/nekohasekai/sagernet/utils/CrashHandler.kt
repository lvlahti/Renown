package io.nekohasekai.sagernet.utils

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Persist a bounded local diagnostic and let Android terminate the failed process normally.
 * Never start an Activity or rebirth the app from an uncaught exception: the VPN and UI
 * processes can otherwise restart one another and repeatedly open the share chooser.
 */
object CrashHandler : Thread.UncaughtExceptionHandler {
    private val handling = AtomicBoolean(false)
    private var previous: Thread.UncaughtExceptionHandler? = null
    private var directory: File? = null
    private var slot = "other"

    @Synchronized
    fun install(context: Context, process: String) {
        if (Thread.getDefaultUncaughtExceptionHandler() === this) return
        directory = runCatching { context.filesDir }.getOrNull()
        slot = when {
            process == context.packageName -> "main"
            process.endsWith(":bg") -> "bg"
            else -> "other"
        }
        previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(this)
    }

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        if (!handling.compareAndSet(false, true)) {
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
        try {
            // Avoid database access, core-log locks, services and UI on the fatal path.
            runCatching { Log.e("RenownCrash", "Fatal exception in $slot / ${thread.name}", throwable) }
            runCatching {
                directory?.let {
                    CrashReportStore.write(it, slot,
                        "timeMillis=${System.currentTimeMillis()} process=$slot thread=${thread.name}\n" +
                            throwable.stackTraceToString())
                }
            }
            previous?.takeUnless { it === this }?.uncaughtException(thread, throwable)
        } finally {
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }
}
