package app.gamenative.utils

import android.content.Context
import app.gamenative.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.util.concurrent.TimeUnit

/** A DualDeck build newer than this one, ready to download. */
@Serializable
data class UpdateInfo(
    val updateAvailable: Boolean,
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String? = null,
)

/** What CI posts next to the APK on the GitHub release (dualdeck-version.json). */
@Serializable
private data class PublishedBuild(
    val build: Int,
    val versionCode: Int,
    val versionName: String,
    val commit: String = "",
    val notes: String? = null,
)

/**
 * Checks DualDeck's GitHub releases for a newer build of the same channel (the release this
 * build came from, such as the branch test build).
 */
object UpdateChecker {
    private const val REPO = "NoName4U/DualDeck"
    private const val APK = "dualdeck-test.apk"
    private const val INFO = "dualdeck-version.json"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private fun releaseUrl(file: String) =
        "https://github.com/$REPO/releases/download/${BuildConfig.UPDATE_CHANNEL}/$file"

    suspend fun checkForUpdate(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(releaseUrl(INFO)).header("Cache-Control", "no-cache").build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Timber.w("Update check failed: HTTP ${response.code}")
                    return@withContext null
                }
                val published = json.decodeFromString<PublishedBuild>(response.body?.string() ?: return@withContext null)
                val newer = published.versionCode > BuildConfig.VERSION_CODE
                Timber.i("Update check: this build ${BuildConfig.DUALDECK_BUILD}, published build ${published.build}")
                return@withContext UpdateInfo(
                    updateAvailable = newer,
                    versionCode = published.versionCode,
                    versionName = published.versionName,
                    downloadUrl = releaseUrl(APK),
                    releaseNotes = published.notes?.takeIf { it.isNotBlank() },
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "Error checking for updates")
        }
        return@withContext null
    }
}
