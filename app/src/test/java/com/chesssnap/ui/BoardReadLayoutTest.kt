package com.chesssnap.ui

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation
import kotlin.test.Test
import kotlin.test.assertEquals

class BoardReadLayoutTest {

    @Test
    fun `a board read with White at the bottom is laid out with White's first rank at the bottom`() {
        assertEquals(Square.of("a8"), squareAt(row = 0, column = 0, orientation = Orientation.WHITE_AT_BOTTOM))
        assertEquals(Square.of("h8"), squareAt(row = 0, column = 7, orientation = Orientation.WHITE_AT_BOTTOM))
        assertEquals(Square.of("a1"), squareAt(row = 7, column = 0, orientation = Orientation.WHITE_AT_BOTTOM))
        assertEquals(Square.of("h1"), squareAt(row = 7, column = 7, orientation = Orientation.WHITE_AT_BOTTOM))
    }

    @Test
    fun `a board read with White at the top is laid out the other way round`() {
        assertEquals(Square.of("h1"), squareAt(row = 0, column = 0, orientation = Orientation.WHITE_AT_TOP))
        assertEquals(Square.of("a1"), squareAt(row = 0, column = 7, orientation = Orientation.WHITE_AT_TOP))
        assertEquals(Square.of("h8"), squareAt(row = 7, column = 0, orientation = Orientation.WHITE_AT_TOP))
        assertEquals(Square.of("a8"), squareAt(row = 7, column = 7, orientation = Orientation.WHITE_AT_TOP))
    }

    @Test
    fun `every piece has its own glyph and an empty square has none`() {
        assertEquals("♔", pieceGlyph(Piece(Color.WHITE, PieceType.KING)))
        assertEquals("♚", pieceGlyph(Piece(Color.BLACK, PieceType.KING)))
        assertEquals("♕", pieceGlyph(Piece(Color.WHITE, PieceType.QUEEN)))
        assertEquals("♛", pieceGlyph(Piece(Color.BLACK, PieceType.QUEEN)))
        assertEquals("♖", pieceGlyph(Piece(Color.WHITE, PieceType.ROOK)))
        assertEquals("♜", pieceGlyph(Piece(Color.BLACK, PieceType.ROOK)))
        assertEquals("♗", pieceGlyph(Piece(Color.WHITE, PieceType.BISHOP)))
        assertEquals("♝", pieceGlyph(Piece(Color.BLACK, PieceType.BISHOP)))
        assertEquals("♘", pieceGlyph(Piece(Color.WHITE, PieceType.KNIGHT)))
        assertEquals("♞", pieceGlyph(Piece(Color.BLACK, PieceType.KNIGHT)))
        assertEquals("♙", pieceGlyph(Piece(Color.WHITE, PieceType.PAWN)))
        assertEquals("♟", pieceGlyph(Piece(Color.BLACK, PieceType.PAWN)))
        assertEquals("", pieceGlyph(null))
    }
}
