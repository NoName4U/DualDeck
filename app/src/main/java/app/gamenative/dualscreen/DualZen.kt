package app.gamenative.dualscreen

import android.view.KeyEvent
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Zen Mode: both screens go black at the lowest brightness while the menu music keeps playing. The app stays in the
 * foreground (a real screen-off would stop the music), so a touch on either screen or any button wakes it.
 */
object DualZen {
    private const val HINT_MS = 2_500L

    /** True while Zen Mode is on. */
    val active = MutableStateFlow(false)

    fun start() {
        active.value = true
    }

    fun wake() {
        active.value = false
    }

    /**
     * Key handling while Zen Mode is on: volume keys still change the volume, and any other button wakes the screens on
     * release. Returns true when the event was taken, so the button does nothing else.
     */
    fun onKey(event: KeyEvent): Boolean {
        if (!active.value) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> return false
        }
        if (event.action == KeyEvent.ACTION_UP) wake()
        return true
    }

    /**
     * Dims [window] all the way while Zen Mode is on, and puts its brightness back afterwards. Keeps it awake too: if
     * the device slept, the app would leave the foreground and the music would stop.
     */
    @Composable
    internal fun WindowEffect(window: Window?) {
        val on by active.collectAsState()
        if (window == null || !on) return
        DisposableEffect(window) {
            val previousBrightness = window.attributes.screenBrightness
            val hadKeepOn = window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
            }
            if (!hadKeepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose {
                window.attributes = window.attributes.apply { screenBrightness = previousBrightness }
                if (!hadKeepOn) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    /**
     * Black over everything while Zen Mode is on. A tap wakes it on release, and the tap goes no further.
     * [showHint] fades in a short line on how to wake it, then leaves the screen black.
     */
    @Composable
    fun Overlay(showHint: Boolean) {
        val on by active.collectAsState()
        if (!on) return
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        wake()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (showHint) {
                val alpha = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    alpha.animateTo(1f, tween(400))
                    delay(HINT_MS)
                    alpha.animateTo(0f, tween(800))
                }
                Text(
                    stringResource(R.string.dualdeck_zen_hint),
                    color = Color(0xFF8A8A8A),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(alpha.value).padding(24.dp),
                )
            }
        }
    }
}
