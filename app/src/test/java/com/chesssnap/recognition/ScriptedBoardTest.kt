package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScriptedBoardTest {

    @Test
    fun `a scripted board read fills every square it was not given with an empty one`() {
        val pawn = Piece(Color.BLACK, PieceType.PAWN)

        val board = ScriptedBoard.of(mapOf(Square.of("d5") to pawn))

        assertEquals(64, board.squares.size)
        assertEquals(1, board.squares.filterValues { it.piece != null }.size)
        assertEquals(ReadSquare(pawn, Confidence(1f)), board.squares[Square.of("d5")])
        assertNull(board.squares.getValue(Square.of("d4")).piece)
        assertEquals(ScriptedBoard.wholePhoto, board.quad)
    }

    @Test
    fun `the scripted initial position is the position a photo of a starting board reads as`() {
        val board = ScriptedBoard.initialPosition

        assertEquals(32, board.squares.filterValues { it.piece != null }.size)
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), board.squares.getValue(Square.of("a1")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.KNIGHT), board.squares.getValue(Square.of("g1")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.QUEEN), board.squares.getValue(Square.of("d1")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.KING), board.squares.getValue(Square.of("e1")).piece)
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), board.squares.getValue(Square.of("h2")).piece)
        assertEquals(Piece(Color.BLACK, PieceType.PAWN), board.squares.getValue(Square.of("a7")).piece)
        assertEquals(Piece(Color.BLACK, PieceType.BISHOP), board.squares.getValue(Square.of("c8")).piece)
        assertEquals(Piece(Color.BLACK, PieceType.KING), board.squares.getValue(Square.of("e8")).piece)
        assertNull(board.squares.getValue(Square.of("e4")).piece)
        assertEquals(Orientation.WHITE_AT_BOTTOM, board.orientation)
    }
}
