package com.chesssnap.ui

import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation

/**
 * The square drawn in [row] and [column] of a Board Read, laid out the way the board was read: row 0
 * is the top of the picture, column 0 its left edge.
 *
 * Read with White at the bottom, `a8` is top left; read with White at the top the board is shown the
 * other way round, so `h1` is.
 */
internal fun squareAt(row: Int, column: Int, orientation: Orientation): Square = when (orientation) {
    Orientation.WHITE_AT_BOTTOM -> Square(file = column, rank = 7 - row)
    Orientation.WHITE_AT_TOP -> Square(file = 7 - column, rank = row)
}

/** The glyph a square shows: filled for Black's pieces, outlined for White's, and none when empty. */
internal fun pieceGlyph(piece: Piece?): String {
    if (piece == null) return ""
    val white = piece.color == PieceColor.WHITE
    return when (piece.type) {
        PieceType.KING -> if (white) "♔" else "♚"
        PieceType.QUEEN -> if (white) "♕" else "♛"
        PieceType.ROOK -> if (white) "♖" else "♜"
        PieceType.BISHOP -> if (white) "♗" else "♝"
        PieceType.KNIGHT -> if (white) "♘" else "♞"
        PieceType.PAWN -> if (white) "♙" else "♟"
    }
}
