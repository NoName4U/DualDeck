package app.gamenative.dualscreen

import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DualKeyboardControllerTest {
    private lateinit var connection: BaseInputConnection

    @Before
    fun setUp() {
        connection = BaseInputConnection(View(ApplicationProvider.getApplicationContext()), true)
        DualKeyboard.controllerTyping.value = true
        DualKeyboard.hidden.value = false
        DualKeyboard.page.value = DualKeyboardPage.LETTERS
        DualKeyboard.shift.value = DualShift.OFF
        DualKeyboard.focus.value = DualKeyboardLayout.home(DualKeyboardPage.LETTERS)
        DualKeyboard.session.value = DualKeyboard.Session(connection, EditorInfo())
    }

    @After
    fun tearDown() {
        DualKeyboard.session.value = null
    }

    private fun press(code: Int, source: Int = InputDevice.SOURCE_GAMEPAD): Boolean {
        val down = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, 0, 0, 0, 0, source)
        val up = KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, 0, 0, 0, 0, source)
        return DualKeyboard.onKey(down) and DualKeyboard.onKey(up)
    }

    private fun text() = connection.editable.toString()

    @Test
    fun dpadMovesAndATypes() {
        assertTrue(press(KeyEvent.KEYCODE_DPAD_RIGHT, InputDevice.SOURCE_DPAD))
        assertTrue(press(KeyEvent.KEYCODE_BUTTON_A))
        assertEquals("h", text())
    }

    @Test
    fun faceButtonsFollowConsoleKeyboards() {
        press(KeyEvent.KEYCODE_BUTTON_A)
        press(KeyEvent.KEYCODE_BUTTON_Y)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("g g", text())
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertEquals("g ", text())
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertEquals("g", text())
    }

    @Test
    fun bOnAnEmptyFieldPutsTheKeyboardAway() {
        assertTrue(press(KeyEvent.KEYCODE_BUTTON_B))
        assertTrue(DualKeyboard.hidden.value)
        // Once it's away, the controller goes back to the top screen.
        assertFalse(press(KeyEvent.KEYCODE_BUTTON_A))
    }

    @Test
    fun shiftAndPagesFromTheShoulderAndSelect() {
        press(KeyEvent.KEYCODE_BUTTON_L2)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("G", text())
        press(KeyEvent.KEYCODE_BUTTON_SELECT)
        assertEquals(DualKeyboardPage.SYMBOLS, DualKeyboard.page.value)
    }

    @Test
    fun otherButtonsAreKeptFromTheTopScreen() {
        assertTrue(press(KeyEvent.KEYCODE_BUTTON_MODE))
        assertTrue(press(KeyEvent.KEYCODE_BUTTON_R1))
    }

    @Test
    fun aDeskKeyboardStillTypesIntoTheField() {
        assertFalse(press(KeyEvent.KEYCODE_DPAD_LEFT, InputDevice.SOURCE_KEYBOARD))
    }

    @Test
    fun theSettingTurnsControllerTypingOff() {
        DualKeyboard.controllerTyping.value = false
        assertFalse(press(KeyEvent.KEYCODE_BUTTON_A))
    }
}
