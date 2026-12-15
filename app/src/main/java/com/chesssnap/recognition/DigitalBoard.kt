package com.chesssnap.recognition

import kotlin.math.abs
import org.opencv.core.Mat
import org.opencv.core.Rect

/**
 * How far a board's corners may sit from the rectangle they would make and still be read flat and
 * upright, as a share of the board's own width or height.
 *
 * Measured, like the geometry's other floors (ADR-0017). The boards that are flat — a drawn Digital
 * board, and the overhead fixture — measure under 0.4%, because the grid refinement lands within a
 * couple of pixels of the squares; the five fixtures photographed at a low angle measure 6.1–6.6%,
 * because the playing surface is a trapezoid. A floor of 2% sits between the two with more than a
 * factor of three either side, so neither a refinement's two pixels nor a camera held at an angle by
 * mistake crosses it.
 */
private const val UPRIGHT_TOLERANCE = 0.02

/**
 * Whether this outline is a board seen square-on: a rectangle whose sides run with the picture's edges.
 *
 * The Recogniser cannot be told what a Scan is — no Scan carries a kind and no Board Read carries its
 * provenance (ADR-0007) — so this is the one thing the picture can say. A board photographed at an angle
 * shows its playing surface as a trapezoid; a board drawn by an app, or photographed from directly
 * above it, shows a rectangle. Both of those need neither the perspective correction nor the overlap
 * handling a photographed board's path runs, so both are read by their exact cells ([DigitalBoardCells]).
 */
internal fun PixelQuad.isFlatAndUpright(): Boolean {
    // The board's own width and height, each the average of the two sides that run along it.
    val width = ((topRight.x - topLeft.x) + (bottomRight.x - bottomLeft.x)) / 2
    val height = ((bottomLeft.y - topLeft.y) + (bottomRight.y - topRight.y)) / 2
    if (width <= 0.0 || height <= 0.0) return false

    // Each side's two ends have to be level with each other: a top or bottom edge that rises, or a left
    // or right edge that leans, is a board whose squares are not the picture's own cells.
    return abs(topLeft.y - topRight.y) <= UPRIGHT_TOLERANCE * height &&
        abs(bottomLeft.y - bottomRight.y) <= UPRIGHT_TOLERANCE * height &&
        abs(topLeft.x - bottomLeft.x) <= UPRIGHT_TOLERANCE * width &&
        abs(topRight.x - bottomRight.x) <= UPRIGHT_TOLERANCE * width
}

/**
 * A Digital board's 64 cells, cut exactly from the picture it was drawn in — the Recogniser's second
 * path (ADR-0017).
 *
 * The board is flat and upright, so there is no perspective to correct and no piece rising over its
 * square: a cell is the square the board's own rectangle divides into, and the piece a square holds is
 * inside that square. Nothing is warped and nothing is resampled; the occupancy classifier is still
 * handed the two-square crop it was published with, because that crop is the classifier's input rather
 * than the physical path's perspective, and both crops are the picture's own pixels. Where the picture
 * ends — a screenshot whose board fills it — a crop holds what there is and nothing is invented.
 */
internal class DigitalBoardCells(image: Mat, quad: PixelQuad) : BoardCrops {

    private val rgb: Mat = rgbOf(image)
    private val left: Double
    private val top: Double
    private val cellWidth: Double
    private val cellHeight: Double

    init {
        // The outline is a rectangle square with the picture, so opposite sides agree on where the
        // board's edge is: their average is that edge, to within the refinement's own pixel.
        left = (quad.topLeft.x + quad.bottomLeft.x) / 2.0
        top = (quad.topLeft.y + quad.topRight.y) / 2.0
        val right = (quad.topRight.x + quad.bottomRight.x) / 2.0
        val bottom = (quad.bottomLeft.y + quad.bottomRight.y) / 2.0
        cellWidth = (right - left) / CELLS
        cellHeight = (bottom - top) / CELLS
    }

    override fun occupancyCrop(row: Int, col: Int): Mat =
        region(col - 0.5, row - 0.5, col + 1.5, row + 1.5)

    override fun pieceCrop(row: Int, col: Int): Mat =
        region(col.toDouble(), row.toDouble(), col + 1.0, row + 1.0)

    override fun close() {
        rgb.release()
    }

    /** The pixels between four cell boundaries of the board, held on the picture and never outside it. */
    private fun region(leftCell: Double, topCell: Double, rightCell: Double, bottomCell: Double): Mat {
        val x0 = pixel(left + leftCell * cellWidth).coerceIn(0, rgb.cols() - 1)
        val y0 = pixel(top + topCell * cellHeight).coerceIn(0, rgb.rows() - 1)
        val x1 = pixel(left + rightCell * cellWidth).coerceIn(x0 + 1, rgb.cols())
        val y1 = pixel(top + bottomCell * cellHeight).coerceIn(y0 + 1, rgb.rows())
        return rgb.submat(Rect(x0, y0, x1 - x0, y1 - y0))
    }

    /** A cell boundary as the picture's own pixel: two neighbours share an edge, so the cells tile. */
    private fun pixel(value: Double): Int = Math.rint(value).toInt()

    private companion object {
        const val CELLS = 8
    }
}
