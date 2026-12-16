package com.chesssnap.recognition

import com.chesssnap.core.Square
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc

/**
 * A detector's boxes becoming a Board Read's squares: where each piece stands, and how sure the read is.
 *
 * The Outline is the geometry's whole say in a read (ADR-0016): its four corners in the photo are mapped onto
 * the board's own coordinates, eight squares by eight, and every detection is carried through that
 * homography — the same projective map the warp applies — so a board seen at an angle places its pieces as
 * well as a flat one. Nothing here looks at the photo: a box is already in the photo's pixels and the squares
 * are the board's, so placement is a function of the boxes and the Outline and can be tested without either.
 *
 * A piece stands on the square its base stands on, not the square its body leans over: a tall piece's box
 * covers the rank in front of it, and its middle is above the square it occupies. So the box's bottom-centre
 * decides the square. A box that reaches past the board's edge — the piece in the corner of the photograph,
 * whose box runs off the playing surface — has a base that maps outside the board and no square to stand on,
 * and its centre decides instead rather than the piece being lost or put on the nearest square. A box whose
 * every corner is off the board is a piece the board does not have, and is ignored.
 *
 * Two boxes in one square cannot both be right: the higher-scoring one names the piece, and the square's
 * Confidence says the read is a guess between them, so it is an [UnclearSquares] square. A square no box
 * landed on is empty, and an empty square is read with certainty — Confidence is the read's certainty about
 * the square, and nothing in the photo disagrees with the square being empty (ADR-0007, #62).
 */
internal object DetectionPlacement {

    /**
     * The 64 squares of the board [outline] surrounds, from the [detections] in the photo's pixels.
     *
     * The squares are named as every other read names them: [Orientation.WHITE_AT_BOTTOM], row 0 being the
     * rank furthest from the camera, so the owner's Confirm screen can turn the board as it always can.
     */
    fun place(detections: List<Detection>, outline: PixelQuad): Map<Square, ReadSquare> {
        val homography = homographyOf(outline)
        try {
            val cells = arrayOfNulls<Placed>(CELLS * CELLS)
            for (detection in detections) {
                placeIn(detection, homography, cells)
            }
            return squaresOf(cells)
        } finally {
            homography.release()
        }
    }

    /**
     * [detection] in the cell its piece's base stands on, or in the cell its centre stands on when the base
     * leaves the board; or nowhere, when the box is not over the board at all.
     */
    private fun placeIn(detection: Detection, homography: Mat, cells: Array<Placed?>) {
        val box = detection.box
        val onBoard = project(box.corners + listOf(box.bottomCentre, box.centre), homography)
        // A piece's box is smaller than the board it stands on, so a box with no corner on the board is a box
        // beside it: something the detector found that the board does not have.
        if (onBoard.take(BOX_CORNERS).none { it.isOnBoard }) return

        val base = onBoard[BOX_CORNERS]
        val standing = if (base.isOnBoard) base else onBoard[BOX_CORNERS + 1]
        if (!standing.isOnBoard) return

        val cell = cellOf(standing)
        val existing = cells[cell]
        cells[cell] = when {
            existing == null -> Placed(detection, contested = false)
            // The higher-scoring box wins; either way the square is now a guess between two readings.
            detection.score.value > existing.detection.score.value -> Placed(detection, contested = true)
            else -> existing.copy(contested = true)
        }
    }

    /** The cell of a point [isOnBoard] has already said stands on the board. */
    private fun cellOf(point: Point): Int = point.y.toInt() * CELLS + point.x.toInt()

    /** The 64 squares of a read in board order, each with the piece a box put there or with nothing. */
    private fun squaresOf(cells: Array<Placed?>): Map<Square, ReadSquare> =
        cells.indices.associate { index ->
            val square = Orientation.WHITE_AT_BOTTOM.squareAt(row = index / CELLS, col = index % CELLS)
            val placed = cells[index]
            square to ReadSquare(
                piece = placed?.detection?.piece,
                confidence = placed?.confidence ?: EMPTY_CONFIDENCE,
            )
        }

    /** The photo's pixels to the board's coordinates, eight squares by eight, as the warp maps them. */
    private fun homographyOf(outline: PixelQuad): Mat {
        val photo = outline.toMatOfPoint2f()
        val board = MatOfPoint2f(*BOARD_CORNERS)
        try {
            return Imgproc.getPerspectiveTransform(photo, board)
        } finally {
            photo.release()
            board.release()
        }
    }

    /** [points] in the board's coordinates, in the order they were given. */
    private fun project(points: List<Point>, homography: Mat): List<Point> {
        val source = Mat(points.size, 1, CvType.CV_32FC2)
        val projected = Mat(points.size, 1, CvType.CV_32FC2)
        try {
            val coordinates = FloatArray(points.size * 2)
            points.forEachIndexed { index, point ->
                coordinates[index * 2] = point.x.toFloat()
                coordinates[index * 2 + 1] = point.y.toFloat()
            }
            source.put(0, 0, coordinates)
            Core.perspectiveTransform(source, projected, homography)
            val mapped = FloatArray(points.size * 2)
            projected.get(0, 0, mapped)
            return points.indices.map { index ->
                Point(mapped[index * 2].toDouble(), mapped[index * 2 + 1].toDouble())
            }
        } finally {
            source.release()
            projected.release()
        }
    }

    /** Whether a point in the board's coordinates stands on a square of it. */
    private val Point.isOnBoard: Boolean
        get() = x >= 0.0 && y >= 0.0 && x < CELLS && y < CELLS

    /** One cell's occupant, and whether a second box landed in the same cell. */
    private data class Placed(val detection: Detection, val contested: Boolean) {

        /**
         * The square's Confidence: the detection's score, except in a square two boxes landed in, which
         * keeps only a quarter of its winner's score.
         *
         * A square's Confidence is what the read is certain of about that square, and a square two boxes
         * landed in is a guess between two pieces: the winner's score is how sure the detector was of one of
         * them, not of the square, and it is one of two boxes (a half) naming one of two pieces (a half
         * again). So the contested square keeps a quarter of it — which is below half for any score a
         * detector can give, and the square is Unclear, as a square two boxes landed in must be. A square
         * only one box landed in keeps the detection's score exactly: nothing about it is a guess.
         */
        val confidence: Confidence
            get() = if (contested) Confidence(detection.score.value * CONTESTED_SHARE) else detection.score
    }

    private const val CELLS = 8

    /** Four corners of a box, before its base and centre follow them through the homography. */
    private const val BOX_CORNERS = 4

    /** An empty square is read with certainty: nothing in the photo disagrees with its being empty. */
    val EMPTY_CONFIDENCE: Confidence = Confidence(1f)

    /** What a square two boxes landed in keeps of its winner's score: a guess, never half a reading. */
    private const val CONTESTED_SHARE = 0.25f

    /** The board's own corners in board coordinates: eight squares by eight. */
    private val BOARD_CORNERS = arrayOf(
        Point(0.0, 0.0),
        Point(CELLS.toDouble(), 0.0),
        Point(CELLS.toDouble(), CELLS.toDouble()),
        Point(0.0, CELLS.toDouble()),
    )
}
