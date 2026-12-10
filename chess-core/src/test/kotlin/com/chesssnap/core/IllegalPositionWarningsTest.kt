package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IllegalPositionWarningsTest {

    private val INITIAL_POSITION = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    private data class IllegalCase(
        val description: String,
        val fen: String,
        val expectedReason: IllegalPositionReason,
    )

    @Test
    fun `each illegal position case is reported as advisory data`() {
        val cases = listOf(
            IllegalCase(
                description = "two white kings",
                fen = "4k3/8/8/8/8/8/8/4KK2 w - - 0 1",
                expectedReason = IllegalPositionReason.TWO_KINGS_OF_ONE_COLOUR,
            ),
            IllegalCase(
                description = "two black kings",
                fen = "4kk2/8/8/8/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.TWO_KINGS_OF_ONE_COLOUR,
            ),
            IllegalCase(
                description = "nine white pawns",
                fen = "4k3/8/8/P7/PPPPPPPP/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.TOO_MANY_PAWNS,
            ),
            IllegalCase(
                description = "nine black pawns",
                fen = "4k3/pppppppp/p7/8/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.TOO_MANY_PAWNS,
            ),
            IllegalCase(
                description = "the side not to move is in check from a rook",
                fen = "4k3/8/8/8/8/8/8/4R1K1 w - - 0 1",
                expectedReason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            ),
            IllegalCase(
                description = "the side not to move is in check from a bishop",
                fen = "4k3/8/8/1B6/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            ),
            IllegalCase(
                description = "the side not to move is in check from a knight",
                fen = "4k3/8/5N2/8/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            ),
            IllegalCase(
                description = "the side not to move is in check from a pawn",
                fen = "4k3/3P4/8/8/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            ),
            IllegalCase(
                description = "the side not to move is in check from a queen",
                fen = "4k3/8/8/1Q6/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.SIDE_NOT_TO_MOVE_IN_CHECK,
            ),
            IllegalCase(
                description = "white pawn on the eighth rank",
                fen = "P3k3/8/8/8/8/8/8/4K3 w - - 0 1",
                expectedReason = IllegalPositionReason.PAWN_ON_BACK_RANK,
            ),
            IllegalCase(
                description = "black pawn on the first rank",
                fen = "4k3/8/8/8/8/8/8/p3K3 w - - 0 1",
                expectedReason = IllegalPositionReason.PAWN_ON_BACK_RANK,
            ),
            IllegalCase(
                description = "pawns on both back ranks",
                fen = "4k2P/8/8/8/8/8/8/p3K3 w - - 0 1",
                expectedReason = IllegalPositionReason.PAWN_ON_BACK_RANK,
            ),
        )

        for (case in cases) {
            val position = Fen.parse(case.fen)
            val warnings = IllegalPositionWarnings.of(position)

            assertEquals(listOf(case.expectedReason), warnings.map { it.reason }, case.description)
            assertTrue(warnings.all { it.message.isNotBlank() }, case.description)

            // Advisory only: an Illegal Position is still held and exported unchanged.
            assertEquals(case.fen, Fen.format(position), case.description)
            assertEquals(
                "[SetUp \"1\"]\n[FEN \"${case.fen}\"]\n\n*",
                Pgn.format(position),
                case.description,
            )
        }
    }

    private data class LegalCase(
        val description: String,
        val fen: String,
    )

    @Test
    fun `a legal position produces no warnings`() {
        val cases = listOf(
            LegalCase(
                description = "initial position",
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            ),
            LegalCase(
                description = "after 1 e4",
                fen = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
            ),
            LegalCase(
                description = "the side to move may be in check",
                fen = "4k3/8/8/8/8/8/8/4R1K1 b - - 0 1",
            ),
            LegalCase(
                description = "a piece blocks the line to the side not to move",
                fen = "4k3/8/8/8/4p3/8/8/4R1K1 w - - 0 1",
            ),
            LegalCase(
                description = "non-default declared fields",
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 50 99",
            ),
        )

        for (case in cases) {
            assertEquals(emptyList(), IllegalPositionWarnings.of(Fen.parse(case.fen)), case.description)
        }
    }

    @Test
    fun `a position with several illegalities reports each of them`() {
        val position = Fen.parse("4k3/8/8/P7/PPPPPPPP/8/8/4KK2 w - - 0 1")

        assertEquals(
            listOf(
                IllegalPositionReason.TWO_KINGS_OF_ONE_COLOUR,
                IllegalPositionReason.TOO_MANY_PAWNS,
            ),
            IllegalPositionWarnings.of(position).map { it.reason },
        )
    }

    @Test
    fun `the pawns on back ranks are named as advisory data, in algebraic order`() {
        val position = Fen.parse("4k2P/8/8/8/8/8/8/p3K3 w - - 0 1")

        assertEquals(
            listOf(Square.of("a1"), Square.of("h8")),
            IllegalPositionWarnings.backRankPawns(position.pieces),
        )
        assertEquals(
            emptyList(),
            IllegalPositionWarnings.backRankPawns(Fen.parse(INITIAL_POSITION).pieces),
        )
    }

    @Test
    fun `warnings explain the illegal position in text a screen can render`() {
        val position = Fen.parse("4k3/8/8/8/8/8/8/4R1K1 w - - 0 1")

        assertEquals(
            "Black is in check but it is White to move",
            IllegalPositionWarnings.of(position).single().message,
        )
    }
}
