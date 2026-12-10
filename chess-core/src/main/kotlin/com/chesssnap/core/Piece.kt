package com.chesssnap.core

/** The two colours a chess piece can belong to. */
enum class Color {
    WHITE,
    BLACK,
}

/** The six kinds of chess piece. */
enum class PieceType {
    KING,
    QUEEN,
    ROOK,
    BISHOP,
    KNIGHT,
    PAWN,
}

/** One piece: its colour and kind. An empty square holds no [Piece]. */
data class Piece(val color: Color, val type: PieceType)
