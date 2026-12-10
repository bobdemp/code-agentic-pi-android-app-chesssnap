package com.chesssnap.editor

/**
 * The two declared fields the owner types rather than picks: the halfmove clock and the fullmove
 * number.
 *
 * A text field spends most of its life holding something that is not a counter — empty while a digit
 * is being replaced, a stray letter, a number too long for an `Int` — and a Position refuses one
 * (`halfmoveClock >= 0`, `fullmoveNumber >= 1`). So the screen keeps the text the owner typed and
 * declares a counter only once the text is one, which is the rule this holds.
 *
 * Leading zeros are read as the number they write: `007` is 7, and the field shows `7` once it has
 * been declared, because the Position holds the number and not the spelling.
 */
object MoveCounters {

    /** The halfmove clock [text] states, or `null` while [text] is not a counter. */
    fun halfmoveClock(text: String): Int? = counter(text, atLeast = 0)

    /** The fullmove number [text] states, or `null` while [text] is not a counter. */
    fun fullmoveNumber(text: String): Int? = counter(text, atLeast = 1)

    private fun counter(text: String, atLeast: Int): Int? {
        if (text.isEmpty() || text.any { !it.isDigit() }) return null
        return text.toIntOrNull()?.takeIf { it >= atLeast }
    }
}
