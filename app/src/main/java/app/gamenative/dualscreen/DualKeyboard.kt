package app.gamenative.dualscreen

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import app.gamenative.ui.component.LastInput
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import timber.log.Timber

/**
 * DualDeck's own keyboard on the bottom screen. While the bottom screen shows DualDeck, a text field
 * on the top screen that asks for a keyboard gets this one instead of Android's: [interceptor] takes
 * the field's input session, keeps the system keyboard off the top screen, and [DualKeyboardPanel]
 * types into the field through its [InputConnection]. With one screen, Android's keyboard is used.
 */
internal object DualKeyboard {
    class Session(val connection: InputConnection, val editorInfo: EditorInfo) {
        val startPage: DualKeyboardPage = DualKeyboardLayout.startPage(editorInfo.inputType)
    }

    /** The field being typed into, or null when no field wants a keyboard. */
    val session = MutableStateFlow<Session?>(null)

    /** True after the hide key, until the next field asks for a keyboard. */
    val hidden = MutableStateFlow(false)

    /** The page, shift and D-pad highlight, here so the controller and the panel share them. */
    val page = MutableStateFlow(DualKeyboardPage.LETTERS)
    val shift = MutableStateFlow(DualShift.OFF)
    val focus = MutableStateFlow(DualKeyboardLayout.home(DualKeyboardPage.LETTERS))

    /** The blinking ring shows after controller input, and goes away when the keys are touched. */
    val ringShown = MutableStateFlow(false)

    /** Bumped after every edit, so the panel's preview of the field refreshes right away. */
    val edits = MutableStateFlow(0)

    /** The "Pad typing" setting: the controller types while the keyboard is up. */
    val controllerTyping = MutableStateFlow(true)

    private const val PREF_CONTROLLER = "keyboard_controller"

    fun init(context: Context) {
        controllerTyping.value = prefs(context).getBoolean(PREF_CONTROLLER, true)
    }

    fun setControllerTyping(context: Context, on: Boolean) {
        controllerTyping.value = on
        prefs(context).edit().putBoolean(PREF_CONTROLLER, on).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("dualdeck_dual_screen", Context.MODE_PRIVATE)

    /** Put at the root of the activity's content: every text field below it reaches this. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun interceptor(window: Window): PlatformTextInputInterceptor =
        PlatformTextInputInterceptor { request, nextHandler ->
            // Follow the bottom screen: plugged in or turned on mid-typing moves the keyboard there.
            DualScreenLibrary.secondScreenShown.collectLatest { shown ->
                if (shown) {
                    typeOnBottomScreen(request, window)
                } else {
                    nextHandler.startInputMethod(request)
                }
            }
            awaitCancellation()
        }

    @OptIn(ExperimentalComposeUiApi::class)
    private suspend fun typeOnBottomScreen(request: PlatformTextInputMethodRequest, window: Window): Nothing {
        val info = EditorInfo()
        val connection = request.createInputConnection(info)
        val own = Session(connection, info)
        // The field may already have Android's keyboard: close it and keep it off this window.
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        hideSystemKeyboard(window.decorView)
        hidden.value = false
        page.value = own.startPage
        shift.value = DualShift.OFF
        focus.value = DualKeyboardLayout.home(own.startPage)
        ringShown.value = LastInput.isController
        session.value = own
        try {
            awaitCancellation()
        } finally {
            if (session.value === own) session.value = null
            if (session.value == null) window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        }
    }

    private fun hideSystemKeyboard(view: View) {
        runCatching {
            view.context.getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(view.windowToken, 0)
        }.onFailure { Timber.w(it, "DualKeyboard: could not hide the system keyboard") }
    }

    fun type(text: String) {
        session.value?.connection?.commitText(text, 1)
        edits.value++
    }

    /** Does what [key] does, from a tap or the A button. */
    fun press(key: DualKey) {
        when (key) {
            is DualKey.Text -> {
                val letters = page.value == DualKeyboardPage.LETTERS
                type(if (letters) DualKeyboardLayout.keyText(key.char, shift.value) else key.char.toString())
                if (letters) shift.value = DualKeyboardLayout.afterKey(shift.value)
            }
            DualKey.Shift -> shift.value = DualKeyboardLayout.nextShift(shift.value)
            DualKey.Space -> type(" ")
            DualKey.Delete -> backspace()
            DualKey.Enter -> enter()
            is DualKey.Page -> showPage(key.page)
        }
    }

    fun showPage(next: DualKeyboardPage) {
        if (next == page.value) return
        page.value = next
        shift.value = DualShift.OFF
        focus.value = DualKeyboardLayout.fit(next, focus.value)
    }

    /** What the field holds around the cursor, for the preview on the bottom screen. */
    fun textAroundCursor(): Pair<String, String> {
        val connection = session.value?.connection ?: return "" to ""
        val before = runCatching { connection.getTextBeforeCursor(PREVIEW_CHARS, 0)?.toString() }.getOrNull().orEmpty()
        val after = runCatching { connection.getTextAfterCursor(PREVIEW_CHARS, 0)?.toString() }.getOrNull().orEmpty()
        return before to after
    }

    private const val PREVIEW_CHARS = 80

    private val swallowUps = mutableSetOf<Int>()

    /**
     * Controller typing, from the activity before anything else sees the key: while the keyboard is
     * up, every controller button is the keyboard's, so the top screen stays put. The buttons follow
     * what consoles share: A types, B and X delete, Y is space, L and R move the cursor, the left
     * trigger or stick click is shift, Select changes page and Start is Enter. B on an empty field,
     * or Back, puts the keyboard away. A desk keyboard (as on the emulator) still types into the field.
     */
    fun onKey(event: KeyEvent): Boolean {
        val code = event.keyCode
        // A key the keyboard took on press keeps its release too, even if that press put the keyboard away.
        if (event.action == KeyEvent.ACTION_UP && swallowUps.remove(code) && !isShowing()) return true
        if (!isShowing()) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        val first = down && event.repeatCount == 0
        if (code == KeyEvent.KEYCODE_BACK) {
            if (down) swallowUps += code
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) hide()
            return true
        }
        if (!controllerTyping.value || !fromController(event)) return false
        if (down) {
            ringShown.value = true
            swallowUps += code
        } else {
            swallowUps -= code
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) step(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) step(1, 0)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) step(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) step(0, 1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER -> {
                val key = DualKeyboardLayout.keyAt(page.value, focus.value)
                // Held A repeats Delete, like holding the key on screen.
                if (key != null && (first || (down && key == DualKey.Delete))) press(key)
            }
            KeyEvent.KEYCODE_BUTTON_B -> if (down) {
                if (first && fieldIsEmpty()) hide() else backspace()
            }
            KeyEvent.KEYCODE_BUTTON_X -> if (down) backspace()
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) type(" ")
            KeyEvent.KEYCODE_BUTTON_L1 -> if (down) cursorLeft()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (down) cursorRight()
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_THUMBL -> if (first) {
                if (page.value == DualKeyboardPage.LETTERS) press(DualKey.Shift)
            }
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_THUMBR -> if (first) {
                val pages = DualKeyboardPage.entries
                showPage(pages[(page.value.ordinal + 1) % pages.size])
            }
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_R2 -> if (first) enter()
            // Every other controller button is swallowed too: nothing reaches the top screen.
        }
        return true
    }

    /**
     * Stick and hat movement while the keyboard is up. Not handled here: Android turns what nothing
     * uses into D-pad presses (with repeat), which [onKey] then gets. True means "skip everyone else".
     */
    fun skipMotion(event: MotionEvent): Boolean =
        isShowing() && controllerTyping.value && event.isFromSource(InputDevice.SOURCE_JOYSTICK)

    private fun step(dx: Int, dy: Int) {
        val next = DualKeyboardLayout.move(page.value, focus.value, dx, dy)
        if (next != focus.value) DualSounds.nav()
        focus.value = next
    }

    private fun fromController(event: KeyEvent): Boolean {
        if (KeyEvent.isGamepadButton(event.keyCode)) return true
        val pad = event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            event.isFromSource(InputDevice.SOURCE_DPAD)
        return pad && event.device?.keyboardType != InputDevice.KEYBOARD_TYPE_ALPHABETIC
    }

    private fun fieldIsEmpty(): Boolean {
        val (before, after) = textAroundCursor()
        return before.isEmpty() && after.isEmpty()
    }

    /** Deletes the selection, or the character before the cursor (a whole emoji, not half of one). */
    fun backspace() {
        val connection = session.value?.connection ?: return
        if (!connection.getSelectedText(0).isNullOrEmpty()) {
            connection.commitText("", 1)
        } else {
            connection.deleteSurroundingTextInCodePoints(1, 0)
        }
        edits.value++
    }

    fun cursorLeft() = sendKey(KeyEvent.KEYCODE_DPAD_LEFT)

    fun cursorRight() = sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)

    /** The field's action (search, go, done, next), or a new line in a multi-line field. */
    fun enter() {
        val s = session.value ?: return
        when (val action = DualKeyboardLayout.enterAction(s.editorInfo.inputType, s.editorInfo.imeOptions)) {
            null -> s.connection.commitText("\n", 1)
            else -> s.connection.performEditorAction(action)
        }
        edits.value++
    }

    fun hide() {
        hidden.value = true
        ringShown.value = false
    }

    /** Brings a hidden keyboard back while its field is still active. */
    fun reveal() {
        hidden.value = false
    }

    /** True while the bottom-screen keyboard is up (for code that checks whether a keyboard is showing). */
    fun isShowing(): Boolean = session.value != null && !hidden.value

    private fun sendKey(code: Int) {
        val connection = session.value?.connection ?: return
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        edits.value++
    }
}

/** Wraps the activity's content so its text fields use [DualKeyboard] while the bottom screen is on. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DualKeyboardHost(window: Window, content: @Composable () -> Unit) {
    val interceptor = remember(window) { DualKeyboard.interceptor(window) }
    InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

