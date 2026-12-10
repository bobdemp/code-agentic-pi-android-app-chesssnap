package com.chesssnap.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SquareTest {

    private data class SquareCase(
        val name: String,
        val file: Int,
        val rank: Int,
    )

    @Test
    fun `a Square is addressed the way algebraic notation names it`() {
        val cases = listOf(
            SquareCase("a1", file = 0, rank = 0),
            SquareCase("h1", file = 7, rank = 0),
            SquareCase("a8", file = 0, rank = 7),
            SquareCase("h8", file = 7, rank = 7),
            SquareCase("e4", file = 4, rank = 3),
        )

        for (case in cases) {
            val square = Square.of(case.name)
            assertEquals(case.file, square.file, case.name)
            assertEquals(case.rank, square.rank, case.name)
            assertEquals(case.name, square.name, case.name)
            assertEquals(case.name, square.toString(), case.name)
        }
    }

    @Test
    fun `a Square refuses a name that is not algebraic`() {
        val cases = listOf("", "e", "e9", "i1", "E4", "e44")

        for (name in cases) {
            assertFailsWith<IllegalArgumentException>(name) { Square.of(name) }
        }
    }

    @Test
    fun `a Square refuses coordinates outside the board`() {
        val cases = listOf(-1 to 0, 8 to 0, 0 to -1, 0 to 8)

        for ((file, rank) in cases) {
            assertFailsWith<IllegalArgumentException>("$file,$rank") { Square(file, rank) }
        }
    }
}
