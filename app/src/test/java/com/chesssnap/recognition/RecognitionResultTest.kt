package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RecognitionResultTest {

    @Test
    fun `a Board Read is all 64 squares, each a piece or empty with a Confidence`() {
        val knight = Piece(Color.WHITE, PieceType.KNIGHT)

        val board = ScriptedBoard.of(mapOf(Square.of("e4") to knight))

        assertEquals(64, board.squares.size)
        assertEquals(ReadSquare(knight, Confidence(1f)), board.squares[Square.of("e4")])
        assertNull(board.squares.getValue(Square.of("a1")).piece)
        assertEquals(Orientation.WHITE_AT_BOTTOM, board.orientation)
    }

    @Test
    fun `a Board Read refuses a board that is not all 64 squares`() {
        val incomplete = ScriptedBoard.of(emptyMap()).squares - Square.of("e4")

        assertFailsWith<IllegalArgumentException> {
            RecognitionResult.BoardRead(
                quad = ScriptedBoard.wholePhoto,
                squares = incomplete,
                orientation = Orientation.WHITE_AT_BOTTOM,
            )
        }
    }

    @Test
    fun `a Confidence runs from 0 to 1`() {
        for (value in listOf(0f, 0.5f, 1f)) {
            assertEquals(value, Confidence(value).value, "$value")
        }

        for (value in listOf(-0.01f, 1.01f, Float.NaN)) {
            assertFailsWith<IllegalArgumentException>("$value") { Confidence(value) }
        }
    }

    @Test
    fun `the three Recognition results are distinct outcomes`() {
        val results = listOf<RecognitionResult>(
            RecognitionResult.NoBoardFound,
            RecognitionResult.UnreadableBoard,
            ScriptedBoard.initialPosition,
        )

        assertEquals(3, results.distinct().size)
    }
}
