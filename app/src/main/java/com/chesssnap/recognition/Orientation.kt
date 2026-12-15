package com.chesssnap.recognition

import com.chesssnap.core.Square

/**
 * Which way round the Board was read: where White's first rank sits in the picture.
 *
 * A photograph cannot settle it (ADR-0002), so the Recogniser proposes one and the owner can always
 * change it.
 */
enum class Orientation {

    /** White's first rank is along the bottom edge of the picture. */
    WHITE_AT_BOTTOM,

    /** White's first rank is along the top edge of the picture: it was read as Black sees it. */
    WHITE_AT_TOP,
}

/**
 * The square at [row], [col] of a board read in this orientation, where row 0 is the rank furthest
 * from the camera and column 0 the leftmost as the photo shows them.
 *
 * A read is not a position until its cells are named: this is the one place the naming happens, so a
 * board seen from the Black side is the same photo with every square turned half a turn.
 */
fun Orientation.squareAt(row: Int, col: Int): Square = when (this) {
    Orientation.WHITE_AT_BOTTOM -> Square(file = col, rank = 7 - row)
    Orientation.WHITE_AT_TOP -> Square(file = 7 - col, rank = row)
}

/**
 * [this] square as the board names it when turned half a turn: the square it is when the board is
 * seen from the other side.
 *
 * A half turn is the whole of what choosing the other reading does (ADR-0009), so a board read from
 * the Black side, an Orientation the owner changes, and a piece the photo held in one corner all move
 * through this one function. It is an involution: turning a square twice is the square itself.
 */
fun Square.turned(): Square = Square(file = 7 - file, rank = 7 - rank)
