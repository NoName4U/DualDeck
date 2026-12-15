package app.gamenative.dualscreen

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualKeyboardLayoutTest {
    @Test
    fun shiftCyclesOnceLockedOff() {
        assertEquals(DualShift.ONCE, DualKeyboardLayout.nextShift(DualShift.OFF))
        assertEquals(DualShift.LOCKED, DualKeyboardLayout.nextShift(DualShift.ONCE))
        assertEquals(DualShift.OFF, DualKeyboardLayout.nextShift(DualShift.LOCKED))
    }

    @Test
    fun oneShotShiftEndsAfterAKeyButLockStays() {
        assertEquals(DualShift.OFF, DualKeyboardLayout.afterKey(DualShift.ONCE))
        assertEquals(DualShift.LOCKED, DualKeyboardLayout.afterKey(DualShift.LOCKED))
        assertEquals(DualShift.OFF, DualKeyboardLayout.afterKey(DualShift.OFF))
    }

    @Test
    fun keyTextFollowsShift() {
        assertEquals("q", DualKeyboardLayout.keyText('q', DualShift.OFF))
        assertEquals("Q", DualKeyboardLayout.keyText('q', DualShift.ONCE))
        assertEquals("Q", DualKeyboardLayout.keyText('q', DualShift.LOCKED))
    }

    @Test
    fun numberFieldsStartOnDigits() {
        assertEquals(DualKeyboardPage.SYMBOLS, DualKeyboardLayout.startPage(InputType.TYPE_CLASS_NUMBER))
        assertEquals(DualKeyboardPage.LETTERS, DualKeyboardLayout.startPage(InputType.TYPE_CLASS_TEXT))
        assertEquals(DualKeyboardPage.LETTERS, DualKeyboardLayout.startPage(0))
    }

    @Test
    fun enterUsesTheFieldsAction() {
        val text = InputType.TYPE_CLASS_TEXT
        assertEquals(EditorInfo.IME_ACTION_SEARCH, DualKeyboardLayout.enterAction(text, EditorInfo.IME_ACTION_SEARCH))
        assertEquals("Search", DualKeyboardLayout.enterLabel(text, EditorInfo.IME_ACTION_SEARCH))
        assertEquals(EditorInfo.IME_ACTION_DONE, DualKeyboardLayout.enterAction(text, EditorInfo.IME_ACTION_UNSPECIFIED))
        assertEquals("Next", DualKeyboardLayout.enterLabel(text, EditorInfo.IME_ACTION_NEXT))
    }

    @Test
    fun multiLineFieldsGetANewLine() {
        val multi = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertNull(DualKeyboardLayout.enterAction(multi, EditorInfo.IME_ACTION_UNSPECIFIED))
        assertNull(DualKeyboardLayout.enterAction(multi, EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertEquals("⏎", DualKeyboardLayout.enterLabel(multi, EditorInfo.IME_ACTION_UNSPECIFIED))
    }

    @Test
    fun rowsAreDistinctAndFit() {
        DualKeyboardPage.entries.forEach { page ->
            val rows = DualKeyboardLayout.rows(page)
            assertEquals(3, rows.size)
            rows.forEach { assertTrue(it.length in 5..10) }
            val all = rows.joinToString("")
            assertEquals(all.length, all.toSet().size)
        }
    }
}
