package com.chesssnap.recognition

import com.chesssnap.core.Fen
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The photograph Issue #29 named: `example_pics/ChessBoard1.jpeg`.
 *
 * The automatic geometry reads a board there, but the wrong one — the board's white surround merges
 * with the table, the whole-photo frame wins, and the grid compresses by about a rank. The Issue asked
 * for a way to adjust it, so the acceptance is that the same Scan read inside the playing surface's
 * four corners reads the position the photo holds. The floor is below the measured 18 of 26 pieces and
 * above the automatic read's 14, so it says adjustment works without pinning the classifier exactly;
 * it stands down when this checkout has no weights, as the other real-pipeline tests do (ADR-0010).
 */
class ExamplePhotoTest {

    private val photo: File = File(
        requireNotNull(System.getProperty("example.pics.dir")) { "example.pics.dir is set by :app's build" },
        "ChessBoard1.jpeg",
    )

    @Test
    fun `the Issue's example photo is read inside the playing surface's corners`() {
        DesktopOpenCv.load()
        val reader = RealBoardRecogniser(SpikeModels.require())
        try {
            val scan = Scan(photo.readBytes())

            val automatic = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan))
            assertNotEquals(PLAYING_SURFACE, automatic.quad, "the automatic outline is the one that reads it wrongly")

            val adjusted = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan, PLAYING_SURFACE))
            assertEquals(PLAYING_SURFACE, adjusted.quad)

            val expected = Fen.parse(EXPECTED_FEN)
            val correct = expected.pieces.count { (square, piece) ->
                adjusted.squares.getValue(square).piece == piece
            }
            assertTrue(
                correct >= LEAST_CORRECT_PIECES,
                "the adjusted read named $correct of ${expected.pieces.size} pieces; it measured 18 of 26",
            )
        } finally {
            reader.close()
        }
    }

    private companion object {
        /**
         * The playing surface's four corners in this 1600×1474 photo, as an owner drags them: the
         * corners of the squares, not the wooden rail or the photo frame around them.
         */
        val PLAYING_SURFACE = BoardQuad(
            topLeft = PhotoPoint(0.133f, 0.093f),
            topRight = PhotoPoint(0.942f, 0.073f),
            bottomRight = PhotoPoint(0.961f, 0.880f),
            bottomLeft = PhotoPoint(0.049f, 0.897f),
        )

        /** The Position the photo holds, read by eye from the photo on 2026-12-14. */
        const val EXPECTED_FEN = "3k3r/pp2qpp1/2nr1np1/3p4/4pP2/2P1P1N1/PP1BQ1PP/3R1RK1 w - - 0 1"

        /** A read of this photo must recover this many of the position's pieces. */
        const val LEAST_CORRECT_PIECES = 16
    }
}
