package com.chesssnap.recognition

import com.chesssnap.core.Square

/**
 * The squares a Board Read was least sure about: the ones its owner should look at first.
 *
 * A Confidence never gates anything on its own (`app/CONTEXT.md`); this is the one place it becomes
 * a hint, so Confirm can count the unclear squares and the editor (#8) can step through them. Being
 * unclear never changes the Position: it only says where an eye is most likely needed.
 */
object UnclearSquares {

    /** The Confidence below which a square is unclear: a coin flip is not a reading. */
    val UNCLEAR_BELOW: Confidence = Confidence(0.5f)

    /** The squares of a Board Read read with less than [UNCLEAR_BELOW] confidence, in algebraic order. */
    fun of(squares: Map<Square, ReadSquare>): List<Square> = ofConfidences(
        squares.mapValues { (_, square) -> square.confidence },
    )

    /**
     * The squares read with less than [UNCLEAR_BELOW] confidence, in algebraic order: the same rule as
     * [of], for a board whose Confidences the editor owns once the read has become a Position.
     */
    fun ofConfidences(confidences: Map<Square, Confidence>): List<Square> = confidences
        .filterValues { it.value < UNCLEAR_BELOW.value }
        .keys
        .sortedBy { it.name }

    /** How many squares of a Board Read are unclear: the number Confirm shows its owner. */
    fun count(squares: Map<Square, ReadSquare>): Int = of(squares).size
}
