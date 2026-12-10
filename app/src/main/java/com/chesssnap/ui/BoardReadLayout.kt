package com.chesssnap.ui

import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import androidx.compose.ui.geometry.Offset
import com.chesssnap.core.Square
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.squareAt
import kotlin.math.roundToInt

/**
 * The square drawn in [row] and [column] of a Board Read, laid out the way the board was read: row 0
 * is the top of the picture, column 0 its left edge.
 *
 * Read with White at the bottom, `a8` is top left; read with White at the top the board is shown the
 * other way round, so `h1` is.
 */
internal fun squareAt(row: Int, column: Int, orientation: Orientation): Square =
    orientation.squareAt(row = row, col = column)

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

/**
 * The square names along the top and bottom of a Board shown the way round [orientation] says, left to
 * right.
 *
 * The coordinates are read off the same [squareAt] the squares are laid out with, so a label cannot
 * name a file the square below it is not on.
 */
internal fun fileLabels(orientation: Orientation): List<String> =
    (0..7).map { column -> squareAt(row = 0, column = column, orientation = orientation).name[0].toString() }

/** The square names along the left and right of a Board shown the way round [orientation] says, top down. */
internal fun rankLabels(orientation: Orientation): List<String> =
    (0..7).map { row -> squareAt(row = row, column = 0, orientation = orientation).name[1].toString() }

/**
 * Where a piece dragged [drag] pixels from [from] lands, or `null` when it is dragged off the Board.
 *
 * A square is [squareSize] pixels across, and a drag that has not crossed half of one has not left the
 * square it started on. The Board is shown the way round [orientation] says, so the same finger
 * movement names a different square when the Board is turned: dragging towards the top of the screen is
 * towards Black's side when White is at the bottom, and towards White's when White is at the top.
 */
internal fun squareDraggedTo(
    from: Square,
    drag: Offset,
    squareSize: Float,
    orientation: Orientation,
): Square? {
    // Before the Board has been measured there is no square to measure a drag in, and the piece stays put.
    if (squareSize <= 0f) return from

    val columns = (drag.x / squareSize).roundToInt()
    val rows = (drag.y / squareSize).roundToInt()
    val whiteAtBottom = orientation == Orientation.WHITE_AT_BOTTOM
    val file = from.file + if (whiteAtBottom) columns else -columns
    val rank = from.rank + if (whiteAtBottom) -rows else rows

    if (file !in 0..7 || rank !in 0..7) return null
    return Square(file = file, rank = rank)
}
