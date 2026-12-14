package com.nezyops.bar.core.errors

import android.util.Log

/**
 * Single guarded logging entry point for BAR.
 *
 * Rules enforced here:
 * - one-line messages only (embedded newlines stripped),
 * - a length cap, so a stray payload cannot flood logcat,
 * - callers are responsible for never passing notification bodies/secrets.
 * [sanitize] is pure and unit-tested.
 */
object BARLog {
    const val TAG = "BAR"

    fun sanitize(message: String?, maxLength: Int = 240): String {
        if (message.isNullOrBlank()) return ""
        val oneLine = message.replace('\n', ' ').replace('\r', ' ').trim()
        return if (oneLine.length <= maxLength) oneLine else oneLine.take(maxLength) + "…"
    }

    fun i(message: String) = Log.i(TAG, sanitize(message)).let { }
    fun w(message: String) = Log.w(TAG, sanitize(message)).let { }
    fun e(message: String, throwable: Throwable? = null) {
        val suffix = throwable?.let { " (${it.javaClass.simpleName}: ${sanitize(it.message, 120)})" } ?: ""
        Log.e(TAG, sanitize(message) + suffix)
    }
}

/**
 * Global crash handler: logs a sanitized line, then delegates to the previous handler
 * (normally rethrowing) so the crash is never silently swallowed.
 */
class BARUncaughtExceptionHandler(private val componentName: String = "BAR") :
    Thread.UncaughtExceptionHandler {

    private val previous: Thread.UncaughtExceptionHandler? =
        Thread.getDefaultUncaughtExceptionHandler()

    internal var previousOverrideForTest: Thread.UncaughtExceptionHandler? = null

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        BARLog.e("Uncaught exception in $componentName thread=${thread.name}", throwable)
        try {
            (previousOverrideForTest ?: previous)?.uncaughtException(thread, throwable)
        } catch (_: Throwable) {
            // Nothing safe left to do; the process is going down.
        }
    }

    fun install() {
        Thread.setDefaultUncaughtExceptionHandler(this)
    }
}
