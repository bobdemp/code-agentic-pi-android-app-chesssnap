package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Fen
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The reported recogniser-spike harness.
 *
 * The fixture photographs and the Python pipeline's recorded readings go through the real
 * [BoardRecogniser] seam: each photo is a [Scan], [BoardRecogniser.recognise] returns a
 * [RecognitionResult.BoardRead], and the read is scored against the fixture's expected FEN with
 * `chess-core`. The table is printed and written to `build/spike/recogniser-spike.md`.
 *
 * It is deliberately not a build gate. No accuracy is asserted: a recognised board that reads
 * 90% of squares is still shippable because the editor is what makes it usable. Only the shape of
 * the recorded results is asserted, so a broken predictions file fails loudly.
 *
 * The pipeline itself is `tools/recogniser-spike/run_spike.py` (OpenCV geometry + the two candidate
 * classifiers). Re-run it to regenerate `predictions.json`; this test never needs a model, Python
 * or the network, which is why it can run in the normal JVM suite.
 */
class SpikeHarnessTest {

    @Test
    fun `reports per-square accuracy and per-board correctness through the seam`() {
        val spikeDir = spikeDirectory()
        val manifestFile = File(spikeDir, "manifest.json")
        val predictionsFile = File(spikeDir, "predictions.json")
        assumeTrue(manifestFile.isFile && predictionsFile.isFile) {
            "the recogniser spike has not been run: $manifestFile or $predictionsFile is missing"
        }

        val fixtures = readFixtures(manifestFile)
        val predictions = readPredictions(predictionsFile)
        for (fixture in fixtures) {
            assertEquals(
                fixture.fen,
                predictions.fens[fixture.path],
                "predictions.json is stale for ${fixture.path}",
            )
        }

        val lines = mutableListOf(
            "# Recogniser spike harness",
            "",
            "Scored through `BoardRecogniser` and `chess-core` from `tools/recogniser-spike/predictions.json`.",
            "Reported, never a gate.",
            "",
            "| Fixture | Candidate | Squares | Pieces | Empty | Board exactly right |",
            "|---|---|---|---|---|---|",
        )
        val allScores = mutableMapOf<String, MutableList<Scores>>()

        val scans = fixtures.map { Scan(it.file.readBytes()) }
        for (candidate in CANDIDATES) {
            val recordedForCandidate = fixtures.zip(scans) { fixture, scan ->
                val read = predictions.byCandidate[candidate]
                    ?.get(fixture.path)
                    ?: error("no $candidate result for ${fixture.path}")
                scan.image to read
            }
            val recogniser = RecordedBoardRecogniser(recordedForCandidate)

            for ((fixture, scan) in fixtures.zip(scans)) {
                val result = recogniser.recognise(scan)
                val read = result as? RecognitionResult.BoardRead
                    ?: error("${fixture.path} was not read as a Board Read")
                assertQuad(read.quad, fixture.file)

                val scores = score(read, Fen.parse(fixture.fen))
                allScores.getOrPut(candidate) { mutableListOf() } += scores
                lines += "| ${fixture.file.name} | $candidate | " +
                    "${scores.squareOk}/64 (${percent(scores.squareOk, 64)}) | " +
                    "${scores.pieceOk}/${scores.pieceTotal} " +
                    "(${percent(scores.pieceOk, scores.pieceTotal)}) | " +
                    "${scores.emptyOk}/${scores.emptyTotal} " +
                    "(${percent(scores.emptyOk, scores.emptyTotal)}) | " +
                    "${if (scores.boardOk) "yes" else "no"} |"
            }
        }

        lines += ""
        lines += "| Candidate | Squares | Pieces | Empty | Boards exactly right |"
        lines += "|---|---|---|---|---|"
        for (candidate in CANDIDATES) {
            val scores = allScores.getValue(candidate)
            val squareOk = scores.sumOf { it.squareOk }
            val pieceOk = scores.sumOf { it.pieceOk }
            val pieceTotal = scores.sumOf { it.pieceTotal }
            val emptyOk = scores.sumOf { it.emptyOk }
            val emptyTotal = scores.sumOf { it.emptyTotal }
            lines += "| $candidate | $squareOk/${64 * fixtures.size} " +
                "(${percent(squareOk, 64 * fixtures.size)}) | " +
                "$pieceOk/$pieceTotal (${percent(pieceOk, pieceTotal)}) | " +
                "$emptyOk/$emptyTotal (${percent(emptyOk, emptyTotal)}) | " +
                "${scores.count { it.boardOk }}/${fixtures.size} |"
        }

        val report = lines.joinToString("\n")
        println(report)
        File("build/spike").mkdirs()
        File("build/spike/recogniser-spike.md").writeText(report + "\n")
    }

    private fun score(read: RecognitionResult.BoardRead, expected: Position): Scores {
        var squareOk = 0
        var pieceOk = 0
        var pieceTotal = 0
        var emptyOk = 0
        var emptyTotal = 0
        for (rank in 0..7) {
            for (file in 0..7) {
                val square = Square(file, rank)
                val want = expected.pieces[square]
                val got = read.squares.getValue(square).piece
                if (want == got) squareOk++
                if (want == null) {
                    emptyTotal++
                    if (got == null) emptyOk++
                } else {
                    pieceTotal++
                    if (want == got) pieceOk++
                }
            }
        }
        return Scores(squareOk, pieceOk, pieceTotal, emptyOk, emptyTotal)
    }

    private fun assertQuad(quad: BoardQuad, file: File) {
        val points = listOf(quad.topLeft, quad.topRight, quad.bottomRight, quad.bottomLeft)
        for (point in points) {
            assertTrue(point.x in 0f..1f && point.y in 0f..1f, "$file: $point is outside the photo")
        }
    }

    private fun readFixtures(manifestFile: File): List<Fixture> {
        val fixtures = JSONObject(manifestFile.readText()).getJSONArray("fixtures")
        return (0 until fixtures.length()).map { index ->
            val fixture = fixtures.getJSONObject(index)
            val path = fixture.getString("file")
            Fixture(
                path = path,
                file = File(spikeDirectory(), path),
                fen = fixture.getString("fen"),
            )
        }
    }

    private fun readPredictions(predictionsFile: File): Predictions {
        val root = JSONObject(predictionsFile.readText())
        val fixtures = root.getJSONArray("fixtures")
        val byCandidate = mutableMapOf<String, MutableMap<String, RecognitionResult.BoardRead>>()
        val fens = mutableMapOf<String, String>()
        for (index in 0 until fixtures.length()) {
            val fixture = fixtures.getJSONObject(index)
            val path = fixture.getString("file")
            fens[path] = fixture.getString("fen")
            val orientation = Orientation.valueOf(fixture.getString("orientation"))
            val quad = readQuad(fixture.getJSONArray("detected_quad"))
            val candidates = fixture.getJSONObject("candidates")
            for (name in CANDIDATES) {
                val squares = readSquares(candidates.getJSONObject(name).getJSONObject("squares"))
                byCandidate.getOrPut(name) { mutableMapOf() }[path] =
                    RecognitionResult.BoardRead(quad = quad, squares = squares, orientation = orientation)
            }
        }
        return Predictions(byCandidate, fens)
    }

    private fun readQuad(array: JSONArray): BoardQuad {
        fun point(index: Int): PhotoPoint {
            val pair = array.getJSONArray(index)
            return PhotoPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat())
        }
        return BoardQuad(
            topLeft = point(0),
            topRight = point(1),
            bottomRight = point(2),
            bottomLeft = point(3),
        )
    }

    private fun readSquares(json: JSONObject): Map<Square, ReadSquare> = buildMap {
        for (rank in 0..7) {
            for (file in 0..7) {
                val square = Square(file, rank)
                val entry = json.getJSONObject(square.name)
                val piece = if (entry.isNull("piece")) null else pieceOf(entry.getString("piece"))
                put(square, ReadSquare(piece, Confidence(entry.getDouble("confidence").toFloat())))
            }
        }
        assertEquals(64, size, "a predictions entry holds all 64 squares")
    }

    private fun pieceOf(label: String): Piece {
        val parts = label.split("-")
        val color = when (parts[0]) {
            "white" -> Color.WHITE
            "black" -> Color.BLACK
            else -> error("unknown colour in \"$label\"")
        }
        val type = when (parts[1]) {
            "pawn" -> PieceType.PAWN
            "knight" -> PieceType.KNIGHT
            "bishop" -> PieceType.BISHOP
            "rook" -> PieceType.ROOK
            "queen" -> PieceType.QUEEN
            "king" -> PieceType.KING
            else -> error("unknown piece type in \"$label\"")
        }
        return Piece(color, type)
    }

    private fun percent(ok: Int, total: Int): String =
        if (total == 0) "n/a" else "%.1f%%".format(100.0 * ok / total)

    private fun spikeDirectory(): File {
        val configured = System.getProperty("spike.dir")?.let(::File)
        if (configured != null) {
            require(configured.isDirectory) { "spike.dir is not a directory: $configured" }
            return configured
        }
        val candidates = listOf(
            File("../tools/recogniser-spike"),
            File("tools/recogniser-spike"),
        )
        return candidates.firstOrNull { it.isDirectory } ?: candidates.first()
    }

    private data class Fixture(val path: String, val file: File, val fen: String)

    private class Predictions(
        val byCandidate: Map<String, Map<String, RecognitionResult.BoardRead>>,
        val fens: Map<String, String>,
    )

    private data class Scores(
        val squareOk: Int,
        val pieceOk: Int,
        val pieceTotal: Int,
        val emptyOk: Int,
        val emptyTotal: Int,
    ) {
        val boardOk: Boolean get() = squareOk == 64
    }

    /** Answers each recorded photo from the pipeline's predictions, so the seam is the only path. */
    private class RecordedBoardRecogniser(
        private val recorded: List<Pair<ByteArray, RecognitionResult.BoardRead>>,
    ) : BoardRecogniser {
        override fun recognise(scan: Scan): RecognitionResult = recordedFor(scan)

        // The spike recorded one read per photo and has no outline-adjusted read: a harness that asks
        // for one is a mistake, not a photo the recordings lack.
        override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult =
            error("the spike recorded no read inside an outline")

        private fun recordedFor(scan: Scan): RecognitionResult =
            recorded.firstOrNull { (image, _) -> image.contentEquals(scan.image) }?.second
                ?: error("the spike has no recorded result for this Scan")
    }

    private companion object {
        val CANDIDATES = listOf("zochess", "chesscog")
    }
}
