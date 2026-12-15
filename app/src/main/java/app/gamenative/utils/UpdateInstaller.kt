package app.gamenative.utils

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.pm.PackageInfoCompat
import app.gamenative.BuildConfig
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber

/**
 * Downloads and installs a DualDeck update in the background, so the update screen can be hidden
 * while it runs. Installs through a [PackageInstaller] session, which reports back why an install
 * didn't happen (no permission to install apps, a different signing key, not newer), instead of
 * handing the APK to the system and hearing nothing.
 */
object UpdateInstaller {
    sealed interface State {
        data object Idle : State

        /** [progress] is 0..1, or null before the size is known. */
        data class Downloading(val progress: Float?) : State

        /** Handed to Android; its "Update this app?" prompt comes next. */
        data object Installing : State

        /** DualDeck may not install apps yet: Android's setting for that needs turning on. */
        data object NeedsPermission : State

        data class Failed(val message: String) : State
    }

    val state = MutableStateFlow<State>(State.Idle)

    /** True while the update screen is showing; false while it runs hidden. */
    val shown = MutableStateFlow(false)

    /** The build being installed, for the screen's text. */
    val versionName = MutableStateFlow("")

    /** The update last started, to try again with. */
    var lastInfo: UpdateInfo? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var receiverRegistered = false

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val ACTION_INSTALL_STATUS = "io.dualdeck.UPDATE_INSTALL_STATUS"

    private fun apkFile(context: Context) = File(context.cacheDir, "dualdeck-update.apk")

    /** Starts (or shows again) the update. Safe to call while one is already running. */
    fun start(context: Context, info: UpdateInfo) {
        val app = context.applicationContext
        shown.value = true
        if (job?.isActive == true) return
        versionName.value = info.versionName
        lastInfo = info
        state.value = State.Downloading(null)
        job = scope.launch {
            try {
                val apk = apkFile(app)
                download(info.downloadUrl, apk) { state.value = State.Downloading(it) }
                check(apk.length() > 0) { "The download was empty." }
                checkIsNewerDualDeck(app, apk)
                install(app, apk)
            } catch (e: Exception) {
                Timber.e(e, "Update failed")
                state.value = State.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Installs the already downloaded update again (after allowing installs, say). */
    fun retryInstall(context: Context) {
        val app = context.applicationContext
        val apk = apkFile(app)
        if (job?.isActive == true || !apk.exists()) return
        job = scope.launch {
            try {
                install(app, apk)
            } catch (e: Exception) {
                Timber.e(e, "Update install failed")
                state.value = State.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Waiting for the install permission, and it has just been given: install now. */
    fun retryIfAllowed(context: Context) {
        if (state.value != State.NeedsPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) return
        retryInstall(context)
    }

    /** Closes the screen; a download keeps going. A finished or failed update is cleared. */
    fun close() {
        shown.value = false
        when (state.value) {
            is State.Failed, State.NeedsPermission -> state.value = State.Idle
            else -> Unit
        }
    }

    /** Android's page where DualDeck is allowed to install apps. */
    fun openInstallPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure { Timber.w(it, "No install-permission settings page") }
    }

    private fun download(url: String, dest: File, onProgress: (Float?) -> Unit) {
        val partial = File(dest.path + ".part")
        Timber.i("Downloading update from $url")
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "The download failed (HTTP ${response.code})." }
            val body = response.body ?: error("The download was empty.")
            val total = body.contentLength()
            var done = 0L
            var lastShown = -1
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            // Only tell the screen when the whole percent changes.
                            val percent = (done * 1000 / total).toInt()
                            if (percent != lastShown) {
                                lastShown = percent
                                onProgress(done.toFloat() / total)
                            }
                        }
                    }
                }
            }
            check(total <= 0 || done == total) { "The download stopped early." }
        }
        dest.delete()
        check(partial.renameTo(dest)) { "Could not save the update." }
    }

    /** Refuses a file that isn't a newer DualDeck before Android is asked to install it. */
    private fun checkIsNewerDualDeck(context: Context, apk: File) {
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0)
            ?: error("The downloaded update isn't a working app package.")
        check(info.packageName == context.packageName) {
            "The download is ${info.packageName}, not DualDeck (${context.packageName})."
        }
        val code = PackageInfoCompat.getLongVersionCode(info)
        check(code > BuildConfig.VERSION_CODE) {
            "The download is build ${code - 1000}, which isn't newer than this one (build ${BuildConfig.DUALDECK_BUILD})."
        }
    }

    private suspend fun install(context: Context, apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            state.value = State.NeedsPermission
            return
        }
        state.value = State.Installing
        registerReceiver(context)
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("dualdeck.apk", 0, apk.length()).use { output ->
                    input.copyTo(output, 64 * 1024)
                    session.fsync(output)
                }
            }
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
            )
            withContext(Dispatchers.Main) { session.commit(callback.intentSender) }
        }
        Timber.i("Update handed to the package installer (session $sessionId)")
    }

    private fun registerReceiver(context: Context) {
        if (receiverRegistered) return
        receiverRegistered = true
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) = onInstallStatus(ctx, intent)
            },
            IntentFilter(ACTION_INSTALL_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun onInstallStatus(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        Timber.i("Update install status $status: $message")
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android's "Update this app?" prompt.
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { state.value = State.Failed("Android's install prompt didn't open: ${it.message}") }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> state.value = State.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> state.value = State.Failed("The update was cancelled.")
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
            -> state.value = State.Failed(
                "Android won't install this update over the DualDeck you have (it was signed with a different key). " +
                    "Uninstall DualDeck, then install the new build from GitHub.\n\n${message.orEmpty()}",
            )
            else -> state.value = State.Failed(message ?: "Android didn't install the update.")
        }
    }

    /** True while there is something to show: a download, an install, or a problem. */
    fun isBusy(s: State = state.value) = s !is State.Idle
}
