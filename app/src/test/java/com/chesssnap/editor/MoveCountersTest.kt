package com.chesssnap.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The two move counters as the owner types them: the halfmove clock floors at 0 and the fullmove
 * number at 1, and a text field holds a lot of things that are not a counter yet.
 *
 * The screen keeps the text it was given and declares a counter only once there is one, so what is
 * tested here is the rule for "this text is a counter now" — not the text field itself.
 */
class MoveCountersTest {

    private data class CounterCase(val text: String, val expected: Int?)

    @Test
    fun `the halfmove clock is a counter from zero upwards`() {
        val cases = listOf(
            CounterCase(text = "0", expected = 0),
            CounterCase(text = "1", expected = 1),
            CounterCase(text = "12", expected = 12),
            CounterCase(text = "0042", expected = 42),
            CounterCase(text = "", expected = null),
            CounterCase(text = " ", expected = null),
            CounterCase(text = "4a", expected = null),
            CounterCase(text = "-1", expected = null),
            CounterCase(text = "+1", expected = null),
            CounterCase(text = "99999999999", expected = null),
        )

        for (case in cases) {
            assertEquals(case.expected, MoveCounters.halfmoveClock(case.text), "halfmove clock \"${case.text}\"")
        }
    }

    @Test
    fun `the fullmove number is a counter from one upwards`() {
        val cases = listOf(
            CounterCase(text = "1", expected = 1),
            CounterCase(text = "34", expected = 34),
            CounterCase(text = "01", expected = 1),
            CounterCase(text = "0", expected = null),
            CounterCase(text = "", expected = null),
            CounterCase(text = "one", expected = null),
            CounterCase(text = "1 2", expected = null),
        )

        for (case in cases) {
            assertEquals(case.expected, MoveCounters.fullmoveNumber(case.text), "fullmove number \"${case.text}\"")
        }
    }

    @Test
    fun `a counter the Position holds is text the counter rule reads back`() {
        assertEquals(0, MoveCounters.halfmoveClock(0.toString()))
        assertNull(MoveCounters.halfmoveClock((-1).toString()))
        assertNull(MoveCounters.fullmoveNumber(0.toString()))
    }
}
