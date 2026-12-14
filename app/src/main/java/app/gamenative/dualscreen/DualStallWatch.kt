package app.gamenative.dualscreen

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.gamenative.BuildConfig

/**
 * Debug builds only: logs when the main thread is stuck on one message for over [STALL_MS], with
 * its stack, under the "DualDeckStall" tag. Both screens draw on the main thread, so a stall
 * here is what freezes them.
 */
object DualStallWatch {
    private const val TAG = "DualDeckStall"
    private const val STALL_MS = 700L
    private const val CHECK_MS = 100L

    @Volatile private var messageStart = 0L
    @Volatile private var reportedFor = 0L
    private var started = false

    fun start() {
        if (!BuildConfig.DEBUG || started) return
        started = true
        val main = Looper.getMainLooper()
        main.setMessageLogging { line ->
            if (line.startsWith(">>>>> Dispatching")) {
                messageStart = SystemClock.uptimeMillis()
            } else if (line.startsWith("<<<<< Finished")) {
                val began = messageStart
                messageStart = 0L
                val took = SystemClock.uptimeMillis() - began
                if (began != 0L && took >= STALL_MS) Log.w(TAG, "main thread was busy ${took} ms")
            }
        }
        Thread({
            while (true) {
                try {
                    Thread.sleep(CHECK_MS)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                val began = messageStart
                if (began == 0L || began == reportedFor) continue
                val busy = SystemClock.uptimeMillis() - began
                if (busy < STALL_MS) continue
                reportedFor = began
                val stack = main.thread.stackTrace.take(40).joinToString("\n") { "    at $it" }
                Log.w(TAG, "main thread stuck ${busy} ms so far:\n$stack")
            }
        }, "DualDeckStallWatch").apply { isDaemon = true }.start()
    }

    /** Marks what the top screen just showed, to time the bottom screen against it. */
    fun top(what: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, "top screen -> $what")
    }

    /** Marks what the bottom screen is switching to, to line up with stalls in the log. */
    fun bottom(what: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, "bottom screen -> $what")
    }
}
