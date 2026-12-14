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
        add(
            GridLine(
                from = pointInQuad(quad, across = along, down = 0f),
                to = pointInQuad(quad, across = along, down = 1f),
            ),
        )
    }
    for (division in 0..SQUARES_PER_SIDE) {
        val along = division.toFloat() / SQUARES_PER_SIDE
        add(
            GridLine(
                from = pointInQuad(quad, across = 0f, down = along),
                to = pointInQuad(quad, across = 1f, down = along),
            ),
        )
    }
}

/**
 * The point [across] the way along the board and [down] it, as a fraction of the photo.
 *
 * Both ways are interpolated along the quad's own edges, so a point lands where the grid line for one
 * fraction crosses the grid line for the other. The grid, the cells the ghosts stand in and anything
 * else the overlay places on the board are all read off this one mapping.
 */
internal fun pointInQuad(quad: BoardQuad, across: Float, down: Float): PhotoPoint = lerp(
    from = lerp(from = quad.topLeft, to = quad.topRight, along = across),
    to = lerp(from = quad.bottomLeft, to = quad.bottomRight, along = across),
    along = down,
)

/** A chessboard is 8 by 8: nine grid lines each way, counting the board's own edges. */
internal const val SQUARES_PER_SIDE = 8

/** The point [along] the way from [from] to [to]. */
internal fun lerp(from: PhotoPoint, to: PhotoPoint, along: Float): PhotoPoint = PhotoPoint(
    x = from.x + (to.x - from.x) * along,
    y = from.y + (to.y - from.y) * along,
)
