package com.chesssnap.export

import com.chesssnap.core.CastlingRight
import com.chesssnap.core.Color
import com.chesssnap.core.Fen
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What Export offers: one Position in both notations, as exactly the bytes the screen shows, the
 * clipboard receives and the share sheet carries.
 *
 * The expected notation is written out rather than recomputed with the codecs, so a codec change that
 * made both sides agree on something wrong still fails here.
 */
class ExportsTest {

    @Test
    fun `a position exports as FEN first and PGN second`() {
        val payloads = Exports.of(Position.initial())

        assertEquals(listOf(Notation.FEN, Notation.PGN), payloads.map { it.notation })
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1", payloads[0].text)
        assertEquals(
            """
            [SetUp "1"]
            [FEN "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1"]

            *
            """.trimIndent(),
            payloads[1].text,
        )
    }

    @Test
    fun `the declared fields an owner sets in Position details appear in both notations`() {
        val position = Position.initial().copy(
            sideToMove = Color.BLACK,
            castlingRights = setOf(CastlingRight.WHITE_KING_SIDE, CastlingRight.BLACK_QUEEN_SIDE),
            enPassantTarget = Square.of("e3"),
            halfmoveClock = 12,
            fullmoveNumber = 34,
        )

        val payloads = Exports.of(position)
        val fen = payloads.single { it.notation == Notation.FEN }
        val pgn = payloads.single { it.notation == Notation.PGN }

        assertEquals(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b Kq e3 12 34",
            fen.text,
        )
        assertEquals(
            """
            [SetUp "1"]
            [FEN "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR b Kq e3 12 34"]

            *
            """.trimIndent(),
            pgn.text,
        )
    }

    @Test
    fun `an illegal position exports both notations like any other`() {
        // Two white kings: the app warns about this position, and still exports it (ADR-0002).
        val illegal = Fen.parse("4k3/8/8/8/8/8/8/4KK2 w - - 0 1")

        val payloads = Exports.of(illegal)

        assertEquals(listOf(Notation.FEN, Notation.PGN), payloads.map { it.notation })
        assertTrue(payloads[0].text.startsWith("4k3/8/8/8/8/8/8/4KK2 w - - 0 1"), payloads[0].text)
        assertTrue(payloads[1].text.contains("""[FEN "4k3/8/8/8/8/8/8/4KK2 w - - 0 1"]"""), payloads[1].text)
        assertTrue(payloads[1].text.endsWith("*"), payloads[1].text)
    }
}
