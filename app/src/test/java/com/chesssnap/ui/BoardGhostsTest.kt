package com.chesssnap.ui

import androidx.compose.ui.geometry.Offset
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.Confidence
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.ScriptedBoard
import com.chesssnap.scan.turnedTo
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Where Confirm's ghost pieces go: one per square of the read, at the centre of the cell that square
 * was read from, sized to stay inside it, and marked when the read was unsure.
 *
 * Every expectation is a worked example on a photo of a known size, so a ghost that lands in the
 * wrong cell is a wrong number here rather than a matter of taste.
 */
class BoardGhostsTest {

    /** A photo box of [width] by [height] pixels holding a photo that fills it. */
    private fun box(width: Float = 800f, height: Float = 800f): PhotoRect =
        PhotoRect(left = 0f, top = 0f, width = width, height = height)

    /** The initial position filling the whole photo, read as White at the bottom. */
    private val initial = ScriptedBoard.initialPosition

    /** The initial position read inside [quad]. */
    private fun boardIn(quad: BoardQuad): RecognitionResult.BoardRead =
        initial.copy(quad = quad)

    private fun ghostOn(
        board: RecognitionResult.BoardRead,
        square: String,
        photo: PhotoRect = box(),
    ): GhostSquare = ghostSquares(board, photo).single { it.square == Square.of(square) }

    private fun assertSide(expected: Float, actual: Float, what: String) {
        assertTrue(abs(expected - actual) < 0.001f, "$what: expected a side of $expected, was $actual")
    }

    private fun assertAt(expectedX: Float, expectedY: Float, actual: Offset, what: String) {
        assertTrue(
            abs(expectedX - actual.x) < 0.000_1f && abs(expectedY - actual.y) < 0.000_1f,
            "$what: expected ($expectedX, $expectedY), was (${actual.x}, ${actual.y})",
        )
    }

    @Test
    fun `every square of the read is placed once`() {
        val ghosts = ghostSquares(initial, box())

        assertEquals(64, ghosts.size)
        assertEquals(64, ghosts.map { it.square }.toSet().size)
    }

    @Test
    fun `a board filling the photo puts a1 in the bottom left cell and h8 in the top right one`() {
        // 800 pixels across 8 cells: each cell is a hundred pixels, so a1's centre is half a cell in
        // from the left and half a cell up from the bottom, and h8 is the mirror of it.
        val a1 = ghostOn(initial, "a1")
        assertAt(50f, 750f, a1.centre, "a1")
        assertSide(100f, a1.side, "a1")

        val h8 = ghostOn(initial, "h8")
        assertAt(750f, 50f, h8.centre, "h8")
        assertSide(100f, h8.side, "h8")
    }

    @Test
    fun `a board read with White at the top is placed the other way round`() {
        val read = initial.copy(orientation = Orientation.WHITE_AT_TOP)

        val a1 = ghostOn(read, "a1")

        assertAt(750f, 50f, a1.centre, "a1")
    }

    @Test
    fun `a ghost sits in the cell its square was read from, and fits inside it`() {
        // A board in the middle of a 1000 by 1000 photo: a rectangle from (0.2, 0.1) to (0.8, 0.9),
        // so each cell is 75 pixels across and 100 down, and a ghost is as wide as the narrower way.
        val a1 = ghostOn(boardIn(rectangle), "a1", box(width = 1000f, height = 1000f))

        assertAt(237.5f, 850f, a1.centre, "a1")
        assertSide(75f, a1.side, "a1")
    }

    @Test
    fun `a photo letterboxed in its box puts the ghosts on the photo, not on the box`() {
        // An 800 by 800 box holding a 400 by 800 photo: the photo is drawn 200 pixels in from the
        // left, so a1's centre is half a cell into the photo and half a cell up from its foot.
        val photo = PhotoRect(left = 200f, top = 0f, width = 400f, height = 800f)

        val a1 = ghostOn(initial, "a1", photo)

        assertAt(225f, 750f, a1.centre, "a1")
        assertSide(50f, a1.side, "a1")
    }

    @Test
    fun `a square nearer the camera gets a larger ghost than one further away`() {
        // A board photographed from its own near edge: the near rank's cells are twice as wide.
        val read = boardIn(trapezoid)
        val photo = box(width = 1000f, height = 1000f)
        val near = ghostOn(read, "a1", photo)
        val far = ghostOn(read, "a8", photo)

        assertSide(50f, far.side, "a8")
        assertTrue(near.side > far.side, "the near ghost is ${near.side}, the far one ${far.side}")
        assertTrue(near.centre.y > far.centre.y, "a1 is below a8: ${near.centre} against ${far.centre}")
    }

    @Test
    fun `turning the board moves no ghost, it only renames the square it stands for`() {
        val whiteRook = Piece(Color.WHITE, PieceType.ROOK)
        val read = initial.copy(squares = initial.squares.mapValues { (square, squareRead) ->
            if (square == Square.of("a1")) squareRead.copy(piece = whiteRook) else squareRead
        })

        val before = ghostOn(read, "a1")
        val turned = ghostOn(read.turnedTo(Orientation.WHITE_AT_TOP), "h8")

        assertEquals(before.centre, turned.centre)
        assertEquals(before.side, turned.side)
        assertEquals(whiteRook, turned.piece)
    }

    @Test
    fun `only the squares the read was unsure about are marked`() {
        val read = initial.withUnclearSquares("a8", "d5")

        val marked = ghostSquares(read, box()).filter { it.unclear }.map { it.square }

        assertEquals(listOf(Square.of("a8"), Square.of("d5")), marked)
    }

    @Test
    fun `an empty board read leaves every ghost empty`() {
        val ghosts = ghostSquares(ScriptedBoard.of(emptyMap()), box())

        assertEquals(64, ghosts.size)
        assertTrue(ghosts.all { it.piece == null }, "an empty read has no piece anywhere")
        assertNull(ghosts.single { it.square == Square.of("e4") }.piece)
    }

    /** The board in the middle of the photo: a plain rectangle, so the arithmetic is easy to check. */
    private val rectangle = BoardQuad(
        topLeft = PhotoPoint(0.2f, 0.1f),
        topRight = PhotoPoint(0.8f, 0.1f),
        bottomRight = PhotoPoint(0.8f, 0.9f),
        bottomLeft = PhotoPoint(0.2f, 0.9f),
    )

    /** A board whose near edge is twice as wide as its far one. */
    private val trapezoid = BoardQuad(
        topLeft = PhotoPoint(0.3f, 0.1f),
        topRight = PhotoPoint(0.7f, 0.1f),
        bottomRight = PhotoPoint(0.9f, 0.9f),
        bottomLeft = PhotoPoint(0.1f, 0.9f),
    )

    /** [this] read with [squares] read with a Confidence that needs checking. */
    private fun RecognitionResult.BoardRead.withUnclearSquares(
        vararg squares: String,
    ): RecognitionResult.BoardRead {
        val unclear = squares.map(Square::of).toSet()
        return copy(
            squares = this.squares.mapValues { (square, read) ->
                if (square in unclear) read.copy(confidence = Confidence(0.2f)) else read
            },
        )
    }
}
