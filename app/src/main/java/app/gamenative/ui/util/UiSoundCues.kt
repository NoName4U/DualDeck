package app.gamenative.ui.util

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.gamenative.PluviaApp
import app.gamenative.events.AndroidEvent

/**
 * DualDeck's focus tick ([app.gamenative.dualscreen.DualSounds]). Focus moves sound only once the controller or
 * keyboard was used since the app started, and stay quiet for a moment after the app comes back to the foreground or a
 * game ends, which keeps the initial focus of a screen silent. Nothing plays while a game owns the screen.
 */
object UiSoundCues {
    private const val NAVIGATE_QUIET_MS = 400L

    @Volatile var gameRunning = false

    @Volatile private var lastCueAt = 0L

    @Volatile private var lastInputAt = 0L

    @Volatile private var foregroundAt = 0L

    /** Non-reactive check for the composable hooks: with sounds off they compose nothing at all. */
    internal val hooksEnabled: Boolean
        get() = app.gamenative.dualscreen.DualSounds.enabled.value

    private fun now() = SystemClock.uptimeMillis()

    fun navigate() {
        if (gameRunning || !hooksEnabled) return
        val now = now()
        if (lastInputAt < foregroundAt) return
        if (now - lastCueAt < NAVIGATE_QUIET_MS) return
        app.gamenative.dualscreen.DualSounds.nav()
    }

    fun quiet() {
        lastCueAt = now()
    }

    internal fun foreground() {
        val now = now()
        if (foregroundAt == 0L) foregroundAt = now
        lastCueAt = now
    }

    internal fun input() {
        lastInputAt = now()
    }
}

private class LastValue<T>(var value: T)

/** Ticks when [focused] turns true under controller or keyboard input. */
@Composable
fun NavigateSoundOnFocusGain(focused: Boolean) {
    if (UiSoundCues.hooksEnabled) {
        val inputModeManager = LocalInputModeManager.current
        val last = remember { LastValue(focused) }
        SideEffect {
            if (last.value != focused) {
                last.value = focused
                if (focused && inputModeManager.inputMode == InputMode.Keyboard) UiSoundCues.navigate()
            }
        }
    }
}

/** Root hook: tells the cues and the menu music whether the app is in the foreground and whether a game owns the screen. */
@Composable
fun UiSoundLifecycle(gameRunning: Boolean) {
    SideEffect {
        if (UiSoundCues.gameRunning != gameRunning) {
            UiSoundCues.gameRunning = gameRunning
            if (!gameRunning) UiSoundCues.quiet()
            app.gamenative.dualscreen.DualMenuMusic.setGameRunning(gameRunning)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    UiSoundCues.foreground()
                    app.gamenative.dualscreen.DualMenuMusic.setForeground(true)
                }
                Lifecycle.Event.ON_STOP -> app.gamenative.dualscreen.DualMenuMusic.setForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            app.gamenative.dualscreen.DualMenuMusic.setForeground(false)
        }
    }

    // The input listeners exist only while sounds are on, so with sounds off no key or motion event reaches this code.
    val soundsOn = app.gamenative.dualscreen.DualSounds.enabled.collectAsState().value
    if (soundsOn) {
        DisposableEffect(Unit) {
            val onKey: (AndroidEvent.KeyEvent) -> Boolean = { androidEvent ->
                if (androidEvent.event.action == KeyEvent.ACTION_DOWN) UiSoundCues.input()
                false
            }
            val onMotion: (AndroidEvent.MotionEvent) -> Boolean = { androidEvent ->
                val event = androidEvent.event
                if (event != null && event.isFromSource(InputDevice.SOURCE_JOYSTICK)) UiSoundCues.input()
                false
            }
            PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(onKey)
            PluviaApp.events.on<AndroidEvent.MotionEvent, Boolean>(onMotion)
            onDispose {
                PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(onKey)
                PluviaApp.events.off<AndroidEvent.MotionEvent, Boolean>(onMotion)
            }
        }
    }
}
