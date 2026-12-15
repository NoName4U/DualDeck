package app.gamenative.dualscreen

import android.text.InputType
import android.view.KeyEvent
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
    }

    fun backspace() = sendKey(KeyEvent.KEYCODE_DEL)

    fun cursorLeft() = sendKey(KeyEvent.KEYCODE_DPAD_LEFT)

    fun cursorRight() = sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)

    /** The field's action (search, go, done, next), or a new line in a multi-line field. */
    fun enter() {
        val s = session.value ?: return
        when (val action = DualKeyboardLayout.enterAction(s.editorInfo.inputType, s.editorInfo.imeOptions)) {
            null -> s.connection.commitText("\n", 1)
            else -> s.connection.performEditorAction(action)
        }
    }

    fun hide() {
        hidden.value = true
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
    }
}

/** Wraps the activity's content so its text fields use [DualKeyboard] while the bottom screen is on. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DualKeyboardHost(window: Window, content: @Composable () -> Unit) {
    val interceptor = remember(window) { DualKeyboard.interceptor(window) }
    InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

internal enum class DualKeyboardPage { LETTERS, SYMBOLS, MORE_SYMBOLS }

internal enum class DualShift { OFF, ONCE, LOCKED }

/** The keyboard's layout and rules, kept apart from the UI. */
internal object DualKeyboardLayout {
    val letterRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    val symbolRows = listOf("1234567890", "@#$%&-+()/", "*\"':;!?")
    val moreSymbolRows = listOf("~`|•√π÷×{}", "€£¥^°=[]\\<", ">_©®™✓…")

    fun rows(page: DualKeyboardPage): List<String> = when (page) {
        DualKeyboardPage.LETTERS -> letterRows
        DualKeyboardPage.SYMBOLS -> symbolRows
        DualKeyboardPage.MORE_SYMBOLS -> moreSymbolRows
    }

    /** Number fields open on the digits; everything else on the letters. */
    fun startPage(inputType: Int): DualKeyboardPage = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE -> DualKeyboardPage.SYMBOLS
        else -> DualKeyboardPage.LETTERS
    }

    /** Tap: one capital. Tap again while it's on: caps lock. Tap in caps lock: off. */
    fun nextShift(current: DualShift): DualShift = when (current) {
        DualShift.OFF -> DualShift.ONCE
        DualShift.ONCE -> DualShift.LOCKED
        DualShift.LOCKED -> DualShift.OFF
    }

    /** Shift after typing a key: a one-shot capital goes back to lower case. */
    fun afterKey(current: DualShift): DualShift = if (current == DualShift.ONCE) DualShift.OFF else current

    fun keyText(char: Char, shift: DualShift): String =
        if (shift != DualShift.OFF) char.uppercaseChar().toString() else char.toString()

    /** The editor action for the enter key, or null when it should type a new line. */
    fun enterAction(inputType: Int, imeOptions: Int): Int? {
        val multiLine = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        if (multiLine && imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        if (multiLine && (action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE)) return null
        return when (action) {
            EditorInfo.IME_ACTION_UNSPECIFIED, EditorInfo.IME_ACTION_NONE -> EditorInfo.IME_ACTION_DONE
            else -> action
        }
    }

    /** The enter key's label for the field's action. */
    fun enterLabel(inputType: Int, imeOptions: Int): String = when (enterAction(inputType, imeOptions)) {
        null -> "⏎"
        EditorInfo.IME_ACTION_SEARCH -> "Search"
        EditorInfo.IME_ACTION_GO -> "Go"
        EditorInfo.IME_ACTION_SEND -> "Send"
        EditorInfo.IME_ACTION_NEXT -> "Next"
        EditorInfo.IME_ACTION_PREVIOUS -> "Back"
        else -> "Done"
    }
}
