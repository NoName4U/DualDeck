package app.gamenative.api

import app.gamenative.utils.executeCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONException
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Downloads from and uploads to signed storage URLs (used by the shared shader cache). */
object SignedTransfer {
    private const val TAG = "SignedTransfer"
    private val OCTET_TYPE = "application/octet-stream".toMediaType()
    private const val TRANSFER_BUFFER = 256 * 1024

    private val transferClient by lazy {
        GameNativeApi.httpClient.newBuilder()
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .writeTimeout(5, TimeUnit.MINUTES)
            .build()
    }

    private fun logFailure(name: String, e: Exception) {
        if (e is JSONException) {
            Timber.tag(TAG).e("$name returned an unreadable body")
        } else {
            Timber.tag(TAG).w("$name failed: ${e.javaClass.simpleName}")
        }
    }

    private class FileStreamBody(
        private val file: File,
        private val length: Long,
        private val job: Job,
        private val onProgress: ((Float) -> Unit)?,
    ) : RequestBody() {
        override fun contentType(): MediaType = OCTET_TYPE

        override fun contentLength(): Long = length

        override fun writeTo(sink: BufferedSink) {
            file.inputStream().use { input ->
                val buffer = ByteArray(TRANSFER_BUFFER)
                var written = 0L
                while (written < length) {
                    if (!job.isActive) throw InterruptedIOException("cancelled")
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), length - written).toInt())
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    written += read
                    if (length > 0) onProgress?.invoke((written.toFloat() / length).coerceIn(0f, 1f))
                }
            }
        }
    }

    suspend fun uploadToSignedUrl(
        putUrl: String,
        file: File,
        size: Long,
        sha256: String,
        onProgress: ((Float) -> Unit)? = null,
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        if (!putUrl.startsWith("https://")) return@withContext ApiResult.HttpError(400, "bad_url")
        try {
            val request = Request.Builder()
                .url(putUrl)
                .header("x-sha256", sha256)
                .put(FileStreamBody(file, size, coroutineContext.job, onProgress))
                .build()
            val code = transferClient.newCall(request).execute().use { it.code }
            if (code !in 200..299) {
                Timber.tag(TAG).w("signed upload HTTP $code")
                return@withContext ApiResult.HttpError(code, "")
            }
            ApiResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            logFailure("signed upload", e)
            ApiResult.NetworkError(e)
        }
    }

    suspend fun downloadSigned(
        url: String,
        destination: File,
        maxBytes: Long = Long.MAX_VALUE,
        client: OkHttpClient = transferClient,
        onProgress: ((Float) -> Unit)? = null,
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) return@withContext ApiResult.HttpError(400, "bad_url")
        try {
            destination.parentFile?.mkdirs()
            val job = coroutineContext.job
            val request = Request.Builder().url(url).get().build()
            val result: Pair<String?, Int> = client.newCall(request).executeCancellable { response ->
                if (!response.isSuccessful) return@executeCancellable null to response.code
                val total = response.body.contentLength()
                if (total > maxBytes) throw IOException("download of $total bytes exceeds $maxBytes")
                val digest = MessageDigest.getInstance("SHA-256")
                response.body.byteStream().use { input ->
                    destination.outputStream().use { output ->
                        val buffer = ByteArray(TRANSFER_BUFFER)
                        var read = 0L
                        while (true) {
                            if (!job.isActive) throw InterruptedIOException("cancelled")
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            read += count
                            if (read > maxBytes) throw IOException("download exceeds $maxBytes bytes")
                            if (total > 0) onProgress?.invoke((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) } to response.code
            }
            val hash = result.first
            if (hash == null) {
                destination.delete()
                Timber.tag(TAG).w("signed download HTTP ${result.second}")
                return@withContext ApiResult.HttpError(result.second, "")
            }
            ApiResult.Success(hash)
        } catch (e: CancellationException) {
            destination.delete()
            throw e
        } catch (e: Exception) {
            destination.delete()
            coroutineContext.ensureActive()
            logFailure("signed download", e)
            ApiResult.NetworkError(e)
        }
    }

    /**
     * Appends the bytes of [url] from [offset] on to [destination], which holds the bytes before them; [maxBytes] is
     * the most it may add. Answers the number of bytes added. On failure [destination] is left as far as it got.
     */
    suspend fun downloadSignedTail(
        url: String,
        destination: File,
        offset: Long,
        maxBytes: Long,
        client: OkHttpClient = transferClient,
    ): ApiResult<Long> = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) return@withContext ApiResult.HttpError(400, "bad_url")
        try {
            val job = coroutineContext.job
            val request = Request.Builder().url(url).header("Range", "bytes=$offset-").get().build()
            val result: Pair<Long?, Int> = client.newCall(request).executeCancellable { response ->
                // A 200 is the whole object: the server did not honor the range.
                val ranged = response.code == 206 && response.header("Content-Range").orEmpty().startsWith("bytes $offset-")
                if (!ranged) return@executeCancellable null to response.code
                response.body.byteStream().use { input ->
                    FileOutputStream(destination, true).use { output ->
                        val buffer = ByteArray(TRANSFER_BUFFER)
                        var read = 0L
                        while (true) {
                            if (!job.isActive) throw InterruptedIOException("cancelled")
                            val count = input.read(buffer)
                            if (count < 0) break
                            read += count
                            if (read > maxBytes) throw IOException("download exceeds $maxBytes bytes")
                            output.write(buffer, 0, count)
                        }
                        read to response.code
                    }
                }
            }
            val added = result.first
            if (added == null) {
                Timber.tag(TAG).w("signed range download HTTP ${result.second}")
                return@withContext ApiResult.HttpError(result.second, "")
            }
            ApiResult.Success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutineContext.ensureActive()
            logFailure("signed range download", e)
            ApiResult.NetworkError(e)
        }
    }
}
