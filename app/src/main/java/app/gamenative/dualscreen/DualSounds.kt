package app.gamenative.dualscreen

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import app.gamenative.R
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber

/**
 * DualDeck's own UI sounds: a short tick when the highlight moves to the next game or setting,
 * and a soft bloop as each gem lands on the download screen. On by default; the sun popup on the
 * bottom screen turns them all off, and the download screen's speaker button just the bloops.
 * A sound pack's own sounds, when turned on, play instead of the tick.
 */
object DualSounds {
    private const val VOLUME = 1f
    private const val MIN_GAP_MS = 45L
    private const val PREF_SOUNDS = "nav_sounds"
    private const val PREF_DROPS = "download_drop_sounds"

    /** True while the navigation sound is on. Saved between launches. */
    val enabled = MutableStateFlow(true)

    /** True while the download screen's gem bloops are on. Saved between launches. */
    val dropsEnabled = MutableStateFlow(true)

    @Volatile private var pool: SoundPool? = null
    @Volatile private var navId = 0
    @Volatile private var loaded = false
    @Volatile private var lastPlay = 0L
    @Volatile private var initialized = false
    @Volatile private var bloopId = 0
    @Volatile private var bloopLoaded = false
    @Volatile private var lastBloop = 0L

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        enabled.value = prefs(context).getBoolean(PREF_SOUNDS, true)
        dropsEnabled.value = prefs(context).getBoolean(PREF_DROPS, true)
        runCatching {
            val p = SoundPool.Builder()
                .setMaxStreams(5)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            p.setOnLoadCompleteListener { _, id, status ->
                if (status != 0) return@setOnLoadCompleteListener
                if (id == navId) loaded = true
                if (id == bloopId) bloopLoaded = true
            }
            navId = p.load(context.applicationContext, R.raw.dualdeck_nav, 1)
            bloopId = p.load(DualPlink.file(context).path, 1)
            pool = p
        }.onFailure { Timber.w(it, "DualSounds: cannot load") }
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled.value = on
        prefs(context).edit().putBoolean(PREF_SOUNDS, on).apply()
        if (on) nav()
    }

    /** The highlight moved. */
    fun nav() {
        if (!enabled.value || !loaded) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlay < MIN_GAP_MS) return
        lastPlay = now
        runCatching { pool?.play(navId, VOLUME, VOLUME, 0, 0, 1f) }
    }

    fun setDropsEnabled(context: Context, on: Boolean) {
        dropsEnabled.value = on
        prefs(context).edit().putBoolean(PREF_DROPS, on).apply()
    }

    /** A gem landed in a downloading tile: a soft bloop. */
    fun drop() {
        if (!enabled.value || !dropsEnabled.value || !bloopLoaded) return
        val now = SystemClock.uptimeMillis()
        if (now - lastBloop < MIN_GAP_MS) return
        lastBloop = now
        runCatching { pool?.play(bloopId, BLOOP_VOLUME, BLOOP_VOLUME, 0, 0, 1f) }
    }

    /** A download or update finished: three bloops, each a step higher. */
    fun done() {
        if (!enabled.value || !bloopLoaded) return
        val p = pool ?: return
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        floatArrayOf(1f, 5f / 4f, 3f / 2f).forEachIndexed { i, rate ->
            handler.postDelayed({ runCatching { p.play(bloopId, BLOOP_VOLUME, BLOOP_VOLUME, 0, 0, rate) } }, i * 140L)
        }
    }

    /** Quiet: the bloops sit under whatever else is playing. */
    private const val BLOOP_VOLUME = 0.3f

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)
}
