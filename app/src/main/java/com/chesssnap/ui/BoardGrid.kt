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
 * The board is divided the way the Recogniser divides it: through the same perspective the photo shows,
 * not by interpolating along the quad's edges. That is the whole difference between a grid that lands on
 * the squares a Board Read was taken from and one that only looks as though it does — on a board
 * photographed at an angle, half way along the photo is not half way along the board, and a grid drawn
 * that way would imply a shift towards one end that the read does not have. The grid, the cells the
 * ghosts stand in and anything else the overlay places on the board are all read off this one mapping.
 */
internal fun pointInQuad(quad: BoardQuad, across: Float, down: Float): PhotoPoint =
    quad.perspective().at(across, down)

/**
 * The perspective that carries the unit square onto a [BoardQuad].
 *
 * A homography is what a photograph of a flat board is, so the board's own coordinates — [across] and
 * [down], each `0..1` over the playing surface — go to the photo through one and only one of these. The
 * nine numbers are Heckbert's closed form for the square-to-quad projectivity (`Fundamentals of Texture
 * Mapping and Image Warping`, 1989): arithmetic rather than a solve, and degenerate cases pay for
 * nothing, because a quad whose opposite edges are parallel has no perspective term at all.
 */
private class BoardPerspective(quad: BoardQuad) {

    private val a: Double
    private val b: Double
    private val c: Double
    private val d: Double
    private val e: Double
    private val f: Double
    private val g: Double
    private val h: Double

    init {
        val x0 = quad.topLeft.x.toDouble()
        val y0 = quad.topLeft.y.toDouble()
        val x1 = quad.topRight.x.toDouble()
        val y1 = quad.topRight.y.toDouble()
        val x2 = quad.bottomRight.x.toDouble()
        val y2 = quad.bottomRight.y.toDouble()
        val x3 = quad.bottomLeft.x.toDouble()
        val y3 = quad.bottomLeft.y.toDouble()

        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val dy3 = y0 - y1 + y2 - y3

        val denominator = dx1 * dy2 - dx2 * dy1
        if ((dx3 == 0.0 && dy3 == 0.0) || denominator == 0.0) {
            // A parallelogram, or an outline with no perspective in it: the board is seen square-on, and
            // there is no vanishing point to divide by.
            a = x1 - x0
            b = x3 - x0
            c = x0
            d = y1 - y0
            e = y3 - y0
            f = y0
            g = 0.0
            h = 0.0
        } else {
            g = (dx3 * dy2 - dx2 * dy3) / denominator
            h = (dx1 * dy3 - dx3 * dy1) / denominator
            a = x1 - x0 + g * x1
            b = x3 - x0 + h * x3
            c = x0
            d = y1 - y0 + g * y1
            e = y3 - y0 + h * y3
            f = y0
        }
    }

    /** The point [across] and [down] the board, in the same units the quad's corners are in. */
    fun at(across: Float, down: Float): PhotoPoint {
        val u = across.toDouble()
        val v = down.toDouble()
        val w = g * u + h * v + 1.0
        return PhotoPoint(
            x = ((a * u + b * v + c) / w).toFloat(),
            y = ((d * u + e * v + f) / w).toFloat(),
        )
    }
}

/** The unique perspective that carries the unit square onto this outline. */
private fun BoardQuad.perspective(): BoardPerspective = BoardPerspective(this)

/** A chessboard is 8 by 8: nine grid lines each way, counting the board's own edges. */
internal const val SQUARES_PER_SIDE = 8
