package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The accuracy report's two external promises: the numbers a reader sees for one board, and the report
 * a run leaves behind for all of them.
 *
 * A board is scored from what a Scan read against the Position it holds, so the test builds those two
 * things rather than reaching into the recogniser. The report is judged by its Markdown: its columns,
 * every row's kind, the worst board and the owner's bar. The bar is a line in the report and nothing more;
 * a set that misses it reports that it missed it and fails no test here.
 */
class AccuracyReportTest {

    @Test
    fun `a board is scored by the squares it read, not only the pieces it named`() {
        val expected = Position.initial()
        val squares = ScriptedBoard.of(expected.pieces)
            .squares
            .mapValues { (_, square) -> square.copy(confidence = Confidence(0.9f)) }
            .toMutableMap()
        val missingRook = ReadSquare(piece = null, confidence = Confidence(0.4f))
        val inventedQueen = ReadSquare(Piece(Color.WHITE, PieceType.QUEEN), Confidence(0.9f))
        squares[Square.of("a1")] = missingRook
        squares[Square.of("e4")] = inventedQueen
        val read = RecognitionResult.BoardRead(
            quad = ScriptedBoard.wholePhoto,
            squares = squares,
            orientation = Orientation.WHITE_AT_BOTTOM,
        )

        val score = BoardScore.of("scored.jpg", BoardKind.PHOTOGRAPH, expected, read, millis = 123)

        // Two squares are wrong: a piece the read missed, and a piece it invented on an empty square.
        // The pieces and empty-square counts have to say which is which; the square total is the bar's unit.
        assertEquals(62, score.squaresRight)
        assertEquals(2, score.wrongSquares)
        assertEquals(31, score.piecesRight)
        assertEquals(32, score.piecesTotal)
        assertEquals(31, score.emptyRight)
        assertEquals(32, score.emptyTotal)
        assertEquals(1, score.unclear, "only the 0.4-confidence square is unclear")
        assertFalse(score.exactlyRight)
        assertEquals(123, score.millis)
    }

    @Test
    fun `a board read exactly is exactly right and has no wrong squares`() {
        val score = BoardScore.of(
            board = "initial.jpg",
            kind = BoardKind.PHOTOGRAPH,
            expected = Position.initial(),
            read = ScriptedBoard.initialPosition,
            millis = 100,
        )

        assertEquals(64, score.squaresRight)
        assertEquals(0, score.wrongSquares)
        assertTrue(score.exactlyRight)
        assertEquals(32, score.piecesRight)
        assertEquals(32, score.emptyRight)
        assertEquals(0, score.unclear)
    }

    @Test
    fun `photographs and digital boards share one table's columns, each row naming its kind`() {
        val photograph = BoardScore(
            board = "01-top-view.jpg",
            kind = BoardKind.PHOTOGRAPH,
            squaresRight = 64,
            piecesRight = 32,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 0,
            millis = 100,
        )
        val digital = BoardScore(
            board = "digital-board.jpg",
            kind = BoardKind.DIGITAL,
            squaresRight = 60,
            piecesRight = 30,
            piecesTotal = 32,
            emptyRight = 30,
            emptyTotal = 32,
            unclear = 2,
            millis = 50,
        )

        val report = AccuracyReport(listOf(photograph, digital)).text()

        assertTrue(
            report.contains(
                "| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |",
            ),
            "one header must state every column both kinds are scored by:\n$report",
        )
        assertTrue(
            report.contains(
                "| 01-top-view.jpg | photograph | 64/64 (100.0%) | 32/32 (100.0%) | 32/32 (100.0%) | " +
                    "0 | 0 | yes | 100 ms |",
            ),
            "a photograph's row, with n/64 and a percentage:\n$report",
        )
        assertTrue(
            report.contains(
                "| digital-board.jpg | digital board | 60/64 (93.8%) | 30/32 (93.8%) | 30/32 (93.8%) | " +
                    "2 | 4 | no | 50 ms |",
            ),
            "a digital board is scored by the same columns as a photograph:\n$report",
        )
        assertTrue(report.contains("| photograph | 1 |"), "the summary keeps the kinds apart:\n$report")
        assertTrue(report.contains("| digital board | 1 |"), "the summary keeps the kinds apart:\n$report")
    }

    @Test
    fun `the report states the worst board and the owner's bar without gating anything on it`() {
        val worst = BoardScore(
            board = "worst-photo.jpg",
            kind = BoardKind.PHOTOGRAPH,
            squaresRight = 60,
            piecesRight = 28,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 5,
            millis = 200,
        )
        val digital = BoardScore(
            board = "good-digital.png",
            kind = BoardKind.DIGITAL,
            squaresRight = 63,
            piecesRight = 31,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 1,
            millis = 20,
        )

        val report = AccuracyReport(listOf(worst, digital)).text()

        assertTrue(
            report.contains("**Worst board:** `worst-photo.jpg` — 4 wrong squares."),
            "the worst board is named by its own count, not only an average:\n$report",
        )
        assertTrue(
            report.contains(
                "**The owner's bar:** at least 94% of squares right and no more than two wrong squares " +
                    "on any one board.",
            ),
            "the bar is stated in the owner's words:\n$report",
        )
        assertTrue(
            report.contains("Photographs:") && report.contains("below the bar"),
            "the photographs' standing against the bar is stated per kind:\n$report",
        )
        assertTrue(
            report.contains("Digital boards:") && report.contains("meets the bar"),
            "a kind that meets the bar says so too:\n$report",
        )
        assertTrue(
            report.contains("Reported, never a build gate."),
            "the bar is a reported line, not a threshold:\n$report",
        )
    }

    @Test
    fun `the summary's median read is the middle of an even number of boards`() {
        val boards = listOf(10L, 20L, 30L, 100L).mapIndexed { index, millis ->
            BoardScore(
                board = "board-$index.jpg",
                kind = BoardKind.PHOTOGRAPH,
                squaresRight = 64,
                piecesRight = 32,
                piecesTotal = 32,
                emptyRight = 32,
                emptyTotal = 32,
                unclear = 0,
                millis = millis,
            )
        }

        val report = AccuracyReport(boards).text()

        assertTrue(
            report.contains("25 ms"),
            "with four boards the median read is the average of the middle two (20 and 30):\n$report",
        )
    }
}
