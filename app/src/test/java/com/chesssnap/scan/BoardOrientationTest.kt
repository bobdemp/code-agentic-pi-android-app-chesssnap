package com.chesssnap.scan

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.ScriptedBoard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BoardOrientationTest {

    private val whitePawn = Piece(Color.WHITE, PieceType.PAWN)

    @Test
    fun `the other orientation is the one the board is not read in`() {
        assertEquals(Orientation.WHITE_AT_TOP, Orientation.WHITE_AT_BOTTOM.other)
        assertEquals(Orientation.WHITE_AT_BOTTOM, Orientation.WHITE_AT_TOP.other)
    }

    @Test
    fun `Confirm proposes a board with White at the bottom of the picture`() {
        assertEquals(ScriptedBoard.initialPosition, proposedBoard(ScriptedBoard.initialPosition))
    }

    @Test
    fun `a board read as White at the top is still proposed White at the bottom`() {
        val read = ScriptedBoard.of(
            ScriptedBoard.initialPosition.pieces(),
            orientation = Orientation.WHITE_AT_TOP,
        )

        val proposed = proposedBoard(read)

        assertEquals(Orientation.WHITE_AT_BOTTOM, proposed.orientation)
        // The physical reading is kept: the piece the photo's top right corner held is still there,
        // and only its name has changed, from a1 to h8.
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), proposed.squares.getValue(Square.of("h8")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.KING), proposed.squares.getValue(Square.of("d8")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), read.squares.getValue(Square.of("a1")).piece)
    }

    @Test
    fun `a board that would put a pawn on a back rank is silently proposed the other way round`() {
        val read = ScriptedBoard.of(mapOf(Square.of("a8") to whitePawn))

        val proposed = proposedBoard(read)

        assertEquals(Orientation.WHITE_AT_TOP, proposed.orientation)
        // The pawn stays where the photo put it, and is now named for the other way round.
        assertEquals(whitePawn, proposed.squares.getValue(Square.of("h1")).piece)
        assertNull(proposed.squares.getValue(Square.of("a8")).piece)
    }

    @Test
    fun `the flip happens even when neither way round leaves every pawn off a back rank`() {
        val read = ScriptedBoard.of(
            mapOf(
                Square.of("a8") to whitePawn,
                Square.of("h1") to whitePawn,
            ),
        )

        assertEquals(Orientation.WHITE_AT_TOP, proposedBoard(read).orientation)
    }

    @Test
    fun `a board whose nearest pawns are one rank in is left White at the bottom`() {
        val read = ScriptedBoard.of(mapOf(Square.of("a7") to whitePawn, Square.of("h2") to whitePawn))

        assertEquals(Orientation.WHITE_AT_BOTTOM, proposedBoard(read).orientation)
    }

    @Test
    fun `turning a board twice puts it back the way it was`() {
        val read = ScriptedBoard.of(mapOf(Square.of("e4") to whitePawn))

        assertEquals(read.turnedTo(Orientation.WHITE_AT_TOP).turnedTo(Orientation.WHITE_AT_BOTTOM), read)
        assertEquals(
            read.turnedTo(Orientation.WHITE_AT_BOTTOM).turnedTo(Orientation.WHITE_AT_TOP),
            read.turnedTo(Orientation.WHITE_AT_TOP),
        )
    }

    @Test
    fun `turning a board keeps every square's Confidence and the board's quad`() {
        val read = ScriptedBoard.of(
            mapOf(Square.of("d5") to whitePawn),
            confidence = com.chesssnap.recognition.Confidence(0.3f),
        )

        val turned = read.turnedTo(Orientation.WHITE_AT_TOP)

        assertEquals(read.quad, turned.quad)
        assertEquals(read.squares.getValue(Square.of("d5")).confidence, turned.squares.getValue(Square.of("e4")).confidence)
    }

    /** The pieces of the scripted board, without the Confidences: what a test needs to read. */
    private fun com.chesssnap.recognition.RecognitionResult.BoardRead.pieces():
        Map<Square, Piece> = squares.mapNotNull { (square, read) -> read.piece?.let { square to it } }.toMap()
}
