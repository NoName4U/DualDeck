package app.gamenative.dualscreen

import android.text.InputType
import android.view.inputmethod.EditorInfo
import kotlin.math.abs

internal enum class DualKeyboardPage(val label: String) { LETTERS("ABC"), SYMBOLS("123"), MORE_SYMBOLS("#+=") }

internal enum class DualShift { OFF, ONCE, LOCKED }

/** What a key does. */
internal sealed interface DualKey {
    data class Text(val char: Char) : DualKey
    data object Shift : DualKey
    data object Space : DualKey
    data object Delete : DualKey
    data object Enter : DualKey
    data class Page(val page: DualKeyboardPage) : DualKey
}

/** A place in a row: a key, or a gap ([key] null) that indents the row. [weight] is its width. */
internal data class DualKeySlot(val key: DualKey?, val weight: Float = 1f)

/** A key's place: its row, and its slot in that row (gaps count). */
internal data class DualKeyPos(val row: Int, val slot: Int)

/**
 * The keyboard's layout and rules, kept apart from the UI. Every page has the same five rows: three
 * of characters, one with the space bar, and the bottom bar (Delete, the three pages, Enter), so the
 * D-pad moves the same way on every page.
 */
internal object DualKeyboardLayout {
    const val BAR_ROW = 4

    private fun chars(text: String) = text.map { DualKeySlot(DualKey.Text(it)) }
    private fun indented(text: String) = listOf(DualKeySlot(null, 0.5f)) + chars(text) + DualKeySlot(null, 0.5f)
    private fun spaceRow(text: String) = chars(text.take(2)) + DualKeySlot(DualKey.Space, 5f) + chars(text.drop(2))

    private val bar = listOf(
        DualKeySlot(DualKey.Delete, 2.6f),
        DualKeySlot(DualKey.Page(DualKeyboardPage.LETTERS), 1.6f),
        DualKeySlot(DualKey.Page(DualKeyboardPage.SYMBOLS), 1.6f),
        DualKeySlot(DualKey.Page(DualKeyboardPage.MORE_SYMBOLS), 1.6f),
        DualKeySlot(DualKey.Enter, 2.6f),
    )

    private val pages: Map<DualKeyboardPage, List<List<DualKeySlot>>> = mapOf(
        DualKeyboardPage.LETTERS to listOf(
            chars("qwertyuiop"),
            indented("asdfghjkl"),
            listOf(DualKeySlot(DualKey.Shift, 1.5f)) + chars("zxcvbnm'-"),
            spaceRow("@,.?"),
            bar,
        ),
        DualKeyboardPage.SYMBOLS to listOf(
            chars("1234567890"),
            chars("@#$%&-+()/"),
            indented("*\"':;!?_="),
            spaceRow("<,.>"),
            bar,
        ),
        DualKeyboardPage.MORE_SYMBOLS to listOf(
            chars("~`|•√π÷×{}"),
            chars("€£¥¢^°[]\\§"),
            indented("©®™✓…¶±¿¡"),
            spaceRow("«,.»"),
            bar,
        ),
    )

    fun rows(page: DualKeyboardPage): List<List<DualKeySlot>> = pages.getValue(page)

    fun keyAt(page: DualKeyboardPage, pos: DualKeyPos): DualKey? =
        rows(page).getOrNull(pos.row)?.getOrNull(pos.slot)?.key

    /** Where the D-pad starts: the middle of the home row. */
    fun home(page: DualKeyboardPage): DualKeyPos = nearest(rows(page), 1, 0.5f)

    /**
     * One D-pad step. Left and right walk the row and wrap around; up and down go to the key in the
     * next row that sits closest under the current one, wrapping between the top row and the bottom bar.
     */
    fun move(page: DualKeyboardPage, from: DualKeyPos, dx: Int, dy: Int): DualKeyPos {
        val rows = rows(page)
        val pos = fit(page, from)
        if (dy != 0) {
            val row = Math.floorMod(pos.row + dy, rows.size)
            return nearest(rows, row, center(rows[pos.row], pos.slot))
        }
        if (dx == 0) return pos
        val keys = rows[pos.row].indices.filter { rows[pos.row][it].key != null }
        val at = keys.indexOf(pos.slot)
        return DualKeyPos(pos.row, keys[Math.floorMod(at + dx, keys.size)])
    }

    /** A position that is a key on [page]: the same one, or the closest after a page change. */
    fun fit(page: DualKeyboardPage, pos: DualKeyPos): DualKeyPos {
        val rows = rows(page)
        val row = pos.row.coerceIn(0, rows.lastIndex)
        if (rows[row].getOrNull(pos.slot)?.key != null) return DualKeyPos(row, pos.slot)
        val target = if (pos.slot in rows[row].indices) center(rows[row], pos.slot) else 0.5f
        return nearest(rows, row, target)
    }

    /** Where the middle of a slot sits across its row, from 0 (left edge) to 1 (right edge). */
    private fun center(row: List<DualKeySlot>, slot: Int): Float {
        val total = row.sumOf { it.weight.toDouble() }.toFloat()
        val before = row.take(slot).sumOf { it.weight.toDouble() }.toFloat()
        return (before + row[slot].weight / 2f) / total
    }

    private fun nearest(rows: List<List<DualKeySlot>>, row: Int, target: Float): DualKeyPos {
        val slot = rows[row].indices
            .filter { rows[row][it].key != null }
            .minBy { abs(center(rows[row], it) - target) }
        return DualKeyPos(row, slot)
    }

    /** Number fields open on the digits; everything else on the letters. */
    fun startPage(inputType: Int): DualKeyboardPage = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE -> DualKeyboardPage.SYMBOLS
        else -> DualKeyboardPage.LETTERS
    }

    /** Password fields show dots in the preview instead of what was typed. */
    fun isPassword(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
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
}
