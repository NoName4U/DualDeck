package app.gamenative.utils

import android.content.Context
import android.net.Uri
import com.winlator.contents.AdrenotoolsManager
import java.io.File
import java.security.MessageDigest
import timber.log.Timber
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Drivers DualDeck offers in the Driver Manager on top of the online list. Each one is an
 * AdrenoTools package (meta.json + driver .so) downloaded straight from its release page and
 * checked against the release's SHA-256 before it is installed.
 */
internal object ExtraDrivers {
    data class Driver(val url: String, val sha256: String)

    /** The installed id (meta.json "name") of Turnip Duo: the default driver on Adreno 722 (Retroid Pocket Duo / Duo Lite). */
    const val TURNIP_DUO_ID = "Turnip Duo v5.1"
    private val turnipDuo = Driver(
        url = "https://github.com/sherft2607/turnip-adreno722-duo/releases/download/5.1/Turnip-Duo-v5.1.zip",
        sha256 = "f8d7ff8abb0493d1b4ba99094509548f97d944682fabe504c08192707f9ad11e",
    )

    /** Name shown in the Driver Manager -> download details. */
    val drivers: Map<String, Driver> = linkedMapOf(
        "Turnip Duo v5.1 (Retroid Pocket Duo, Adreno 722)" to turnipDuo,
    )

    /**
     * Installs Turnip Duo if it is missing, so the Adreno 722 default works without a trip to the
     * Driver Manager. Blocking; call off the main thread. False when it is not installed afterwards
     * (offline, checksum mismatch): the launch then falls back to the system driver.
     */
    fun ensureTurnipDuo(context: Context, onProgress: (Float) -> Unit = {}): Boolean {
        val tools = AdrenotoolsManager(context)
        if (TURNIP_DUO_ID in tools.enumarateInstalledDrivers()) return true
        val zip = File(context.cacheDir, fileNameFor(turnipDuo.url))
        return runCatching {
            download(turnipDuo.url, zip, turnipDuo.sha256, onProgress = onProgress)
            tools.installDriver(Uri.fromFile(zip)) == TURNIP_DUO_ID
        }.onFailure { Timber.w(it, "Could not install $TURNIP_DUO_ID") }
            .getOrDefault(false)
            .also { zip.delete() }
    }

    /** The entries in the Driver Manager's name -> source shape, with the download URL as the source. */
    val manifestEntries: Map<String, String> = drivers.mapValues { it.value.url }

    fun isDirectUrl(source: String): Boolean = source.startsWith("https://")

    fun fileNameFor(url: String): String = url.substringAfterLast('/')

    fun sha256For(url: String): String? = drivers.values.firstOrNull { it.url == url }?.sha256

    /** Downloads [url] into [dest], reporting 0..1 progress, and fails unless the SHA-256 matches [expected]. */
    fun download(
        url: String,
        dest: File,
        expected: String? = sha256For(url),
        client: OkHttpClient = Net.http,
        onProgress: (Float) -> Unit,
    ) {
        val partial = File(dest.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body ?: error("Empty response")
            val total = body.contentLength()
            var done = 0L
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        if (total > 0) onProgress(done.toFloat() / total)
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (expected != null && !actual.equals(expected, ignoreCase = true)) {
            partial.delete()
            error("Checksum mismatch for ${fileNameFor(url)}")
        }
        dest.delete()
        check(partial.renameTo(dest)) { "Could not save ${fileNameFor(url)}" }
    }
}
