package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FenTest {

    private data class RoundTripCase(
        val description: String,
        val fen: String,
    )

    @Test
    fun `FEN parse then format round-trips losslessly`() {
        val cases = listOf(
            RoundTripCase(
                description = "initial position, empty declared fields",
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1",
            ),
            RoundTripCase(
                description = "empty board with empty declared fields",
                fen = "8/8/8/8/8/8/8/8 w - - 0 1",
            ),
            RoundTripCase(
                description = "black to move",
                fen = "4k3/8/8/8/8/8/8/4K3 b - - 0 1",
            ),
            RoundTripCase(
                description = "all four castling rights",
                fen = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
            ),
            RoundTripCase(
                description = "some castling rights",
                fen = "r3k2r/8/8/8/8/8/8/R3K2R b Kq - 0 1",
            ),
            RoundTripCase(
                description = "en passant target with empty castling",
                fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b - e3 0 1",
            ),
            RoundTripCase(
                description = "non-default halfmove and fullmove counters",
                fen = "r3k2r/8/8/3pP3/8/8/8/R3K2R w KQkq d6 37 42",
            ),
            RoundTripCase(
                description = "large counters",
                fen = "4k3/8/8/8/8/8/8/4K3 b - - 150 999",
            ),
            RoundTripCase(
                description = "digits and empty ranks in the placement",
                fen = "4k3/8/8/8/8/8/2P5/4K3 w - - 0 1",
            ),
        )

        for (case in cases) {
            val formatted = Fen.format(Fen.parse(case.fen))
            assertEquals(case.fen, formatted, case.description)
        }
    }

    @Test
    fun `parse and format are inverse for every round-trip case`() {
        val cases = listOf(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "8/8/8/8/8/8/8/8 b - - 0 1",
            "r3k2r/8/8/3pP3/8/8/8/R3K2R b Kq d6 37 42",
        )

        for (fen in cases) {
            val parsed = Fen.parse(fen)
            assertEquals(parsed, Fen.parse(Fen.format(parsed)), fen)
        }
    }

    private data class DeclaredFieldsCase(
        val description: String,
        val fen: String,
        val sideToMove: Color,
        val castlingRights: Set<CastlingRight>,
        val enPassantTarget: Square?,
        val halfmoveClock: Int,
        val fullmoveNumber: Int,
    )

    @Test
    fun `FEN parse reads every declared field`() {
        val cases = listOf(
            DeclaredFieldsCase(
                description = "empty fields",
                fen = "4k3/8/8/8/8/8/8/4K3 w - - 0 1",
                sideToMove = Color.WHITE,
                castlingRights = emptySet(),
                enPassantTarget = null,
                halfmoveClock = 0,
                fullmoveNumber = 1,
            ),
            DeclaredFieldsCase(
                description = "declared values",
                fen = "r3k2r/8/8/3pP3/8/8/8/R3K2R b KQkq d6 37 42",
                sideToMove = Color.BLACK,
                castlingRights = setOf(
                    CastlingRight.WHITE_KING_SIDE,
                    CastlingRight.WHITE_QUEEN_SIDE,
                    CastlingRight.BLACK_KING_SIDE,
                    CastlingRight.BLACK_QUEEN_SIDE,
                ),
                enPassantTarget = Square.of("d6"),
                halfmoveClock = 37,
                fullmoveNumber = 42,
            ),
        )

        for (case in cases) {
            val position = Fen.parse(case.fen)
            assertEquals(case.sideToMove, position.sideToMove, case.description)
            assertEquals(case.castlingRights, position.castlingRights, case.description)
            assertEquals(case.enPassantTarget, position.enPassantTarget, case.description)
            assertEquals(case.halfmoveClock, position.halfmoveClock, case.description)
            assertEquals(case.fullmoveNumber, position.fullmoveNumber, case.description)
        }
    }

    @Test
    fun `a Position with no declared fields formats with the empty FEN values`() {
        val parsed = Fen.parse("r3k2r/8/8/8/8/8/8/R3K2R b Kq e3 17 42")
        val position = Position(pieces = parsed.pieces)

        assertEquals(Color.WHITE, position.sideToMove)
        assertEquals(emptySet(), position.castlingRights)
        assertNull(position.enPassantTarget)
        assertEquals(0, position.halfmoveClock)
        assertEquals(1, position.fullmoveNumber)
        assertEquals("r3k2r/8/8/8/8/8/8/R3K2R w - - 0 1", Fen.format(position))
    }

    @Test
    fun `FEN letters name the pieces they stand for`() {
        val position = Fen.parse("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1")
        val expected = mapOf(
            "a8" to Piece(Color.BLACK, PieceType.ROOK),
            "b8" to Piece(Color.BLACK, PieceType.KNIGHT),
            "c8" to Piece(Color.BLACK, PieceType.BISHOP),
            "d8" to Piece(Color.BLACK, PieceType.QUEEN),
            "e8" to Piece(Color.BLACK, PieceType.KING),
            "f8" to Piece(Color.BLACK, PieceType.BISHOP),
            "g8" to Piece(Color.BLACK, PieceType.KNIGHT),
            "h8" to Piece(Color.BLACK, PieceType.ROOK),
            "a7" to Piece(Color.BLACK, PieceType.PAWN),
            "h2" to Piece(Color.WHITE, PieceType.PAWN),
            "a1" to Piece(Color.WHITE, PieceType.ROOK),
            "b1" to Piece(Color.WHITE, PieceType.KNIGHT),
            "c1" to Piece(Color.WHITE, PieceType.BISHOP),
            "d1" to Piece(Color.WHITE, PieceType.QUEEN),
            "e1" to Piece(Color.WHITE, PieceType.KING),
            "f1" to Piece(Color.WHITE, PieceType.BISHOP),
            "g1" to Piece(Color.WHITE, PieceType.KNIGHT),
            "h1" to Piece(Color.WHITE, PieceType.ROOK),
        )

        assertEquals(32, position.pieces.size)
        for ((name, piece) in expected) {
            assertEquals(piece, position.pieceAt(Square.of(name)), name)
        }
        assertNull(position.pieceAt(Square.of("e4")))
    }

    private data class NormalisationCase(
        val description: String,
        val input: String,
        val canonical: String,
    )

    @Test
    fun `FEN is normalised to canonical whitespace and castling order`() {
        val cases = listOf(
            NormalisationCase(
                description = "surrounding and repeated whitespace",
                input = "  4k3/8/8/8/8/8/8/4K3 \t w\t-\t-\t0\t1  ",
                canonical = "4k3/8/8/8/8/8/8/4K3 w - - 0 1",
            ),
            NormalisationCase(
                description = "castling letters in another order",
                input = "r3k2r/8/8/8/8/8/8/R3K2R w qkQK - 0 1",
                canonical = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1",
            ),
        )

        for (case in cases) {
            assertEquals(case.canonical, Fen.format(Fen.parse(case.input)), case.description)
        }
    }

    @Test
    fun `malformed FEN is refused`() {
        val cases = listOf(
            "no fields" to "",
            "rank with nine squares" to "P8/8/8/8/8/8/8/8 w - - 0 1",
            "zero empty-square count" to "08/8/8/8/8/8/8/8 w - - 0 1",
            "too few fields" to "8/8/8/8/8/8/8/8 w - - 0",
            "too many fields" to "8/8/8/8/8/8/8/8 w - - 0 1 extra",
            "seven ranks" to "8/8/8/8/8/8/8 w - - 0 1",
            "nine ranks" to "8/8/8/8/8/8/8/8/8 w - - 0 1",
            "rank too short" to "7/8/8/8/8/8/8/8 w - - 0 1",
            "rank too long" to "9/8/8/8/8/8/8/8 w - - 0 1",
            "unknown piece" to "8/8/8/8/8/8/8/x7 w - - 0 1",
            "unknown side to move" to "8/8/8/8/8/8/8/8 x - - 0 1",
            "unknown castling right" to "8/8/8/8/8/8/8/8 w KX - 0 1",
            "duplicate castling right" to "8/8/8/8/8/8/8/8 w KK - 0 1",
            "unknown en passant square" to "8/8/8/8/8/8/8/8 w - e9 0 1",
            "negative halfmove clock" to "8/8/8/8/8/8/8/8 w - - -1 1",
            "zero fullmove number" to "8/8/8/8/8/8/8/8 w - - 0 0",
            "non-numeric halfmove clock" to "8/8/8/8/8/8/8/8 w - - x 1",
            "leading zero in a counter" to "8/8/8/8/8/8/8/8 w - - 01 1",
        )

        for ((description, fen) in cases) {
            assertFailsWith<FenParseException>(description) { Fen.parse(fen) }
        }
    }
}
