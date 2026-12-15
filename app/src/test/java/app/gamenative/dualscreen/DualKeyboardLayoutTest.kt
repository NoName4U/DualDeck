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
        assertEquals(EditorInfo.IME_ACTION_DONE, DualKeyboardLayout.enterAction(text, EditorInfo.IME_ACTION_UNSPECIFIED))
        assertEquals(EditorInfo.IME_ACTION_NEXT, DualKeyboardLayout.enterAction(text, EditorInfo.IME_ACTION_NEXT))
    }

    @Test
    fun multiLineFieldsGetANewLine() {
        val multi = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        assertNull(DualKeyboardLayout.enterAction(multi, EditorInfo.IME_ACTION_UNSPECIFIED))
        assertNull(DualKeyboardLayout.enterAction(multi, EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
    }

    private fun text(page: DualKeyboardPage, pos: DualKeyPos) =
        (DualKeyboardLayout.keyAt(page, pos) as? DualKey.Text)?.char

    @Test
    fun everyPageHasTheSameRowsAndDistinctCharacters() {
        DualKeyboardPage.entries.forEach { page ->
            val rows = DualKeyboardLayout.rows(page)
            assertEquals(5, rows.size)
            assertTrue(rows[3].any { it.key == DualKey.Space })
            assertEquals(DualKey.Delete, rows[DualKeyboardLayout.BAR_ROW].first().key)
            assertEquals(DualKey.Enter, rows[DualKeyboardLayout.BAR_ROW].last().key)
            val chars = rows.flatten().mapNotNull { (it.key as? DualKey.Text)?.char }
            assertEquals(chars.size, chars.toSet().size)
            rows.forEach { row -> assertTrue(row.count { it.key != null } in 3..10) }
        }
    }

    @Test
    fun homeIsTheMiddleOfTheHomeRow() {
        assertEquals('g', text(DualKeyboardPage.LETTERS, DualKeyboardLayout.home(DualKeyboardPage.LETTERS)))
    }

    @Test
    fun leftAndRightWrapAndSkipGaps() {
        val page = DualKeyboardPage.LETTERS
        val a = DualKeyPos(1, 1) // slot 0 is the indent
        assertEquals('a', text(page, a))
        assertEquals('l', text(page, DualKeyboardLayout.move(page, a, -1, 0)))
        assertEquals('s', text(page, DualKeyboardLayout.move(page, a, 1, 0)))
    }

    @Test
    fun upAndDownPickTheKeyUnderneath() {
        val page = DualKeyboardPage.LETTERS
        val g = DualKeyboardLayout.home(page)
        assertEquals('t', text(page, DualKeyboardLayout.move(page, g, 0, -1)))
        // Below the middle of the letters is the space bar, and below that the middle of the bottom bar.
        val space = DualKeyboardLayout.move(page, DualKeyboardLayout.move(page, g, 0, 1), 0, 1)
        assertEquals(DualKey.Space, DualKeyboardLayout.keyAt(page, space))
        val bar = DualKeyboardLayout.move(page, space, 0, 1)
        assertEquals(DualKey.Page(DualKeyboardPage.SYMBOLS), DualKeyboardLayout.keyAt(page, bar))
        // Up from the top row wraps to the bottom bar.
        val q = DualKeyPos(0, 0)
        assertEquals(DualKey.Delete, DualKeyboardLayout.keyAt(page, DualKeyboardLayout.move(page, q, 0, -1)))
        assertEquals(DualKey.Enter, DualKeyboardLayout.keyAt(page, DualKeyboardLayout.move(page, DualKeyPos(0, 9), 0, -1)))
    }

    @Test
    fun aPageChangeKeepsTheHighlightOnAKey() {
        // Shift on the letters sits where the symbols pages have an indent.
        val shift = DualKeyPos(2, 0)
        assertEquals(DualKey.Shift, DualKeyboardLayout.keyAt(DualKeyboardPage.LETTERS, shift))
        val moved = DualKeyboardLayout.fit(DualKeyboardPage.SYMBOLS, shift)
        assertEquals('*', text(DualKeyboardPage.SYMBOLS, moved))
    }

    @Test
    fun passwordFieldsAreMasked() {
        assertTrue(DualKeyboardLayout.isPassword(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(DualKeyboardLayout.isPassword(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertEquals(false, DualKeyboardLayout.isPassword(InputType.TYPE_CLASS_TEXT))
    }
}
