package com.chesssnap.scan

import com.chesssnap.core.IllegalPositionWarnings
import com.chesssnap.core.Piece
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.ReadSquare
import com.chesssnap.recognition.RecognitionResult

/** [this] orientation the other way round: White's first rank on the opposite side of the picture. */
val Orientation.other: Orientation
    get() = when (this) {
        Orientation.WHITE_AT_BOTTOM -> Orientation.WHITE_AT_TOP
        Orientation.WHITE_AT_TOP -> Orientation.WHITE_AT_BOTTOM
    }

/**
 * [board] read the way round [orientation] says: the same square of the photo keeps the same piece,
 * and only the algebraic names change, because a board seen from the other side has the other
 * colour's first rank at the bottom.
 *
 * This is what rotate and flip do on Confirm, and what makes "Use board" hand on a different board.
 */
fun RecognitionResult.BoardRead.turnedTo(orientation: Orientation): RecognitionResult.BoardRead {
    if (orientation == this.orientation) return this

    return copy(
        squares = squares.mapKeys { (square, _) -> square.turned() },
        orientation = orientation,
    )
}

/** The square [this] is called when the board is turned half a turn. */
private fun Square.turned(): Square = Square(file = 7 - file, rank = 7 - rank)

/**
 * The board Confirm proposes for [board]: White at the bottom of the picture, and silently turned the
 * other way round when that reading puts a pawn on a back rank.
 *
 * A pawn on a back rank is impossible in a real game (ADR-0002), so a reading that produces one is
 * almost certainly the photo taken from the other side; the owner can always overrule the proposal
 * with rotate and flip, and does not need to be told about a guess that was corrected.
 */
fun proposedBoard(board: RecognitionResult.BoardRead): RecognitionResult.BoardRead {
    val whiteAtBottom = board.turnedTo(Orientation.WHITE_AT_BOTTOM)
    val pawnOnBackRank = IllegalPositionWarnings.backRankPawns(whiteAtBottom.squares.pieces()).isNotEmpty()

    return if (pawnOnBackRank) board.turnedTo(Orientation.WHITE_AT_TOP) else whiteAtBottom
}

/** The pieces of a Board Read, without the Confidences: what the rules of chess need to know. */
private fun Map<Square, ReadSquare>.pieces(): Map<Square, Piece> =
    mapNotNull { (square, read) -> read.piece?.let { square to it } }.toMap()
