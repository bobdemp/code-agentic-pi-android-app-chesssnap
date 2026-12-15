package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/**
 * The Recogniser's second path, as the geometry sees it (ADR-0017).
 *
 * A Digital board is flat, upright and exactly eight by eight, so nothing about it needs the perspective
 * correction or the overlap handling a photographed board's path runs. Which board is one is decided
 * from its outline alone: whether the outline is a rectangle square with the picture, and where the 64
 * exact cells of such a board are. Both are geometry — what `BoardGeometryTest` pins the physical piece
 * crop's above-margin at — because neither a crop nor the outline's squareness can be seen through the
 * classifiers at the seam.
 */
class DigitalBoardTest {

    @Test
    fun `a flat upright outline is a Digital board and a photographed one is not`() {
        // A board drawn square-on: its corners are one rectangle.
        val drawn = PixelQuad(
            topLeft = Point(60.0, 60.0),
            topRight = Point(720.0, 60.0),
            bottomRight = Point(720.0, 720.0),
            bottomLeft = Point(60.0, 720.0),
        )
        assertTrue(drawn.isFlatAndUpright(), "a board drawn square-on is flat and upright")

        // The same board seen from an angle: the near edge is longer than the far one, so its sides do
        // not stand square with the picture and its cells are trapezoids rather than squares.
        val photographed = PixelQuad(
            topLeft = Point(160.0, 150.0),
            topRight = Point(760.0, 152.0),
            bottomRight = Point(850.0, 860.0),
            bottomLeft = Point(110.0, 858.0),
        )
        assertFalse(photographed.isFlatAndUpright(), "a board seen from an angle is not")
    }

    @Test
    fun `the fixture photographs take the physical path wherever the camera stood at an angle`() {
        // The overhead fixture is the one board the camera looked down on from directly above: no
        // perspective to correct. The other five were taken at a low angle, where the playing surface is
        // a trapezoid.
        DesktopOpenCv.load()
        val overheadFixtures = setOf("01-top-view.jpg")
        for (fixture in SpikeFixtures.all) {
            val image = Imgcodecs.imread(fixture.file.absolutePath)
            try {
                val quad = assertNotNull(
                    (BoardGeometry.findBoard(image) as? BoardSearch.Found)?.quad,
                    "${fixture.name} is a board the geometry finds",
                )
                val squareOn = fixture.name in overheadFixtures
                assertEquals(
                    squareOn,
                    quad.isFlatAndUpright(),
                    "${fixture.name} is read by the exact-cell path: $squareOn",
                )
            } finally {
                image.release()
            }
        }
    }

    @Test
    fun `a Digital board's cells are cut exactly from the picture, with nothing above the cell`() {
        // A drawn board where every cell is one flat colour of its own: a crop that reached above its
        // square, or took in a neighbour, or was resampled onto a canvas, would not come back as that
        // one colour.
        val image = drawnCells(margin = MARGIN)
        val cells = DigitalBoardCells(image, boardQuad(margin = MARGIN))
        try {
            for (row in 0..7) {
                for (col in 0..7) {
                    val piece = cells.pieceCrop(row, col)
                    try {
                        assertEquals(
                            setOf(cellColour(row, col)),
                            coloursOf(piece),
                            "the piece crop of the cell at row $row, column $col",
                        )
                    } finally {
                        piece.release()
                    }
                }
            }

            // The occupancy classifier's published crop is two squares starting half a square before the
            // square: the square itself in the middle, half of each neighbour around it. On a Digital board
            // those are the picture's own cells rather than a warped copy of them, and the half square
            // beyond the board is the picture's own margin.
            val occupancy = cells.occupancyCrop(row = 3, col = 3)
            try {
                assertEquals(
                    (2..4).flatMap { row -> (2..4).map { col -> cellColour(row, col) } }.toSet(),
                    coloursOf(occupancy),
                    "the occupancy crop around the cell at row 3, column 3",
                )
            } finally {
                occupancy.release()
            }

            val corner = cells.occupancyCrop(row = 0, col = 0)
            try {
                assertEquals(
                    setOf(cellColour(0, 0), cellColour(0, 1), cellColour(1, 0), cellColour(1, 1), MARGIN_COLOUR),
                    coloursOf(corner),
                    "the occupancy crop of the corner cell, half of which is the margin around the board",
                )
            } finally {
                corner.release()
            }
        } finally {
            cells.close()
            image.release()
        }
    }

    @Test
    fun `a crop that leaves a picture whose board fills it holds the picture's pixels and nothing invented`() {
        // A screenshot whose board fills the frame: the corner cell's occupancy crop reaches half a cell
        // past the picture, and the crop is what there is rather than a border the app painted in.
        val image = drawnCells(margin = 0)
        val cells = DigitalBoardCells(image, boardQuad(margin = 0))
        try {
            val corner = cells.occupancyCrop(row = 0, col = 0)
            try {
                assertEquals(
                    setOf(cellColour(0, 0), cellColour(0, 1), cellColour(1, 0), cellColour(1, 1)),
                    coloursOf(corner),
                    "the occupancy crop of the corner cell of a board with no margin around it",
                )
            } finally {
                corner.release()
            }
        } finally {
            cells.close()
            image.release()
        }
    }

    /** A flat upright board on a light margin of [margin] px: 64 cells of 80 px, each one flat colour. */
    private fun drawnCells(margin: Int): Mat {
        val image = Mat(side(margin), side(margin), CvType.CV_8UC3, Scalar(240.0, 240.0, 240.0))
        for (row in 0..7) {
            for (col in 0..7) {
                val bgr = cellBgr(row, col)
                Imgproc.rectangle(
                    image,
                    Point((margin + col * CELL).toDouble(), (margin + row * CELL).toDouble()),
                    Point((margin + (col + 1) * CELL - 1).toDouble(), (margin + (row + 1) * CELL - 1).toDouble()),
                    Scalar(bgr[0].toDouble(), bgr[1].toDouble(), bgr[2].toDouble()),
                    Imgproc.FILLED,
                )
            }
        }
        return image
    }

    /** The drawn board's own rectangle, [margin] px in from the picture's edges. */
    private fun boardQuad(margin: Int): PixelQuad = PixelQuad(
        topLeft = Point(margin.toDouble(), margin.toDouble()),
        topRight = Point((margin + 8 * CELL).toDouble(), margin.toDouble()),
        bottomRight = Point((margin + 8 * CELL).toDouble(), (margin + 8 * CELL).toDouble()),
        bottomLeft = Point(margin.toDouble(), (margin + 8 * CELL).toDouble()),
    )

    private fun side(margin: Int): Int = margin * 2 + 8 * CELL

    /** The colour of one cell as the cells are read: red, green and blue, the way a crop carries them. */
    private fun cellColour(row: Int, col: Int): Int {
        val bgr = cellBgr(row, col)
        return (bgr[2] shl 16) or (bgr[1] shl 8) or bgr[0]
    }

    /** A cell's own colour, drawn in the picture's BGR: one per cell, so no two cells can be confused. */
    private fun cellBgr(row: Int, col: Int): IntArray {
        val index = row * 8 + col
        return intArrayOf(20 + index * 3, 40 + (63 - index) * 3, 10 + index)
    }

    /** Every colour [crop] holds, red, green and blue packed into one integer. */
    private fun coloursOf(crop: Mat): Set<Int> {
        val pixels = ByteArray(crop.rows() * crop.cols() * 3)
        crop.get(0, 0, pixels)
        return (pixels.indices step 3).map { index ->
            ((pixels[index].toInt() and 0xFF) shl 16) or
                ((pixels[index + 1].toInt() and 0xFF) shl 8) or
                (pixels[index + 2].toInt() and 0xFF)
        }.toSet()
    }

    private companion object {
        /** One square of the drawn board, in pixels. */
        const val CELL = 80

        /** The light margin a drawn Digital board has around it, in pixels. */
        const val MARGIN = 100

        /** That margin's colour, as a crop carries it. */
        const val MARGIN_COLOUR = (240 shl 16) or (240 shl 8) or 240
    }
}
