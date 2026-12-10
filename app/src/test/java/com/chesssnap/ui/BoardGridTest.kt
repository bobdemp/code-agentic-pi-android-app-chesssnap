package com.chesssnap.ui

import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.ScriptedBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoardGridTest {

    /** Floating-point expectations are written as worked examples, so compare with a tolerance. */
    private fun assertClose(expected: Float, actual: Float, what: String) {
        assertTrue(kotlin.math.abs(expected - actual) < 0.000_1f, "$what: expected $expected, was $actual")
    }

    @Test
    fun `a board filling the whole photo gets a grid of nine lines each way`() {
        val lines = boardGridLines(ScriptedBoard.wholePhoto)

        assertEquals(18, lines.size)

        for (division in 0..8) {
            val t = division / 8f
            val down = lines[division]
            assertClose(t, down.from.x, "line $division starts at column $t")
            assertClose(0f, down.from.y, "line $division starts at the top of the photo")
            assertClose(t, down.to.x, "line $division ends at column $t")
            assertClose(1f, down.to.y, "line $division ends at the bottom of the photo")

            val across = lines[9 + division]
            assertClose(0f, across.from.x, "line $division starts at the left of the photo")
            assertClose(t, across.from.y, "line $division runs along row $t")
            assertClose(1f, across.to.x, "line $division ends at the right of the photo")
            assertClose(t, across.to.y, "line $division runs along row $t")
        }
    }

    @Test
    fun `the grid follows a board photographed at an angle`() {
        val quad = BoardQuad(
            topLeft = PhotoPoint(0.1f, 0.2f),
            topRight = PhotoPoint(0.7f, 0.1f),
            bottomRight = PhotoPoint(0.8f, 0.9f),
            bottomLeft = PhotoPoint(0.2f, 0.8f),
        )

        val lines = boardGridLines(quad)

        // The middle line down the board starts halfway along the top edge and ends halfway along
        // the bottom edge, not at the middle of the photo.
        val middleDown = lines[4]
        assertClose(0.4f, middleDown.from.x, "middle line, top x")
        assertClose(0.15f, middleDown.from.y, "middle line, top y")
        assertClose(0.5f, middleDown.to.x, "middle line, bottom x")
        assertClose(0.85f, middleDown.to.y, "middle line, bottom y")

        // The middle line across it starts halfway down the left edge and ends halfway down the right.
        val middleAcross = lines[13]
        assertClose(0.15f, middleAcross.from.x, "middle row, left x")
        assertClose(0.5f, middleAcross.from.y, "middle row, left y")
        assertClose(0.75f, middleAcross.to.x, "middle row, right x")
        assertClose(0.5f, middleAcross.to.y, "middle row, right y")
    }

    @Test
    fun `the grid's outer lines are the board's own outline`() {
        val quad = ScriptedBoard.wholePhoto
        val lines = boardGridLines(quad)

        assertEquals(GridLine(quad.topLeft, quad.bottomLeft), lines.first())
        assertEquals(GridLine(quad.topRight, quad.bottomRight), lines[8])
        assertEquals(GridLine(quad.topLeft, quad.topRight), lines[9])
        assertEquals(GridLine(quad.bottomLeft, quad.bottomRight), lines.last())
    }
}
