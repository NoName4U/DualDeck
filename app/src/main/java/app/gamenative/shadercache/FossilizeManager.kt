package app.gamenative.shadercache

import android.content.Context
import app.gamenative.PluviaApp
import app.gamenative.PrefManager
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import app.gamenative.utils.LaunchSkip
import com.winlator.container.Container
import com.winlator.core.FileUtils
import com.winlator.core.KeyValueSet
import com.winlator.core.envvars.EnvVars
import com.winlator.xenvironment.ImageFs
import com.winlator.xenvironment.components.BionicProgramLauncherComponent
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * On-device shader cache built on Valve's Fossilize. Nothing leaves the device.
 *
 * Launch: the capture layer is installed per container as an implicit layer and records every pipeline the game
 * creates into a fresh session database, skipping entries already in the container's pool. Exit: the session is added
 * to the pool ([LocalPool]) and deleted. Before the next launch fossilize-replay compiles the pipelines of the pool
 * that this container has not had on its graphics driver yet (see [ReplayedPipelines]), so after a driver change or a
 * wiped driver cache the game does not stutter while it builds them again. The pipelines a session recorded were
 * compiled by the game itself on that driver and are not replayed.
 */
object FossilizeManager {
    private const val TAG = "Fossilize"

    private const val BUNDLED_LAYER_LIB = "libfossilize_layer.so"
    private const val LAYER_LIB = "libVkLayer_fossilize.so"
    private const val REPLAY_BIN = "libfossilize_replay.so"
    private const val LIB_RELATIVE_DIR = ".local/lib"
    private const val LAYER_RELATIVE_DIR = ".local/share/vulkan/implicit_layer.d"
    private const val MANIFEST_FILENAME = "VkLayer_fossilize.json"
    private const val VERSION_FILENAME = ".fossilize_runtime_version"
    private const val MANIFEST_LIBRARY_PATH = "../../../lib/$LAYER_LIB"

    private const val CACHE_RELATIVE_DIR = ".cache/fossilize"
    private const val RECORD_DIR = "record"
    private const val POOL_DIR = "pool"
    private const val REPLAYED_DIR = "replayed"
    private const val FILTER_FILENAME = "application_filter.json"
    private const val SESSION_KEY_FILENAME = "key.json"

    private const val MAX_RETAINED_BYTES = 200L * 1024 * 1024
    private const val MAX_POOL_BYTES = 256L * 1024 * 1024
    private const val REPLAY_WALL_CLOCK_MS = 10 * 60 * 1000L
    private const val REPLAY_STALL_SECONDS = 30
    private const val CANCEL_POLL_MS = 250L
    private const val OUTPUT_TAIL_LINES = 20

    private val FILTERED_APPLICATIONS = listOf("gamescope", "Xwayland")
    private val FILTERED_ENGINES = listOf("mesa zink")
    private val PROGRESS_LINE = Regex("Overall (\\d+) / (\\d+)")
    private val UNSAFE_FILE_CHARS = Regex("[^A-Za-z0-9._-]")

    private val poolLock = Any()
    private val replayedLock = Any()

    @Volatile
    private var activeSessionDir: File? = null

    private data class ReplayOutcome(val exitCode: Int, val timedOut: Boolean, val completed: Int, val total: Int, val tail: List<String>)

    private data class RecordedSession(val key: ShaderCacheKey, val wrapper: String, val driver: String)

    private class ReplayDatabase(val id: String, val file: File, val entries: Long)

    @JvmStatic
    fun isEnabled(container: Container?): Boolean =
        container != null &&
            container.containerVariant.equals(Container.BIONIC, ignoreCase = true) &&
            PrefManager.sharedShaderCache

    private fun cacheDir(container: Container) = File(container.rootDir, CACHE_RELATIVE_DIR)
    private fun recordDir(container: Container) = File(cacheDir(container), RECORD_DIR)
    private fun poolDir(container: Container) = File(cacheDir(container), POOL_DIR)
    private fun replayedDir(container: Container) = File(cacheDir(container), REPLAYED_DIR)

    /** The pool of [key]'s layer versions: pipelines recorded with other DXVK or VKD3D versions are not asked for. */
    private fun poolFile(container: Container, key: ShaderCacheKey): File {
        val layers = listOfNotNull(key.dxvk, key.vkd3d).joinToString("_").ifEmpty { "none" }
        return File(poolDir(container), "local-${layers.replace(UNSAFE_FILE_CHARS, "_")}.foz")
    }

    @JvmStatic
    fun ensureRuntimeInstalled(context: Context, container: Container): Boolean {
        val source = File(context.applicationInfo.nativeLibraryDir, BUNDLED_LAYER_LIB)
        if (!source.isFile) {
            Timber.tag(TAG).i("%s not bundled; shader cache recording is off", BUNDLED_LAYER_LIB)
            return false
        }
        val libFile = File(File(container.rootDir, LIB_RELATIVE_DIR), LAYER_LIB)
        val layerDir = File(container.rootDir, LAYER_RELATIVE_DIR)
        val manifestFile = File(layerDir, MANIFEST_FILENAME)
        val versionFile = File(layerDir, VERSION_FILENAME)
        val runtimeVersion = "${source.length()}-${source.lastModified()}"
        val installed = versionFile.takeIf { it.isFile }?.let { runCatching { it.readText().trim() }.getOrNull() }
        if (installed == runtimeVersion && libFile.isFile && manifestFile.isFile) return true
        return try {
            libFile.parentFile?.mkdirs()
            layerDir.mkdirs()
            source.inputStream().use { input -> libFile.outputStream().use { input.copyTo(it) } }
            FileUtils.chmod(libFile, 0b111101101)
            FileUtils.writeString(manifestFile, manifestJson())
            FileUtils.writeString(versionFile, runtimeVersion)
            Timber.tag(TAG).i("Installed Fossilize layer %s into %s", runtimeVersion, container.rootDir)
            true
        } catch (t: Throwable) {
            Timber.tag(TAG).e(t, "Failed to install Fossilize layer")
            false
        }
    }

    private fun manifestJson(): String = JSONObject()
        .put("file_format_version", "1.0.0")
        .put(
            "layer",
            JSONObject()
                .put("name", "VK_LAYER_fossilize")
                .put("type", "GLOBAL")
                .put("library_path", MANIFEST_LIBRARY_PATH)
                .put("api_version", "1.4.303")
                .put("implementation_version", "1")
                .put("description", "Fossilize capture layer")
                .put(
                    "functions",
                    JSONObject()
                        .put("vkGetInstanceProcAddr", "VK_LAYER_fossilize_GetInstanceProcAddr")
                        .put("vkGetDeviceProcAddr", "VK_LAYER_fossilize_GetDeviceProcAddr"),
                )
                .put("enable_environment", JSONObject().put("FOSSILIZE", "1"))
                .put("disable_environment", JSONObject().put("DISABLE_FOSSILIZE", "1")),
        )
        .toString(2)

    @JvmStatic
    fun disableLayer(container: Container) {
        val manifest = File(File(container.rootDir, LAYER_RELATIVE_DIR), MANIFEST_FILENAME)
        if (manifest.exists()) manifest.delete()
    }

    @JvmStatic
    fun applyLaunchEnv(context: Context, container: Container?, envVars: EnvVars): Boolean {
        envVars.remove("FOSSILIZE")
        if (container == null) return false
        if (!isEnabled(container) || !ensureRuntimeInstalled(context, container)) {
            disableLayer(container)
            envVars.put("DISABLE_FOSSILIZE", "1")
            return false
        }
        return try {
            val sessionDir = File(recordDir(container), "session-${System.currentTimeMillis()}")
            sessionDir.mkdirs()
            activeSessionDir = sessionDir
            val key = ShaderCacheKey.of(container)
            if (key != null) FileUtils.writeString(File(sessionDir, SESSION_KEY_FILENAME), sessionJson(key, container).toString())
            envVars.remove("DISABLE_FOSSILIZE")
            envVars.put("FOSSILIZE", "1")
            envVars.put("FOSSILIZE_DUMP_PATH", File(sessionDir, "fossilize").absolutePath)
            // The layer records nothing that is already in the pool.
            val readOnly = listOfNotNull(key?.let { poolFile(container, it) }?.takeIf { it.isFile })
            if (readOnly.isNotEmpty()) envVars.put("FOSSILIZE_DUMP_PATH_READ_ONLY", readOnly.joinToString(":") { it.absolutePath })
            envVars.put("FOSSILIZE_APPLICATION_INFO_FILTER_PATH", writeApplicationFilter(container).absolutePath)
            val layerDir = File(container.rootDir, LAYER_RELATIVE_DIR).absolutePath
            val layerPath = envVars.get("VK_LAYER_PATH")
            if (layerPath.split(':').none { it == layerDir }) {
                envVars.put("VK_LAYER_PATH", if (layerPath.isEmpty()) layerDir else "$layerPath:$layerDir")
            }
            Timber.tag(TAG).i("Recording into %s", sessionDir)
            true
        } catch (t: Throwable) {
            Timber.tag(TAG).e(t, "Failed to arm Fossilize recording")
            disableLayer(container)
            envVars.remove("FOSSILIZE")
            envVars.put("DISABLE_FOSSILIZE", "1")
            false
        }
    }

    private fun writeApplicationFilter(container: Container): File {
        val file = File(cacheDir(container), FILTER_FILENAME)
        val json = JSONObject()
            .put("asset", "FossilizeApplicationInfoFilter")
            .put("version", 1)
            .put("blacklistedApplicationNames", JSONArray(FILTERED_APPLICATIONS))
            .put("blacklistedEngineNames", JSONArray(FILTERED_ENGINES))
            .toString(2)
        if (!file.isFile || file.readText() != json) {
            file.parentFile?.mkdirs()
            FileUtils.writeString(file, json)
        }
        return file
    }

    /**
     * Brings this container's pools up to date and replays the pipelines in them that are new to it. Blocking; never
     * throws. Stops early once [isCancelled] or once the player presses Skip; what was replayed until then stays done.
     */
    @JvmStatic
    fun prepareBeforeLaunch(context: Context, container: Container, launcher: BionicProgramLauncherComponent, isCancelled: () -> Boolean) {
        val skipped = AtomicBoolean(false)
        val shouldStop = { isCancelled() || skipped.get() }
        try {
            if (!isEnabled(container)) return
            val replayBin = File(context.applicationInfo.nativeLibraryDir, REPLAY_BIN)
            if (!replayBin.isFile) {
                Timber.tag(TAG).i("%s not bundled; skipping shader replay", REPLAY_BIN)
                return
            }
            val key = ShaderCacheKey.of(container) ?: run {
                Timber.tag(TAG).i("No shader cache key for %s", container.id)
                return
            }
            dropStalePoolFiles(container, key)
            val pool = synchronized(poolLock) { poolFile(container, key).takeIf { it.isFile } } ?: return
            val databases = listOf(ReplayDatabase("local|${pool.length()}-${pool.lastModified()}", pool, 0L))
            val driver = driverIdentity(container)
            val pipelines = databases.flatMapTo(HashSet()) { ReplayedPipelines.pipelineNames(it.file) }
            val new = synchronized(replayedLock) {
                ReplayedPipelines.fold(replayedDir(container), driver)
                pipelines - ReplayedPipelines.known(replayedDir(container), driver)
            }
            if (new.isEmpty()) {
                Timber.tag(TAG).d("Nothing new to replay for %s in %s, skipping", key, databases.joinToString { it.id })
                return
            }
            if (shouldStop()) return
            replay(context, container, launcher, key, databases, pipelines, new.size, replayBin, shouldStop, skipped)
        } catch (t: Throwable) {
            Timber.tag(TAG).e(t, "Shader cache preparation failed")
        } finally {
            LaunchSkip.withdraw(skipped)
        }
    }

    /** Removes the pools of other layer versions: a DXVK or VKD3D update makes the game ask for other pipelines. */
    private fun dropStalePoolFiles(container: Container, key: ShaderCacheKey) {
        val keep = poolFile(container, key).name
        synchronized(poolLock) {
            poolDir(container).listFiles()?.forEach { if (it.isFile && it.name != keep) it.delete() }
        }
    }

    private fun driverIdentity(container: Container): String =
        "${container.graphicsDriver}:${KeyValueSet(container.graphicsDriverConfig).get("version")}"

    private fun replay(
        context: Context,
        container: Container,
        launcher: BionicProgramLauncherComponent,
        key: ShaderCacheKey,
        databases: List<ReplayDatabase>,
        pipelines: Set<String>,
        newPipelines: Int,
        replayBin: File,
        isCancelled: () -> Boolean,
        skipped: AtomicBoolean,
    ) {
        val env = launcher.buildShellEnvVars(null, arrayOf("FOSSILIZE", "FOSSILIZE_DUMP_PATH", "FOSSILIZE_DUMP_PATH_READ_ONLY"))
            ?: return
        env.put("DISABLE_FOSSILIZE", "1")
        val icd = env.get("VK_ICD_FILENAMES")
        if (icd.isEmpty() || icd.contains("gamescope")) {
            env.put("VK_ICD_FILENAMES", File(ImageFs.find(context).shareDir, "vulkan/icd.d/wrapper_icd.aarch64.json").absolutePath)
        }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        val driver = driverIdentity(container)
        val replayedDir = replayedDir(container).apply { mkdirs() }
        // fossilize-replay reads every database given to it as one, and skips the pipelines in its replayer cache.
        val args = databases.map { it.file.absolutePath } + listOf(
            "--num-threads", threads.toString(),
            "--timeout-seconds", REPLAY_STALL_SECONDS.toString(),
            "--disable-rate-limiter",
            "--replayer-cache", ReplayedPipelines.cachePath(replayedDir, driver).absolutePath,
        )
        val workDir = poolDir(container)
        val started = System.currentTimeMillis()
        PluviaApp.events.emit(AndroidEvent.SetBootingSplashText(context.getString(R.string.shader_cache_preparing)))
        LaunchSkip.offer(skipped) { skipped.set(true) }

        var command = listOf(replayBin.absolutePath)
        var outcome = runReplay(command + args + "--progress", env, workDir, started, context, isCancelled)
        if (outcome == null) {
            command = listOf("/system/bin/linker64", replayBin.absolutePath)
            outcome = runReplay(command + args + "--progress", env, workDir, started, context, isCancelled)
        }
        if (outcome == null) {
            Timber.tag(TAG).w("Could not start %s", REPLAY_BIN)
            return
        }
        if (outcome.exitCode != 0 && !outcome.timedOut && !isCancelled()) {
            Timber.tag(TAG).i("Multi-process replay failed (exit=%d); retrying in a single process", outcome.exitCode)
            outcome = runReplay(command + args, env, workDir, started, context, isCancelled) ?: outcome
        }
        if (isCancelled()) {
            synchronized(replayedLock) { ReplayedPipelines.fold(replayedDir, driver) }
            Timber.tag(TAG).i("Replay of %s cancelled at %d/%d", key, outcome.completed, outcome.total)
            return
        }
        val seconds = (System.currentTimeMillis() - started) / 1000.0
        val succeeded = outcome.exitCode == 0
        Timber.tag(TAG).i(
            "Replay of %s finished: exit=%d timedOut=%s progress=%d/%d in %.1fs",
            key, outcome.exitCode, outcome.timedOut, outcome.completed, outcome.total, seconds,
        )
        if (!succeeded) Timber.tag(TAG).w("Replay of %s failed:\n%s", key, outcome.tail.joinToString("\n"))
        // A pipeline that failed or timed out is not tried again either.
        synchronized(replayedLock) {
            ReplayedPipelines.fold(replayedDir, driver)
            ReplayedPipelines.mark(replayedDir, driver, pipelines)
        }
    }

    private fun runReplay(
        command: List<String>,
        env: EnvVars,
        workDir: File,
        started: Long,
        context: Context,
        isCancelled: () -> Boolean,
    ): ReplayOutcome? {
        val builder = ProcessBuilder(command).directory(workDir).redirectErrorStream(true)
        builder.environment().apply {
            clear()
            for (entry in env.toStringArray()) {
                val split = entry.indexOf('=')
                if (split > 0) put(entry.substring(0, split), entry.substring(split + 1))
            }
        }
        val process = try {
            builder.start()
        } catch (e: IOException) {
            Timber.tag(TAG).w(e, "Spawn failed: %s", command.first())
            return null
        }
        var completed = 0
        var total = 0
        val tail = ArrayDeque<String>()
        val reader = Thread({
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    val match = PROGRESS_LINE.find(line)
                    if (match != null) {
                        val current = match.groupValues[1].toInt()
                        val all = match.groupValues[2].toInt()
                        if (current != completed || all != total) {
                            completed = current
                            total = all
                            if (all > 0) {
                                val percent = (current * 100 / all).coerceIn(0, 100)
                                PluviaApp.events.emit(
                                    AndroidEvent.SetBootingSplashText(
                                        context.getString(R.string.shader_cache_preparing_progress, percent),
                                    ),
                                )
                            }
                        }
                    } else if (!line.startsWith("Fossilize INFO")) {
                        Timber.tag(TAG).d("replay: %s", line)
                        synchronized(tail) {
                            if (tail.size == OUTPUT_TAIL_LINES) tail.removeFirst()
                            tail.addLast(line)
                        }
                    }
                }
            }
        }, "fossilize-replay-output")
        reader.isDaemon = true
        reader.start()
        val deadline = started + REPLAY_WALL_CLOCK_MS
        var finished = false
        while (!finished && !isCancelled()) {
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            finished = process.waitFor(minOf(remaining, CANCEL_POLL_MS), TimeUnit.MILLISECONDS)
        }
        if (!finished) {
            process.destroy()
            if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
        }
        reader.join(2_000)
        return ReplayOutcome(
            exitCode = if (finished) process.exitValue() else -1,
            timedOut = !finished,
            completed = completed,
            total = total,
            tail = synchronized(tail) { tail.toList() },
        )
    }

    /**
     * Adds the sessions recorded for [container] to its pool in the background (see [ShaderCacheSaveWorker]); an
     * uninstall waiting on [closeSyncKey] waits for it. Never throws.
     */
    @JvmStatic
    fun savePendingAsync(context: Context, container: Container, closeSyncKey: String?) {
        activeSessionDir = null
        if (!isEnabled(container)) return
        runCatching { ShaderCacheSaveWorker.enqueue(context.applicationContext, container.id, closeSyncKey) }
            .onFailure { Timber.tag(TAG).w(it, "Could not schedule saving the shader cache") }
    }

    /** Adds the recorded sessions of [container] to its pool and deletes them. */
    internal fun savePending(container: Container) {
        val root = recordDir(container)
        val active = activeSessionDir
        val sessions = root.listFiles()?.filter { it.isDirectory && it != active }?.sortedBy { it.name }.orEmpty()
        for (session in sessions) {
            val files = session.walkTopDown().filter { it.isFile && it.name.endsWith(".foz") }.sortedBy { it.lastModified() }.toList()
            val recorded = readSession(session)
            if (files.isEmpty() || recorded == null) {
                if (recorded == null && files.isNotEmpty()) Timber.tag(TAG).i("Dropping %s: no shader cache key was recorded with it", session.name)
                session.deleteRecursively()
                continue
            }
            if (recorded.driver.isNotEmpty()) {
                // The game compiled these itself, on the driver the session ran with.
                runCatching {
                    val names = files.flatMapTo(HashSet()) { ReplayedPipelines.pipelineNames(it) }
                    synchronized(replayedLock) { ReplayedPipelines.mark(replayedDir(container), recorded.driver, names) }
                }.onFailure { Timber.tag(TAG).w(it, "Could not note the pipelines of %s", session.name) }
            }
            runCatching {
                val (dxvk, vkd3d) = RecordedLayers.read(files)
                ShaderCacheKey.recordObserved(container, recorded.wrapper, dxvk, vkd3d)
            }.onFailure { Timber.tag(TAG).w(it, "Could not read the layer versions of %s", session.name) }
            // Filed under the layer versions the game will next ask for.
            val key = ShaderCacheKey.of(container) ?: recorded.key
            val result = runCatching {
                synchronized(poolLock) { LocalPool.append(poolFile(container, key), files, MAX_POOL_BYTES) }
            }.onFailure { Timber.tag(TAG).w(it, "Could not add %s to the shader pool", session.name) }.getOrNull()
            if (result != null) {
                Timber.tag(TAG).i("Saved %d new shader entries from %s for %s", result.added, session.name, key)
                if (result.leftOut > 0) Timber.tag(TAG).i("Pool for %s is full; left out %d entries", key, result.leftOut)
                session.deleteRecursively()
            }
        }
        pruneEmptyDirs(root)
        enforceRetentionCap(root)
    }

    private fun sessionJson(key: ShaderCacheKey, container: Container): JSONObject = JSONObject()
        .put("game", key.game)
        .put("dxvk", key.dxvk)
        .put("vkd3d", key.vkd3d)
        .put("wrapper", ShaderCacheKey.wrapperSignature(container))
        .put("driver", driverIdentity(container))

    private fun readSession(session: File): RecordedSession? = runCatching {
        val json = JSONObject(File(session, SESSION_KEY_FILENAME).readText())
        RecordedSession(
            key = ShaderCacheKey(
                game = json.getString("game"),
                dxvk = json.optString("dxvk").ifEmpty { null },
                vkd3d = json.optString("vkd3d").ifEmpty { null },
            ),
            wrapper = json.optString("wrapper"),
            driver = json.optString("driver"),
        )
    }.getOrNull()

    private fun pruneEmptyDirs(root: File) {
        val active = activeSessionDir
        root.listFiles()
            ?.filter { it.isDirectory && it != active && it.walkTopDown().none { f -> f.isFile && f.name.endsWith(".foz") } }
            ?.forEach { it.deleteRecursively() }
    }

    private fun enforceRetentionCap(root: File) {
        val active = activeSessionDir?.let { it.path + File.separator }
        val files = root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".foz") && (active == null || !it.path.startsWith(active)) }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var total = files.sumOf { it.length() }
        while (total > MAX_RETAINED_BYTES && files.isNotEmpty()) {
            val oldest = files.removeAt(0)
            total -= oldest.length()
            oldest.delete()
        }
        pruneEmptyDirs(root)
    }
}
