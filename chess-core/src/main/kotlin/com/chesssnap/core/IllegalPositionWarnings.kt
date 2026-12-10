package com.chesssnap.core

/** The kinds of Illegal Position the app warns about. */
enum class IllegalPositionReason {
    TWO_KINGS_OF_ONE_COLOUR,
    TOO_MANY_PAWNS,
    SIDE_NOT_TO_MOVE_IN_CHECK,
    PAWN_ON_BACK_RANK,
}

/**
 * One advisory statement about an Illegal Position: a [reason] a screen can key on and the
 * [message] it can render.
 */
data class IllegalPositionWarning(
    val reason: IllegalPositionReason,
    val message: String,
)

/**
 * Finds what makes a Position illegal, so a screen can warn its owner.
 *
 * This is advice only. Nothing here prevents the Position from being held, edited, formatted as
 * FEN or exported as PGN: a correction passes through illegal states constantly, and a
 * deliberately constructed position is still its owner's to export (ADR-0002).
 */
object IllegalPositionWarnings {

    /** The Illegal Position warnings [position] deserves, in a stable order; empty when legal. */
    fun of(position: Position): List<IllegalPositionWarning> = buildList {
        addAll(twoKingsOfOneColour(position))
        addAll(tooManyPawns(position))
        sideNotToMoveInCheck(position)?.let(::add)
        pawnOnBackRank(position)?.let(::add)
    }

    /**
     * The pawns in [pieces] standing on a back rank, in algebraic order, where no pawn can ever
     * stand. A photograph cannot settle which way round a board is (ADR-0002), so this is also the
     * one placement that tells the app it has read the board the wrong way round.
     */
    fun backRankPawns(pieces: Map<Square, Piece>): List<Square> = pieces
        .filter { (square, piece) -> piece.type == PieceType.PAWN && square.rank in BACK_RANKS }
        .keys
        .sortedBy { it.name }

    private fun twoKingsOfOneColour(position: Position): List<IllegalPositionWarning> =
        position.countByColour(PieceType.KING).entries.mapNotNull { (color, kings) ->
            if (kings > 1) {
                IllegalPositionWarning(
                    reason = IllegalPositionReason.TWO_KINGS_OF_ONE_COLOUR,
                    message = "${color.label()} has $kings kings",
                )
            } else {
                null
            }
        }

    private fun tooManyPawns(position: Position): List<IllegalPositionWarning> =
        position.countByColour(PieceType.PAWN).entries.mapNotNull { (color, pawns) ->
            if (pawns > MAX_PAWNS) {
                IllegalPositionWarning(
                    reason = IllegalPositionReason.TOO_MANY_PAWNS,
                    message = "${color.label()} has $pawns pawns but a game allows at most $MAX_PAWNS",
                )
            } else {
                null
            }
        }

    private fun Position.countByColour(type: PieceType): Map<Color, Int> =
        Color.entries.associateWith { color ->
            pieces.values.count { it == Piece(color, type) }
        }

    private fun sideNotToMoveInCheck(position: Position): IllegalPositionWarning? {
        val defending = position.sideToMove.opposite()
        val defendingKings = position.pieces
            .filterValues { it == Piece(defending, PieceType.KING) }
            .keys
        if (defendingKings.none { position.isAttacked(it, by = position.sideToMove) }) return null

        return IllegalPositionWarning(
            reason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            message = "${defending.label()} is in check but it is ${position.sideToMove.label()} to move",
        )
    }

    private fun pawnOnBackRank(position: Position): IllegalPositionWarning? {
        val offending = backRankPawns(position.pieces)
        if (offending.isEmpty()) return null

        val described = offending.joinToString(", ") { square ->
            val color = position.pieces.getValue(square).color
            "${color.label().lowercase()} pawn on ${square.name}"
        }
        val subject = if (offending.size == 1) {
            "A pawn cannot stand on a back rank"
        } else {
            "Pawns cannot stand on a back rank"
        }
        return IllegalPositionWarning(
            reason = IllegalPositionReason.PAWN_ON_BACK_RANK,
            message = "$subject: $described",
        )
    }

    /**
     * Whether [square] is attacked by any piece of [by]'s colour, following the movement of each
     * piece kind and stopping a sliding piece at the first occupied square.
     */
    private fun Position.isAttacked(square: Square, by: Color): Boolean {
        fun pieceOn(file: Int, rank: Int): Piece? =
            if (file in 0..7 && rank in 0..7) pieceAt(Square(file, rank)) else null

        val pawnRank = if (by == Color.WHITE) square.rank - 1 else square.rank + 1
        for (file in intArrayOf(square.file - 1, square.file + 1)) {
            if (pieceOn(file, pawnRank) == Piece(by, PieceType.PAWN)) return true
        }

        for ((fileStep, rankStep) in KNIGHT_STEPS) {
            if (pieceOn(square.file + fileStep, square.rank + rankStep) == Piece(by, PieceType.KNIGHT)) {
                return true
            }
        }

        for ((fileStep, rankStep) in KING_STEPS) {
            if (pieceOn(square.file + fileStep, square.rank + rankStep) == Piece(by, PieceType.KING)) {
                return true
            }
        }

        for ((fileStep, rankStep) in ORTHOGONAL_STEPS) {
            if (slidesInto(square, fileStep, rankStep, by, ROOK_OR_QUEEN)) return true
        }

        for ((fileStep, rankStep) in DIAGONAL_STEPS) {
            if (slidesInto(square, fileStep, rankStep, by, BISHOP_OR_QUEEN)) return true
        }

        return false
    }

    private fun Position.slidesInto(
        square: Square,
        fileStep: Int,
        rankStep: Int,
        by: Color,
        attackers: Set<PieceType>,
    ): Boolean {
        var file = square.file + fileStep
        var rank = square.rank + rankStep
        while (file in 0..7 && rank in 0..7) {
            val piece = pieceAt(Square(file, rank))
            if (piece != null) return piece.color == by && piece.type in attackers
            file += fileStep
            rank += rankStep
        }
        return false
    }

    private fun Color.opposite(): Color = when (this) {
        Color.WHITE -> Color.BLACK
        Color.BLACK -> Color.WHITE
    }

    private fun Color.label(): String = when (this) {
        Color.WHITE -> "White"
        Color.BLACK -> "Black"
    }

    private const val MAX_PAWNS = 8
    private val BACK_RANKS = setOf(0, 7)

    private val KNIGHT_STEPS = listOf(
        -2 to -1, -2 to 1, -1 to -2, -1 to 2,
        1 to -2, 1 to 2, 2 to -1, 2 to 1,
    )
    private val KING_STEPS = listOf(
        -1 to -1, -1 to 0, -1 to 1, 0 to -1,
        0 to 1, 1 to -1, 1 to 0, 1 to 1,
    )
    private val ORTHOGONAL_STEPS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
    private val DIAGONAL_STEPS = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
    private val ROOK_OR_QUEEN = setOf(PieceType.ROOK, PieceType.QUEEN)
    private val BISHOP_OR_QUEEN = setOf(PieceType.BISHOP, PieceType.QUEEN)
}
