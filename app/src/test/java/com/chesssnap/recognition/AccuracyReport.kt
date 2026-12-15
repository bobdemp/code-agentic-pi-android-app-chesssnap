package com.chesssnap.recognition

import com.chesssnap.core.Position
import com.chesssnap.core.Square
import java.io.File
import java.util.Locale

private const val SQUARES_PER_BOARD = 64

/** What a reported board is: a photograph of a Physical board, or a flat Digital board. */
internal enum class BoardKind(val label: String, val pluralLabel: String) {
    PHOTOGRAPH("photograph", "photographs"),
    DIGITAL("digital board", "digital boards"),
}

/**
 * One board's result in the recogniser's accuracy report.
 *
 * Every number is about the same external thing the report is about: what a [Scan] read, compared with
 * the Position the board holds. A square is right when the read put the same piece (or emptiness) there
 * as the Position does, so [wrongSquares] is `64 - squaresRight` and [exactlyRight] is that count being
 * zero. Pieces and empty squares are counted separately because the bar is about squares while a reader
 * wants to know which kind of square went wrong. [unclear] is the count Confirm shows its owner, and
 * [millis] is the read's wall-clock time.
 */
internal data class BoardScore(
    val board: String,
    val kind: BoardKind,
    val squaresRight: Int,
    val piecesRight: Int,
    val piecesTotal: Int,
    val emptyRight: Int,
    val emptyTotal: Int,
    val unclear: Int,
    val millis: Long,
) {
    init {
        require(board.isNotBlank()) { "a reported board needs a name" }
        require(squaresRight in 0..SQUARES_PER_BOARD) { "a board has $SQUARES_PER_BOARD squares, was $squaresRight" }
        require(piecesRight in 0..piecesTotal) { "$piecesRight of $piecesTotal pieces is not a count" }
        require(emptyRight in 0..emptyTotal) { "$emptyRight of $emptyTotal empty squares is not a count" }
        require(piecesTotal + emptyTotal == SQUARES_PER_BOARD) {
            "$piecesTotal pieces and $emptyTotal empty squares do not make $SQUARES_PER_BOARD"
        }
        require(unclear in 0..SQUARES_PER_BOARD) { "unclear squares are on a board, was $unclear" }
        require(millis >= 0) { "a read cannot take negative time, was $millis ms" }
    }

    val wrongSquares: Int get() = SQUARES_PER_BOARD - squaresRight

    val exactlyRight: Boolean get() = wrongSquares == 0

    companion object {
        /** [read] scored against the Position [expected], as one row of the report. */
        fun of(
            board: String,
            kind: BoardKind,
            expected: Position,
            read: RecognitionResult.BoardRead,
            millis: Long,
        ): BoardScore {
            var squaresRight = 0
            var piecesRight = 0
            var piecesTotal = 0
            var emptyRight = 0
            var emptyTotal = 0
            for (rank in 0..7) {
                for (file in 0..7) {
                    val square = Square(file, rank)
                    val want = expected.pieces[square]
                    val got = read.squares.getValue(square).piece
                    if (want == got) squaresRight++
                    if (want == null) {
                        emptyTotal++
                        if (got == null) emptyRight++
                    } else {
                        piecesTotal++
                        if (want == got) piecesRight++
                    }
                }
            }
            return BoardScore(
                board = board,
                kind = kind,
                squaresRight = squaresRight,
                piecesRight = piecesRight,
                piecesTotal = piecesTotal,
                emptyRight = emptyRight,
                emptyTotal = emptyTotal,
                unclear = UnclearSquares.count(read.squares),
                millis = millis,
            )
        }
    }
}

/**
 * The accuracy report a real-pipeline test run leaves behind.
 *
 * One table and one set of columns hold every board, whichever kind it is, so a photograph and a Digital
 * board can be compared row for row. Below it, the report states the worst board's wrong-square count and
 * the bar the owner was given — at least 94% of squares right, no more than two wrong squares on any one
 * board — as reported lines. **The bar gates nothing:** this type computes and writes it, and no test
 * asserts a build fails on it. The per-fixture floors are a separate, deliberately lower assertion.
 */
internal class AccuracyReport(private val boards: List<BoardScore>) {

    /** The report as the Markdown a reviewer reads and CI uploads. */
    fun text(): String = buildString {
        appendLine("# Recogniser accuracy on the fixture boards")
        appendLine()
        appendLine(
            "Every board is a Scan read through `RealBoardRecogniser`, scored against the Position it holds " +
                "with `chess-core`. Photographs and Digital boards share one table and one set of columns, so " +
                "the two paths are comparable. This report is written by the test run; the owner's bar below " +
                "is reported, never asserted as a build gate.",
        )
        appendLine()
        appendLine("| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |")
        appendLine("|---|---|---|---|---|---|---|---|---|")
        for (board in boards) {
            appendLine(
                "| ${board.board} | ${board.kind.label} | " +
                    "${fraction(board.squaresRight, SQUARES_PER_BOARD)} | " +
                    "${fraction(board.piecesRight, board.piecesTotal)} | " +
                    "${fraction(board.emptyRight, board.emptyTotal)} | ${board.unclear} | " +
                    "${board.wrongSquares} | ${yesNo(board.exactlyRight)} | ${board.millis} ms |",
            )
        }

        appendLine()
        appendLine("## Summary")
        appendLine()
        appendLine("| Kind | Boards | Squares | Pieces | Empty | Median read | Worst board |")
        appendLine("|---|---|---|---|---|---|---|")
        for (kind in BoardKind.entries) {
            val rows = boards.filter { it.kind == kind }
            if (rows.isNotEmpty()) appendLine(summaryRow(kind.label, rows))
        }
        appendLine(summaryRow("all boards", boards))

        appendLine()
        appendLine(worstLine())
        appendLine()
        appendLine(BAR_LINE)
        for (kind in BoardKind.entries) {
            val rows = boards.filter { it.kind == kind }
            if (rows.isNotEmpty()) appendLine(barStatusLine(kind, rows))
        }
        appendLine("Reported, never a build gate.")
    }

    /** Write the report where the test run and the CI artifact expect it. */
    fun writeTo(file: File) {
        file.parentFile?.mkdirs()
        file.writeText(text())
    }

    private fun summaryRow(label: String, rows: List<BoardScore>): String {
        val squaresRight = rows.sumOf { it.squaresRight }
        val piecesRight = rows.sumOf { it.piecesRight }
        val piecesTotal = rows.sumOf { it.piecesTotal }
        val emptyRight = rows.sumOf { it.emptyRight }
        val emptyTotal = rows.sumOf { it.emptyTotal }
        val worst = worstOf(rows)
        val worstBoard = worst?.let { "`${it.board}` (${it.wrongSquares} wrong)" } ?: "none"
        return "| $label | ${rows.size} | ${fraction(squaresRight, SQUARES_PER_BOARD * rows.size)} | " +
            "${fraction(piecesRight, piecesTotal)} | ${fraction(emptyRight, emptyTotal)} | " +
            "${medianMillis(rows)} ms | $worstBoard |"
    }

    private fun worstLine(): String {
        val worst = worstOf(boards)
            ?: return "**Worst board:** no board was read."
        return "**Worst board:** `${worst.board}` — ${worst.wrongSquares} wrong squares."
    }

    private fun barStatusLine(kind: BoardKind, rows: List<BoardScore>): String {
        val squaresRight = rows.sumOf { it.squaresRight }
        val squaresTotal = SQUARES_PER_BOARD * rows.size
        val worst = worstOf(rows)?.wrongSquares ?: 0
        val barMet = squaresRight * 100 >= BAR_SQUARE_PERCENT * squaresTotal && worst <= BAR_WRONG_SQUARES
        val standing = if (barMet) "meets the bar" else "below the bar"
        return "**${kind.pluralLabel.replaceFirstChar { it.uppercase() }}:** " +
            "${fraction(squaresRight, squaresTotal)} squares right; their worst board has $worst wrong " +
            "${plural(worst, "square")} — $standing."
    }

    private fun worstOf(rows: List<BoardScore>): BoardScore? =
        rows.maxWithOrNull(compareBy<BoardScore> { it.wrongSquares }.thenBy { it.board })

    private fun medianMillis(rows: List<BoardScore>): String {
        if (rows.isEmpty()) return "n/a"
        val sorted = rows.map { it.millis }.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2].toDouble()
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        return if (median % 1.0 == 0.0) {
            median.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", median)
        }
    }

    private fun fraction(right: Int, total: Int): String =
        "$right/$total (${if (total == 0) "n/a" else percent(right, total)})"

    private fun percent(right: Int, total: Int): String =
        String.format(Locale.ROOT, "%.1f%%", 100.0 * right / total)

    private fun yesNo(value: Boolean): String = if (value) "yes" else "no"

    private fun plural(count: Int, noun: String): String = if (count == 1) noun else "${noun}s"

    private companion object {
        const val BAR_SQUARE_PERCENT = 94
        const val BAR_WRONG_SQUARES = 2
        const val BAR_LINE =
            "**The owner's bar:** at least $BAR_SQUARE_PERCENT% of squares right and no more than two " +
                "wrong squares on any one board."
    }
}
