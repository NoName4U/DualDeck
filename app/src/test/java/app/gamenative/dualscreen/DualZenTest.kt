package app.gamenative.dualscreen

import android.view.KeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DualZenTest {
    @get:Rule
    val compose = createComposeRule()

    @After
    fun tearDown() = DualZen.wake()

    @Test
    fun keysPassThroughWhileOff() {
        assertFalse(DualZen.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)))
    }

    @Test
    fun aButtonIsTakenAndWakesOnRelease() {
        DualZen.start()
        assertTrue(DualZen.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)))
        assertTrue(DualZen.active.value)
        assertTrue(DualZen.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A)))
        assertFalse(DualZen.active.value)
    }

    @Test
    fun volumeKeysStillChangeTheVolume() {
        DualZen.start()
        assertFalse(DualZen.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        assertFalse(DualZen.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN)))
        assertTrue(DualZen.active.value)
    }

    @Test
    fun aTapWakesWithoutReachingWhatIsUnderneath() {
        var clicks = 0
        compose.setContent {
            Box(Modifier.fillMaxSize().testTag("screen").clickable { clicks++ }) {
                DualZen.Overlay(showHint = false)
            }
        }
        DualZen.start()
        compose.waitForIdle()
        compose.onNodeWithTag("screen").performTouchInput {
            down(center)
            up()
        }
        compose.waitForIdle()
        assertFalse(DualZen.active.value)
        assertEquals(0, clicks)
    }
}
