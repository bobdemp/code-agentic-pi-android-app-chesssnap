package com.chesssnap.recognition

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The photograph Issue #29 named: `example_pics/ChessBoard1.jpeg`.
 *
 * The board's white surround merges with the table, so nothing in the photo proposes the playing surface
 * and the best grid the checkerboard offers is fitted to the photo's frame instead — inset from the
 * squares by most of a rank. That is the fit Issue #40 is about: the app can now tell a doubtful outline
 * from a confident one, so this Scan is an Unreadable Board rather than a Board Read of 64 squares at the
 * wrong places, and Adjust is offered where a wrong read used to be handed on.
 *
 * Adjust is what reads the photo, so the acceptance is that the same Scan read inside the playing
 * surface's four corners is a Board Read of that outline which names the position's pieces. The floor is
 * below the measured 22 of 26 pieces, so it says adjustment works without pinning the detector exactly;
 * the weights are committed, as the other real-pipeline tests expect (ADR-0010).
 *
 * The photograph, the outline the owner drags and the Position it holds are the owner's fixture set's own
 * record of this board (`tools/owner-fixtures/manifest.json`, #42), so this test and the accuracy report
 * cannot disagree about which board it is.
 */
class ExamplePhotoTest {

    private val fixture = OwnerFixtures.byId("owner-board-01")

    @Test
    fun `the Issue's example photo is unreadable automatically and read inside the playing surface`() {
        DesktopOpenCv.load()
        val reader = RealBoardRecogniser(SpikeModels.require())
        try {
            val scan = Scan(fixture.file.readBytes())

            // The outline the geometry can fit here is not the playing surface, and a grid that is most of
            // a rank out reads every square of the board it thinks it is on: the third outcome, which is
            // what sends its owner to Adjust, rather than a board the app did not believe.
            assertEquals(
                RecognitionResult.UnreadableBoard,
                reader.recognise(scan),
                "the automatic fit on this photo is the doubtful one",
            )

            val outline = requireNotNull(fixture.outline) { "${fixture.id} records the owner's outline" }
            val adjusted = assertIs<RecognitionResult.BoardRead>(reader.recognise(scan, outline))
            assertEquals(outline, adjusted.quad)

            val expected = fixture.expected
            val correct = expected.pieces.count { (square, piece) ->
                adjusted.squares.getValue(square).piece == piece
            }
            assertTrue(
                correct >= LEAST_CORRECT_PIECES,
                "the adjusted read named $correct of ${expected.pieces.size} pieces; it measured 22 of 26",
            )
        } finally {
            reader.close()
        }
    }

    private companion object {
        /** A read of this photo must recover this many of the position's pieces: its row, less a piece. */
        const val LEAST_CORRECT_PIECES = 21
    }
}
