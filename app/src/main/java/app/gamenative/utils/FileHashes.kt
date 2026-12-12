package app.gamenative.utils

import java.io.File
import java.io.InterruptedIOException
import java.security.MessageDigest
import kotlinx.coroutines.Job

object FileHashes {
    private const val BUFFER = 256 * 1024

    /** The file's SHA-256 as lowercase hex. Stops when [job] is cancelled. */
    fun sha256(file: File, job: Job? = null, onProgress: ((Float) -> Unit)? = null): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val total = file.length()
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            var read = 0L
            while (true) {
                if (job != null && !job.isActive) throw InterruptedIOException("cancelled")
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                read += count
                if (total > 0) onProgress?.invoke((read.toFloat() / total).coerceIn(0f, 1f))
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
