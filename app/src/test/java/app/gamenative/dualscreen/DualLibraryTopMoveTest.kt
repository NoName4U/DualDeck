package app.gamenative.dualscreen

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Library top screen's grid runs in columns of two: 0 2 4 … on top, 1 3 5 … underneath. */
class DualLibraryTopMoveTest {
    private fun move(i: Int, count: Int, dx: Int = 0, dy: Int = 0) =
        DualScreenLibrary.topGridMove(i, count, dx, dy)

    @Test
    fun leftAndRightStepAColumn() {
        assertEquals(2, move(0, 20, dx = 1))
        assertEquals(3, move(1, 20, dx = 1))
        assertEquals(1, move(3, 20, dx = -1))
        assertEquals(0, move(0, 20, dx = -1))
    }

    @Test
    fun upAndDownStayInTheColumn() {
        assertEquals(1, move(0, 20, dy = 1))
        assertEquals(1, move(1, 20, dy = 1))
        assertEquals(4, move(5, 20, dy = -1))
        assertEquals(4, move(4, 20, dy = -1))
    }

    @Test
    fun rightOntoAShortLastColumnGoesToTheLastGame() {
        // 5 games: the last column has only game 4, on top.
        assertEquals(4, move(3, 5, dx = 1))
        assertEquals(4, move(4, 5, dx = 1))
        assertEquals(3, move(3, 5, dy = 1).let { move(it, 5, dy = 1) })
    }
}
