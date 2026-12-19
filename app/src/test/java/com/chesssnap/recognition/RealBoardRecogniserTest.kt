package com.chesssnap.recognition

import com.chesssnap.core.Fen
import com.chesssnap.editor.BoardEditorState
import com.chesssnap.export.Exports
import com.chesssnap.export.Notation
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The real recogniser, as the seam sees it: a [Scan] in, a [RecognitionResult] out.
 *
 * The fixture boards are the agreement. Each fixture's floor is the lowest row the whole-board detector has
 * been measured to read on it (#62, ADR-0021), less a square: a change that reads less of a fixture than
 * the measured detector did is a regression. The report is printed and written to
 * `build/recogniser/fixtures.md`, where photographs and a Digital board share one table and one set of
 * columns, and the worst board and the owner's bar are reported lines rather than gates.
 *
 * The rows are not the same on every machine: the detector's scores move in the last place with the
 * arithmetic a CPU does, and a handful of its queries score within a hundredth of the score floor, so a
 * read is a square or two different on another machine. The floors are measured across machines rather than
 * pinned to one, which is why a floor sits below the row this machine prints.
 *
 * The weights are committed (ADR-0010), so every test here runs on every machine: a checkout that has
 * lost them fails rather than quietly skipping the measurement. The tests that need no model — a photo
 * with no board, an unreadable grid, bytes no decoder can read — run whether or not it does.
 */
class RealBoardRecogniserTest {

    /** The real recogniser, on the desktop natives, with the weights this checkout has. */
    private fun recogniser(corners: CornerFinder? = null): RealBoardRecogniser {
        DesktopOpenCv.load()
        return RealBoardRecogniser(SpikeModels.require(), corners)
    }

    /**
     * A recogniser with no weights at all.
     *
     * The outcome of a Scan is decided by the geometry, before a model is touched, which is why the two
     * failures can be pinned with no weights in hand at all.
     */
    private fun recogniserWithoutModels(): RealBoardRecogniser {
        DesktopOpenCv.load()
        return RealBoardRecogniser(RecogniserWeights())
    }

    @Test
    fun `every board reads to a Board Read, and the report states every board's accuracy`() {
        val corners = RecordingCorners(CornerModel(SpikeModels.require().corner))
        val reader = recogniser(corners)
        try {
            readEveryBoard(reader, corners)
        } finally {
            reader.close()
        }
    }

    private fun readEveryBoard(reader: RealBoardRecogniser, recorder: RecordingCorners) {
        val boards = mutableListOf<BoardScore>()
        val photographs = mutableListOf<Pair<SpikeFixtures.Fixture, BoardScore>>()
        val digital = mutableListOf<BoardScore>()
        val owner = mutableListOf<BoardScore>()
        val cornerScores = mutableListOf<CornerScore>()
        val classical = recogniser(UnsureCorners())
        val report = AccuracyReport(
            boards = boards,
            ownerSet = OwnerSet(
                expectedFens = OwnerFixtures.all.size,
                approvedByOwner = OwnerFixtures.all.count { it.label.approvedByOwner },
                awaited = OwnerFixtures.stillAwaited,
                readInsideOwnerOutline = OwnerFixtures.all.filter { it.outline != null }.map { it.id },
            ),
            cornerScores = cornerScores,
        )

        try {
            for (fixture in SpikeFixtures.all) {
                val scan = Scan(fixture.file.readBytes())
                val (read, millis) = readTimed(reader, scan, fixture.name)

                val scored = BoardScore.of(
                    fixture.name,
                    BoardKind.PHOTOGRAPH,
                    BoardSet.SPIKE,
                    fixture.expected,
                    read,
                    millis,
                )
                photographs += fixture to scored
                boards += scored
                cornerScores += cornerScore(
                    fixture.name,
                    BoardKind.PHOTOGRAPH,
                    BoardSet.SPIKE,
                    fixture.expected,
                    read,
                    classical.recognise(scan),
                    recorder,
                )
            }

            boards += readDigitalBoards(reader, classical, recorder, cornerScores).also { digital += it }
            boards += readOwnerBoards(reader).also { owner += it }

            // The owner's automatic read is measured beside the adjusted row: the corner section says what
            // the model and the classical detector each do on it, before the owner's own outline is used.
            for (fixture in OwnerFixtures.all) {
                val scan = Scan(fixture.file.readBytes())
                val (automatic, _) = readResult(reader, scan)
                cornerScores += cornerScore(
                    fixture.id,
                    fixture.kind.reportKind,
                    BoardSet.OWNER,
                    fixture.expected,
                    automatic,
                    classical.recognise(scan),
                    recorder,
                )
            }
        } finally {
            classical.close()
            // Written even when a board was not read, so a red run hands over every row it got. The floors
            // are asserted after it, and the owner's bar is only a line in the report: neither the table
            // nor the bar fails this test.
            println(report.text())
            report.writeTo(File("build/recogniser/fixtures.md"))
        }

        val written = File("build/recogniser/fixtures.md").readText()
        assertTrue(
            written.contains("| app-digital-board-empty.jpg | digital board | 64/64 (100.0%) |"),
            "the report must score the Digital board by the photographs' columns, and read it exactly:\n$written",
        )
        assertTrue(
            written.contains("| app-digital-board-starting-position.jpg | digital board |"),
            "a Digital board with pieces on it is scored by the same columns:\n$written",
        )
        assertTrue(written.contains("**Worst board:**"), "the report states the worst board:\n$written")
        assertTrue(
            written.contains("**The owner's bar:** at least 94% of squares right"),
            "the report states the owner's bar:\n$written",
        )
        assertTrue(written.contains("## Corner finding"), "the report states corner finding:\n$written")
        assertTrue(
            written.contains("**Corner finding latency:** median ") && written.contains(" ms on this run."),
            "the report records corner-finding latency:\n$written",
        )
        // The report says how the automatic read stands against the classical one, in its own words:
        // `every fixture` while no row falls below it, and `not every fixture` as soon as one does.
        val standing = if (cornerScores.all { it.neverWorse }) "every fixture." else "not every fixture."
        assertTrue(
            written.contains("**Never worse than the classical detector:** $standing"),
            "the report states the corner finding's standing as the rows have it:\n$written",
        )
        assertTrue(
            written.contains("## The owner's set"),
            "the report states the bar measured on the owner's own boards:\n$written",
        )
        assertTrue(
            written.contains("**The owner's set:** ") &&
                (written.contains("meets the bar") || written.contains("below the bar")),
            "the owner's set has a standing of its own against the bar:\n$written",
        )
        assertTrue(
            written.contains(
                "Expected FENs: ${OwnerFixtures.all.size}, labelled by us; approved by the owner: " +
                    "${OwnerFixtures.all.count { it.label.approvedByOwner }}.",
            ),
            "the report states how many of the owner's expected FENs the owner has approved:\n$written",
        )
        for (fixture in OwnerFixtures.all) {
            assertTrue(
                written.contains("| ${fixture.id} | ${fixture.kind.reportKind.label} |"),
                "the owner's board ${fixture.id} is a row of the report, by its own kind:\n$written",
            )
            val outline = fixture.outline
            if (outline != null) {
                assertTrue(
                    written.contains("**Read inside the owner's outline (Adjust):** `${fixture.id}`."),
                    "the report says ${fixture.id} was read after Adjust, not automatically:\n$written",
                )
            }
        }

        for ((fixture, scored) in photographs) assertAtOrAboveFloor(scored, SPIKE_MEASURED.getValue(fixture.name))

        // A Digital board's floor is its own row below the measured one too, low as that row is while the
        // detector names only some of the drawn pieces: a read that fell further is a regression of the
        // path, and no drawn square may start being filled in where today it is empty.
        for (scored in digital) assertAtOrAboveFloor(scored, DIGITAL_MEASURED.getValue(scored.board))

        // The owner's own boards have their floors too, each its own lowest row less a square: a read that
        // fell further is a regression of the Recogniser on the boards the bar is quoted for (#42).
        for (scored in owner) assertAtOrAboveFloor(scored, OWNER_MEASURED.getValue(scored.board))

        // The promise corner finding makes: the automatic read is at least the classical one, on every
        // fixture the report scores. A model-first read that fell below the classical one by more than
        // its own recorded allowance is a regression.
        for (corner in cornerScores) {
            val automatic = corner.automaticSquaresRight
            val classical = corner.classicalSquaresRight
            val allowed = allowedBelowClassical(corner.board)
            val fell = when {
                automatic == null || classical == null -> 0
                else -> classical - automatic
            }
            assertTrue(
                fell <= allowed,
                "${corner.board}: automatic $automatic is $fell squares below classical $classical, " +
                    "and the fixture allows $allowed",
            )
        }
        // A gate that a disabled or always-unsure model could pass is not a gate, so the shipped model
        // has to be sure on every spike fixture. What it then reads *more* than the classical detector
        // is a measurement of the model, in the report's own `Classical` and `Automatic` columns, rather
        // than a gate: its whole margin on the fixtures is the same one square of ordinary classifier
        // variation the accuracy floors allow (app/CONTEXT.md, `Fixture board`), and a run whose
        // arithmetic rounds the other way loses the margin without the model going anywhere (#51, where
        // `01-top-view.jpg` read 57 with each path instead of 58 against 57). That the model places the
        // board's corners and that a sure outline is the one read are gates of their own, where nothing
        // a classifier does can hide a model that is not consulted: `CornerModelTest`, and
        // `a sure corner model is consulted before the classical search` above.
        val spikeFixtures = SpikeFixtures.all.map { it.name }.toSet()
        for (corner in cornerScores.filter { it.board in spikeFixtures }) {
            assertTrue(
                corner.confidence >= CornerModel.SURE_FROM,
                "${corner.board}: the shipped corner model was unsure (${corner.confidence})",
            )
        }

        // The budget #62 sets, gated on the number the report prints: the median of every board the
        // report scores, no worse than 10% slower than the median the two classifiers it replaces
        // measured on these fixtures. This is a JVM regression gate, not a phone benchmark: the
        // instrumented test records what the device does.
        val sorted = boards.map { it.millis }.sorted()
        val middle = sorted.size / 2
        val median = if (sorted.size % 2 == 1) {
            sorted[middle].toDouble()
        } else {
            (sorted[middle - 1] + sorted[middle]) / 2.0
        }
        assertTrue(median < LATENCY_CEILING_MILLIS, "the median board read took $median ms")
    }

    /**
     * One Scan read by the Recogniser and timed, as a Board Read of 64 squares in the orientation the
     * fixture is labelled in, with an outline inside the picture.
     */
    private fun readTimed(
        reader: RealBoardRecogniser,
        scan: Scan,
        name: String,
        outline: BoardQuad? = null,
        orientation: Orientation = Orientation.WHITE_AT_BOTTOM,
    ): Pair<RecognitionResult.BoardRead, Long> {
        val started = System.nanoTime()
        val result = if (outline == null) reader.recognise(scan) else reader.recognise(scan, outline)
        val millis = (System.nanoTime() - started) / 1_000_000
        val read = assertIs<RecognitionResult.BoardRead>(result, "$name was not read as a board")
        assertEquals(64, read.squares.size, "$name read ${read.squares.size} squares")
        assertEquals(orientation, read.orientation, "$name was read in the wrong orientation")
        assertQuadInsidePhoto(read.quad, name)
        return read to millis
    }

    /**
     * The owner's own boards, read by the same Recogniser and scored by the photographs' own rules.
     *
     * A fixture that records the outline its owner set with Adjust is read inside it — that is the read its
     * owner gets (ADR-0016) — and the read's outline has to be the one the fixture records.
     */
    private fun readOwnerBoards(reader: RealBoardRecogniser): List<BoardScore> = OwnerFixtures.all.map { fixture ->
        val (read, millis) = readTimed(
            reader = reader,
            scan = Scan(fixture.file.readBytes()),
            name = fixture.id,
            outline = fixture.outline,
            orientation = OwnerFixtures.orientation,
        )
        fixture.outline?.let { assertEquals(it, read.quad, "${fixture.id} was not read inside its recorded outline") }
        BoardScore.of(fixture.id, fixture.kind.reportKind, BoardSet.OWNER, fixture.expected, read, millis)
    }

    private fun readDigitalBoards(
        reader: RealBoardRecogniser,
        classical: RealBoardRecogniser,
        recorder: RecordingCorners,
        cornerScores: MutableList<CornerScore>,
    ): List<BoardScore> = DIGITAL_BOARDS.map { fixture ->
        val (read, millis) = readTimed(reader, fixture.scan, fixture.board)
        val expected = Fen.parse(fixture.fen)
        cornerScores += cornerScore(
            fixture.board,
            BoardKind.DIGITAL,
            BoardSet.DRAWN,
            expected,
            read,
            classical.recognise(fixture.scan),
            recorder,
        )
        BoardScore.of(fixture.board, BoardKind.DIGITAL, BoardSet.DRAWN, expected, read, millis)
    }

    /** One Scan read by [reader] and timed, whatever it produced: what the corner comparison needs. */
    private fun readResult(reader: RealBoardRecogniser, scan: Scan): Pair<RecognitionResult, Long> {
        val started = System.nanoTime()
        val result = reader.recognise(scan)
        return result to (System.nanoTime() - started) / 1_000_000
    }

    /** One board's corner finding: what each path read, the model's confidence, and the model's own time. */
    private fun cornerScore(
        board: String,
        kind: BoardKind,
        set: BoardSet,
        expected: com.chesssnap.core.Position,
        automatic: RecognitionResult,
        classical: RecognitionResult,
        recorder: RecordingCorners,
    ): CornerScore {
        fun squares(result: RecognitionResult): Int? = (result as? RecognitionResult.BoardRead)?.let { read ->
            BoardScore.of(board, kind, set, expected, read, millis = 0).squaresRight
        }
        return CornerScore(
            board = board,
            classicalSquaresRight = squares(classical),
            automaticSquaresRight = squares(automatic),
            confidence = recorder.lastConfidence,
            millis = recorder.lastMillis,
        )
    }

    /** A floor is a regression gate, not the bar: a read below it says the Recogniser reads less than it did. */
    private fun assertAtOrAboveFloor(scored: BoardScore, measured: Measured) {
        assertTrue(
            scored.squaresRight >= measured.squares,
            "${scored.board} read ${scored.squaresRight} squares; the floor is ${measured.squares}",
        )
        assertTrue(
            scored.piecesRight >= measured.pieces,
            "${scored.board} named ${scored.piecesRight} of ${scored.piecesTotal} pieces; the floor " +
                "is ${measured.pieces}",
        )
        assertTrue(
            scored.emptyRight >= measured.empty,
            "${scored.board} read ${scored.emptyRight} of ${scored.emptyTotal} empty squares; the floor " +
                "is ${measured.empty}",
        )
    }

    /**
     * A flat, upright board is read exactly, in one pass, and its exported FEN is the Position it holds.
     *
     * No Adjust: the Scan goes straight to a Board Read with all 64 squares right, and what the editor
     * and the exporters make of it is that Position — the FEN a screenshot is worth pasting into another
     * tool (ADR-0017). A screenshot reaches them the way a photograph does, because nothing above the
     * seam is told which path the Recogniser took.
     */
    @Test
    fun `a flat upright board is read exactly in one pass and its exported FEN is the Position it holds`() {
        val reader = recogniser()
        try {
            val expected = Fen.parse(EMPTY_FEN)
            val read = assertIs<RecognitionResult.BoardRead>(
                reader.recognise(DigitalBoards.empty()),
                "a flat upright board is a Board Read with no Adjust",
            )

            val score = BoardScore.of(
                "app-digital-board-empty.jpg",
                BoardKind.DIGITAL,
                BoardSet.DRAWN,
                expected,
                read,
                millis = 0,
            )
            assertEquals(64, score.squaresRight, "the read of the flat upright board")
            assertTrue(score.exactlyRight, "a flat upright board is read exactly")
            assertEquals(expected.pieces, read.pieces)

            val exported = Exports.of(BoardEditorState.of(read).position).single { it.notation == Notation.FEN }
            assertEquals(EMPTY_FEN, exported.text, "the FEN the owner pastes into another tool")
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
    fun `a sure corner model is consulted before the classical search`() {
        // The owner's photograph is Unreadable Board when the classical search runs alone (ADR-0016).
        // A sure corner proposal on its playing surface, refined the same way, reads it — so the answer
        // here can only come from the model being consulted first.
        val fixture = OwnerFixtures.byId("owner-board-01")
        val outline = requireNotNull(fixture.outline) { "${fixture.id} records the owner's outline" }
        val reader = RealBoardRecogniser(SpikeModels.require(), ScriptedCorners(CornerPrediction(outline, Confidence(1f))))
        try {
            val read = assertIs<RecognitionResult.BoardRead>(
                reader.recognise(Scan(fixture.file.readBytes())),
                "the model's sure outline is not consulted before the classical search",
            )
            val expected = fixture.expected
            val correct = expected.pieces.count { (square, piece) -> read.squares.getValue(square).piece == piece }
            assertTrue(correct >= 16, "the read inside the model's outline named $correct of 26 pieces")
        } finally {
            reader.close()
        }
    }

    @Test
    fun `an unsure corner model falls back to the classical search`() {
        // A model that says it does not know must not decide the outline: this one proposes the photo's
        // inset, and the board that comes back is the one the classical search finds in the fixture.
        val fixture = SpikeFixtures.all.first { it.name.startsWith("03-") }
        val reader = RealBoardRecogniser(
            SpikeModels.require(),
            ScriptedCorners(CornerPrediction(insetOutline(0.2f), Confidence(0f))),
        )
        val classical = RealBoardRecogniser(SpikeModels.require(), UnsureCorners())
        try {
            val scan = Scan(fixture.file.readBytes())
            val fellBack = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan))
            val baseline = assertIs<RecognitionResult.BoardRead>(classical.recognise(scan))

            assertEquals(baseline.quad, fellBack.quad, "an unsure model read a different outline than the fallback")
            assertEquals(baseline.squares, fellBack.squares, "an unsure model did not fall back to the classical read")
        } finally {
            reader.close()
            classical.close()
        }
    }

    @Test
    fun `a sure model whose outline is not a board falls back to the classical search`() {
        // A confident model can still be wrong. This outline is in a corner of the photo, away from the
        // board, so its grid does not become a checkerboard; the classical search then reads the fixture
        // as it always did. A model proposal is not a read until the grid says so.
        val fixture = SpikeFixtures.all.first { it.name.startsWith("03-") }
        val awayFromTheBoard = BoardQuad(
            topLeft = PhotoPoint(0.02f, 0.02f),
            topRight = PhotoPoint(0.13f, 0.02f),
            bottomRight = PhotoPoint(0.13f, 0.13f),
            bottomLeft = PhotoPoint(0.02f, 0.13f),
        )
        val reader = RealBoardRecogniser(
            SpikeModels.require(),
            ScriptedCorners(CornerPrediction(awayFromTheBoard, Confidence(1f))),
        )
        val classical = RealBoardRecogniser(SpikeModels.require(), UnsureCorners())
        try {
            val scan = Scan(fixture.file.readBytes())
            val fellBack = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan))
            val baseline = assertIs<RecognitionResult.BoardRead>(classical.recognise(scan))

            assertEquals(baseline.quad, fellBack.quad, "a wrong model outline was read instead of falling back")
            assertEquals(baseline.squares, fellBack.squares, "a wrong model outline changed the classical read")
        } finally {
            reader.close()
            classical.close()
        }
    }

    @Test
    fun `a sure model and the classical search both failing is an unreadable board`() {
        // The seed is on the board's own corners, but the squares are gone: the model's outline does not
        // refine to a grid the app believes, and the classical search refuses the same photo, so the
        // owner is sent to Adjust rather than handed a doubtful read.
        val smeared = SpikePhotos.boardWithLostGrid()
        val recorded = SpikeFixtures.recordedQuad(SpikeFixtures.all.first { it.name.startsWith("05-") }.path)
        val reader = RealBoardRecogniser(
            SpikeModels.require(),
            ScriptedCorners(CornerPrediction(recorded, Confidence(1f))),
        )
        try {
            assertEquals(
                RecognitionResult.UnreadableBoard,
                reader.recognise(Scan(smeared.toJpeg())),
                "both corner finding paths failed but the result was not Unreadable Board",
            )
        } finally {
            smeared.release()
            reader.close()
        }
    }

    @Test
    fun `a crossed outline is an unreadable board rather than a folded read`() {
        // Nothing is warped and no model is loaded: the corners cannot be four corners of a board.
        DesktopOpenCv.load()
        val reader = RealBoardRecogniser(RecogniserWeights())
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

    private fun assertQuadInsidePhoto(quad: BoardQuad, name: String) {
        val points = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        for (point in points) {
            assertTrue(point.x in 0f..1f && point.y in 0f..1f, "$name: $point is outside the photo")
        }
    }

    /** A corner finder that answers with a prediction the test fixed: how a model's two states are tested. */
    private class ScriptedCorners(private val prediction: CornerPrediction) : CornerFinder {
        override fun find(image: org.opencv.core.Mat): CornerPrediction = prediction
    }

    /** The model with the clock and its last answer kept, for the report's corner section. */
    private class RecordingCorners(private val delegate: CornerFinder) : CornerFinder, AutoCloseable {

        var lastConfidence: Float = 0f
            private set
        var lastMillis: Long = 0
            private set

        override fun find(image: org.opencv.core.Mat): CornerPrediction {
            val started = System.nanoTime()
            val prediction = delegate.find(image)
            lastMillis = (System.nanoTime() - started) / 1_000_000
            lastConfidence = prediction.confidence.value
            return prediction
        }

        override fun close() {
            (delegate as? AutoCloseable)?.close()
        }
    }

    /** A finder that never has an opinion: the Recogniser with its corner model stood down. */
    private class UnsureCorners : CornerFinder {
        override fun find(image: org.opencv.core.Mat): CornerPrediction =
            CornerPrediction(insetOutline(0.2f), Confidence(0f))
    }

    private companion object {
        /** The empty board a Digital board's squares are scored against. */
        const val EMPTY_FEN = "8/8/8/8/8/8/8/8 w - - 0 1"

        /** The Position the app's own artwork holds, so the board is a real screenshot of a real game. */
        const val STARTING_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        /** The Digital boards the report scores, each drawn flat and upright from the app's own artwork. */
        val DIGITAL_BOARDS: List<DigitalBoardFixture> by lazy {
            listOf(
                DigitalBoardFixture("app-digital-board-empty.jpg", EMPTY_FEN, DigitalBoards.empty()),
                DigitalBoardFixture(
                    "app-digital-board-starting-position.jpg",
                    STARTING_FEN,
                    DigitalBoards.startingPosition(),
                ),
            )
        }

        class DigitalBoardFixture(val board: String, val fen: String, val scan: Scan)

        /**
         * How slow the median Board Read may be before this fails.
         *
         * The budget #62 sets: no more than 10% slower than the median Board Read the two classifiers it
         * replaces measured on the fixture report, 1848 ms on this machine, so 2033 ms. The whole-board
         * detector reads the same boards in about 250 ms — eight times inside the ceiling — which is
         * what leaves a slow shared runner free to be slow without becoming a red merge gate, while a
         * regression back towards the crops' cost still fails here rather than on a phone. The number
         * itself is in the report either way, and the instrumented test records what a device does.
         */
        const val LATENCY_CEILING_MILLIS = 2_033L

        /**
         * What each fixture has to read for this pipeline to be the one that was measured.
         *
         * Each floor is the fixture's own **lowest measured row**, less a square: a change that reads less
         * of a board than the measured pipeline did is a regression, and one square of ordinary variation
         * is not. An empty board keeps its perfect floor, because there is no square on it to give away and
         * a piece invented there is exactly what the row would show.
         *
         * **The row is a range, not a number, and the floor is its low end** (ADR-0021, #68). The detector
         * reads the same photograph with the same bytes on every machine, but not with the same arithmetic:
         * OpenCV's and ONNX Runtime's kernels are chosen per CPU, and a last-bit difference in a sum is a
         * different score. A handful of the detector's queries score within a hundredth of the 0.55 floor,
         * so a machine can read a square or two more or fewer. Three measures are named beside each floor:
         * the developer's machine (this checkout's own row), the GitHub runner the pull-request lane merges
         * on (run 50383177028), and the read under a 1e-6 perturbation of the detector's input tensor,
         * which is how far the arithmetic can carry it. The floor is the lowest of them less a square.
         *
         * The rows moved when the two classifiers gave way to the whole-board detector (#62): the detector
         * reads the decoded photo in one pass, so its rows are its own rows and not the classifiers', and
         * every floor moved with them, as ADR-0016 set the convention. Two of them moved down a long way:
         * `01-top-view.jpg` reads 50/18 here where the classifier path read 58/26, and `06-fianchetto.jpg`
         * reads 54/23 where it read 51/24. Those are the app's own rows — `build/recogniser/fixtures.md`,
         * this test's report — and they read a square or two above or below `tools/detector/fixtures.md`,
         * which replays the graph through the spike's recorded outlines where the app reads its own
         * automatic one. The rows are below the owner's bar; the floors catch a read that falls further than
         * the measured detector did, and the bar stays a reported line.
         */
        val SPIKE_MEASURED = mapOf(
            // 50/18 here, 48/16 on the runner, 48/16 under perturbation.
            "01-top-view.jpg" to Measured(squares = 47, pieces = 15, empty = 32),
            // 64/0/64 everywhere, and no square or piece to give away.
            "02-perfil-view-5-empty.jpg" to Measured(squares = 64, pieces = 0, empty = 64),
            // 53/21 here and on the runner, 51/19 under perturbation.
            "03-perfil-view-6.jpg" to Measured(squares = 50, pieces = 18, empty = 32),
            // 51/19 here and on the runner, 50/18 under perturbation.
            "04-perfil-view-8.jpg" to Measured(squares = 49, pieces = 17, empty = 32),
            // 60/28 here and on the runner, 59/27 under perturbation.
            "05-perfil-view-9-e4.jpg" to Measured(squares = 58, pieces = 26, empty = 32),
            // 54/23 here and under perturbation, 55/24 on the runner.
            "06-fianchetto.jpg" to Measured(squares = 53, pieces = 22, empty = 30),
        )

        class Measured(val squares: Int, val pieces: Int, val empty: Int)

        /**
         * How many squares below the classical read the automatic read may fall on a fixture, and why.
         *
         * Every fixture is allowed the one square of ordinary variation the accuracy floors allow. The
         * exception is the one board the report scores `Never worse: no`: `03-perfil-view-6.jpg` reads
         * 53 where the classical fit reads 56. The corner model's seed is not what moves it — refining the
         * spike's own recorded outline lands on the same grid — but [BoardGeometry.refineOutline] settles
         * the seeded grid's near edge about 0.4% of the photo inside the classical fit, and the three
         * bottom-rank pieces there stand on that very edge: their boxes' bases cross it, and
         * [DetectionPlacement]'s centre fallback puts them a rank in. The outline is the geometry's, and
         * ADR-0019's promise still holds on every other fixture; the read is reported either way.
         *
         * The one board's allowance is four and not the three it measures here: the two paths read the same
         * tensor, so the difference between them moves with the machine's arithmetic as both rows do, and
         * under a 1e-6 perturbation of the input it ran between one square and three (ADR-0021). Four is the
         * widest of those with a square of margin; a fifth is a change to how far the two outlines differ,
         * which is what this gate is for.
         */
        fun allowedBelowClassical(board: String): Int = if (board == "03-perfil-view-6.jpg") 4 else 1

        /**
         * What each drawn Digital board has to read, its own lowest row less a square.
         *
         * The empty board keeps its perfect floor, as the photographs' empty board does. The starting
         * position's row went *up* when the detector replaced the two classifiers, from 32/0 squares and
         * pieces to 41/9: the detector names nine of the drawn pieces and invents none on an empty square,
         * and its floor moved with the row. There is one board path now — the outline's homography places
         * a drawn board's pieces exactly as it places a photograph's — so a Digital board's floor is a row
         * of the same table as every photograph's, and it is measured across machines the same way: a
         * drawn board's pieces are as near the score floor as a photograph's, and this one moved four
         * squares between the machines (ADR-0021).
         */
        val DIGITAL_MEASURED = mapOf(
            // 64/0/64 here, on the runner and under perturbation.
            "app-digital-board-empty.jpg" to Measured(squares = 64, pieces = 0, empty = 64),
            // 41/9 here, 39/7 on the runner, 37/5 under perturbation.
            "app-digital-board-starting-position.jpg" to Measured(squares = 36, pieces = 4, empty = 31),
        )

        /**
         * What the owner's own boards have to read: each floor is its own lowest row less a square.
         *
         * The floors are the regression gate on the boards the owner's bar is quoted for (#42); the bar itself
         * stays a reported line. The owner's photograph is measured inside the outline the fixture records, so
         * its floor is the read its owner gets, not the doubtful automatic fit (ADR-0016). Its row is its own
         * row on this machine, on the runner and under perturbation — 58/22/36, or a square better — so the
         * floor stands where #62 put it (ADR-0021).
         */
        val OWNER_MEASURED = mapOf(
            "owner-board-01" to Measured(squares = 57, pieces = 21, empty = 35),
        )
    }
}
