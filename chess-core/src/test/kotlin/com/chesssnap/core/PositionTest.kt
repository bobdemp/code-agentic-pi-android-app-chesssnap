package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertFailsWith

class PositionTest {

    private data class CounterCase(
        val description: String,
        val halfmoveClock: Int,
        val fullmoveNumber: Int,
    )

    @Test
    fun `a Position refuses counters a FEN could not carry`() {
        val cases = listOf(
            CounterCase("negative halfmove clock", halfmoveClock = -1, fullmoveNumber = 1),
            CounterCase("zero fullmove number", halfmoveClock = 0, fullmoveNumber = 0),
            CounterCase("negative fullmove number", halfmoveClock = 0, fullmoveNumber = -1),
        )

        for (case in cases) {
            assertFailsWith<IllegalArgumentException>(case.description) {
                Position(
                    pieces = emptyMap(),
                    halfmoveClock = case.halfmoveClock,
                    fullmoveNumber = case.fullmoveNumber,
                )
            }
        }
    }
}
