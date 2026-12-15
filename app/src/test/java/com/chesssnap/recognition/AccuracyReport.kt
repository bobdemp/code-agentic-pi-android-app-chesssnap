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
 * Which fixture set a reported board belongs to: the spike's photographs, the Digital boards drawn from
 * the app's own artwork, or the owner's own boards (#42).
 *
 * The owner's bar is measured on [OWNER] alone, so the set is recorded per board rather than read off a
 * name: a board that was not the owner's cannot move the owner's number.
 */
internal enum class BoardSet { SPIKE, DRAWN, OWNER }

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
    val set: BoardSet,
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
            set: BoardSet,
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
                set = set,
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
 * One fixture's corner finding, as the report states it: the model's confidence, what the classical
 * detector read with the model stood down, what the model-first Recogniser read, and the model's own
 * latency.
 *
 * A read is [classicalSquaresRight] or [automaticSquaresRight] squares of 64; `null` is a path that did
 * not read the board at all (No Board Found or Unreadable Board — the RecognitionResult knows which, and
 * this report does not guess). [neverWorse] is the promise ADR-0019 makes on the fixtures measured: the
 * automatic read is at least the classical one, so consulting the model can cost a scan time but not
 * accuracy.
 */
internal data class CornerScore(
    val board: String,
    val classicalSquaresRight: Int?,
    val automaticSquaresRight: Int?,
    val confidence: Float,
    val millis: Long,
) {
    init {
        require(board.isNotBlank()) { "a reported board needs a name" }
        require(classicalSquaresRight == null || classicalSquaresRight in 0..SQUARES_PER_BOARD) {
            "the classical read cannot be $classicalSquaresRight of $SQUARES_PER_BOARD squares"
        }
        require(automaticSquaresRight == null || automaticSquaresRight in 0..SQUARES_PER_BOARD) {
            "the automatic read cannot be $automaticSquaresRight of $SQUARES_PER_BOARD squares"
        }
        require(confidence in 0f..1f) { "a corner model's confidence is between 0 and 1, was $confidence" }
        require(millis >= 0) { "corner finding cannot take negative time, was $millis ms" }
    }

    /** Whether the model-first read is at least the classical one: the promise the model is allowed to make. */
    val neverWorse: Boolean
        get() {
            val automatic = automaticSquaresRight
            val classical = classicalSquaresRight
            return when {
                automatic == null && classical == null -> true
                automatic != null && classical == null -> true
                automatic == null -> false
                else -> checkNotNull(automatic) >= checkNotNull(classical)
            }
        }
}

/**
 * The owner's set's standing beyond its rows: how many expected FENs the set holds, how many of them the
 * owner has approved, and what the set still awaits from the owner.
 *
 * The rows themselves are the [BoardScore]s whose set is [BoardSet.OWNER]; this is the provenance the
 * report states beside them, so the owner can see what the number rests on (#42).
 */
internal data class OwnerSet(
    val expectedFens: Int,
    val approvedByOwner: Int,
    val awaited: List<String>,
    val readInsideOwnerOutline: List<String> = emptyList(),
) {
    init {
        require(expectedFens >= 0) { "the owner's set cannot hold negative FENs, was $expectedFens" }
        require(approvedByOwner in 0..expectedFens) {
            "$approvedByOwner of $expectedFens expected FENs approved by the owner is not a count"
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
 *
 * When the owner's set is measured ([ownerSet] is given), the report adds a section of its own: the
 * owner's boards in the same columns, how many of their expected FENs the owner has approved, what the
 * set still awaits, and the bar measured on the owner's set alone. An owner board is never reported
 * without that standing, so a number cannot be quoted without saying what it rests on.
 */
internal class AccuracyReport(
    private val boards: List<BoardScore>,
    private val ownerSet: OwnerSet? = null,
    private val cornerScores: List<CornerScore> = emptyList(),
) {
    init {
        require(ownerSet != null || boards.none { it.set == BoardSet.OWNER }) {
            "an owner board needs the owner's set standing: expected FENs, approvals and what is still awaited"
        }
    }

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
        appendTable()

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
        appendLine(worstLine(boards) ?: "**Worst board:** no board was read.")
        appendLine()
        appendLine(BAR_LINE)
        for (kind in BoardKind.entries) {
            val rows = boards.filter { it.kind == kind }
            if (rows.isNotEmpty()) appendLine(standingLine(kind.pluralLabel.replaceFirstChar { it.uppercase() }, rows))
        }
        appendLine("Reported, never a build gate.")

        if (cornerScores.isNotEmpty()) appendCornerFinding()
        if (ownerSet != null) appendOwnerSet(ownerSet)
    }

    /**
     * Corner finding, board by board: what the model said, what each path read, and how long the model
     * took. This is where the report shows the model never reads a fixture worse than the detector it
     * falls back to (ADR-0019).
     */
    private fun StringBuilder.appendCornerFinding() {
        appendLine()
        appendLine("## Corner finding")
        appendLine()
        appendLine(
            "`corner-model.onnx` is consulted before the classical detector, and the classical detector " +
                "answers when the model is unsure or its outline is not a checkerboard (ADR-0019). " +
                "`Classical` is the same Recogniser with the model stood down; `Automatic` is what the " +
                "app reads. A path that did not read the board says so.",
        )
        appendLine()
        appendLine("| Board | Corner confidence | Classical | Automatic | Never worse | Corner latency |")
        appendLine("|---|---|---|---|---|---|")
        for (corner in cornerScores) {
            appendLine(
                "| ${corner.board} | ${twoDecimals(corner.confidence)} | " +
                    "${readOf(corner.classicalSquaresRight)} | ${readOf(corner.automaticSquaresRight)} | " +
                    "${yesNo(corner.neverWorse)} | ${corner.millis} ms |",
            )
        }
        appendLine()
        appendLine("**Corner finding latency:** median ${medianOf(cornerScores.map { it.millis })} ms on this run.")
        val neverWorse = cornerScores.all { it.neverWorse }
        appendLine(
            "**Never worse than the classical detector:** " +
                if (neverWorse) "every fixture." else "not every fixture.",
        )
    }

    /** One path's read as the corner table states it: squares of 64, or that it did not read. */
    private fun readOf(squaresRight: Int?): String = squaresRight?.let { "$it/$SQUARES_PER_BOARD" } ?: "not read"

    private fun twoDecimals(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

    /** The owner's set, in the same columns, with the bar measured on it and what it still rests on. */
    private fun StringBuilder.appendOwnerSet(ownerSet: OwnerSet) {
        val rows = boards.filter { it.set == BoardSet.OWNER }
        appendLine()
        appendLine("## The owner's set")
        appendLine()
        appendLine(
            "The owner's own boards, scored by the same rules in the same columns as every other fixture. " +
                "Expected FENs: ${ownerSet.expectedFens}, labelled by us; approved by the owner: " +
                "${ownerSet.approvedByOwner}.",
        )
        if (ownerSet.awaited.isNotEmpty()) {
            appendLine("**Still awaited from the owner:** ${ownerSet.awaited.joinToString("; ")}.")
        }
        appendLine()

        if (rows.isEmpty()) {
            appendLine("No board of the owner's set was read, so the bar is not measured on it yet.")
            appendLine("Reported, never a build gate.")
            return
        }

        appendTable(rows)
        if (ownerSet.readInsideOwnerOutline.isNotEmpty()) {
            appendLine()
            appendLine(
                "**Read inside the owner's outline (Adjust):** " +
                    ownerSet.readInsideOwnerOutline.joinToString(", ") { "`$it`" } +
                    ". The Recogniser's own outline is refused on those boards (ADR-0016), so their rows are " +
                    "the read the owner gets, not the automatic one.",
            )
        }
        appendLine()
        worstLine(rows)?.let { appendLine(it) }
        appendLine()
        appendLine(BAR_LINE)
        appendLine(standingLine("The owner's set", rows))
        val kinds = BoardKind.entries.filter { kind -> rows.any { it.kind == kind } }
        if (kinds.size > 1) {
            for (kind in kinds) {
                appendLine(standingLine("The owner's set — ${kind.pluralLabel}", rows.filter { it.kind == kind }))
            }
        }
        appendLine("Reported, never a build gate.")
    }

    private fun StringBuilder.appendTable(rows: List<BoardScore> = boards) {
        appendLine(TABLE_HEADER)
        appendLine(TABLE_DIVIDER)
        for (board in rows) {
            appendLine(
                "| ${board.board} | ${board.kind.label} | " +
                    "${fraction(board.squaresRight, SQUARES_PER_BOARD)} | " +
                    "${fraction(board.piecesRight, board.piecesTotal)} | " +
                    "${fraction(board.emptyRight, board.emptyTotal)} | ${board.unclear} | " +
                    "${board.wrongSquares} | ${yesNo(board.exactlyRight)} | ${board.millis} ms |",
            )
        }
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

    private fun worstLine(rows: List<BoardScore>): String? {
        val worst = worstOf(rows) ?: return null
        return "**Worst board:** `${worst.board}` — ${worst.wrongSquares} wrong squares."
    }

    /** The bar's standing for [rows]: their own square share and their own worst board, never a wider set's. */
    private fun standingLine(label: String, rows: List<BoardScore>): String {
        val squaresRight = rows.sumOf { it.squaresRight }
        val squaresTotal = SQUARES_PER_BOARD * rows.size
        val worst = worstOf(rows)?.wrongSquares ?: 0
        val barMet = squaresRight * 100 >= BAR_SQUARE_PERCENT * squaresTotal && worst <= BAR_WRONG_SQUARES
        val standing = if (barMet) "meets the bar" else "below the bar"
        return "**$label:** ${rows.size} ${plural(rows.size, "board")}; " +
            "${fraction(squaresRight, squaresTotal)} squares right; their worst board has $worst wrong " +
            "${plural(worst, "square")} — $standing."
    }

    private fun worstOf(rows: List<BoardScore>): BoardScore? =
        rows.maxWithOrNull(compareBy<BoardScore> { it.wrongSquares }.thenBy { it.board })

    private fun medianMillis(rows: List<BoardScore>): String = medianOf(rows.map { it.millis })

    private fun medianOf(values: List<Long>): String {
        if (values.isEmpty()) return "n/a"
        val sorted = values.sorted()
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
        const val TABLE_HEADER =
            "| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |"
        const val TABLE_DIVIDER = "|---|---|---|---|---|---|---|---|---|"
    }
}
