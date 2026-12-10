package com.chesssnap.ui

import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.PhotoPoint

/** One line of the board grid drawn over the photo, between two points given as photo fractions. */
data class GridLine(val from: PhotoPoint, val to: PhotoPoint)

/**
 * The 8×8 grid of the board in [quad]: [divisions] + 1 lines each way, so 18 for a chessboard.
 *
 * Each line runs between two opposite edges of the quad, interpolated along them, so the grid
 * follows the angle the board was photographed at instead of sitting square over a rectangle. The
 * lines are in photo fractions, the same units as the quad, so whoever draws them only has to scale
 * them to the photo as it is shown.
 */
internal fun boardGridLines(quad: BoardQuad): List<GridLine> = buildList {
    for (division in 0..SQUARES_PER_SIDE) {
        val along = division.toFloat() / SQUARES_PER_SIDE
        val top = lerp(quad.topLeft, quad.topRight, along)
        val bottom = lerp(quad.bottomLeft, quad.bottomRight, along)
        add(GridLine(from = top, to = bottom))
    }
    for (division in 0..SQUARES_PER_SIDE) {
        val along = division.toFloat() / SQUARES_PER_SIDE
        val left = lerp(quad.topLeft, quad.bottomLeft, along)
        val right = lerp(quad.topRight, quad.bottomRight, along)
        add(GridLine(from = left, to = right))
    }
}

/** A chessboard is 8 by 8: nine grid lines each way, counting the board's own edges. */
private const val SQUARES_PER_SIDE = 8

/** The point [along] the way from [from] to [to]. */
private fun lerp(from: PhotoPoint, to: PhotoPoint, along: Float): PhotoPoint = PhotoPoint(
    x = from.x + (to.x - from.x) * along,
    y = from.y + (to.y - from.y) * along,
)
