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

        val score = BoardScore.of("scored.jpg", BoardKind.PHOTOGRAPH, BoardSet.SPIKE, expected, read, millis = 123)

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
            set = BoardSet.SPIKE,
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
            set = BoardSet.SPIKE,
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
            set = BoardSet.DRAWN,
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
            set = BoardSet.SPIKE,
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
            set = BoardSet.DRAWN,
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
                set = BoardSet.SPIKE,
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

    @Test
    fun `the report states corner finding, its latency, and that the automatic read is never worse`() {
        val boards = listOf(
            BoardScore("01-top-view.jpg", BoardKind.PHOTOGRAPH, BoardSet.SPIKE, 58, 26, 32, 32, 32, 13, 300),
            BoardScore("06-fianchetto.jpg", BoardKind.PHOTOGRAPH, BoardSet.SPIKE, 51, 24, 32, 27, 32, 16, 400),
        )
        val corners = listOf(
            CornerScore("01-top-view.jpg", classicalSquaresRight = 57, automaticSquaresRight = 58, confidence = 0.52f, millis = 24),
            CornerScore("06-fianchetto.jpg", classicalSquaresRight = 50, automaticSquaresRight = 51, confidence = 0.53f, millis = 28),
            CornerScore("owner-board-01", classicalSquaresRight = null, automaticSquaresRight = null, confidence = 0.03f, millis = 23),
        )

        val report = AccuracyReport(boards, cornerScores = corners).text()

        assertTrue(report.contains("## Corner finding"), "the report has a section for corner finding:\n$report")
        val section = report.substringAfter("## Corner finding")
        assertTrue(
            section.contains(
                "| Board | Corner confidence | Classical | Automatic | Never worse | Corner latency |",
            ),
            "corner finding is reported board by board:\n$report",
        )
        assertTrue(
            section.contains("| 01-top-view.jpg | 0.52 | 57/64 | 58/64 | yes | 24 ms |"),
            "a model-first row names both reads and its own latency:\n$report",
        )
        assertTrue(
            section.contains("| owner-board-01 | 0.03 | not read | not read | yes | 23 ms |"),
            "both paths failing is stated, not hidden:\n$report",
        )
        assertTrue(
            section.contains("**Corner finding latency:** median 24 ms on this run."),
            "the report records corner-finding latency:\n$report",
        )
        assertTrue(
            section.contains("**Never worse than the classical detector:** every fixture."),
            "the report states the model never read a fixture worse:\n$report",
        )
    }

    @Test
    fun `a model-first read worse than the classical detector is stated rather than glossed`() {
        val score = CornerScore(
            "01-top-view.jpg",
            classicalSquaresRight = 58,
            automaticSquaresRight = 56,
            confidence = 0.9f,
            millis = 20,
        )

        val report = AccuracyReport(
            boards = listOf(BoardScore("01-top-view.jpg", BoardKind.PHOTOGRAPH, BoardSet.SPIKE, 56, 24, 32, 32, 32, 8, 300)),
            cornerScores = listOf(score),
        ).text()

        assertTrue(
            report.contains("| 01-top-view.jpg | 0.90 | 58/64 | 56/64 | no | 20 ms |"),
            "a worse model-first read is a no, not an omission:\n$report",
        )
        assertTrue(
            report.contains("**Never worse than the classical detector:** not every fixture."),
            "the report says when the promise is not met:\n$report",
        )
    }

    @Test
    fun `the report states the owner's bar measured on the owner's set, in the same columns, and gates nothing`() {
        val ownerPhoto = BoardScore(
            board = "owner-board-01",
            kind = BoardKind.PHOTOGRAPH,
            set = BoardSet.OWNER,
            squaresRight = 60,
            piecesRight = 28,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 4,
            millis = 200,
        )
        val ownerScreenshot = BoardScore(
            board = "owner-screenshot-01",
            kind = BoardKind.DIGITAL,
            set = BoardSet.OWNER,
            squaresRight = 64,
            piecesRight = 32,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 0,
            millis = 40,
        )
        // The spike's board is far worse than either of the owner's; it must not move the owner's bar.
        val spike = BoardScore(
            board = "06-fianchetto.jpg",
            kind = BoardKind.PHOTOGRAPH,
            set = BoardSet.SPIKE,
            squaresRight = 50,
            piecesRight = 22,
            piecesTotal = 32,
            emptyRight = 28,
            emptyTotal = 32,
            unclear = 16,
            millis = 2000,
        )

        val report = AccuracyReport(
            boards = listOf(spike, ownerPhoto, ownerScreenshot),
            ownerSet = OwnerSet(
                expectedFens = 2,
                approvedByOwner = 1,
                awaited = listOf("2-3 screenshots from the lichess app"),
                readInsideOwnerOutline = listOf("owner-board-01"),
            ),
        ).text()

        assertTrue(report.contains("## The owner's set"), "the report has a section for the owner's set:\n$report")
        val ownerSection = report.substringAfter("## The owner's set")

        assertTrue(
            ownerSection.contains(
                "| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |",
            ),
            "the owner's set is scored by the same columns as every other board:\n$report",
        )
        assertTrue(
            ownerSection.contains(
                "| owner-board-01 | photograph | 60/64 (93.8%) | 28/32 (87.5%) | 32/32 (100.0%) | " +
                    "4 | 4 | no | 200 ms |",
            ),
            "the owner's photograph is a row of its own:\n$report",
        )
        assertTrue(
            ownerSection.contains(
                "| owner-screenshot-01 | digital board | 64/64 (100.0%) | 32/32 (100.0%) | 32/32 (100.0%) | " +
                    "0 | 0 | yes | 40 ms |",
            ),
            "the owner's screenshot is scored by the photographs' own columns:\n$report",
        )
        assertFalse(
            ownerSection.contains("06-fianchetto.jpg"),
            "the owner's set is the owner's boards and not the spike's:\n$report",
        )
        assertTrue(
            ownerSection.contains(
                "**The owner's set:** 2 boards; 124/128 (96.9%) squares right; their worst board has 4 wrong " +
                    "squares — below the bar.",
            ),
            "the bar is measured on the owner's set alone, over its boards, whatever the spike's read:\n$report",
        )
        assertTrue(
            ownerSection.contains(
                "**The owner's set — photographs:** 1 board; 60/64 (93.8%) squares right; their worst board has " +
                    "4 wrong squares — below the bar.",
            ),
            "each kind in the owner's set states its own standing:\n$report",
        )
        assertTrue(
            ownerSection.contains(
                "**The owner's set — digital boards:** 1 board; 64/64 (100.0%) squares right; their worst " +
                    "board has 0 wrong squares — meets the bar.",
            ),
            "a screenshot that meets the bar says so beside a photograph that does not:\n$report",
        )
        assertTrue(
            ownerSection.contains("Expected FENs: 2, labelled by us; approved by the owner: 1."),
            "the report states how many expected FENs the owner has approved:\n$report",
        )
        assertTrue(
            ownerSection.contains("**Read inside the owner's outline (Adjust):** `owner-board-01`."),
            "the report says which owner boards were read after Adjust rather than automatically:\n$report",
        )
        assertTrue(
            ownerSection.contains("**Still awaited from the owner:** 2-3 screenshots from the lichess app."),
            "the report says what the owner's set still waits on:\n$report",
        )
        assertTrue(
            ownerSection.contains("Reported, never a build gate."),
            "the bar on the owner's set is reported, never asserted:\n$report",
        )
    }

    @Test
    fun `an owner's set that meets the bar says so`() {
        val boards = listOf(
            BoardScore(
                board = "owner-board-01",
                kind = BoardKind.PHOTOGRAPH,
                set = BoardSet.OWNER,
                squaresRight = 63,
                piecesRight = 31,
                piecesTotal = 32,
                emptyRight = 32,
                emptyTotal = 32,
                unclear = 1,
                millis = 200,
            ),
            BoardScore(
                board = "owner-screenshot-01",
                kind = BoardKind.DIGITAL,
                set = BoardSet.OWNER,
                squaresRight = 64,
                piecesRight = 32,
                piecesTotal = 32,
                emptyRight = 32,
                emptyTotal = 32,
                unclear = 0,
                millis = 40,
            ),
        )

        val report = AccuracyReport(
            boards = boards,
            ownerSet = OwnerSet(expectedFens = 2, approvedByOwner = 2, awaited = emptyList()),
        ).text()

        assertTrue(
            report.contains(
                "**The owner's set:** 2 boards; 127/128 (99.2%) squares right; their worst board has 1 wrong " +
                    "square — meets the bar.",
            ),
            "the owner's set states that it meets the bar:\n$report",
        )
        assertFalse(report.contains("Still awaited"), "nothing is awaited once the set is complete:\n$report")
    }

    @Test
    fun `an owner's set with no board read says the bar is not measured rather than met`() {
        val spike = BoardScore(
            board = "01-top-view.jpg",
            kind = BoardKind.PHOTOGRAPH,
            set = BoardSet.SPIKE,
            squaresRight = 64,
            piecesRight = 32,
            piecesTotal = 32,
            emptyRight = 32,
            emptyTotal = 32,
            unclear = 0,
            millis = 100,
        )

        val report = AccuracyReport(
            boards = listOf(spike),
            ownerSet = OwnerSet(
                expectedFens = 0,
                approvedByOwner = 0,
                awaited = listOf("10-20 photographs of the owner's own boards"),
            ),
        ).text()

        assertTrue(
            report.contains("No board of the owner's set was read, so the bar is not measured on it yet."),
            "an empty owner's set does not claim the bar is met:\n$report",
        )
        assertFalse(report.contains("**The owner's set:**"), "no standing is claimed without a board:\n$report")
    }
}
