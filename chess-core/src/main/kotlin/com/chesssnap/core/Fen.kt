package com.chesssnap.core

/** A FEN string that is not a structurally valid Position. */
class FenParseException(message: String) : IllegalArgumentException(message)

/**
 * The FEN codec: a Position to the standard six-field single-line notation and back.
 *
 * Formatting a Position produces its canonical FEN: piece placement, `-` fields, castling rights
 * and non-default counters all survive a parse and format round trip. Only whitespace and the
 * order of castling letters are normalised. Parsing checks the shape of the notation only: an
 * Illegal Position parses, formats and exports like any other.
 */
object Fen {

    /** The Position [fen] describes. */
    fun parse(fen: String): Position {
        val fields = fen.trim().split(WHITESPACE)
        if (fields.size != FIELDS) {
            throw FenParseException("a FEN has $FIELDS fields, found ${fields.size}: \"$fen\"")
        }

        return Position(
            pieces = parsePlacement(fields[0]),
            sideToMove = parseSideToMove(fields[1]),
            castlingRights = parseCastlingRights(fields[2]),
            enPassantTarget = parseEnPassantTarget(fields[3]),
            halfmoveClock = parseCounter(fields[4], "halfmove clock", minimum = 0),
            fullmoveNumber = parseCounter(fields[5], "fullmove number", minimum = 1),
        )
    }

    /** The canonical FEN of [position]. */
    fun format(position: Position): String = buildString {
        append(formatPlacement(position.pieces))
        append(' ')
        append(if (position.sideToMove == Color.WHITE) 'w' else 'b')
        append(' ')
        append(formatCastlingRights(position.castlingRights))
        append(' ')
        append(position.enPassantTarget?.name ?: "-")
        append(' ')
        append(position.halfmoveClock)
        append(' ')
        append(position.fullmoveNumber)
    }

    private fun parsePlacement(placement: String): Map<Square, Piece> {
        val ranks = placement.split('/')
        if (ranks.size != RANKS) {
            throw FenParseException("piece placement has ${ranks.size} ranks, expected $RANKS")
        }

        val pieces = mutableMapOf<Square, Piece>()
        for ((index, rankText) in ranks.withIndex()) {
            val rank = RANKS - 1 - index
            var file = 0
            for (symbol in rankText) {
                when {
                    symbol in '1'..'8' -> file += symbol.digitToInt()
                    symbol.isDigit() -> throw FenParseException(
                        "invalid empty-square count \"$symbol\" on rank ${rank + 1}",
                    )
                    else -> {
                        val piece = PIECES_BY_FEN[symbol]
                            ?: throw FenParseException("unknown piece \"$symbol\" on rank ${rank + 1}")
                        if (file > FILES - 1) {
                            throw FenParseException("rank ${rank + 1} has more than $FILES squares")
                        }
                        pieces[Square(file, rank)] = piece
                        file++
                    }
                }
                if (file > FILES) {
                    throw FenParseException("rank ${rank + 1} has more than $FILES squares")
                }
            }
            if (file != FILES) {
                throw FenParseException("rank ${rank + 1} has $file squares, expected $FILES")
            }
        }
        return pieces
    }

    private fun parseSideToMove(field: String): Color = when (field) {
        "w" -> Color.WHITE
        "b" -> Color.BLACK
        else -> throw FenParseException("side to move must be \"w\" or \"b\", was \"$field\"")
    }

    private fun parseCastlingRights(field: String): Set<CastlingRight> {
        if (field == "-") return emptySet()

        val rights = field.map { symbol ->
            CASTLING_RIGHTS_BY_FEN[symbol]
                ?: throw FenParseException("unknown castling right \"$symbol\"")
        }
        if (rights.toSet().size != rights.size) {
            throw FenParseException("duplicate castling right in \"$field\"")
        }
        return rights.toSet()
    }

    private fun parseEnPassantTarget(field: String): Square? {
        if (field == "-") return null
        return try {
            Square.of(field)
        } catch (exception: IllegalArgumentException) {
            throw FenParseException("en passant target must be \"-\" or algebraic, was \"$field\"")
        }
    }

    private fun parseCounter(field: String, name: String, minimum: Int): Int {
        if (field.isEmpty() || field.any { !it.isDigit() }) {
            throw FenParseException("$name must be a non-negative number, was \"$field\"")
        }
        if (field.length > 1 && field[0] == '0') {
            throw FenParseException("$name must not have a leading zero, was \"$field\"")
        }
        val value = field.toIntOrNull()
            ?: throw FenParseException("$name is too large: \"$field\"")
        if (value < minimum) {
            throw FenParseException("$name must be at least $minimum, was $value")
        }
        return value
    }

    private fun formatPlacement(pieces: Map<Square, Piece>): String = buildString {
        for (rank in RANKS - 1 downTo 0) {
            if (rank != RANKS - 1) append('/')
            var empty = 0
            for (file in 0 until FILES) {
                val piece = pieces[Square(file, rank)]
                if (piece == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        append(empty)
                        empty = 0
                    }
                    append(FEN_BY_PIECE.getValue(piece))
                }
            }
            if (empty > 0) append(empty)
        }
    }

    private fun formatCastlingRights(rights: Set<CastlingRight>): String {
        if (rights.isEmpty()) return "-"
        return buildString {
            if (CastlingRight.WHITE_KING_SIDE in rights) append('K')
            if (CastlingRight.WHITE_QUEEN_SIDE in rights) append('Q')
            if (CastlingRight.BLACK_KING_SIDE in rights) append('k')
            if (CastlingRight.BLACK_QUEEN_SIDE in rights) append('q')
        }
    }

    private const val FILES = 8
    private const val RANKS = 8
    private const val FIELDS = 6
    private val WHITESPACE = Regex("\\s+")

    private val PIECES_BY_FEN: Map<Char, Piece> = mapOf(
        'K' to Piece(Color.WHITE, PieceType.KING),
        'Q' to Piece(Color.WHITE, PieceType.QUEEN),
        'R' to Piece(Color.WHITE, PieceType.ROOK),
        'B' to Piece(Color.WHITE, PieceType.BISHOP),
        'N' to Piece(Color.WHITE, PieceType.KNIGHT),
        'P' to Piece(Color.WHITE, PieceType.PAWN),
        'k' to Piece(Color.BLACK, PieceType.KING),
        'q' to Piece(Color.BLACK, PieceType.QUEEN),
        'r' to Piece(Color.BLACK, PieceType.ROOK),
        'b' to Piece(Color.BLACK, PieceType.BISHOP),
        'n' to Piece(Color.BLACK, PieceType.KNIGHT),
        'p' to Piece(Color.BLACK, PieceType.PAWN),
    )
    private val FEN_BY_PIECE: Map<Piece, Char> = PIECES_BY_FEN.entries.associate { (fen, piece) -> piece to fen }

    private val CASTLING_RIGHTS_BY_FEN: Map<Char, CastlingRight> = mapOf(
        'K' to CastlingRight.WHITE_KING_SIDE,
        'Q' to CastlingRight.WHITE_QUEEN_SIDE,
        'k' to CastlingRight.BLACK_KING_SIDE,
        'q' to CastlingRight.BLACK_QUEEN_SIDE,
    )
}
