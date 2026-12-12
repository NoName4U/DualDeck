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
    private const val VOLUME = 0.7f
    private const val MIN_GAP_MS = 45L
    private const val PREF_SOUNDS = "nav_sounds"

    /** True while the navigation sound is on. Saved between launches. */
    val enabled = MutableStateFlow(true)

    @Volatile private var pool: SoundPool? = null
    @Volatile private var navId = 0
    @Volatile private var loaded = false
    @Volatile private var lastPlay = 0L
    @Volatile private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        enabled.value = prefs(context).getBoolean(PREF_SOUNDS, true)
        runCatching {
            val p = SoundPool.Builder()
                .setMaxStreams(3)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            p.setOnLoadCompleteListener { _, id, status -> if (id == navId && status == 0) loaded = true }
            navId = p.load(context.applicationContext, R.raw.dualdeck_nav, 1)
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

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)
}
