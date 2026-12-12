package app.gamenative.dualscreen

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import app.gamenative.R
import kotlinx.coroutines.flow.MutableStateFlow
import timber.log.Timber

/**
 * DualDeck's own menu music: one track, looped, while the app's menus are on screen. Quiet during
 * the launch intro, in games, with the app in the background, and while a music pack plays
 * instead. On by default; the sun popup on the bottom screen turns it off.
 */
object DualMenuMusic {
    private const val VOLUME = 0.5f
    private const val PREF_MUSIC = "menu_music"

    /** True while the menu music is turned on. Saved between launches. */
    val enabled = MutableStateFlow(true)

    private val main = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false

    private var foreground = false
    private var gameRunning = false
    private var introPlaying = false
    private var packMusic = false

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    fun init(context: Context) {
        if (this.context != null) return
        this.context = context.applicationContext
        enabled.value = prefs(context).getBoolean(PREF_MUSIC, true)
        update()
    }

    fun setEnabled(context: Context, on: Boolean) {
        enabled.value = on
        prefs(context).edit().putBoolean(PREF_MUSIC, on).apply()
        update()
    }

    fun setForeground(value: Boolean) = main.post { foreground = value; reconcile() }
    fun setGameRunning(value: Boolean) = main.post { gameRunning = value; reconcile() }
    fun setIntroPlaying(value: Boolean) = main.post { introPlaying = value; reconcile() }

    /** True while a music pack's own menu music is on: that plays instead. */
    fun setPackMusic(value: Boolean) = main.post { packMusic = value; reconcile() }

    private fun update() = main.post { reconcile() }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)

    private fun shouldPlay() = enabled.value && foreground && !gameRunning && !introPlaying && !packMusic

    private fun reconcile() {
        val ctx = context ?: return
        if (shouldPlay()) {
            val p = player ?: create(ctx)?.also { player = it } ?: return
            if (!requestFocus(ctx)) return
            runCatching { if (!p.isPlaying) p.start() }.onFailure { Timber.w(it, "DualMenuMusic: start failed") }
        } else {
            player?.let { p -> runCatching { if (p.isPlaying) p.pause() } }
            abandonFocus(ctx)
            // Free the player in games and when turned off; keep it (and its place) otherwise.
            if (!enabled.value || gameRunning || packMusic) release()
        }
    }

    private fun create(ctx: Context): MediaPlayer? = runCatching {
        val audio = ctx.getSystemService(AudioManager::class.java)
        MediaPlayer.create(ctx, R.raw.dualdeck_menu_theme, attributes, audio.generateAudioSessionId())?.apply {
            isLooping = true
            setVolume(VOLUME, VOLUME)
        }
    }.onFailure { Timber.w(it, "DualMenuMusic: cannot open the track") }.getOrNull()

    private fun release() {
        player?.let { runCatching { it.release() } }
        player = null
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        main.post {
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    player?.setVolume(VOLUME, VOLUME)
                    reconcile()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.setVolume(VOLUME * 0.3f, VOLUME * 0.3f)
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> player?.let { p -> runCatching { if (p.isPlaying) p.pause() } }
                AudioManager.AUDIOFOCUS_LOSS -> {
                    player?.let { p -> runCatching { if (p.isPlaying) p.pause() } }
                    context?.let { abandonFocus(it) }
                }
            }
        }
    }

    private fun requestFocus(ctx: Context): Boolean {
        if (hasFocus) return true
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(focusListener, main)
            .setWillPauseWhenDucked(false)
            .build()
        hasFocus = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasFocus) focusRequest = request
        return hasFocus
    }

    private fun abandonFocus(ctx: Context) {
        val request = focusRequest ?: return
        ctx.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(request)
        focusRequest = null
        hasFocus = false
    }
}
