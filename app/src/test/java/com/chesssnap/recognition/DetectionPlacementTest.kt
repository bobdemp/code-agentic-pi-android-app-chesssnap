package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.opencv.core.Point

/**
 * A detector's boxes becoming a Board Read's squares: the Outline's homography decides which square a piece
 * stands on, and what the read is sure of.
 *
 * The Outlines here are synthetic — a square board a tenth of the way into a thousand-pixel photo, and a
 * trapezoid for a board seen at an angle — because placement is a pure function of the boxes and the
 * Outline, and a placement bug must be findable without a model, a photograph or a score (the issue's own
 * reason for testing it here). Every expectation names a square by its algebraic name and works it out from
 * the geometry, so nothing in this file is derived by running the code it checks.
 *
 * The board runs from (100, 100) to (900, 900), so one square is a hundred pixels each way: column 0 is the
 * leftmost, row 0 the farthest from the camera, and the read proposes [Orientation.WHITE_AT_BOTTOM], which
 * puts row 0 on rank 8.
 */
class DetectionPlacementTest {

    @Test
    fun `a box wholly inside a square puts its piece on that square`() {
        val placed = place(detection(whitePawn, score = 0.9f, centreX = 150f, centreY = 150f))

        assertEquals(64, placed.size, "a Board Read holds every square")
        assertEquals(ReadSquare(piece = whitePawn, confidence = Confidence(0.9f)), placed[Square.of("a8")])
        assertEquals(ReadSquare(piece = null, confidence = Confidence(1f)), placed[Square.of("h1")])
    }

    @Test
    fun `every piece the detector found gets its own square`() {
        val placed = place(
            detection(whitePawn, score = 0.9f, centreX = 150f, centreY = 150f),
            detection(blackQueen, score = 0.8f, centreX = 850f, centreY = 850f),
        )

        assertEquals(whitePawn, placed[Square.of("a8")]?.piece)
        assertEquals(blackQueen, placed[Square.of("h1")]?.piece)
        assertEquals(62, placed.values.count { it.piece == null })
    }

    @Test
    fun `a tall box is placed on the square its base stands on, not the one its body leans over`() {
        // Body over row 1, base at y = 390, which is row 2's.
        val placed = place(detection(whitePawn, score = 0.8f, centreX = 450f, centreY = 240f, height = 300f))

        assertEquals(whitePawn, placed[Square.of("d6")]?.piece)
        assertNull(placed[Square.of("d7")]?.piece, "the square the body leans over stays empty")
    }

    @Test
    fun `a box whose base leaves the board is placed by its centre instead`() {
        // The base is at y = 910, past the board's bottom edge; the centre is still on it.
        val placed = place(detection(blackQueen, score = 0.7f, centreX = 450f, centreY = 880f, height = 60f))

        assertEquals(blackQueen, placed[Square.of("d1")]?.piece)
    }

    @Test
    fun `two boxes in one square leave the higher score's piece and an Unclear square`() {
        val surest = detection(whitePawn, score = 0.9f, centreX = 150f, centreY = 150f)
        val also = detection(blackQueen, score = 0.6f, centreX = 160f, centreY = 160f)

        val placed = place(surest, also)

        assertEquals(place(also, surest), placed, "which box the detector listed first does not decide the square")
        assertEquals(whitePawn, placed[Square.of("a8")]?.piece, "the higher-scoring box wins")
        assertTrue(
            placed.getValue(Square.of("a8")).confidence.value < UnclearSquares.UNCLEAR_BELOW.value,
            "a square two boxes landed in is a guess, whatever its winner scored",
        )
        assertEquals(listOf(Square.of("a8")), UnclearSquares.of(placed))
    }

    @Test
    fun `a box wholly outside the Outline is ignored`() {
        // A piece the detector found beside the board: every corner of the box is off it.
        val placed = place(detection(whitePawn, score = 0.9f, centreX = 50f, centreY = 500f))

        assertNull(placed[Square.of("a5")]?.piece, "nothing stands on the nearest square")
        assertNull(placed[Square.of("a4")]?.piece)
        assertEquals(64, placed.values.count { it.piece == null })
    }

    @Test
    fun `an empty board is 64 empty squares, each one certain`() {
        val placed = place()

        assertEquals(64, placed.size)
        assertTrue(placed.values.all { it.piece == null })
        assertTrue(placed.values.all { it.confidence == Confidence(1f) }, "an empty square is read with certainty")
    }

    @Test
    fun `a piece carries its detection's score, and one below half is Unclear`() {
        val placed = place(detection(whitePawn, score = 0.3f, centreX = 150f, centreY = 150f))

        assertEquals(Confidence(0.3f), placed.getValue(Square.of("a8")).confidence)
        assertEquals(Confidence(1f), placed.getValue(Square.of("h1")).confidence)
        assertEquals(listOf(Square.of("a8")), UnclearSquares.of(placed))
    }

    @Test
    fun `the Outline's homography places a piece on a board seen at an angle`() {
        // A board whose far edge is only a hundred pixels wide: a piece just inside its top-left corner is
        // on the a-file, where a board divided by the photo's full width would put it on the d-file.
        val trapezoid = PixelQuad(
            topLeft = Point(450.0, 100.0),
            topRight = Point(550.0, 100.0),
            bottomRight = Point(900.0, 900.0),
            bottomLeft = Point(100.0, 900.0),
        )

        val placed = DetectionPlacement.place(
            listOf(detection(whitePawn, score = 0.9f, centreX = 452f, centreY = 100f, width = 4f, height = 4f)),
            trapezoid,
        )

        assertEquals(whitePawn, placed[Square.of("a8")]?.piece)
        assertEquals(64, placed.size)
    }

    /** A board read from [detections] inside the thousand-pixel photo's own board. */
    private fun place(vararg detections: Detection): Map<Square, ReadSquare> {
        DesktopOpenCv.load()
        return DetectionPlacement.place(detections.toList(), BOARD)
    }

    private fun detection(
        piece: Piece,
        score: Float,
        centreX: Float,
        centreY: Float,
        width: Float = 20f,
        height: Float = 20f,
    ): Detection = Detection(
        box = DetectionBox(centreX = centreX, centreY = centreY, width = width, height = height),
        piece = piece,
        score = Confidence(score),
    )

    private companion object {
        /** The board in the thousand-pixel photo: a square a tenth of the way in, a hundred pixels a cell. */
        val BOARD = PixelQuad(
            topLeft = Point(100.0, 100.0),
            topRight = Point(900.0, 100.0),
            bottomRight = Point(900.0, 900.0),
            bottomLeft = Point(100.0, 900.0),
        )

        val whitePawn = Piece(Color.WHITE, PieceType.PAWN)
        val blackQueen = Piece(Color.BLACK, PieceType.QUEEN)
    }
}
