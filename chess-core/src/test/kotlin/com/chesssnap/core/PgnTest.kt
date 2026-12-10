package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PgnTest {

    private data class ExportCase(
        val description: String,
        val fen: String,
    )

    @Test
    fun `PGN carries SetUp, the exact FEN and no moves with an unknown result`() {
        val cases = listOf(
            ExportCase(
                description = "initial position",
                fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            ),
            ExportCase(
                description = "declared fields and non-default counters",
                fen = "r3k2r/8/8/3pP3/8/8/8/R3K2R b Kq d6 37 42",
            ),
            ExportCase(
                description = "empty declared fields",
                fen = "4k3/8/8/8/8/8/8/4K3 w - - 0 1",
            ),
        )

        for (case in cases) {
            val position = Fen.parse(case.fen)
            val fen = Fen.format(position)

            assertEquals(
                """
                [SetUp "1"]
                [FEN "$fen"]

                *
                """.trimIndent(),
                Pgn.format(position),
                case.description,
            )
            assertEquals(case.fen, fen, case.description)
        }
    }
}
