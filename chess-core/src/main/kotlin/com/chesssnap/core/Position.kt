package com.chesssnap.core

/** One right to castle: a colour's king and the rook on one side of it. */
enum class CastlingRight {
    WHITE_KING_SIDE,
    WHITE_QUEEN_SIDE,
    BLACK_KING_SIDE,
    BLACK_QUEEN_SIDE,
}

/**
 * The chess facts the app holds about one moment: which piece stands on each square, whose turn it
 * is, and the declared castling, en passant and move-counter fields.
 *
 * A Recogniser can supply only [pieces]. Everything else is a declared field (ADR-0002) and
 * defaults to the empty FEN values `w - - 0 1`, so a Position with only placement is still valid
 * FEN and honest about what it does not know.
 *
 * A Position is not a game: it carries no move history. It may be illegal (two kings of one colour,
 * nine pawns, the side not to move in check, pawns on a back rank); [IllegalPositionWarnings]
 * reports that as advisory data and nothing here refuses to hold or export an illegal Position.
 */
data class Position(
    val pieces: Map<Square, Piece>,
    val sideToMove: Color = Color.WHITE,
    val castlingRights: Set<CastlingRight> = emptySet(),
    val enPassantTarget: Square? = null,
    val halfmoveClock: Int = 0,
    val fullmoveNumber: Int = 1,
) {
    init {
        require(halfmoveClock >= 0) { "halfmove clock must not be negative, was $halfmoveClock" }
        require(fullmoveNumber >= 1) { "fullmove number must be at least 1, was $fullmoveNumber" }
    }

    /** The piece standing on [square], or `null` when the square is empty. */
    fun pieceAt(square: Square): Piece? = pieces[square]
}
