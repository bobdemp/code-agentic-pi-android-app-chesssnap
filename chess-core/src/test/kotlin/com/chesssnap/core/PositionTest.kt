package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PositionTest {

    private data class CounterCase(
        val description: String,
        val halfmoveClock: Int,
        val fullmoveNumber: Int,
    )

    @Test
    fun `the initial position is the one a game starts from`() {
        val initial = Position.initial()

        assertEquals(32, initial.pieces.size)
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), initial.pieceAt(Square.of("a1")))
        assertEquals(Piece(Color.WHITE, PieceType.KING), initial.pieceAt(Square.of("e1")))
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), initial.pieceAt(Square.of("h2")))
        assertEquals(Piece(Color.BLACK, PieceType.KING), initial.pieceAt(Square.of("e8")))
        assertEquals(Piece(Color.BLACK, PieceType.QUEEN), initial.pieceAt(Square.of("d8")))
        assertEquals(Piece(Color.BLACK, PieceType.PAWN), initial.pieceAt(Square.of("a7")))
        assertNull(initial.pieceAt(Square.of("e4")))
    }

    @Test
    fun `the initial position declares nothing a photograph could not show`() {
        val initial = Position.initial()

        assertEquals(Color.WHITE, initial.sideToMove)
        assertEquals(emptySet(), initial.castlingRights)
        assertNull(initial.enPassantTarget)
        assertEquals(0, initial.halfmoveClock)
        assertEquals(1, initial.fullmoveNumber)
    }

    @Test
    fun `a Position refuses counters a FEN could not carry`() {
        val cases = listOf(
            CounterCase("negative halfmove clock", halfmoveClock = -1, fullmoveNumber = 1),
            CounterCase("zero fullmove number", halfmoveClock = 0, fullmoveNumber = 0),
            CounterCase("negative fullmove number", halfmoveClock = 0, fullmoveNumber = -1),
        )

        for (case in cases) {
            assertFailsWith<IllegalArgumentException>(case.description) {
                Position(
                    pieces = emptyMap(),
                    halfmoveClock = case.halfmoveClock,
                    fullmoveNumber = case.fullmoveNumber,
                )
            }
        }
    }
}
