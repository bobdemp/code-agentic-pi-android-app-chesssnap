package com.chesssnap.ui

import androidx.compose.ui.geometry.Offset
import com.chesssnap.core.Piece
import com.chesssnap.core.Square
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.UnclearSquares

/**
 * One square of a Board Read as Confirm's photo overlay draws it: the piece the read put there (or
 * none), whether the read should be checked there, and where the ghost goes.
 *
 * [centre] and [side] are in the pixels of the box the photo is drawn in, and are worked out from the
 * read's own Outline and Orientation: the ghost of a square is the cell the Recogniser read it from,
 * so the overlay can never disagree with the grid drawn next to it.
 */
internal data class GhostSquare(
    val square: Square,
    val piece: Piece?,
    val unclear: Boolean,
    val centre: Offset,
    val side: Float,
)

/**
 * The tag a drawn ghost piece carries, so a screen test can see what the read put on the photo. It is
 * for the tests and is never announced: the square's own words are what a screen reader hears.
 */
internal fun ghostPieceTag(square: Square): String = "ghost-piece-${square.name}"

/**
 * The 64 squares of [board] placed on [photo]: one ghost per square of the read, at the centre of the
 * cell its square was read from and no wider than that cell's narrowest side, so a ghost reads as the
 * square's own rather than its neighbour's.
 *
 * The squares are in the order the grid shows them, top row first, which is the order the overlay
 * composes them in and a screen reader reads them.
 */
internal fun ghostSquares(board: RecognitionResult.BoardRead, photo: PhotoRect): List<GhostSquare> {
    val unclear = UnclearSquares.of(board.squares).toSet()

    return buildList {
        for (row in 0..7) {
            for (column in 0..7) {
                val square = squareAt(row = row, column = column, orientation = board.orientation)
                val read = board.squares.getValue(square)
                val cell = cellCorners(board.quad, row, column).map { photo.onPhoto(it) }

                add(
                    GhostSquare(
                        square = square,
                        piece = read.piece,
                        unclear = square in unclear,
                        centre = centreOf(cell),
                        side = cell.indices.minOf { index ->
                            (cell[(index + 1) % cell.size] - cell[index]).getDistance()
                        },
                    ),
                )
            }
        }
    }
}

/** The middle of a cell: the average of its four corners as they were drawn. */
private fun centreOf(cell: List<Offset>): Offset = Offset(
    x = cell.map { it.x }.average().toFloat(),
    y = cell.map { it.y }.average().toFloat(),
)

/**
 * The four corners of the cell at [row], [column] of the grid drawn over [quad], in the same photo
 * fractions the quad is given in, going round the cell from its top left.
 *
 * A cell is the part of the board between four drawn grid lines, so its corners are where those lines
 * meet: the same division of the board through its perspective that [boardGridLines] uses, which is the one
 * the Recogniser read the square from.
 */
private fun cellCorners(quad: BoardQuad, row: Int, column: Int): List<PhotoPoint> {
    val left = column.toFloat() / SQUARES_PER_SIDE
    val right = (column + 1).toFloat() / SQUARES_PER_SIDE
    val top = row.toFloat() / SQUARES_PER_SIDE
    val bottom = (row + 1).toFloat() / SQUARES_PER_SIDE

    return listOf(
        pointInQuad(quad, across = left, down = top),
        pointInQuad(quad, across = right, down = top),
        pointInQuad(quad, across = right, down = bottom),
        pointInQuad(quad, across = left, down = bottom),
    )
}
