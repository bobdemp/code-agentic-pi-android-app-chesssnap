package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals

class UnclearSquaresTest {

    private val knight = Piece(Color.WHITE, PieceType.KNIGHT)

    @Test
    fun `a square read with less than half confidence is unclear`() {
        val board = ScriptedBoard.of(emptyMap(), confidence = Confidence(0.49f))

        assertEquals(64, UnclearSquares.of(board.squares).size)
    }

    @Test
    fun `a square read at half confidence is clear enough to leave alone`() {
        val board = ScriptedBoard.of(emptyMap(), confidence = Confidence(0.5f))

        assertEquals(emptyList(), UnclearSquares.of(board.squares))
    }

    @Test
    fun `only the squares below the threshold are unclear, in algebraic order`() {
        val squares = ScriptedBoard.of(emptyMap()).squares + mapOf(
            Square.of("h1") to ReadSquare(knight, Confidence(0f)),
            Square.of("e4") to ReadSquare(knight, Confidence(0.9f)),
            Square.of("a8") to ReadSquare(null, Confidence(0.2f)),
            Square.of("d5") to ReadSquare(null, Confidence(0.4f)),
        )

        assertEquals(
            listOf(Square.of("a8"), Square.of("d5"), Square.of("h1")),
            UnclearSquares.of(squares),
        )
    }

    @Test
    fun `unclear squares can be found from their Confidences alone`() {
        val confidences = mapOf(
            Square.of("h1") to Confidence(0.1f),
            Square.of("e4") to Confidence(0.9f),
            Square.of("a8") to Confidence(0.2f),
            Square.of("d5") to Confidence(0.5f),
        )

        assertEquals(listOf(Square.of("a8"), Square.of("h1")), UnclearSquares.ofConfidences(confidences))
    }

    @Test
    fun `the count of unclear squares is what the owner is shown`() {
        val board = ScriptedBoard.of(emptyMap(), confidence = Confidence(0.3f))

        assertEquals(64, UnclearSquares.count(board.squares))
    }
}
