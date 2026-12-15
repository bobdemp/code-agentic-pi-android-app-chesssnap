package com.chesssnap.recognition

import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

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
    fun `an outline a corner model proposes is refined to the same board the search finds`() {
        // The model's corners are a seed, not an answer: the grid refinement still has to land on the
        // squares and the trust measures still have to believe it. A seed a few pixels off the fixture's
        // own corners is what the model gives, and the refined outline has to be the board's.
        DesktopOpenCv.load()
        val fixture = SpikeFixtures.all.first { it.name.startsWith("01-") }
        val image = Imgcodecs.imread(fixture.file.absolutePath)
        try {
            val recorded = SpikeFixtures.recordedQuad(fixture.path)
            val seeded = BoardQuad(
                topLeft = recorded.topLeft.copy(x = recorded.topLeft.x + 0.006f, y = recorded.topLeft.y - 0.004f),
                topRight = recorded.topRight.copy(x = recorded.topRight.x - 0.005f),
                bottomRight = recorded.bottomRight.copy(y = recorded.bottomRight.y + 0.006f),
                bottomLeft = recorded.bottomLeft.copy(x = recorded.bottomLeft.x + 0.003f),
            )
            val refined = BoardGeometry.refineOutline(image, seeded.asPixelQuad(image.width(), image.height()))
            val found = assertIs<BoardSearch.Found>(refined, "an outline on the board is refined to a board: $refined")
            val quad = found.quad.asBoardQuad(image.width(), image.height())
            for ((actual, expected) in corners(quad).zip(corners(recorded))) {
                assertTrue(
                    abs(actual.x - expected.x) < 0.01f && abs(actual.y - expected.y) < 0.01f,
                    "the refined outline's corner $actual is not the board's $expected",
                )
            }
        } finally {
            image.release()
        }
    }

    @Test
    fun `an outline on a board whose grid is lost is not a board the app believes`() {
        // The model is consulted before the classical search, and its outline still has to pass the same
        // two measures: a smeared board is a seed that refines to no grid, which is what sends the
        // Recogniser on to the classical fallback rather than reading the doubtful outline.
        DesktopOpenCv.load()
        val smeared = SpikePhotos.boardWithLostGrid()
        try {
            val recorded = SpikeFixtures.recordedQuad(SpikeFixtures.all.first { it.name.startsWith("05-") }.path)
            val seeded = recorded.asPixelQuad(smeared.width(), smeared.height())
            val lost = assertIs<BoardSearch.GridNotEstablished>(BoardGeometry.refineOutline(smeared, seeded))
            assertTrue(
                lost.contrast < BoardGeometry.MIN_CHECKER_CONTRAST,
                "the grid checked at ${lost.contrast}, so it is not the lost grid this test is about",
            )
        } finally {
            smeared.release()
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
    fun `a board's own squares are found inside the rail and the frame around them`() {
        // The playing surface of an ordinary photograph: the squares, a rail a square and a half wide
        // around them with the coordinates printed on it, and a table beyond that. Every one of the three
        // is a board-shaped quadrilateral, and the two outer ones cover more of the photo, so the search
        // has to land on the squares rather than on whichever is biggest or best first.
        DesktopOpenCv.load()
        val photo = syntheticBoard(railSquares = 1.5, tableSquares = 2.0)
        try {
            val found = assertIs<BoardSearch.Found>(
                BoardGeometry.findBoard(photo),
                "a photographed board is a board",
            )
            val quad = found.quad.asBoardQuad(photo.width(), photo.height())
            for ((corner, expected) in corners(quad).zip(corners(SYNTHETIC_SURFACE))) {
                assertTrue(
                    abs(corner.x - expected.x) < SYNTHETIC_TOLERANCE && abs(corner.y - expected.y) < SYNTHETIC_TOLERANCE,
                    "the outline found ${corner}, the playing surface's corner is $expected",
                )
            }
        } finally {
            photo.release()
        }
    }

    @Test
    fun `an outline the app cannot place is unreadable rather than read as it is`() {
        // `example_pics/ChessBoard1.jpeg`: the board's white surround merges with the table, so no
        // proposal is the playing surface and the best fit the search can make of the photo's own frame
        // stops short of the squares. That fit is a doubtful outline, and a doubtful outline is not a
        // Board Read: the owner is offered Adjust instead of a grid the app did not believe.
        DesktopOpenCv.load()
        val photo = Imgcodecs.imread(File(examplePictures, "ChessBoard1.jpeg").absolutePath)
        try {
            val doubtful = assertIs<BoardSearch.GridNotEstablished>(BoardGeometry.findBoard(photo))
            assertTrue(
                doubtful.contrast >= BoardGeometry.MIN_CHECKER_CONTRAST,
                "this photo's grid checks at ${doubtful.contrast}: it is the lines that give it away",
            )
            assertTrue(
                doubtful.tiling < BoardGeometry.MIN_LINE_TILING,
                "the grid's lines account for ${doubtful.tiling} of its region's edges, over the floor",
            )
        } finally {
            photo.release()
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

    /**
     * A photographed board, drawn: tan and brown squares with a rail around them and a table beyond.
     *
     * [railSquares] and [tableSquares] are how wide the rail and the table are, in squares, so a test can
     * put a frame the size of a whole photo around a board the size of the middle of it. The board's own
     * corners are [SYNTHETIC_SURFACE] whatever the two widths are, so the surface is the one thing the
     * search has to find.
     */
    private fun syntheticBoard(railSquares: Double, tableSquares: Double): Mat {
        val square = SYNTHETIC_SQUARE
        val rail = (railSquares * square).toInt()
        val table = (tableSquares * square).toInt()
        val side = 8 * square + 2 * (rail + table)
        val board = boardOrigin(square = square, rail = rail, table = table)
        val photo = Mat(Size(side.toDouble(), side.toDouble()), CvType.CV_8UC3, Scalar(120.0, 130.0, 140.0))
        // The rail: a light wood, which is what a real one is and what merges with a pale table.
        Imgproc.rectangle(
            photo,
            Point((board - rail).toDouble(), (board - rail).toDouble()),
            Point((board + 8 * square + rail).toDouble(), (board + 8 * square + rail).toDouble()),
            Scalar(200.0, 210.0, 220.0),
            Imgproc.FILLED,
        )
        for (row in 0..7) {
            for (col in 0..7) {
                val light = (row + col) % 2 == 0
                val colour = if (light) Scalar(150.0, 190.0, 230.0) else Scalar(90.0, 120.0, 150.0)
                Imgproc.rectangle(
                    photo,
                    Point((board + col * square).toDouble(), (board + row * square).toDouble()),
                    Point((board + (col + 1) * square - 1).toDouble(), (board + (row + 1) * square - 1).toDouble()),
                    colour,
                    Imgproc.FILLED,
                )
            }
        }
        return photo
    }

    /** Where a drawn board's playing surface starts, for a rail and table of the widths given. */
    private fun boardOrigin(square: Int, rail: Int, table: Int): Int = table + rail

    /** The playing surface's four corners in the drawn photo, as fractions of it. */
    private val SYNTHETIC_SURFACE: BoardQuad by lazy {
        val square = SYNTHETIC_SQUARE
        val rail = (1.5 * square).toInt()
        val table = (2.0 * square).toInt()
        val side = 8 * square + 2 * (rail + table)
        val start = boardOrigin(square, rail, table) / side.toFloat()
        val end = (boardOrigin(square, rail, table) + 8 * square) / side.toFloat()
        BoardQuad(
            topLeft = PhotoPoint(start, start),
            topRight = PhotoPoint(end, start),
            bottomRight = PhotoPoint(end, end),
            bottomLeft = PhotoPoint(start, end),
        )
    }

    private fun corners(quad: BoardQuad) = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)

    private val examplePictures: File
        get() = File(
            requireNotNull(System.getProperty("example.pics.dir")) { "example.pics.dir is set by :app's build" },
        )

    private companion object {
        /** How far a corner may be from the spike's recorded one: a hundredth of the photo. */
        const val RECORDED_QUAD_TOLERANCE = 0.01

        /** One square of a drawn board, in pixels. */
        const val SYNTHETIC_SQUARE = 100

        /** How far a corner of a drawn board's outline may be: an eighth of one of its squares. */
        const val SYNTHETIC_TOLERANCE = 0.012f
    }
}
