package com.chesssnap.ui

import androidx.compose.ui.geometry.Offset
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The editor board's coordinates and the arithmetic behind dragging a piece: where a drag of so many
 * pixels lands, and when it lands off the board and deletes the piece instead.
 */
class BoardEditorLayoutTest {

    private val squareSize = 50f

    @Test
    fun `the files run from a to h when White's first rank is at the bottom`() {
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"), fileLabels(Orientation.WHITE_AT_BOTTOM))
    }

    @Test
    fun `the files run from h to a when White's first rank is at the top`() {
        assertEquals(listOf("h", "g", "f", "e", "d", "c", "b", "a"), fileLabels(Orientation.WHITE_AT_TOP))
    }

    @Test
    fun `the ranks run from 8 down to 1 when White's first rank is at the bottom`() {
        assertEquals(listOf("8", "7", "6", "5", "4", "3", "2", "1"), rankLabels(Orientation.WHITE_AT_BOTTOM))
    }

    @Test
    fun `the ranks run from 1 up to 8 when White's first rank is at the top`() {
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), rankLabels(Orientation.WHITE_AT_TOP))
    }

    @Test
    fun `a drag of one square right or up names the next file or rank`() {
        val from = Square.of("a1")

        assertEquals(Square.of("b1"), draggedTo(from, dragX = squareSize, dragY = 0f))
        assertEquals(Square.of("a2"), draggedTo(from, dragX = 0f, dragY = -squareSize))
        assertEquals(Square.of("b2"), draggedTo(from, dragX = squareSize, dragY = -squareSize))
    }

    @Test
    fun `a drag of less than half a square stays on the square it started on`() {
        val from = Square.of("e4")

        assertEquals(from, draggedTo(from, dragX = 24f, dragY = -24f))
        assertEquals(from, draggedTo(from, dragX = 0f, dragY = 0f))
    }

    @Test
    fun `a drag rounding to the next square lands on it`() {
        assertEquals(Square.of("e5"), draggedTo(Square.of("e4"), dragX = 0f, dragY = -26f))
        assertEquals(Square.of("d4"), draggedTo(Square.of("e4"), dragX = -26f, dragY = 0f))
    }

    @Test
    fun `with White at the top the same drag goes the other way`() {
        // a1 is the top-right square when White's first rank is along the top of the picture, so a
        // drag left is towards b1, a drag right is off the board, and a drag down is towards a2.
        val from = Square.of("a1")

        assertEquals(Square.of("b1"), draggedTo(from, dragX = -squareSize, dragY = 0f, orientation = Orientation.WHITE_AT_TOP))
        assertEquals(Square.of("a2"), draggedTo(from, dragX = 0f, dragY = squareSize, orientation = Orientation.WHITE_AT_TOP))
        assertNull(draggedTo(from, dragX = squareSize, dragY = 0f, orientation = Orientation.WHITE_AT_TOP))
        assertNull(draggedTo(from, dragX = 0f, dragY = -squareSize, orientation = Orientation.WHITE_AT_TOP))
    }

    @Test
    fun `a drag that leaves the board lands nowhere`() {
        assertNull(draggedTo(Square.of("a1"), dragX = 0f, dragY = squareSize))
        assertNull(draggedTo(Square.of("h8"), dragX = squareSize, dragY = 0f))
        assertNull(draggedTo(Square.of("e4"), dragX = 4 * squareSize, dragY = 0f))
        assertNull(draggedTo(Square.of("e4"), dragX = -4 * squareSize, dragY = -5 * squareSize))
    }

    @Test
    fun `a drag from one edge of the board to the other stays on the board`() {
        assertEquals(Square.of("a1"), draggedTo(Square.of("a8"), dragX = 0f, dragY = 7 * squareSize))
        assertEquals(Square.of("h1"), draggedTo(Square.of("a1"), dragX = 7 * squareSize, dragY = 0f))
    }

    @Test
    fun `a board that has not been measured yet keeps the piece where it is`() {
        assertEquals(
            Square.of("e4"),
            draggedTo(Square.of("e4"), dragX = 100f, dragY = 0f, squareSize = 0f),
        )
    }

    private fun draggedTo(
        from: Square,
        dragX: Float,
        dragY: Float,
        orientation: Orientation = Orientation.WHITE_AT_BOTTOM,
        squareSize: Float = this.squareSize,
    ): Square? = squareDraggedTo(
        from = from,
        drag = Offset(dragX, dragY),
        squareSize = squareSize,
        orientation = orientation,
    )
}
