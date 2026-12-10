package com.chesssnap.editor

import com.chesssnap.core.Square
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The squares Position details offers as an en passant target.
 *
 * A pawn only ever crosses the third or the sixth rank — White's double push from the second rank
 * ends beside the fourth, Black's from the seventh ends beside the fifth — so those are the two ranks
 * a target can stand on. Offering all 64 would invite the owner to state something no game can show.
 */
class EnPassantTargetsTest {

    @Test
    fun `the targets are the sixteen squares on the third and sixth ranks, in reading order`() {
        val expected = listOf(
            "a3", "b3", "c3", "d3", "e3", "f3", "g3", "h3",
            "a6", "b6", "c6", "d6", "e6", "f6", "g6", "h6",
        )

        assertEquals(expected, EnPassantTargets.squares.map(Square::name))
    }

    @Test
    fun `every target is a square a pawn has just crossed`() {
        assertTrue(
            EnPassantTargets.squares.isNotEmpty() && EnPassantTargets.squares.all { it.rank == 2 || it.rank == 5 },
            EnPassantTargets.squares.joinToString(),
        )
    }
}
