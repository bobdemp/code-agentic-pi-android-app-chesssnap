package com.chesssnap.recognition

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs

/**
 * The geometry the spike pinned, as the Recogniser now runs it.
 *
 * The fixture photographs carry the answer: the spike's recorded run detected a quad in each of them, and
 * finding the same quad says the port is the pinned pipeline rather than a lookalike. The two failures a
 * photo can have are pinned here too, because the app says different things about them and a caller
 * cannot tell them apart from "no Board Read".
 */
class BoardGeometryTest {

    @Test
    fun `every fixture is found where the spike's recorded run found it`() {
        DesktopOpenCv.load()

        for (fixture in SpikeFixtures.all) {
            val image = Imgcodecs.imread(fixture.file.absolutePath)
            try {
                val found = assertIs<BoardSearch.Found>(
                    BoardGeometry.findBoard(image),
                    "the spike found a board in ${fixture.name}",
                )
                assertTrue(
                    found.contrast >= BoardGeometry.MIN_CHECKER_CONTRAST,
                    "${fixture.name} checks at ${found.contrast}, under the floor",
                )

                val quad = found.quad.asBoardQuad(image.width(), image.height())
                val recorded = SpikeFixtures.recordedQuad(fixture.path)
                val ours = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
                val theirs = listOf(recorded.topLeft, recorded.topRight, recorded.bottomRight, recorded.bottomLeft)
                for (index in ours.indices) {
                    // Fractions of the photo, so the tolerance is a share of the photo, not a pixel count.
                    assertTrue(
                        abs(ours[index].x - theirs[index].x) < RECORDED_QUAD_TOLERANCE &&
                            abs(ours[index].y - theirs[index].y) < RECORDED_QUAD_TOLERANCE,
                        "${fixture.name} corner $index is ${ours[index]}, the spike recorded ${theirs[index]}",
                    )
                }
            } finally {
                image.release()
            }
        }
    }

    @Test
    fun `a photo with no board in it has no board`() {
        DesktopOpenCv.load()
        val table = SpikePhotos.table()
        try {
            assertEquals(BoardSearch.NoBoardFound, BoardGeometry.findBoard(table))
        } finally {
            table.release()
        }
    }

    @Test
    fun `a board whose grid cannot be made out keeps its outline and loses its grid`() {
        DesktopOpenCv.load()
        val smeared = SpikePhotos.boardWithLostGrid()
        try {
            // The outline survives, the squares do not: this is the photo Confirm's "retake from another
            // angle" is for, and the difference from "no board" the app has to say out loud.
            val lost = assertIs<BoardSearch.GridNotEstablished>(BoardGeometry.findBoard(smeared))
            assertTrue(
                lost.contrast < BoardGeometry.MIN_CHECKER_CONTRAST,
                "the grid checked at ${lost.contrast}, over the floor, so it is not a lost grid",
            )
        } finally {
            smeared.release()
        }
    }

    @Test
    fun `an outline comes back as the same four corners in the photo's pixels`() {
        // The inverse of asBoardQuad: an adjusted outline has to reach the warp as the corners that
        // were dragged, not as a rounded or reordered lookalike.
        val outline = BoardQuad(
            topLeft = PhotoPoint(0.125f, 0.09f),
            topRight = PhotoPoint(0.9f, 0.075f),
            bottomRight = PhotoPoint(0.91f, 0.89f),
            bottomLeft = PhotoPoint(0.11f, 0.9f),
        )

        val roundTripped = outline.asPixelQuad(width = 1600, height = 1474).asBoardQuad(1600, 1474)

        for ((expected, actual) in outline.corners.zip(roundTripped.corners)) {
            assertEquals(expected.x, actual.x, 1e-6f)
            assertEquals(expected.y, actual.y, 1e-6f)
        }
    }

    @Test
    fun `an outline's tilt is its far edge over its near edge`() {
        // The measured rule for how far above its square a piece is cropped (aboveMargin) reads this
        // ratio, so an outline the owner set has to measure the same way the geometry's own does.
        val overhead = BoardQuad(
            topLeft = PhotoPoint(0.1f, 0.1f),
            topRight = PhotoPoint(0.9f, 0.1f),
            bottomRight = PhotoPoint(0.9f, 0.9f),
            bottomLeft = PhotoPoint(0.1f, 0.9f),
        )
        val tilted = BoardQuad(
            topLeft = PhotoPoint(0.2f, 0.1f),
            topRight = PhotoPoint(0.8f, 0.1f),
            bottomRight = PhotoPoint(0.9f, 0.9f),
            bottomLeft = PhotoPoint(0.1f, 0.9f),
        )

        assertEquals(1.0, overhead.asPixelQuad(1600, 1200).tilt(), 1e-6)
        assertEquals(0.75, tilted.asPixelQuad(1600, 1200).tilt(), 1e-6)
        // The tilt drives the piece crop's above-margin exactly as a found board's does.
        assertEquals(1.0, BoardGeometry.aboveMargin(tilted.asPixelQuad(1600, 1200).tilt()), 1e-6)
    }

    @Test
    fun `the piece crop reaches above a far rank exactly as far as the spike measured`() {
        // The rule's endpoints: overhead gives a tenth of a square, and the low-angle shots the spike
        // measured (far/near 0.88) give a whole one, which is what recovered 14-19 pieces per shot.
        assertEquals(0.1, BoardGeometry.aboveMargin(1.0), 1e-9)
        assertEquals(1.0, BoardGeometry.aboveMargin(0.88), 1e-9)
        assertEquals(0.5, BoardGeometry.aboveMargin(0.95), 1e-9)
        // A ratio beyond the measured range is clamped rather than extrapolated.
        assertEquals(1.0, BoardGeometry.aboveMargin(0.5), 1e-9)
        assertEquals(0.1, BoardGeometry.aboveMargin(1.2), 1e-9)
    }

    @Test
    fun `four corners are ordered the way a board read names them`() {
        // The prototype's ordering: sums and differences pick out top-left, top-right, bottom-right and
        // bottom-left, so a quad from any contour order reads the board the right way up.
        val quad = orderCorners(
            listOf(
                Point(80.0, 90.0),
                Point(10.0, 10.0),
                Point(90.0, 20.0),
                Point(20.0, 80.0),
            ),
        )

        assertEquals(Point(10.0, 10.0).toString(), quad.topLeft.toString())
        assertEquals(Point(90.0, 20.0).toString(), quad.topRight.toString())
        assertEquals(Point(80.0, 90.0).toString(), quad.bottomRight.toString())
        assertEquals(Point(20.0, 80.0).toString(), quad.bottomLeft.toString())
    }

    @Test
    fun `corners come back as fractions of the photo, not as pixels`() {
        val quad = PixelQuad(
            topLeft = Point(0.0, 0.0),
            topRight = Point(640.0, 0.0),
            bottomRight = Point(640.0, 480.0),
            bottomLeft = Point(0.0, 480.0),
        )

        assertEquals(BoardQuad(PhotoPoint(0f, 0f), PhotoPoint(1f, 0f), PhotoPoint(1f, 1f), PhotoPoint(0f, 1f)),
            quad.asBoardQuad(width = 640, height = 480))
    }

    private companion object {
        /** How far a corner may be from the spike's recorded one: a hundredth of the photo. */
        const val RECORDED_QUAD_TOLERANCE = 0.01
    }
}
