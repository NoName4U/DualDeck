package app.gamenative.utils

import android.content.Context
import android.os.Process
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import timber.log.Timber

/**
 * While a game runs, notes every [INTERVAL_MS] how much memory the device has left and which of
 * the app's processes (the game, wine, the X server in the app) hold the most. The file is
 * rewritten each time, so after Android kills the app for low memory the last readings are still
 * there for Save logcat to show.
 */
object MemoryTrail {
    private const val INTERVAL_MS = 2_000L
    private const val KEEP = 15
    private const val TOP = 6
    private const val FILE = "exit_info/memory_trail.txt"

    @Volatile private var thread: Thread? = null

    private fun file(context: Context) = File(context.filesDir, FILE)

    fun start(context: Context, gameName: String) {
        stop()
        val out = file(context)
        out.parentFile?.mkdirs()
        val header = "game: $gameName, started ${stamp()}\n"
        val samples = ArrayDeque<String>()
        thread = Thread({
            try {
                while (!Thread.currentThread().isInterrupted) {
                    samples.addLast(sample())
                    while (samples.size > KEEP) samples.removeFirst()
                    runCatching { out.writeText(header + samples.joinToString("")) }
                    Thread.sleep(INTERVAL_MS)
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                Timber.w(e, "MemoryTrail stopped")
            }
        }, "MemoryTrail").apply { isDaemon = true; start() }
    }

    fun stop() {
        thread?.interrupt()
        thread = null
    }

    /** The readings from the last game session, or null when none were kept. */
    fun lastText(context: Context): String? = file(context).takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }

    private fun stamp() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun sample(): String {
        val mem = readKb(File("/proc/meminfo"), "MemTotal", "MemAvailable", "SwapTotal", "SwapFree")
        val sb = StringBuilder(stamp())
        sb.append("  available ").append(mb(mem["MemAvailable"])).append(" of ").append(mb(mem["MemTotal"]))
        sb.append("  swap free ").append(mb(mem["SwapFree"])).append(" of ").append(mb(mem["SwapTotal"])).append('\n')
        val uid = Process.myUid()
        val procs = File("/proc").listFiles { f -> f.name.all(Char::isDigit) }.orEmpty().mapNotNull { dir ->
            runCatching {
                val status = File(dir, "status").readLines()
                val procUid = status.firstOrNull { it.startsWith("Uid:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toIntOrNull()
                if (procUid != uid) return@runCatching null
                fun kb(key: String) = status.firstOrNull { it.startsWith("$key:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull() ?: 0L
                val cmd = File(dir, "cmdline").readText().replace('\u0000', ' ').trim()
                    .substringAfterLast('\\').substringAfterLast('/').take(48)
                val name = cmd.ifEmpty { status.firstOrNull { it.startsWith("Name:") }?.substringAfter(':')?.trim().orEmpty() }
                Triple(name, kb("VmRSS"), kb("VmSwap"))
            }.getOrNull()
        }
        val total = procs.sumOf { it.second }
        sb.append("    app total rss ").append(mb(total)).append(" in ").append(procs.size).append(" processes\n")
        procs.sortedByDescending { it.second }.take(TOP).forEach { (name, rss, swap) ->
            sb.append("    ").append(mb(rss)).append(" rss, ").append(mb(swap)).append(" swapped  ").append(name).append('\n')
        }
        return sb.toString()
    }

    private fun mb(kb: Long?) = if (kb == null) "?" else "${kb / 1024}MB"

    private fun readKb(file: File, vararg keys: String): Map<String, Long> = runCatching {
        file.readLines().mapNotNull { line ->
            val key = line.substringBefore(':')
            if (key !in keys) return@mapNotNull null
            line.substringAfter(':').trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull()?.let { key to it }
        }.toMap()
    }.getOrDefault(emptyMap())
}
