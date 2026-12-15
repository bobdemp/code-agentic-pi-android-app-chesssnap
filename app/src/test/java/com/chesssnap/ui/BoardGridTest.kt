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

        // The middle of the board is not the middle of the photo, and it is not the middle of the outline's
        // edges either: the two ends of an edge are nearer the camera than the middle of it, so half way
        // along the board is further from the near end than half way along the edge would be. The middle
        // line down the board therefore starts at 0.356 along the top edge and not at its 0.4 midpoint, and
        // ends at 0.458 along the bottom one — the division the Recogniser's own warp makes, and so the one
        // the squares a read was taken from actually sit on.
        val middleDown = lines[4]
        assertClose(0.3561f, middleDown.from.x, "middle line, top x")
        assertClose(0.1573f, middleDown.from.y, "middle line, top y")
        assertClose(0.4581f, middleDown.to.x, "middle line, bottom x")
        assertClose(0.843f, middleDown.to.y, "middle line, bottom y")

        // And the same across the board: half way down is nearer the far edge than the near one.
        val middleAcross = lines[13]
        assertClose(0.151f, middleAcross.from.x, "middle row, left x")
        assertClose(0.5063f, middleAcross.from.y, "middle row, left y")
        assertClose(0.7514f, middleAcross.to.x, "middle row, right x")
        assertClose(0.5111f, middleAcross.to.y, "middle row, right y")
    }

    @Test
    fun `the grid divides the board through its perspective, not along its edges`() {
        // A board's squares in a photograph are the unit square seen through a homography, so the point
        // three eighths of the way across and eight tenths of the way down the board is that homography's
        // image of (3/8, 8/10) — not an interpolation along the outline's four edges. The matrix below is
        // written out and its corners handed to the grid, so the expectations come from the perspective
        // rather than from the division being tested.
        val perspective = doubleArrayOf(
            1.2, 0.3, 0.1,
            0.2, 1.5, 0.2,
            0.4, 0.25, 1.0,
        )
        fun image(across: Double, down: Double): PhotoPoint {
            val w = perspective[6] * across + perspective[7] * down + perspective[8]
            return PhotoPoint(
                x = ((perspective[0] * across + perspective[1] * down + perspective[2]) / w).toFloat(),
                y = ((perspective[3] * across + perspective[4] * down + perspective[5]) / w).toFloat(),
            )
        }
        val quad = BoardQuad(
            topLeft = image(0.0, 0.0),
            topRight = image(1.0, 0.0),
            bottomRight = image(1.0, 1.0),
            bottomLeft = image(0.0, 1.0),
        )

        for (division in 0..8) {
            for (other in 0..8) {
                val across = division / 8f
                val down = other / 8f
                val point = pointInQuad(quad, across = across, down = down)
                val expected = image(across.toDouble(), down.toDouble())
                assertClose(expected.x, point.x, "across $across, down $down: x")
                assertClose(expected.y, point.y, "across $across, down $down: y")
            }
        }
    }

    @Test
    fun `a board seen square-on is divided in equal steps`() {
        // A parallelogram has no perspective term, so the grid's divisions fall halfway along its edges and
        // nothing about a board facing the camera changes.
        val quad = BoardQuad(
            topLeft = PhotoPoint(0.2f, 0.1f),
            topRight = PhotoPoint(0.7f, 0.3f),
            bottomRight = PhotoPoint(0.5f, 0.8f),
            bottomLeft = PhotoPoint(0.0f, 0.6f),
        )

        val middleDown = boardGridLines(quad)[4]
        assertClose(0.45f, middleDown.from.x, "middle line, top x")
        assertClose(0.2f, middleDown.from.y, "middle line, top y")
        assertClose(0.25f, middleDown.to.x, "middle line, bottom x")
        assertClose(0.7f, middleDown.to.y, "middle line, bottom y")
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
