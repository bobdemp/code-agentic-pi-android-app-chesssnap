package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The real recogniser, as the seam sees it: a [Scan] in, a [RecognitionResult] out.
 *
 * The fixture boards are the agreement. The spike measured what this pipeline reads on them (#6), so the
 * numbers asserted here are the spike's own, one per fixture: a change that reads less of a fixture than
 * the measured pipeline did is a regression, and the table is printed and written to
 * `build/recogniser/fixtures.md` so a reader can compare it with `tools/recogniser-spike/README.md`.
 *
 * The weights are committed (ADR-0010), so every test here runs on every machine: a checkout that has
 * lost them fails rather than quietly skipping the measurement. The tests that need no model — a photo
 * with no board, an unreadable grid, bytes no decoder can read — run whether or not it does.
 */
class RealBoardRecogniserTest {

    /** The real recogniser, on the desktop natives, with the weights this checkout has. */
    private fun recogniser(): RealBoardRecogniser {
        DesktopOpenCv.load()
        return RealBoardRecogniser(SpikeModels.require())
    }

    /**
     * A recogniser whose classifiers are never built.
     *
     * The outcome of a Scan is decided by the geometry, before a model is touched, which is why the two
     * failures can be pinned with no weights in hand at all.
     */
    private fun recogniserWithoutModels(): RealBoardRecogniser {
        DesktopOpenCv.load()
        return RealBoardRecogniser(RecogniserWeights(piece = ByteArray(0), occupancy = ByteArray(0)))
    }

    @Test
    fun `every fixture reads to a Board Read at the accuracy the spike measured`() {
        val reader = recogniser()
        try {
            readEveryFixture(reader)
        } finally {
            reader.close()
        }
    }

    private fun readEveryFixture(reader: RealBoardRecogniser) {
        val table = mutableListOf(
            "| Fixture | Squares | Pieces | Empty | Unclear | Read |",
            "|---|---|---|---|---|---|",
        )
        val totals = Totals()
        val latencies = mutableListOf<Long>()

        for (fixture in SpikeFixtures.all) {
            val started = System.nanoTime()
            val result = reader.recognise(Scan(fixture.file.readBytes()))
            val millis = (System.nanoTime() - started) / 1_000_000
            val read = assertIs<RecognitionResult.BoardRead>(result, "${fixture.name} was not read as a board")
            assertEquals(64, read.squares.size, "${fixture.name} read ${read.squares.size} squares")
            assertEquals(Orientation.WHITE_AT_BOTTOM, read.orientation)
            assertQuadInsidePhoto(read.quad, fixture.name)

            latencies += millis
            val scored = score(read, fixture, millis)
            totals.add(scored)
            val measured = MEASURED.getValue(fixture.name)
            assertTrue(
                scored.squares >= measured.squares,
                "${fixture.name} read ${scored.squares} squares; the spike measured ${measured.squares}",
            )
            assertTrue(
                scored.pieces >= measured.pieces,
                "${fixture.name} named ${scored.pieces} of ${scored.piecesOf} pieces; the spike measured " +
                    "${measured.pieces}",
            )
            assertTrue(
                scored.empty >= measured.empty,
                "${fixture.name} read ${scored.empty} of ${scored.emptyOf} empty squares; the spike measured " +
                    "${measured.empty}",
            )
            table += "| ${fixture.name} | ${scored.squares}/64 | ${scored.pieces}/${scored.piecesOf} | " +
                "${scored.empty}/${scored.emptyOf} | ${UnclearSquares.count(read.squares)} | ${scored.millis} ms |"
        }

        table += ""
        table += "| Measured here | Squares | Pieces | Empty | Median read |"
        table += "|---|---|---|---|---|"
        table += "| $SPIKE_PIPELINE vs the spike's ${totals.squaresOf}/${totals.piecesOf} pieces | " +
            "${totals.squares}/${64 * SpikeFixtures.all.size} | ${totals.pieces}/${totals.piecesOf} | " +
            "${totals.empty}/${totals.emptyOf} | ${latencies.sorted()[latencies.size / 2]} ms |"

        // The spike accepted a median scan of about three seconds on a CPU (its README's latency table).
        // This runs the same pipeline on this machine's CPU, so it is a regression gate on the same order
        // of magnitude, not a phone benchmark: the instrumented test records what a device does.
        val median = latencies.sorted()[latencies.size / 2]
        assertTrue(median < LATENCY_CEILING_MILLIS, "the median scan took $median ms")

        val report = table.joinToString("\n")
        println(report)
        File("build/recogniser").mkdirs()
        File("build/recogniser/fixtures.md").writeText(
            listOf(
                "# Recogniser on the fixture boards",
                "",
                "Read through `RealBoardRecogniser`, scored against each fixture's expected Position with " +
                    "`chess-core`. The spike's measured numbers are in `tools/recogniser-spike/README.md`; " +
                    "the assertion behind this table is that no fixture reads worse than it did there.",
                "",
                report,
                "",
            ).joinToString("\n"),
        )
    }

    @Test
    fun `the classifier's label order is the one a Board Read assumes`() {
        val reader = recogniser()
        try {
            val fixture = SpikeFixtures.all.first { it.name.startsWith("01-") }
            val read = assertIs<RecognitionResult.BoardRead>(
                reader.recognise(Scan(fixture.file.readBytes())),
            )
            // Twelve outputs, one per piece, in the order `PieceClassifier` lists them: a reordering
            // relabels every square on every board, and these eight squares would all move at once.
            // They are the ones this fixture reads correctly and stably (see the accuracy table).
            val expected = mapOf(
                Square(file = 0, rank = 0) to Piece(Color.WHITE, PieceType.ROOK),
                Square(file = 1, rank = 0) to Piece(Color.WHITE, PieceType.KNIGHT),
                Square(file = 7, rank = 0) to Piece(Color.WHITE, PieceType.ROOK),
                Square(file = 0, rank = 1) to Piece(Color.WHITE, PieceType.PAWN),
                Square(file = 0, rank = 7) to Piece(Color.BLACK, PieceType.ROOK),
                Square(file = 1, rank = 7) to Piece(Color.BLACK, PieceType.KNIGHT),
                Square(file = 7, rank = 7) to Piece(Color.BLACK, PieceType.ROOK),
                Square(file = 0, rank = 6) to Piece(Color.BLACK, PieceType.PAWN),
            )
            for ((square, piece) in expected) {
                assertEquals(piece, read.squares.getValue(square).piece, "the reading of $square")
            }
        } finally {
            reader.close()
        }
    }

    @Test
    fun `reading inside an outline reads that outline, not one the recogniser finds itself`() {
        // The geometry stage is skipped when the owner has set the outline (ADR-0013): the read carries
        // the four corners it was given, which is what Confirm then draws over the photo.
        val fixture = SpikeFixtures.all.first { it.name.startsWith("01-") }
        val reader = recogniser()
        try {
            val scan = Scan(fixture.file.readBytes())
            val found = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan))
            val adjusted = found.quad.movedTo(
                BoardCorner.TOP_LEFT,
                found.quad.topLeft.copy(x = found.quad.topLeft.x + 0.01f),
            )

            val again = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan, adjusted))

            assertEquals(64, again.squares.size)
            assertEquals(adjusted, again.quad)
            // The outline the owner set is not the one the geometry would have found in this photo.
            assertTrue(adjusted.topLeft.x > found.quad.topLeft.x)
        } finally {
            reader.close()
        }
    }

    @Test
    fun `a crossed outline is an unreadable board rather than a folded read`() {
        // Nothing is warped and no model is loaded: the corners cannot be four corners of a board.
        DesktopOpenCv.load()
        val reader = RealBoardRecogniser(RecogniserWeights(piece = ByteArray(0), occupancy = ByteArray(0)))
        val crossed = BoardQuad(
            topLeft = PhotoPoint(0.1f, 0.1f),
            topRight = PhotoPoint(0.9f, 0.1f),
            bottomRight = PhotoPoint(0.9f, 0.9f),
            bottomLeft = PhotoPoint(0.1f, 0.05f),
        )
        // A decodable photo, so the refusal comes from the outline rather than from a photo no decoder
        // can read: that is the guard ADR-0013 promises, and undecodable bytes would test nothing.
        val photo = SpikePhotos.table()
        try {
            assertEquals(
                RecognitionResult.UnreadableBoard,
                reader.recognise(Scan(photo.toJpeg()), crossed),
            )
        } finally {
            photo.release()
            reader.close()
        }
    }

    @Test
    fun `a photo with no board reads as no board found`() {
        val reader = recogniserWithoutModels()
        val table = SpikePhotos.table()
        try {
            assertEquals(RecognitionResult.NoBoardFound, reader.recognise(Scan(table.toJpeg())))
        } finally {
            table.release()
            reader.close()
        }
    }

    @Test
    fun `a board whose grid cannot be made out reads as an unreadable board`() {
        val reader = recogniserWithoutModels()
        val smeared = SpikePhotos.boardWithLostGrid()
        try {
            assertEquals(RecognitionResult.UnreadableBoard, reader.recognise(Scan(smeared.toJpeg())))
        } finally {
            smeared.release()
            reader.close()
        }
    }

    @Test
    fun `bytes no decoder can read are an unreadable board`() {
        // Nothing above the seam can invent a fourth outcome, and a photo that cannot be decoded is not a
        // board anybody can read: the owner is sent to retake, which is the useful instruction.
        val reader = recogniserWithoutModels()
        try {
            assertEquals(RecognitionResult.UnreadableBoard, reader.recognise(Scan(byteArrayOf(1, 2, 3, 4))))
        } finally {
            reader.close()
        }
    }

    @Test
    fun `an empty square is as sure as its emptiness and a piece as sure as both stages`() {
        // The rule behind every Confidence in a Board Read, and the numbers UnclearSquares counts.
        assertEquals(Confidence(0.9f), squareConfidence(occupiedProbability = 0.1f, pieceProbability = null))
        assertEquals(Confidence(0.45f), squareConfidence(occupiedProbability = 0.9f, pieceProbability = 0.5f))
        // A classifier that is certain of nothing still cannot produce a Confidence outside the type.
        assertEquals(Confidence(1f), squareConfidence(occupiedProbability = -1f, pieceProbability = null))
        assertEquals(Confidence(0f), squareConfidence(occupiedProbability = -1f, pieceProbability = 0.5f))
    }

    private fun assertQuadInsidePhoto(quad: BoardQuad, name: String) {
        val points = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        for (point in points) {
            assertTrue(point.x in 0f..1f && point.y in 0f..1f, "$name: $point is outside the photo")
        }
    }

    private fun score(read: RecognitionResult.BoardRead, fixture: SpikeFixtures.Fixture, millis: Long): Scored {
        var squares = 0
        var pieces = 0
        var piecesOf = 0
        var empty = 0
        var emptyOf = 0
        for (rank in 0..7) {
            for (file in 0..7) {
                val square = Square(file, rank)
                val expected = fixture.expected.pieces[square]
                val actual = read.squares.getValue(square).piece
                if (expected == actual) squares++
                if (expected == null) {
                    emptyOf++
                    if (actual == null) empty++
                } else {
                    piecesOf++
                    if (expected == actual) pieces++
                }
            }
        }
        return Scored(squares, pieces, piecesOf, empty, emptyOf, millis)
    }

    private class Scored(
        val squares: Int,
        val pieces: Int,
        val piecesOf: Int,
        val empty: Int,
        val emptyOf: Int,
        val millis: Long,
    )

    private class Totals {
        var squares = 0
        var squaresOf = 0
        var pieces = 0
        var piecesOf = 0
        var empty = 0
        var emptyOf = 0

        fun add(scored: Scored) {
            squares += scored.squares
            squaresOf += 64
            pieces += scored.pieces
            piecesOf += scored.piecesOf
            empty += scored.empty
            emptyOf += scored.emptyOf
        }
    }

    private companion object {
        const val SPIKE_PIPELINE = "zochess classifier, chesscog occupancy"

        /**
         * How slow the median scan may be before this fails.
         *
         * The spike measured 3027 ms on a CPU, and this machine reads the fixtures in about 3–4 s when
         * nothing else is running and about 7 s with an emulator beside it. Since this test now runs on
         * every pull request — on a shared runner whose CPU is not this machine's — the ceiling is five
         * times the spike rather than twice it: a gross regression still fails, and a slow runner does
         * not become a red merge gate. The number itself is in the report either way, and the
         * instrumented test records what a phone does.
         */
        const val LATENCY_CEILING_MILLIS = 15_000L

        /** What the spike measured per fixture: the floor this pipeline has to reach (its README table). */
        val MEASURED = mapOf(
            "01-top-view.jpg" to Measured(squares = 57, pieces = 25, empty = 32),
            "02-perfil-view-5-empty.jpg" to Measured(squares = 64, pieces = 0, empty = 64),
            "03-perfil-view-6.jpg" to Measured(squares = 57, pieces = 25, empty = 32),
            "04-perfil-view-8.jpg" to Measured(squares = 58, pieces = 26, empty = 32),
            "05-perfil-view-9-e4.jpg" to Measured(squares = 60, pieces = 28, empty = 32),
            "06-fianchetto.jpg" to Measured(squares = 50, pieces = 23, empty = 27),
        )

        class Measured(val squares: Int, val pieces: Int, val empty: Int)
    }
}
