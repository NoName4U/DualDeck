package app.gamenative.dualscreen

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import app.gamenative.R
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber

/**
 * DualDeck's own UI sound: a short tick when the highlight moves to the next game or setting.
 * On by default; the sun popup on the bottom screen turns it off. A sound pack's own sounds,
 * when turned on, play instead.
 */
object DualSounds {
    private const val VOLUME = 1f
    private const val MIN_GAP_MS = 45L
    private const val PREF_SOUNDS = "nav_sounds"

    /** True while the navigation sound is on. Saved between launches. */
    val enabled = MutableStateFlow(true)

    @Volatile private var pool: SoundPool? = null
    @Volatile private var navId = 0
    @Volatile private var loaded = false
    @Volatile private var lastPlay = 0L
    @Volatile private var initialized = false
    @Volatile private var plinkId = 0
    @Volatile private var plinkLoaded = false
    @Volatile private var lastPlink = 0L

    /** Pentatonic steps for the gems' plinks, so any run of them sounds like a tune. */
    private val notes = floatArrayOf(1f, 1.122f, 1.26f, 1.498f, 1.682f, 2f)

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        enabled.value = prefs(context).getBoolean(PREF_SOUNDS, true)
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
                if (id == plinkId) plinkLoaded = true
            }
            navId = p.load(context.applicationContext, R.raw.dualdeck_nav, 1)
            plinkId = p.load(DualPlink.file(context).path, 1)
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

    /** A gem landed in a downloading tile: a soft plink, its pitch one of [notes]. */
    fun plink(note: Int) {
        if (!enabled.value || !plinkLoaded) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlink < MIN_GAP_MS) return
        lastPlink = now
        runCatching { pool?.play(plinkId, PLINK_VOLUME, PLINK_VOLUME, 0, 0, notes[Math.floorMod(note, notes.size)]) }
    }

    /** A download or update finished: three rising plinks. */
    fun done() {
        if (!enabled.value || !plinkLoaded) return
        val p = pool ?: return
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        listOf(0, 2, 5).forEachIndexed { i, note ->
            handler.postDelayed({ runCatching { p.play(plinkId, PLINK_VOLUME, PLINK_VOLUME, 0, 0, notes[note]) } }, i * 110L)
        }
    }

    private const val PLINK_VOLUME = 0.45f

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)
}
